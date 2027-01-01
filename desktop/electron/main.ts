import {
  app,
  BrowserWindow,
  clipboard,
  dialog,
  ipcMain,
  Menu,
  nativeImage,
  Notification,
  shell,
  Tray,
} from 'electron';
import { randomUUID } from 'node:crypto';
import dns from 'node:dns';
import { existsSync, readFileSync } from 'node:fs';
import net from 'node:net';
import { dirname, isAbsolute, join, relative, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { defaultYearForDate, formatIsoDate, yearCodeForEventDate } from '../shared/academicYearRule';
import { inferAudienceForManual } from '../shared/cfpAudienceFilter';
import { daysUntilDeadline, parseEventDateTime } from '../shared/lectureStatus';
import type {
  AppSettings,
  AppUpdateInfo,
  MainTab,
  ParsedCfpDraft,
  ProcessedPhotoResult,
  SharedApiConfig,
  TrackStatus,
} from '../shared/types';
import { exportAndOpenCfpCalendar, exportAndOpenLectureCalendar } from './calendarIcs';
import {
  fetchLatestLawCfpsWithYuanbao,
  looksLikeCfpClipboard,
  parseCfpImageSmart,
  parseCfpTextOrUrl,
  testByokConnection,
  testYuanbaoConnection,
} from './cfpParser';
import {
  evaluateL1Verification,
  exportAcademicYearZip,
  processAndSaveCheckinPhoto,
  restoreFromBackupZip,
  safeDeleteFile,
} from './photoArchive';
import { fetchRealtimePapersWithPkulaw, testPkulawConnection } from './pkulawPapers';
import { DesktopStore } from './store';
import {
  fetchCfpsFromMirrors,
  fetchDailyPapersFromMirrors,
  parseLecturePosterSmart,
  syncLecturesAndMirrors,
} from './sync';
import { checkForWindowsUpdate, downloadWindowsUpdate, isValidWindowsExeFile } from './updater';

dns.setDefaultResultOrder('ipv4first');
if (typeof net.setDefaultAutoSelectFamilyAttemptTimeout === 'function') {
  net.setDefaultAutoSelectFamilyAttemptTimeout(5000);
}

const APP_VERSION = app.getVersion() || '2.0.0';
const IS_DEV = Boolean(process.env.VITE_DEV_SERVER_URL);

let mainWindow: BrowserWindow | null = null;
let tray: Tray | null = null;
let isQuitting = false;
let store: DesktopStore;
let updateAbortController: AbortController | null = null;
let reminderTimer: NodeJS.Timeout | null = null;
let lastPromptedClipboardText = '';

function resolveIconPath(): string {
  const candidates = [
    join(__dirname, '..', '..', 'assets', 'icon.png'),
    join(process.resourcesPath || '', 'assets', 'icon.png'),
  ];
  return candidates.find((p) => existsSync(p)) || candidates[0];
}

function resolveIcoPath(): string {
  const candidates = [
    join(__dirname, '..', '..', 'assets', 'icon.ico'),
    join(process.resourcesPath || '', 'assets', 'icon.ico'),
  ];
  return candidates.find((p) => existsSync(p)) || '';
}

/**
 * 解析真实可执行文件路径：便携版（Portable）优先使用 PORTABLE_EXECUTABLE_FILE，
 * 避免写入开机自启或桌面快捷方式时指向退出后即删除的临时目录！
 */
function resolveRealExecutablePath(): string {
  const portable = (process.env.PORTABLE_EXECUTABLE_FILE || '').trim();
  if (portable && existsSync(portable)) return portable;
  return process.execPath;
}

function createOrUpdateDesktopShortcut(): { ok: boolean; shortcutPath: string; message: string } {
  const desktopDir = app.getPath('desktop');
  const shortcutPath = join(desktopDir, '湘大法学助手.lnk');
  const target = resolveRealExecutablePath();
  const isDevElectron = /electron\.exe$/i.test(target);
  const icoPath = resolveIcoPath();
  const iconTarget = isDevElectron ? icoPath || target : target;
  const args = isDevElectron ? `"${join(__dirname, '..', '..')}"` : '';
  const cwd = isDevElectron ? join(__dirname, '..', '..') : dirname(target);

  const ok = shell.writeShortcutLink(shortcutPath, existsSync(shortcutPath) ? 'replace' : 'create', {
    target,
    args,
    cwd,
    icon: iconTarget,
    iconIndex: 0,
    description: '湘大法学助手 · 讲座雷达、8次听讲打卡与法学征文',
    appUserModelId: 'com.xtulaw.assistant.desktop',
  });
  return ok
    ? { ok: true, shortcutPath, message: '已在桌面创建「湘大法学助手」快捷图标' }
    : { ok: false, shortcutPath, message: '创建桌面快捷图标失败，请检查桌面写入权限' };
}

function isPathInsideDir(baseDir: string, targetPath: string): boolean {
  if (!baseDir || !targetPath) return false;
  const resolvedBase = resolve(baseDir);
  const resolvedTarget = resolve(targetPath);
  const rel = relative(resolvedBase, resolvedTarget);
  return Boolean(rel) && !rel.startsWith('..') && !isAbsolute(rel);
}

function broadcastAll(): void {
  const bundle = store.getStateBundle(APP_VERSION);
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send('app:stateUpdated', bundle);
  }
}

function showMainWindow(tab?: MainTab, openCheckin = false, quickCheckin = false): void {
  if (!mainWindow || mainWindow.isDestroyed()) {
    createMainWindow();
  }
  if (!mainWindow) return;
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
  if (tab || openCheckin || quickCheckin) {
    const payload = {
      tab: tab || 'LECTURES',
      openCheckin: openCheckin || quickCheckin,
      quickCheckin,
    };
    const wc = mainWindow.webContents;
    if (wc.isLoading()) {
      wc.once('did-finish-load', () => {
        if (mainWindow && !mainWindow.isDestroyed()) {
          mainWindow.webContents.send('app:navigate', payload);
        }
      });
    } else {
      wc.send('app:navigate', payload);
    }
  }
}

function createMainWindow(): void {
  const preloadPath = join(__dirname, 'preload.js');
  mainWindow = new BrowserWindow({
    width: 1180,
    height: 780,
    minWidth: 880,
    minHeight: 620,
    frame: false,
    titleBarStyle: 'hidden',
    backgroundColor: '#0A0B0E',
    icon: resolveIconPath(),
    show: false,
    webPreferences: {
      preload: preloadPath,
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });

  mainWindow.once('ready-to-show', () => {
    mainWindow?.show();
  });

  // 安全防护：阻止外部链接劫持主窗口或拖拽图片意外跳离应用界面
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//i.test(url)) {
      void shell.openExternal(url);
    }
    return { action: 'deny' };
  });
  mainWindow.webContents.on('will-navigate', (event, url) => {
    const allowedDev = IS_DEV && process.env.VITE_DEV_SERVER_URL && url.startsWith(process.env.VITE_DEV_SERVER_URL);
    const expectedIndexHref = pathToFileURL(join(__dirname, '..', '..', 'dist', 'index.html')).href.toLowerCase();
    const cleanUrl = url.split(/[?#]/)[0].toLowerCase();
    const allowedFile = cleanUrl === expectedIndexHref;
    if (!allowedDev && !allowedFile) {
      event.preventDefault();
      if (/^https?:\/\//i.test(url)) {
        void shell.openExternal(url);
      }
    }
  });

  mainWindow.on('focus', () => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    mainWindow.webContents.send('app:focused');
    const settings = store.getSettings();
    if (settings.enableClipboardPrompt) {
      const clip = clipboard.readText().trim();
      if (clip && clip !== lastPromptedClipboardText && looksLikeCfpClipboard(clip)) {
        lastPromptedClipboardText = clip;
        mainWindow.webContents.send('app:clipboardCfp', clip);
      }
    }
  });

  mainWindow.on('close', (e) => {
    const settings = store.getSettings();
    if (!isQuitting && settings.minimizeToTray) {
      e.preventDefault();
      mainWindow?.hide();
    } else {
      isQuitting = true;
      app.quit();
    }
  });

  if (IS_DEV && process.env.VITE_DEV_SERVER_URL) {
    void mainWindow.loadURL(process.env.VITE_DEV_SERVER_URL);
  } else {
    void mainWindow.loadFile(join(__dirname, '..', '..', 'dist', 'index.html'));
  }
}

function setupTray(): void {
  const icon = nativeImage.createFromPath(resolveIconPath()).resize({ width: 16, height: 16 });
  tray = new Tray(icon);
  tray.setToolTip('湘大法学助手 · 讲座、打卡与征文');
  const menu = Menu.buildFromTemplate([
    { label: '打开湘大法学助手', click: () => showMainWindow() },
    { type: 'separator' },
    { label: '学术讲座雷达', click: () => showMainWindow('LECTURES') },
    { label: '院务公告与制度', click: () => showMainWindow('AFFAIRS') },
    { label: '法学征文追踪', click: () => showMainWindow('CFPS') },
    { label: '8次听讲打卡集章', click: () => showMainWindow('LECTURES', true, false) },
    { label: '立即新增打卡', click: () => showMainWindow('LECTURES', true, true) },
    { type: 'separator' },
    {
      label: '立即同步最新数据',
      click: () => {
        void syncLecturesAndMirrors(store, false).then(() => broadcastAll());
      },
    },
    {
      label: '在桌面创建快捷图标',
      click: () => {
        const res = createOrUpdateDesktopShortcut();
        if (Notification.isSupported()) {
          new Notification({ title: '湘大法学助手', body: res.message, icon: resolveIconPath() }).show();
        }
      },
    },
    { type: 'separator' },
    {
      label: '彻底退出',
      click: () => {
        isQuitting = true;
        app.quit();
      },
    },
  ]);
  tray.setContextMenu(menu);
  tray.on('click', () => showMainWindow());
}

/**
 * 与 Android ReminderWorker.kt 对齐的后台提醒引擎：
 * - 每 4 小时检查一次：想听讲座开讲前 4.5 小时提醒；关注/拟写中征文 7 天 / 3 天 / 1 天阶梯提醒
 */
async function runBackgroundSyncAndReminders(): Promise<void> {
  try {
    await syncLecturesAndMirrors(store, false);
    broadcastAll();
  } catch {
    // 离线容错继续发本地提醒
  }

  if (!Notification.isSupported()) return;

  const now = new Date();
  for (const item of store.getLecturesWithState()) {
    const st = item.userState;
    if (!st || !st.isInterested || st.notifiedUpcoming) continue;
    const start = parseEventDateTime(item.lecture.eventTime);
    if (!start) continue;
    const mins = Math.round((start.getTime() - now.getTime()) / 60_000);
    if (mins >= 1 && mins <= 270) {
      const n = new Notification({
        title: `讲座即将开讲：${item.lecture.title}`,
        body: `${item.lecture.eventTime} · ${item.lecture.location || '见详情海报'}`,
        icon: resolveIconPath(),
      });
      n.on('click', () => showMainWindow('LECTURES'));
      n.show();
      store.markLectureNotified(item.lecture.id);
    }
  }

  for (const item of store.getCfpsWithState()) {
    const st = item.userState;
    if (!st || (st.trackStatus !== 'WATCHING' && st.trackStatus !== 'DRAFTING')) continue;
    const days = daysUntilDeadline(item.cfp.deadline, now);
    if (days === null || days < 0) continue;
    const stage = days <= 1 ? 1 : days <= 3 ? 3 : days <= 7 ? 7 : 999;
    if (stage < st.lastNotifiedStage) {
      const urgency = days === 0 ? '今日截稿' : `距截稿仅剩 ${days} 天`;
      const n = new Notification({
        title: `${urgency}：${item.cfp.title}`,
        body: `截稿日期 ${item.cfp.deadline} · 点击打开查看投稿要求`,
        icon: resolveIconPath(),
      });
      n.on('click', () => showMainWindow('CFPS'));
      n.show();
      store.markCfpNotifiedStage(item.cfp.id, stage);
    }
  }
}

function registerIpcHandlers(): void {
  ipcMain.handle('app:getState', () => store.getStateBundle(APP_VERSION));

  ipcMain.handle('sync:lectures', async (_e, preferDirect: boolean) => {
    const res = await syncLecturesAndMirrors(store, Boolean(preferDirect));
    broadcastAll();
    return { ok: res.ok, message: res.message };
  });

  ipcMain.handle('sync:cfps', async () => {
    const settings = store.getSettings();
    if (settings.yuanbaoApiKey.trim()) {
      const items = await fetchLatestLawCfpsWithYuanbao(settings);
      if (items.length > 0) {
        store.upsertCfps(items);
        store.updateSettings({ lastSyncTimeMs: Date.now(), lastSyncSource: '元宝搜索直连' });
        broadcastAll();
        return { ok: true, message: `已通过元宝搜索更新 ${items.length} 条最新法学征文` };
      }
      return { ok: true, message: '元宝搜索已连接，近 30 天暂无新增有效法学征文' };
    }
    if (settings.dataRepoSlug.trim()) {
      const res = await fetchCfpsFromMirrors(settings.dataRepoSlug);
      if (res && res.items.length > 0) {
        store.upsertCfps(res.items);
        store.updateSettings({ lastSyncTimeMs: Date.now(), lastSyncSource: res.sourceLabel });
        broadcastAll();
        return { ok: true, message: `已从云端同步 ${res.items.length} 条法学征文` };
      }
    }
    return { ok: false, message: '请检查网络或配置免费的腾讯云元宝搜索 Key', needYuanbaoKey: true };
  });

  ipcMain.handle('lecture:toggleInterested', (_e, id: string) => {
    store.toggleLectureInterested(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('lecture:parsePoster', async (_e, id: string) => {
    const lecture = store.getLectureById(id);
    if (!lecture) throw new Error('未找到该讲座记录');
    const extract = await parseLecturePosterSmart(lecture, store.getSettings());
    store.updateLectureSchedule(id, {
      eventTime: extract.eventTime,
      location: extract.location,
      meetingId: extract.meetingId,
      timeSource: extract.timeSource,
      parseConfidence: extract.eventTime ? 'high' : 'low',
    });
    broadcastAll();
    return { extract, state: store.getStateBundle(APP_VERSION) };
  });

  ipcMain.handle('lecture:addCalendar', async (_e, id: string) => {
    const lecture = store.getLectureById(id);
    if (!lecture) throw new Error('未找到该讲座记录');
    await exportAndOpenLectureCalendar(lecture);
    store.markLectureCalendarAdded(id);
    broadcastAll();
    return { ok: true, state: store.getStateBundle(APP_VERSION) };
  });

  ipcMain.handle('cfp:updateTrack', (_e, id: string, status: TrackStatus, note: string) => {
    store.updateCfpTrack(id, status, note);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('cfp:updateDisciplineTags', (_e, id: string, tags: string[]) => {
    store.updateCfpDisciplineTags(id, Array.isArray(tags) ? tags : []);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('cfp:addCalendar', async (_e, id: string) => {
    const cfp = store.getCfpsWithState().find((c) => c.cfp.id === id)?.cfp;
    if (!cfp) throw new Error('未找到该征文');
    await exportAndOpenCfpCalendar(cfp);
    store.markCfpCalendarAdded(id);
    broadcastAll();
    return { ok: true, state: store.getStateBundle(APP_VERSION) };
  });

  ipcMain.handle('cfp:parseText', async (_e, raw: string) => parseCfpTextOrUrl(raw, store.getSettings()));

  ipcMain.handle('cfp:parseImage', async (_e, dataUrl: string, mimeType: string) => {
    const base64 = dataUrl.includes(',') ? dataUrl.split(',')[1] : dataUrl;
    const buf = Buffer.from(base64, 'base64');
    return parseCfpImageSmart(buf, mimeType || 'image/png', store.getSettings());
  });

  ipcMain.handle('cfp:saveManual', (_e, draft: ParsedCfpDraft) => {
    const id = `manual_${randomUUID().slice(0, 8)}`;
    const today = formatIsoDate(new Date());
    const chosenTags = (draft.disciplineTags || '').trim() || '法学综合';
    store.upsertCfps([
      {
        id,
        title: draft.title.trim(),
        category: draft.category || '会议',
        organizer: draft.organizer.trim(),
        disciplineTags: chosenTags,
        deadline: /^\d{4}-\d{2}-\d{2}$/.test(draft.deadline.trim()) ? draft.deadline.trim() : null,
        email: draft.email.trim(),
        requirements: draft.requirements.trim(),
        sourceUrl: draft.sourceUrl.trim(),
        publishDate: today,
        isManualWechat: true,
        syncedAt: Date.now(),
        targetAudience:
          draft.targetAudience ||
          inferAudienceForManual({
            title: draft.title,
            organizer: draft.organizer,
            text: draft.requirements,
          }),
      },
    ]);
    store.updateCfpTrack(id, 'WATCHING', '');
    store.updateCfpDisciplineTags(id, chosenTags.split(','));
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('cfp:deleteManual', (_e, id: string) => {
    store.deleteManualCfp(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('notice:markRead', (_e, id: string) => {
    store.markNoticeRead(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('notice:toggleBookmark', (_e, id: string) => {
    store.toggleNoticeBookmarked(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('notice:togglePin', (_e, id: string) => {
    const pinned = store.toggleNoticePinned(id);
    broadcastAll();
    return { pinned, state: store.getStateBundle(APP_VERSION) };
  });

  ipcMain.handle('notice:markAllRead', () => {
    const count = store.markAllNoticesRead();
    broadcastAll();
    return { count, state: store.getStateBundle(APP_VERSION) };
  });

  ipcMain.handle('rule:markRead', (_e, id: string) => {
    store.markRuleRead(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('rule:toggleBookmark', (_e, id: string) => {
    store.toggleRuleBookmarked(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('rule:togglePin', (_e, id: string) => {
    const pinned = store.toggleRulePinned(id);
    broadcastAll();
    return { pinned, state: store.getStateBundle(APP_VERSION) };
  });

  ipcMain.handle('sync:papers', async () => {
    const settings = store.getSettings();
    const slug = settings.dataRepoSlug || 'Darry-cpu/xtu-law-assistant';

    // API 即时刷新模式：配置个人北大法宝 MCP Token 后，直接实时拉取 10 篇最新核心论文
    if (settings.pkulawApiKey.trim()) {
      try {
        const existing = store.getDailyPapersWithState().map((p) => p.paper);
        const fresh = await fetchRealtimePapersWithPkulaw(settings.pkulawApiKey, existing, 10);
        if (fresh.length > 0) {
          store.upsertDailyPapers(fresh);
          broadcastAll();
          return { ok: true, message: `北大法宝实时推送 ${fresh.length} 篇新核心论文` };
        }
        const mirrorRes = await fetchDailyPapersFromMirrors(slug).catch(() => null);
        if (mirrorRes && mirrorRes.items.length > 0) {
          store.upsertDailyPapers(mirrorRes.items);
          broadcastAll();
          return { ok: true, message: `已同步 ${mirrorRes.items.length} 篇核心论文` };
        }
        return { ok: true, message: '北大法宝已连通，当前暂无更多未读新论文' };
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        if (/401|403|无效|鉴权|Token|额度/i.test(msg)) {
          throw new Error(msg);
        }
        const fallback = await fetchDailyPapersFromMirrors(slug).catch(() => null);
        if (fallback && fallback.items.length > 0) {
          store.upsertDailyPapers(fallback.items);
          broadcastAll();
          return { ok: true, message: `已同步 ${fallback.items.length} 篇云端定时论文` };
        }
        throw new Error(msg);
      }
    }

    // 普通版定时推送模式：拉取云端每日定时推送的多级国内镜像
    const res = await fetchDailyPapersFromMirrors(slug).catch(() => null);
    if (res && res.items.length > 0) {
      store.upsertDailyPapers(res.items);
      broadcastAll();
      return { ok: true, message: `已同步 ${res.items.length} 篇核心论文` };
    }
    return { ok: false, message: '当前网络受限，继续展示本地核心论文缓存' };
  });

  ipcMain.handle('paper:markRead', (_e, id: string) => {
    store.markPaperRead(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('paper:toggleBookmark', (_e, id: string) => {
    store.togglePaperBookmarked(id);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('paper:updateNote', (_e, id: string, note: string) => {
    store.updatePaperNote(id, note);
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('checkin:pickPhoto', async (_e, yearCode: string, eventDate: string) => {
    const parentWin = mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined;
    const dialogOpts: Electron.OpenDialogOptions = {
      title: '选择讲座现场打卡照片',
      properties: ['openFile'],
      filters: [{ name: '图片文件', extensions: ['jpg', 'jpeg', 'png', 'webp', 'bmp'] }],
    };
    const res = parentWin
      ? await dialog.showOpenDialog(parentWin, dialogOpts)
      : await dialog.showOpenDialog(dialogOpts);
    if (res.canceled || !res.filePaths[0]) return null;
    const buf = readFileSync(res.filePaths[0]);
    const existing = store.getCheckinsByYear(yearCode).map((c, idx) => ({
      indexInYear: idx + 1,
      title: c.title,
      ahashHex: c.photoAhash,
    }));
    return processAndSaveCheckinPhoto({
      store,
      sourceBuffer: buf,
      eventDateIso: eventDate,
      existingFingerprints: existing,
    });
  });

  ipcMain.handle(
    'checkin:preparePhotoDataUrl',
    async (_e, dataUrl: string, yearCode: string, eventDate: string) => {
      const base64 = dataUrl.includes(',') ? dataUrl.split(',')[1] : dataUrl;
      const buf = Buffer.from(base64, 'base64');
      const existing = store.getCheckinsByYear(yearCode).map((c, idx) => ({
        indexInYear: idx + 1,
        title: c.title,
        ahashHex: c.photoAhash,
      }));
      return processAndSaveCheckinPhoto({
        store,
        sourceBuffer: buf,
        eventDateIso: eventDate,
        existingFingerprints: existing,
      });
    }
  );

  ipcMain.handle('checkin:deleteTempPhoto', (_e, filePath: string) => {
    // 安全隔离：仅允许删除应用归档照片目录内的临时文件，严防路径穿越误删
    if (isPathInsideDir(store.photosDir, filePath)) {
      safeDeleteFile(filePath);
    }
  });

  ipcMain.handle(
    'checkin:commit',
    (
      _e,
      payload: {
        yearCode: string;
        lectureId: string | null;
        title: string;
        speaker: string;
        eventDate: string;
        location: string;
        reflectionNote: string;
        photo: ProcessedPhotoResult;
      }
    ) => {
      if (!payload?.photo?.savedPath || !isPathInsideDir(store.photosDir, payload.photo.savedPath)) {
        throw new Error('非法的打卡照片路径，已拒绝写入');
      }
      const cleanDate = payload.eventDate.trim() || formatIsoDate(new Date());
      const resolvedYear = yearCodeForEventDate(cleanDate);
      // 按最终选定的听讲日期与对应学年重新做一次 L1 离线时间与防重核验（防止先选图后改日期导致核验失真）
      const existingInYear = store.getCheckinsByYear(resolvedYear).map((c, idx) => ({
        indexInYear: idx + 1,
        title: c.title,
        ahashHex: c.photoAhash,
      }));
      const finalCheck = evaluateL1Verification({
        exifTimeMs: payload.photo.exifTimeMs,
        eventDateIso: cleanDate,
        nowMs: Date.now(),
        newAhash: payload.photo.ahashHex,
        existingFingerprints: existingInYear,
      });
      store.insertCheckin({
        yearCode: resolvedYear,
        lectureId: payload.lectureId,
        title: payload.title.trim(),
        speaker: payload.speaker.trim(),
        eventDate: cleanDate,
        location: payload.location.trim(),
        photoPath: payload.photo.savedPath,
        photoAhash: payload.photo.ahashHex,
        exifTime: payload.photo.exifTimeMs,
        verifyStatus: finalCheck.status,
        verifyNote: finalCheck.note,
        reflectionNote: payload.reflectionNote.trim(),
        createdAt: Date.now(),
      });
      broadcastAll();
      return store.getStateBundle(APP_VERSION);
    }
  );

  ipcMain.handle(
    'checkin:update',
    (
      _e,
      payload: {
        id: number;
        title: string;
        speaker: string;
        location: string;
        eventDate: string;
        reflectionNote: string;
      }
    ) => {
      const cleanDate = payload.eventDate.trim();
      const yearCode = yearCodeForEventDate(cleanDate);
      store.updateCheckinMetadata(payload.id, { ...payload, eventDate: cleanDate, yearCode });
      broadcastAll();
      return store.getStateBundle(APP_VERSION);
    }
  );

  ipcMain.handle('checkin:delete', (_e, id: number) => {
    const removed = store.deleteCheckin(id);
    if (removed?.photoPath && isPathInsideDir(store.photosDir, removed.photoPath)) {
      safeDeleteFile(removed.photoPath);
    }
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('checkin:readPhotoDataUrl', (_e, photoPath: string) => {
    // 安全隔离：仅允许读取应用归档照片目录内的图片文件
    if (!photoPath || !isPathInsideDir(store.photosDir, photoPath) || !existsSync(photoPath)) return '';
    try {
      const buf = readFileSync(photoPath);
      const mime = /\.png$/i.test(photoPath)
        ? 'image/png'
        : /\.webp$/i.test(photoPath)
          ? 'image/webp'
          : 'image/jpeg';
      return `data:${mime};base64,${buf.toString('base64')}`;
    } catch {
      return '';
    }
  });

  ipcMain.handle('checkin:exportZip', async (_e, yearCode: string) => {
    const checkins = store.getCheckinsByYear(yearCode);
    if (checkins.length === 0) throw new Error('该学年暂无打卡记录，无法导出材料包');
    const goal = store.ensureYearGoal(yearCode);
    const parentWin = mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined;
    const saveOpts: Electron.SaveDialogOptions = {
      title: `导出 ${yearCode} 学年听讲证明材料包`,
      defaultPath: `XTU_Law_Lectures_${yearCode}.zip`,
      filters: [{ name: 'ZIP 材料包', extensions: ['zip'] }],
    };
    const saveRes = parentWin
      ? await dialog.showSaveDialog(parentWin, saveOpts)
      : await dialog.showSaveDialog(saveOpts);
    if (saveRes.canceled || !saveRes.filePath) return { cancelled: true };
    const result = await exportAcademicYearZip({
      store,
      yearCode,
      goal,
      checkins,
      destPath: saveRes.filePath,
    });
    shell.showItemInFolder(result.zipPath);
    return { zipPath: result.zipPath, count: result.checkinCount };
  });

  ipcMain.handle('checkin:restoreZip', async () => {
    const parentWin = mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined;
    const openOpts: Electron.OpenDialogOptions = {
      title: '选择之前导出的 ZIP 备份材料包（兼容安卓端备份）',
      properties: ['openFile'],
      filters: [{ name: 'ZIP 备份包', extensions: ['zip'] }],
    };
    const openRes = parentWin
      ? await dialog.showOpenDialog(parentWin, openOpts)
      : await dialog.showOpenDialog(openOpts);
    if (openRes.canceled || !openRes.filePaths[0]) return { cancelled: true };
    const res = await restoreFromBackupZip(store, openRes.filePaths[0]);
    broadcastAll();
    return {
      importedCheckins: res.importedCheckins,
      restoredPhotos: res.restoredPhotos,
      state: store.getStateBundle(APP_VERSION),
    };
  });

  ipcMain.handle('settings:update', (_e, patch: Partial<AppSettings>) => {
    const updated = store.updateSettings(patch);
    if (patch.defaultTargetCount !== undefined) {
      store.updateYearGoalTarget(defaultYearForDate().yearCode, updated.defaultTargetCount);
    }
    if (patch.autoLaunchOnStartup !== undefined) {
      try {
        const execPath = resolveRealExecutablePath();
        app.setLoginItemSettings({
          openAtLogin: updated.autoLaunchOnStartup,
          path: execPath,
        });
      } catch {
        // ignore in dev mode
      }
    }
    broadcastAll();
    return store.getStateBundle(APP_VERSION);
  });

  ipcMain.handle('settings:saveAndTestYuanbao', async (_e, apiUrl: string, apiKey: string) => {
    store.updateSettings({ yuanbaoApiUrl: apiUrl, yuanbaoApiKey: apiKey });
    try {
      const message = await testYuanbaoConnection(apiUrl, apiKey);
      broadcastAll();
      return { ok: true, message, state: store.getStateBundle(APP_VERSION) };
    } catch (err) {
      broadcastAll();
      return { ok: false, message: `连接失败：${(err as Error).message}`, state: store.getStateBundle(APP_VERSION) };
    }
  });

  ipcMain.handle(
    'settings:saveAndTestByok',
    async (_e, baseUrl: string, apiKey: string, textModel: string, visionModel: string) => {
      const updated = store.updateSettings({
        byokBaseUrl: baseUrl,
        byokApiKey: apiKey,
        byokTextModel: textModel,
        byokVisionModel: visionModel,
      });
      try {
        const message = await testByokConnection(updated);
        broadcastAll();
        return { ok: true, message, state: store.getStateBundle(APP_VERSION) };
      } catch (err) {
        broadcastAll();
        return { ok: false, message: (err as Error).message, state: store.getStateBundle(APP_VERSION) };
      }
    }
  );

  ipcMain.handle('settings:saveAndTestPkulaw', async (_e, apiKey: string) => {
    store.updateSettings({ pkulawApiKey: apiKey });
    if (!apiKey.trim()) {
      broadcastAll();
      return {
        ok: true,
        message: '已清空北大法宝 Token，恢复普通版云端定时论文推送模式',
        state: store.getStateBundle(APP_VERSION),
      };
    }
    try {
      const message = await testPkulawConnection(apiKey);
      broadcastAll();
      return { ok: true, message, state: store.getStateBundle(APP_VERSION) };
    } catch (err) {
      broadcastAll();
      return { ok: false, message: (err as Error).message, state: store.getStateBundle(APP_VERSION) };
    }
  });

  ipcMain.handle('settings:importSharedConfig', async (_e, config: SharedApiConfig) => {
    const cur = store.getSettings();
    let yuanbaoResult: { ok: boolean; message: string } | undefined;
    let byokResult: { ok: boolean; message: string } | undefined;
    let pkulawResult: { ok: boolean; message: string } | undefined;

    if (config.yuanbaoApiKey) {
      const url = config.yuanbaoApiUrl || cur.yuanbaoApiUrl;
      store.updateSettings({ yuanbaoApiUrl: url, yuanbaoApiKey: config.yuanbaoApiKey });
      try {
        yuanbaoResult = { ok: true, message: await testYuanbaoConnection(url, config.yuanbaoApiKey) };
      } catch (err) {
        yuanbaoResult = { ok: false, message: `元宝搜索失败：${(err as Error).message}` };
      }
    }
    if (config.byokApiKey) {
      const updated = store.updateSettings({
        byokBaseUrl: config.byokBaseUrl || cur.byokBaseUrl,
        byokApiKey: config.byokApiKey,
        byokTextModel: config.byokTextModel || cur.byokTextModel,
        byokVisionModel: config.byokVisionModel,
      });
      try {
        byokResult = { ok: true, message: await testByokConnection(updated) };
      } catch (err) {
        byokResult = { ok: false, message: `AI 测试失败：${(err as Error).message}` };
      }
    }
    if (config.pkulawApiKey) {
      store.updateSettings({ pkulawApiKey: config.pkulawApiKey });
      try {
        pkulawResult = { ok: true, message: await testPkulawConnection(config.pkulawApiKey) };
      } catch (err) {
        pkulawResult = { ok: false, message: `北大法宝测试失败：${(err as Error).message}` };
      }
    }
    broadcastAll();
    return { yuanbaoResult, byokResult, pkulawResult, state: store.getStateBundle(APP_VERSION) };
  });

  let lastVerifiedUpdate: AppUpdateInfo | null = null;

  ipcMain.handle('updater:check', async () => {
    const settings = store.getSettings();
    const info = await checkForWindowsUpdate(settings.dataRepoSlug, APP_VERSION);
    lastVerifiedUpdate = info;
    return info;
  });

  ipcMain.handle('updater:download', async (_e, info: AppUpdateInfo) => {
    const settings = store.getSettings();
    const cleanSlug = (settings.dataRepoSlug || 'Darry-cpu/xtu-law-assistant').trim();
    const allowedPrefix = `https://github.com/${cleanSlug}/releases/download/`.toLowerCase();
    const verifiedInfo =
      lastVerifiedUpdate && lastVerifiedUpdate.downloadUrl === info?.downloadUrl
        ? lastVerifiedUpdate
        : info;
    if (!verifiedInfo?.downloadUrl || !verifiedInfo.downloadUrl.toLowerCase().startsWith(allowedPrefix)) {
      throw new Error('更新包地址未通过官方 Release 白名单校验，已拒绝下载');
    }
    updateAbortController?.abort();
    updateAbortController = new AbortController();
    const installerPath = await downloadWindowsUpdate({
      updatesDir: store.updatesDir,
      info: verifiedInfo,
      signal: updateAbortController.signal,
      onProgress: (prog) => {
        if (mainWindow && !mainWindow.isDestroyed()) {
          mainWindow.webContents.send('updater:progress', prog);
        }
      },
    });
    return { installerPath };
  });

  ipcMain.handle('updater:cancel', () => {
    updateAbortController?.abort();
    updateAbortController = null;
  });

  ipcMain.handle('updater:install', async (_e, installerPath: string) => {
    // 安全校验：仅允许启动应用更新缓存目录内经 PE 文件头校验的 .exe 安装包
    if (
      installerPath &&
      isPathInsideDir(store.updatesDir, installerPath) &&
      /\.exe$/i.test(installerPath) &&
      isValidWindowsExeFile(installerPath)
    ) {
      const err = await shell.openPath(installerPath);
      if (err) shell.showItemInFolder(installerPath);
    }
  });

  ipcMain.handle('sys:createDesktopShortcut', () => createOrUpdateDesktopShortcut());

  ipcMain.handle('sys:openExternal', async (_e, url: unknown) => {
    if (typeof url !== 'string') return;
    const clean = url.trim();
    if (!clean || /[\r\n\0]/.test(clean)) return;
    const candidate = /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(clean) ? clean : `https://${clean}`;
    try {
      const parsed = new URL(candidate);
      if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
        if (!parsed.hostname) return;
        await shell.openExternal(parsed.toString());
      } else if (parsed.protocol === 'mailto:') {
        await shell.openExternal(parsed.toString());
      }
    } catch {
      // ignore invalid URL
    }
  });

  ipcMain.handle('sys:copyText', (_e, text: string) => {
    clipboard.writeText(text || '');
  });

  ipcMain.handle('sys:readText', () => clipboard.readText().trim());

  ipcMain.handle('sys:readImage', () => {
    const img = clipboard.readImage();
    if (img.isEmpty()) return null;
    return img.toDataURL();
  });

  ipcMain.on('win:minimize', () => mainWindow?.minimize());
  ipcMain.on('win:toggleMaximize', () => {
    if (!mainWindow) return;
    if (mainWindow.isMaximized()) mainWindow.unmaximize();
    else mainWindow.maximize();
  });
  ipcMain.on('win:close', () => mainWindow?.close());
}

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on('second-instance', () => showMainWindow());

  app.whenReady().then(() => {
    app.setAppUserModelId('com.xtulaw.assistant.desktop');
    store = new DesktopStore();

    registerIpcHandlers();
    createMainWindow();
    setupTray();

    // 每 4 小时后台同步与开讲/截稿提醒
    reminderTimer = setInterval(() => {
      void runBackgroundSyncAndReminders();
    }, 4 * 3600_000);
  });

  app.on('before-quit', () => {
    isQuitting = true;
    updateAbortController?.abort();
    if (reminderTimer) clearInterval(reminderTimer);
    tray?.destroy();
    tray = null;
  });

  app.on('window-all-closed', () => {
    // 最小化到托盘时保持后台运行；彻底退出时关闭
    if (isQuitting) app.quit();
  });
}
