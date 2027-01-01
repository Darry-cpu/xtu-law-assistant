import { app, safeStorage } from 'electron';
import { copyFileSync, existsSync, mkdirSync, readFileSync, renameSync, unlinkSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { defaultYearForDate, formatIsoDate, parseYearCode } from '../shared/academicYearRule';
import { sanitizeApiKey } from '../shared/apiConfigShareCodec';
import {
  dedupeCachedCfps,
  evaluateCfpAudience,
  sanitizeDisplayText,
  sanitizeEmail,
  sanitizeRequirements,
} from '../shared/cfpAudienceFilter';
import { classifyLawDisciplinesCsv, parseDisciplineTagList } from '../shared/lawDisciplineClassifier';
import {
  DEFAULT_SETTINGS,
  DEFAULT_YUANBAO_URL,
  type AcademicYearGoal,
  type AppSettings,
  type AppStateBundle,
  type CachedCfp,
  type CachedDailyPaper,
  type CachedLecture,
  type CachedNotice,
  type CachedRule,
  type CfpUserState,
  type CfpWithState,
  type DailyPaperWithState,
  type DocumentAttachment,
  type LectureCheckin,
  type LectureUserState,
  type LectureWithState,
  type NoticeUserState,
  type NoticeWithState,
  type PaperUserState,
  type RuleUserState,
  type RuleWithState,
  type TrackStatus,
} from '../shared/types';

interface PersistedDatabase {
  schemaVersion: number;
  lectures: CachedLecture[];
  lectureStates: Record<string, LectureUserState>;
  cfps: CachedCfp[];
  cfpStates: Record<string, CfpUserState>;
  notices: CachedNotice[];
  noticeStates: Record<string, NoticeUserState>;
  rules: CachedRule[];
  ruleStates: Record<string, RuleUserState>;
  dailyPapers: CachedDailyPaper[];
  paperStates: Record<string, PaperUserState>;
  goals: Record<string, AcademicYearGoal>;
  checkins: LectureCheckin[];
  nextCheckinId: number;
  settings: Omit<AppSettings, 'byokApiKey' | 'yuanbaoApiKey' | 'pkulawApiKey'> & {
    byokApiKeyEnc: string;
    yuanbaoApiKeyEnc: string;
    pkulawApiKeyEnc: string;
  };
}

function normalizeYuanbaoUrl(raw: string | undefined): string {
  const v = (raw || '').trim();
  if (!v || v.includes('wsa.tencentcloudapi.com/v1/search/pro')) {
    return DEFAULT_YUANBAO_URL;
  }
  return v;
}

function encryptSecret(plain: string): string {
  const clean = sanitizeApiKey(plain);
  if (!clean) return '';
  try {
    if (safeStorage.isEncryptionAvailable()) {
      const buf = safeStorage.encryptString(clean);
      return `DPAPI:${buf.toString('base64')}`;
    }
  } catch {
    // fallback below
  }
  return `PLAIN:${Buffer.from(clean, 'utf8').toString('base64')}`;
}

function decryptSecret(stored: string): string {
  if (!stored) return '';
  try {
    if (stored.startsWith('DPAPI:')) {
      if (safeStorage.isEncryptionAvailable()) {
        return safeStorage.decryptString(Buffer.from(stored.slice(6), 'base64'));
      }
      return '';
    }
    if (stored.startsWith('PLAIN:')) {
      return Buffer.from(stored.slice(6), 'base64').toString('utf8');
    }
    return stored;
  } catch {
    return '';
  }
}

export function resolveBundledDataDir(): string {
  const candidates = [
    join(process.resourcesPath || '', 'data'),
    resolve(__dirname, '..', '..', '..', 'data'),
    resolve(__dirname, '..', '..', 'data'),
    resolve(process.cwd(), '..', 'data'),
    resolve(process.cwd(), 'data'),
  ];
  for (const dir of candidates) {
    if (dir && existsSync(join(dir, 'lectures.json'))) return dir;
  }
  return candidates[1];
}

export class DesktopStore {
  private readonly dataDir: string;
  private readonly dbPath: string;
  readonly photosDir: string;
  readonly exportsDir: string;
  readonly updatesDir: string;
  private db: PersistedDatabase;

  constructor(customDataDir?: string) {
    this.dataDir = customDataDir || join(app.getPath('userData'), 'xtu-law-data');
    this.dbPath = join(this.dataDir, 'store.json');
    this.photosDir = join(this.dataDir, 'checkin_photos');
    this.exportsDir = join(this.dataDir, 'exports');
    this.updatesDir = join(this.dataDir, 'updates');
    mkdirSync(this.dataDir, { recursive: true });
    mkdirSync(this.photosDir, { recursive: true });
    mkdirSync(this.exportsDir, { recursive: true });
    mkdirSync(this.updatesDir, { recursive: true });
    this.db = this.loadFromDisk();
    this.ensureSeeded();
  }

  private createEmptyDb(): PersistedDatabase {
    const { byokApiKey: _b, yuanbaoApiKey: _y, pkulawApiKey: _p, ...rest } = DEFAULT_SETTINGS;
    return {
      schemaVersion: 3,
      lectures: [],
      lectureStates: {},
      cfps: [],
      cfpStates: {},
      notices: [],
      noticeStates: {},
      rules: [],
      ruleStates: {},
      dailyPapers: [],
      paperStates: {},
      goals: {},
      checkins: [],
      nextCheckinId: 1,
      settings: {
        ...rest,
        byokApiKeyEnc: '',
        yuanbaoApiKeyEnc: '',
        pkulawApiKeyEnc: '',
      },
    };
  }

  private loadFromDisk(): PersistedDatabase {
    if (!existsSync(this.dbPath)) return this.createEmptyDb();
    try {
      const raw = JSON.parse(readFileSync(this.dbPath, 'utf8')) as Partial<PersistedDatabase>;
      const base = this.createEmptyDb();
      const parsedVer = Number(raw.schemaVersion);
      return {
        ...base,
        ...raw,
        schemaVersion: Number.isFinite(parsedVer) ? Math.max(3, parsedVer) : 3,
        lectures: Array.isArray(raw.lectures) ? raw.lectures : [],
        lectureStates: raw.lectureStates && typeof raw.lectureStates === 'object' ? raw.lectureStates : {},
        cfps: Array.isArray(raw.cfps) ? raw.cfps : [],
        cfpStates: raw.cfpStates && typeof raw.cfpStates === 'object' ? raw.cfpStates : {},
        notices: Array.isArray(raw.notices) ? raw.notices : [],
        noticeStates: raw.noticeStates && typeof raw.noticeStates === 'object' ? raw.noticeStates : {},
        rules: Array.isArray(raw.rules) ? raw.rules : [],
        ruleStates: raw.ruleStates && typeof raw.ruleStates === 'object' ? raw.ruleStates : {},
        dailyPapers: Array.isArray(raw.dailyPapers) ? raw.dailyPapers : [],
        paperStates: raw.paperStates && typeof raw.paperStates === 'object' ? raw.paperStates : {},
        goals: raw.goals && typeof raw.goals === 'object' ? raw.goals : {},
        checkins: Array.isArray(raw.checkins) ? raw.checkins : [],
        nextCheckinId: typeof raw.nextCheckinId === 'number' && raw.nextCheckinId > 0 ? raw.nextCheckinId : 1,
        settings: {
          ...base.settings,
          ...(raw.settings || {}),
        },
      };
    } catch {
      // 损坏备份保留防丢数据
      try {
        copyFileSync(this.dbPath, `${this.dbPath}.corrupt.${Date.now()}`);
      } catch {
        // ignore
      }
      return this.createEmptyDb();
    }
  }

  private persist(): void {
    const json = JSON.stringify(this.db, null, 2);
    const tmp = `${this.dbPath}.${process.pid}.${Date.now()}.tmp`;
    try {
      writeFileSync(tmp, json, 'utf8');
      renameSync(tmp, this.dbPath);
    } catch {
      // Windows 杀软或索引服务短暂占用 renameSync 时兜底直写，并清理临时文件
      writeFileSync(this.dbPath, json, 'utf8');
      try {
        if (existsSync(tmp)) unlinkSync(tmp);
      } catch {
        // ignore
      }
    }
  }

  ensureSeeded(): void {
    let changed = false;
    const bundledDir = resolveBundledDataDir();
    if (this.db.lectures.length === 0) {
      const lecPath = join(bundledDir, 'lectures.json');
      if (existsSync(lecPath)) {
        try {
          const parsed = parseLecturesJsonPayload(readFileSync(lecPath, 'utf8'));
          if (parsed.length > 0) {
            this.db.lectures = parsed;
            changed = true;
          }
        } catch {
          // ignore
        }
      }
    }
    if (this.db.cfps.length === 0) {
      const cfpPath = join(bundledDir, 'cfps.json');
      if (existsSync(cfpPath)) {
        try {
          const parsed = parseCfpsJsonPayload(readFileSync(cfpPath, 'utf8'));
          if (parsed.length > 0) {
            this.db.cfps = parsed;
            changed = true;
          }
        } catch {
          // ignore
        }
      }
    } else {
      const beforeJson = JSON.stringify(this.db.cfps);
      const cleaned = this.cleanAndDedupeCfps(this.db.cfps);
      if (JSON.stringify(cleaned) !== beforeJson) {
        this.db.cfps = cleaned;
        changed = true;
      }
    }
    if (this.db.notices.length === 0) {
      const noticesPath = join(bundledDir, 'notices.json');
      if (existsSync(noticesPath)) {
        try {
          const parsed = parseNoticesJsonPayload(readFileSync(noticesPath, 'utf8'));
          if (parsed.length > 0) {
            this.db.notices = parsed;
            changed = true;
          }
        } catch {
          // ignore
        }
      }
    }
    if (this.db.rules.length === 0) {
      const rulesPath = join(bundledDir, 'rules.json');
      if (existsSync(rulesPath)) {
        try {
          const parsed = parseRulesJsonPayload(readFileSync(rulesPath, 'utf8'));
          if (parsed.length > 0) {
            this.db.rules = parsed;
            changed = true;
          }
        } catch {
          // ignore
        }
      }
    }
    if (this.db.dailyPapers.length === 0) {
      const papersPath = join(bundledDir, 'daily-papers.json');
      if (existsSync(papersPath)) {
        try {
          const parsed = parseDailyPapersJsonPayload(readFileSync(papersPath, 'utf8'));
          if (parsed.length > 0) {
            this.db.dailyPapers = parsed;
            changed = true;
          }
        } catch {
          // ignore
        }
      }
    }
    const curYear = defaultYearForDate();
    if (!this.db.goals[curYear.yearCode]) {
      this.db.goals[curYear.yearCode] = {
        yearCode: curYear.yearCode,
        startDate: curYear.startIso,
        endDate: curYear.endIso,
        targetCount: this.db.settings.defaultTargetCount || 8,
      };
      changed = true;
    }
    if (changed) this.persist();
  }

  getSettings(): AppSettings {
    const s = this.db.settings;
    return {
      byokBaseUrl: s.byokBaseUrl || DEFAULT_SETTINGS.byokBaseUrl,
      byokApiKey: decryptSecret(s.byokApiKeyEnc),
      byokTextModel: s.byokTextModel || DEFAULT_SETTINGS.byokTextModel,
      byokVisionModel: typeof s.byokVisionModel === 'string' ? s.byokVisionModel : DEFAULT_SETTINGS.byokVisionModel,
      yuanbaoApiUrl: normalizeYuanbaoUrl(s.yuanbaoApiUrl),
      yuanbaoApiKey: decryptSecret(s.yuanbaoApiKeyEnc),
      pkulawApiKey: decryptSecret(s.pkulawApiKeyEnc || ''),
      themeAccent: s.themeAccent === 'XTU_RED' ? 'XTU_RED' : 'CLASSIC_BLUE',
      dockIconOnly: Boolean(s.dockIconOnly),
      themeMode: s.themeMode || 'system',
      onboardingCompleted: Boolean(s.onboardingCompleted),
      skippedUpdateVersion: s.skippedUpdateVersion || '',
      dataRepoSlug: s.dataRepoSlug || DEFAULT_SETTINGS.dataRepoSlug,
      directCrawlFallback: s.directCrawlFallback !== false,
      defaultTargetCount: s.defaultTargetCount || 8,
      countVerifiedOnly: Boolean(s.countVerifiedOnly),
      enableClipboardPrompt: s.enableClipboardPrompt !== false,
      minimizeToTray: s.minimizeToTray !== false,
      autoLaunchOnStartup: Boolean(s.autoLaunchOnStartup),
      lastSyncTimeMs: s.lastSyncTimeMs || 0,
      lastSyncSource: s.lastSyncSource || '内置离线快照',
    };
  }

  updateSettings(patch: Partial<AppSettings>): AppSettings {
    const s = this.db.settings;
    if (patch.byokBaseUrl !== undefined) s.byokBaseUrl = patch.byokBaseUrl.trim() || DEFAULT_SETTINGS.byokBaseUrl;
    if (patch.byokApiKey !== undefined) s.byokApiKeyEnc = encryptSecret(patch.byokApiKey);
    if (patch.byokTextModel !== undefined) s.byokTextModel = patch.byokTextModel.trim() || DEFAULT_SETTINGS.byokTextModel;
    // 显式允许空串（如 DeepSeek 无识图模型），避免覆盖回 glm-4v-flash
    if (patch.byokVisionModel !== undefined) s.byokVisionModel = patch.byokVisionModel.trim();
    if (patch.yuanbaoApiUrl !== undefined) s.yuanbaoApiUrl = normalizeYuanbaoUrl(patch.yuanbaoApiUrl);
    if (patch.yuanbaoApiKey !== undefined) s.yuanbaoApiKeyEnc = encryptSecret(patch.yuanbaoApiKey);
    if (patch.pkulawApiKey !== undefined) s.pkulawApiKeyEnc = encryptSecret(patch.pkulawApiKey);
    if (patch.themeAccent !== undefined) s.themeAccent = patch.themeAccent === 'XTU_RED' ? 'XTU_RED' : 'CLASSIC_BLUE';
    if (patch.dockIconOnly !== undefined) s.dockIconOnly = Boolean(patch.dockIconOnly);
    if (patch.themeMode !== undefined) s.themeMode = patch.themeMode;
    if (patch.onboardingCompleted !== undefined) s.onboardingCompleted = Boolean(patch.onboardingCompleted);
    if (patch.skippedUpdateVersion !== undefined) s.skippedUpdateVersion = patch.skippedUpdateVersion.trim();
    if (patch.dataRepoSlug !== undefined) s.dataRepoSlug = patch.dataRepoSlug.trim() || DEFAULT_SETTINGS.dataRepoSlug;
    if (patch.directCrawlFallback !== undefined) s.directCrawlFallback = Boolean(patch.directCrawlFallback);
    if (patch.defaultTargetCount !== undefined) {
      s.defaultTargetCount = Math.max(1, Math.min(30, Math.round(patch.defaultTargetCount)));
    }
    if (patch.countVerifiedOnly !== undefined) s.countVerifiedOnly = Boolean(patch.countVerifiedOnly);
    if (patch.enableClipboardPrompt !== undefined) s.enableClipboardPrompt = Boolean(patch.enableClipboardPrompt);
    if (patch.minimizeToTray !== undefined) s.minimizeToTray = Boolean(patch.minimizeToTray);
    if (patch.autoLaunchOnStartup !== undefined) s.autoLaunchOnStartup = Boolean(patch.autoLaunchOnStartup);
    if (patch.lastSyncTimeMs !== undefined) s.lastSyncTimeMs = patch.lastSyncTimeMs;
    if (patch.lastSyncSource !== undefined) s.lastSyncSource = patch.lastSyncSource;
    this.persist();
    return this.getSettings();
  }

  getLecturesWithState(): LectureWithState[] {
    return this.db.lectures
      .map((lecture) => {
        const userState = this.db.lectureStates[lecture.id] ?? null;
        return {
          lecture,
          userState,
          isInterested: Boolean(userState?.isInterested),
          calendarAdded: Boolean(userState?.calendarAdded),
        };
      })
      .sort((a, b) => b.lecture.publishDate.localeCompare(a.lecture.publishDate) || b.lecture.id.localeCompare(a.lecture.id));
  }

  getLectureById(id: string): CachedLecture | null {
    return this.db.lectures.find((l) => l.id === id) ?? null;
  }

  getLectureIdsWithPoster(): Set<string> {
    return new Set(this.db.lectures.filter((l) => Boolean(l.posterUrl)).map((l) => l.id));
  }

  mergeLecturesProtectingParsedSchedule(incoming: CachedLecture[]): void {
    const byId = new Map<string, CachedLecture>(this.db.lectures.map((l) => [l.id, l]));
    for (const item of incoming) {
      const prev = byId.get(item.id);
      if (!prev) {
        byId.set(item.id, item);
      } else {
        const skippedDetail = !item.posterUrl && Boolean(prev.posterUrl);
        const keepPrevTitle = skippedDetail && prev.rawTitle.length >= item.rawTitle.length;
        byId.set(item.id, {
          ...item,
          title: keepPrevTitle ? prev.title : item.title || prev.title,
          rawTitle: keepPrevTitle ? prev.rawTitle : item.rawTitle || prev.rawTitle,
          series: skippedDetail ? prev.series || item.series : item.series || prev.series,
          speaker: skippedDetail ? prev.speaker || item.speaker : item.speaker || prev.speaker,
          isReview: skippedDetail ? prev.isReview || item.isReview : item.isReview,
          eventTime: item.eventTime || prev.eventTime,
          location: item.location || prev.location,
          meetingId: item.meetingId || prev.meetingId,
          timeSource: item.eventTime ? item.timeSource : prev.timeSource,
          parseConfidence: item.eventTime ? item.parseConfidence : prev.parseConfidence,
          posterUrl: item.posterUrl || prev.posterUrl,
          posterUrls: item.posterUrls.length > 0 ? item.posterUrls : prev.posterUrls,
        });
      }
    }
    this.db.lectures = [...byId.values()];
    this.persist();
  }

  updateLectureSchedule(
    lectureId: string,
    patch: { eventTime: string; location: string; meetingId: string; timeSource: string; parseConfidence: string }
  ): void {
    const idx = this.db.lectures.findIndex((l) => l.id === lectureId);
    if (idx < 0) return;
    const prev = this.db.lectures[idx];
    this.db.lectures[idx] = {
      ...prev,
      eventTime: patch.eventTime || prev.eventTime,
      location: patch.location || prev.location,
      meetingId: patch.meetingId || prev.meetingId,
      timeSource: patch.eventTime ? patch.timeSource : prev.timeSource,
      parseConfidence: patch.eventTime ? patch.parseConfidence : prev.parseConfidence,
    };
    this.persist();
  }

  toggleLectureInterested(lectureId: string): boolean {
    const prev = this.db.lectureStates[lectureId] || {
      lectureId,
      isInterested: false,
      calendarAdded: false,
      notifiedUpcoming: false,
      updatedAt: 0,
    };
    const next = !prev.isInterested;
    this.db.lectureStates[lectureId] = { ...prev, isInterested: next, updatedAt: Date.now() };
    this.persist();
    return next;
  }

  markLectureCalendarAdded(lectureId: string): void {
    const prev = this.db.lectureStates[lectureId] || {
      lectureId,
      isInterested: false,
      calendarAdded: false,
      notifiedUpcoming: false,
      updatedAt: 0,
    };
    this.db.lectureStates[lectureId] = { ...prev, calendarAdded: true, updatedAt: Date.now() };
    this.persist();
  }

  markLectureNotified(lectureId: string): void {
    const prev = this.db.lectureStates[lectureId];
    if (!prev) return;
    this.db.lectureStates[lectureId] = { ...prev, notifiedUpcoming: true, updatedAt: Date.now() };
    this.persist();
  }

  getCfpsWithState(): CfpWithState[] {
    return this.db.cfps.map((cfp) => {
      const userState = this.db.cfpStates[cfp.id] ?? null;
      return {
        cfp,
        userState,
        trackStatus: userState?.trackStatus ?? 'NONE',
        personalNote: userState?.personalNote ?? '',
        calendarAdded: Boolean(userState?.calendarAdded),
        effectiveDisciplineTags: userState?.customDisciplineTags?.trim() || cfp.disciplineTags || '法学综合',
      };
    });
  }

  private cleanAndDedupeCfps(list: CachedCfp[]): CachedCfp[] {
    const staleDate = new Date();
    staleDate.setDate(staleDate.getDate() - 14);
    const staleCutoffIso = formatIsoDate(staleDate);
    const surviving: CachedCfp[] = [];
    for (const cfp of list) {
      const st = this.db.cfpStates[cfp.id];
      const tracked = Boolean(st?.trackStatus && st.trackStatus !== 'NONE');
      const hasCustomTags = Boolean(st?.customDisciplineTags?.trim());
      if (cfp.isManualWechat || tracked) {
        if (!hasCustomTags) {
          const repaired = classifyLawDisciplinesCsv({
            title: cfp.title,
            organizer: cfp.organizer,
            requirements: cfp.requirements,
            candidateTagsCsv: cfp.disciplineTags,
          });
          if (repaired !== cfp.disciplineTags) {
            surviving.push({ ...cfp, disciplineTags: repaired });
            continue;
          }
        }
        surviving.push(cfp);
        continue;
      }
      if (cfp.deadline && /^\d{4}-\d{2}-\d{2}$/.test(cfp.deadline) && cfp.deadline < staleCutoffIso) {
        continue;
      }
      const cleanTitle = sanitizeDisplayText(cfp.title);
      const cleanOrg = sanitizeDisplayText(cfp.organizer);
      const cleanReq = sanitizeRequirements(cfp.requirements);
      const cleanEmail = sanitizeEmail(cfp.email);
      const ev = evaluateCfpAudience({
        title: cleanTitle,
        organizer: cleanOrg,
        requirements: cleanReq,
        sourceUrl: cfp.sourceUrl,
        deadline: cfp.deadline,
        email: cleanEmail,
        llmAudience: cfp.targetAudience,
      });
      if (ev.eligible) {
        surviving.push({
          ...cfp,
          title: cleanTitle,
          organizer: cleanOrg,
          requirements: cleanReq,
          email: cleanEmail,
          disciplineTags: classifyLawDisciplinesCsv({
            title: cleanTitle,
            organizer: cleanOrg,
            requirements: cleanReq,
            candidateTagsCsv: cfp.disciplineTags,
          }),
          targetAudience: cfp.targetAudience || ev.targetAudience,
        });
      }
    }
    return dedupeCachedCfps(
      surviving,
      (c) => Boolean(this.db.cfpStates[c.id]?.trackStatus && this.db.cfpStates[c.id].trackStatus !== 'NONE')
    );
  }

  upsertCfps(items: CachedCfp[]): void {
    const byId = new Map<string, CachedCfp>(this.db.cfps.map((c) => [c.id, c]));
    for (const item of items) {
      byId.set(item.id, item);
    }
    this.db.cfps = this.cleanAndDedupeCfps([...byId.values()]);
    this.persist();
  }

  deleteManualCfp(cfpId: string): void {
    this.db.cfps = this.db.cfps.filter((c) => c.id !== cfpId);
    delete this.db.cfpStates[cfpId];
    this.persist();
  }

  updateCfpTrack(cfpId: string, trackStatus: TrackStatus, personalNote: string): void {
    const prev = this.db.cfpStates[cfpId] || {
      cfpId,
      trackStatus: 'NONE',
      personalNote: '',
      calendarAdded: false,
      lastNotifiedStage: 999,
      updatedAt: 0,
    };
    this.db.cfpStates[cfpId] = {
      ...prev,
      trackStatus,
      personalNote: personalNote.trim(),
      updatedAt: Date.now(),
    };
    this.persist();
  }

  updateCfpDisciplineTags(cfpId: string, tags: string[]): void {
    const cleanCsv = parseDisciplineTagList(tags.join(',')).slice(0, 3).join(',') || '法学综合';
    const prev = this.db.cfpStates[cfpId] || {
      cfpId,
      trackStatus: 'NONE',
      personalNote: '',
      calendarAdded: false,
      lastNotifiedStage: 999,
      updatedAt: 0,
    };
    this.db.cfpStates[cfpId] = {
      ...prev,
      customDisciplineTags: cleanCsv,
      updatedAt: Date.now(),
    };
    this.persist();
  }

  markCfpCalendarAdded(cfpId: string): void {
    const prev = this.db.cfpStates[cfpId] || {
      cfpId,
      trackStatus: 'NONE',
      personalNote: '',
      calendarAdded: false,
      lastNotifiedStage: 999,
      updatedAt: 0,
    };
    this.db.cfpStates[cfpId] = { ...prev, calendarAdded: true, updatedAt: Date.now() };
    this.persist();
  }

  markCfpNotifiedStage(cfpId: string, stage: number): void {
    const prev = this.db.cfpStates[cfpId];
    if (!prev) return;
    this.db.cfpStates[cfpId] = { ...prev, lastNotifiedStage: stage, updatedAt: Date.now() };
    this.persist();
  }

  /* ---------- 通知公告与规章制度（远端缓存与用户状态严格解耦，默认不强制官网置顶，支持用户自选置顶） ---------- */
  getNoticesWithState(): NoticeWithState[] {
    return this.db.notices
      .map((notice) => {
        const userState = this.db.noticeStates[notice.id] ?? null;
        return {
          notice,
          userState,
          isRead: Boolean(userState?.isRead),
          isBookmarked: Boolean(userState?.isBookmarked),
          isUserPinned: Boolean(userState?.isUserPinned),
        };
      })
      .sort(
        (a, b) =>
          Number(b.isUserPinned) - Number(a.isUserPinned) ||
          b.notice.publishDate.localeCompare(a.notice.publishDate) ||
          b.notice.id.localeCompare(a.notice.id)
      );
  }

  getNoticeIdsWithContent(): Set<string> {
    return new Set(this.db.notices.filter((n) => Boolean(n.contentHtml || n.summary)).map((n) => n.id));
  }

  mergeNoticesProtectingContent(incoming: CachedNotice[]): void {
    if (incoming.length === 0) return;
    const byId = new Map<string, CachedNotice>(
      this.db.notices.map((n) => [n.id, { ...n, isPinned: false }])
    );
    for (const item of incoming) {
      const prev = byId.get(item.id);
      if (!prev) {
        byId.set(item.id, item);
      } else {
        byId.set(item.id, {
          ...item,
          summary: item.summary || prev.summary,
          contentHtml: item.contentHtml || prev.contentHtml,
          attachments: item.attachments.length > 0 ? item.attachments : prev.attachments,
        });
      }
    }
    this.db.notices = [...byId.values()];
    this.persist();
  }

  markNoticeRead(noticeId: string): void {
    const prev = this.db.noticeStates[noticeId] || {
      noticeId,
      isRead: false,
      isBookmarked: false,
      isUserPinned: false,
      updatedAt: 0,
    };
    if (prev.isRead) return;
    this.db.noticeStates[noticeId] = { ...prev, isRead: true, updatedAt: Date.now() };
    this.persist();
  }

  toggleNoticeBookmarked(noticeId: string): boolean {
    const prev = this.db.noticeStates[noticeId] || {
      noticeId,
      isRead: false,
      isBookmarked: false,
      isUserPinned: false,
      updatedAt: 0,
    };
    const next = !prev.isBookmarked;
    this.db.noticeStates[noticeId] = { ...prev, isBookmarked: next, updatedAt: Date.now() };
    this.persist();
    return next;
  }

  toggleNoticePinned(noticeId: string): boolean {
    const prev = this.db.noticeStates[noticeId] || {
      noticeId,
      isRead: false,
      isBookmarked: false,
      isUserPinned: false,
      updatedAt: 0,
    };
    const next = !prev.isUserPinned;
    this.db.noticeStates[noticeId] = { ...prev, isUserPinned: next, updatedAt: Date.now() };
    this.persist();
    return next;
  }

  markAllNoticesRead(): number {
    let changed = 0;
    const now = Date.now();
    for (const n of this.db.notices) {
      const prev = this.db.noticeStates[n.id];
      if (!prev?.isRead) {
        this.db.noticeStates[n.id] = {
          noticeId: n.id,
          isRead: true,
          isBookmarked: Boolean(prev?.isBookmarked),
          isUserPinned: Boolean(prev?.isUserPinned),
          updatedAt: now,
        };
        changed++;
      }
    }
    if (changed > 0) this.persist();
    return changed;
  }

  getRulesWithState(): RuleWithState[] {
    return this.db.rules
      .map((rule) => {
        const userState = this.db.ruleStates[rule.id] ?? null;
        return {
          rule,
          userState,
          isRead: Boolean(userState?.isRead),
          isBookmarked: Boolean(userState?.isBookmarked),
          isUserPinned: Boolean(userState?.isUserPinned),
        };
      })
      .sort(
        (a, b) =>
          Number(b.isUserPinned) - Number(a.isUserPinned) ||
          b.rule.publishDate.localeCompare(a.rule.publishDate) ||
          b.rule.id.localeCompare(a.rule.id)
      );
  }

  getRuleIdsWithContent(): Set<string> {
    return new Set(this.db.rules.filter((r) => Boolean(r.contentHtml || r.summary)).map((r) => r.id));
  }

  mergeRulesProtectingContent(incoming: CachedRule[]): void {
    if (incoming.length === 0) return;
    const byId = new Map<string, CachedRule>(
      this.db.rules.map((r) => [r.id, { ...r, isPinned: false }])
    );
    for (const item of incoming) {
      const prev = byId.get(item.id);
      if (!prev) {
        byId.set(item.id, item);
      } else {
        byId.set(item.id, {
          ...item,
          summary: item.summary || prev.summary,
          contentHtml: item.contentHtml || prev.contentHtml,
          attachments: item.attachments.length > 0 ? item.attachments : prev.attachments,
        });
      }
    }
    this.db.rules = [...byId.values()];
    this.persist();
  }

  markRuleRead(ruleId: string): void {
    const prev = this.db.ruleStates[ruleId] || {
      ruleId,
      isRead: false,
      isBookmarked: false,
      isUserPinned: false,
      updatedAt: 0,
    };
    if (prev.isRead) return;
    this.db.ruleStates[ruleId] = { ...prev, isRead: true, updatedAt: Date.now() };
    this.persist();
  }

  toggleRuleBookmarked(ruleId: string): boolean {
    const prev = this.db.ruleStates[ruleId] || {
      ruleId,
      isRead: false,
      isBookmarked: false,
      isUserPinned: false,
      updatedAt: 0,
    };
    const next = !prev.isBookmarked;
    this.db.ruleStates[ruleId] = { ...prev, isBookmarked: next, updatedAt: Date.now() };
    this.persist();
    return next;
  }

  toggleRulePinned(ruleId: string): boolean {
    const prev = this.db.ruleStates[ruleId] || {
      ruleId,
      isRead: false,
      isBookmarked: false,
      isUserPinned: false,
      updatedAt: 0,
    };
    const next = !prev.isUserPinned;
    this.db.ruleStates[ruleId] = { ...prev, isUserPinned: next, updatedAt: Date.now() };
    this.persist();
    return next;
  }

  getDailyPapersWithState(): DailyPaperWithState[] {
    return [...this.db.dailyPapers]
      .sort((a, b) => {
        if (a.pushDate !== b.pushDate) return b.pushDate.localeCompare(a.pushDate);
        if (a.publishYear !== b.publishYear) return b.publishYear - a.publishYear;
        return a.id.localeCompare(b.id);
      })
      .map((paper) => {
        const userState = this.db.paperStates[paper.id] ?? null;
        return {
          paper,
          userState,
          isRead: Boolean(userState?.isRead),
          isBookmarked: Boolean(userState?.isBookmarked),
          personalNote: userState?.personalNote || '',
        };
      });
  }

  upsertDailyPapers(items: CachedDailyPaper[]): void {
    if (items.length === 0) return;
    const byId = new Map<string, CachedDailyPaper>();
    for (const cur of this.db.dailyPapers) byId.set(cur.id, cur);
    for (const incoming of items) byId.set(incoming.id, incoming);
    // 保留近 30 天 + 所有已收藏或有笔记的论文
    const cutoffDate = formatIsoDate(new Date(Date.now() - 30 * 86400_000));
    this.db.dailyPapers = Array.from(byId.values()).filter((p) => {
      const st = this.db.paperStates[p.id];
      if (st?.isBookmarked || (st?.personalNote && st.personalNote.trim().length > 0)) return true;
      return !p.pushDate || p.pushDate >= cutoffDate;
    });
    this.persist();
  }

  markPaperRead(paperId: string): void {
    const prev = this.db.paperStates[paperId] || {
      paperId,
      isRead: false,
      isBookmarked: false,
      personalNote: '',
      updatedAt: 0,
    };
    if (prev.isRead) return;
    this.db.paperStates[paperId] = { ...prev, isRead: true, updatedAt: Date.now() };
    this.persist();
  }

  togglePaperBookmarked(paperId: string): boolean {
    const prev = this.db.paperStates[paperId] || {
      paperId,
      isRead: false,
      isBookmarked: false,
      personalNote: '',
      updatedAt: 0,
    };
    const next = !prev.isBookmarked;
    this.db.paperStates[paperId] = { ...prev, isBookmarked: next, updatedAt: Date.now() };
    this.persist();
    return next;
  }

  updatePaperNote(paperId: string, note: string): void {
    const prev = this.db.paperStates[paperId] || {
      paperId,
      isRead: false,
      isBookmarked: false,
      personalNote: '',
      updatedAt: 0,
    };
    this.db.paperStates[paperId] = { ...prev, personalNote: note.trim(), updatedAt: Date.now() };
    this.persist();
  }

  ensureYearGoal(yearCode: string): AcademicYearGoal {
    if (!this.db.goals[yearCode]) {
      const info = parseYearCode(yearCode);
      this.db.goals[yearCode] = {
        yearCode: info.yearCode,
        startDate: info.startIso,
        endDate: info.endIso,
        targetCount: this.db.settings.defaultTargetCount || 8,
      };
      this.persist();
    }
    return this.db.goals[yearCode];
  }

  updateYearGoalTarget(yearCode: string, targetCount: number): void {
    const goal = this.ensureYearGoal(yearCode);
    this.db.goals[yearCode] = { ...goal, targetCount: Math.max(1, Math.min(30, targetCount)) };
    this.persist();
  }

  getGoals(): AcademicYearGoal[] {
    return Object.values(this.db.goals).sort((a, b) => b.yearCode.localeCompare(a.yearCode));
  }

  getCheckins(): LectureCheckin[] {
    return [...this.db.checkins].sort(
      (a, b) => b.eventDate.localeCompare(a.eventDate) || b.createdAt - a.createdAt
    );
  }

  getCheckinsByYear(yearCode: string): LectureCheckin[] {
    return this.db.checkins
      .filter((c) => c.yearCode === yearCode)
      .sort((a, b) => a.eventDate.localeCompare(b.eventDate) || a.createdAt - b.createdAt);
  }

  insertCheckin(record: Omit<LectureCheckin, 'id'>): LectureCheckin {
    this.ensureYearGoal(record.yearCode);
    const created: LectureCheckin = { ...record, id: this.db.nextCheckinId++ };
    this.db.checkins.push(created);
    this.persist();
    return created;
  }

  updateCheckinMetadata(
    id: number,
    patch: { title: string; speaker: string; location: string; eventDate: string; yearCode: string; reflectionNote: string }
  ): void {
    const idx = this.db.checkins.findIndex((c) => c.id === id);
    if (idx < 0) return;
    this.ensureYearGoal(patch.yearCode);
    this.db.checkins[idx] = {
      ...this.db.checkins[idx],
      title: patch.title.trim(),
      speaker: patch.speaker.trim(),
      location: patch.location.trim(),
      eventDate: patch.eventDate.trim(),
      yearCode: patch.yearCode,
      reflectionNote: patch.reflectionNote.trim(),
    };
    this.persist();
  }

  deleteCheckin(id: number): LectureCheckin | null {
    const idx = this.db.checkins.findIndex((c) => c.id === id);
    if (idx < 0) return null;
    const [removed] = this.db.checkins.splice(idx, 1);
    this.persist();
    return removed;
  }

  getStateBundle(versionName: string): AppStateBundle {
    return {
      versionName,
      lectures: this.getLecturesWithState(),
      cfps: this.getCfpsWithState(),
      notices: this.getNoticesWithState(),
      rules: this.getRulesWithState(),
      dailyPapers: this.getDailyPapersWithState(),
      goals: this.getGoals(),
      checkins: this.getCheckins(),
      settings: this.getSettings(),
    };
  }
}

export function parseLecturesJsonPayload(jsonText: string): CachedLecture[] {
  const root = JSON.parse(jsonText) as { items?: Array<Record<string, unknown>> };
  const arr = Array.isArray(root.items) ? root.items : [];
  const now = Date.now();
  const out: CachedLecture[] = [];
  for (const o of arr) {
    const id = String(o.id ?? '').trim();
    const title = String(o.title ?? '').trim();
    if (!id || !title) continue;
    const posterUrls = Array.isArray(o.poster_urls)
      ? o.poster_urls.map((x) => String(x || '').trim()).filter(Boolean)
      : [];
    out.push({
      id,
      title,
      rawTitle: String(o.raw_title ?? '').trim() || title,
      series: String(o.series ?? '').trim(),
      speaker: String(o.speaker ?? '').trim(),
      publishDate: String(o.publish_date ?? '').trim(),
      eventTime: String(o.event_time ?? '').trim(),
      location: String(o.location ?? '').trim(),
      meetingId: String(o.meeting_id ?? '').trim(),
      posterUrl: String(o.poster_url ?? '').trim() || posterUrls[0] || '',
      posterUrls,
      sourceUrl: String(o.source_url ?? '').trim(),
      isReview: Boolean(o.is_review),
      timeSource: String(o.time_source ?? '').trim() || 'UNKNOWN',
      parseConfidence: String(o.parse_confidence ?? '').trim() || 'low',
      syncedAt: now,
    });
  }
  return out;
}

export function parseCfpsJsonPayload(jsonText: string): CachedCfp[] {
  const root = JSON.parse(jsonText) as { items?: Array<Record<string, unknown>> };
  const arr = Array.isArray(root.items) ? root.items : [];
  const now = Date.now();
  const out: CachedCfp[] = [];
  for (const o of arr) {
    const id = String(o.id ?? '').trim();
    const title = String(o.title ?? '').trim();
    if (!id || !title) continue;
    const rawCat = String(o.category ?? '会议').trim();
    const category: '会议' | '期刊' | '比赛' =
      rawCat === '期刊' || rawCat === '比赛' || rawCat === '会议' ? rawCat : '会议';
    const tags = Array.isArray(o.discipline_tags)
      ? o.discipline_tags.map((x) => String(x || '').trim()).filter(Boolean).join(',')
      : String(o.discipline_tags ?? '法学综合').trim();
    const dlRaw = o.deadline ? String(o.deadline).trim() : '';
    const deadline = dlRaw && dlRaw !== 'null' ? dlRaw : null;
    const organizer = String(o.organizer ?? '').trim();
    const requirements = String(o.requirements ?? '').trim();
    const sourceUrl = String(o.source_url ?? '').trim();
    const cleanEmail = sanitizeEmail(o.email);
    const evalRes = evaluateCfpAudience({
      title,
      organizer,
      requirements,
      sourceUrl,
      deadline,
      email: cleanEmail,
      llmAudience: String(o.target_audience ?? ''),
    });
    if (!evalRes.eligible) continue;

    out.push({
      id,
      title,
      category,
      organizer,
      disciplineTags: classifyLawDisciplinesCsv({
        title,
        organizer,
        requirements,
        candidateTagsCsv: tags,
      }),
      deadline,
      email: cleanEmail,
      requirements,
      sourceUrl,
      publishDate: String(o.publish_date ?? '').trim(),
      isManualWechat: false,
      syncedAt: now,
      targetAudience: evalRes.targetAudience,
    });
  }
  return dedupeCachedCfps(out);
}

export function tagNoticeByTitle(title: string): string[] {
  const tags: string[] = [];
  if (/(?:招生|硕博连读|申请-考核|推免|免试攻读|复试|调剂|夏令营|考研|博士生招生|硕士研究生招生)/.test(title)) tags.push('招生');
  if (/(?:公示|获奖名单|成绩|拟录取|拟推荐|评定结果|入围名单|名单公告)/.test(title)) tags.push('公示');
  if (/(?:奖学金|助学金|资助|奖助|评优|国家奖|学业奖|补助|补贴|先进个人)/.test(title)) tags.push('奖助');
  if (/(?:征稿|征文|约稿|刊物|期刊|《[^》]+》.*(?:征稿|征文)|学术年会|研讨会|论坛)/.test(title)) tags.push('学术征稿');
  if (/(?:活动|比赛|竞赛|实践|评比|宣讲|培训|辩论|返家乡|普法|志愿|沙龙|讲坛)/.test(title)) tags.push('活动');
  return tags.length > 0 ? tags : ['通知'];
}

export function tagRuleByTitle(title: string): string[] {
  const tags: string[] = [];
  if (/(?:本科|辅修|学士|大类分流)/.test(title)) tags.push('本科生');
  if (/(?:硕士|法律专业学位|专硕|学硕|硕博)/.test(title)) tags.push('硕士');
  if (/(?:博士|直博|硕博)/.test(title)) tags.push('博士');
  if (/(?:学位授予|学位评定|学位标准|答辩|学位申请)/.test(title)) tags.push('学位授予');
  if (/(?:推免|免试攻读|转专业|保研)/.test(title)) tags.push('推免转专业');
  if (/(?:毕业论文|学位论文|论文.*手册|开题|查重|抽检|盲审)/.test(title)) tags.push('毕业论文');
  return tags.length > 0 ? tags : ['规章制度'];
}

function parseAttachmentsArray(raw: unknown): DocumentAttachment[] {
  if (!Array.isArray(raw)) return [];
  const out: DocumentAttachment[] = [];
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue;
    const o = item as Record<string, unknown>;
    const name = String(o.name ?? '').trim();
    const url = String(o.url ?? '').trim();
    const ext = String(o.ext ?? 'file').trim().toLowerCase() || 'file';
    if (name && url && /^https?:\/\//i.test(url)) {
      out.push({ name, url, ext });
    }
  }
  return out;
}

export function parseNoticesJsonPayload(jsonText: string): CachedNotice[] {
  const root = JSON.parse(jsonText) as { items?: Array<Record<string, unknown>> };
  const arr = Array.isArray(root.items) ? root.items : [];
  const now = Date.now();
  const out: CachedNotice[] = [];
  for (const o of arr) {
    const id = String(o.id ?? '').trim();
    const title = String(o.title ?? '').trim();
    if (!id || !title) continue;
    const tags = Array.isArray(o.tags)
      ? o.tags.map((t) => String(t || '').trim()).filter(Boolean).join(',')
      : String(o.tags ?? '').trim();
    out.push({
      id,
      title,
      publishDate: String(o.publish_date ?? '').trim(),
      isPinned: Boolean(o.is_pinned),
      tags: tags || tagNoticeByTitle(title).join(','),
      summary: String(o.summary ?? '').trim(),
      contentHtml: String(o.content_html ?? '').trim(),
      attachments: parseAttachmentsArray(o.attachments),
      sourceUrl: String(o.source_url ?? '').trim(),
      isExternal: Boolean(o.is_external),
      syncedAt: now,
    });
  }
  return out;
}

export function parseRulesJsonPayload(jsonText: string): CachedRule[] {
  const root = JSON.parse(jsonText) as { items?: Array<Record<string, unknown>> };
  const arr = Array.isArray(root.items) ? root.items : [];
  const now = Date.now();
  const out: CachedRule[] = [];
  for (const o of arr) {
    const id = String(o.id ?? '').trim();
    const title = String(o.title ?? '').trim();
    if (!id || !title) continue;
    const tags = Array.isArray(o.tags)
      ? o.tags.map((t) => String(t || '').trim()).filter(Boolean).join(',')
      : String(o.tags ?? '').trim();
    out.push({
      id,
      title,
      publishDate: String(o.publish_date ?? '').trim(),
      isPinned: Boolean(o.is_pinned),
      tags: tags || tagRuleByTitle(title).join(','),
      summary: String(o.summary ?? '').trim(),
      contentHtml: String(o.content_html ?? '').trim(),
      attachments: parseAttachmentsArray(o.attachments),
      sourceUrl: String(o.source_url ?? '').trim(),
      isExternal: Boolean(o.is_external),
      syncedAt: now,
    });
  }
  return out;
}

export function parseDailyPapersJsonPayload(jsonText: string): CachedDailyPaper[] {
  const root = JSON.parse(jsonText) as { items?: Array<Record<string, unknown>> };
  const arr = Array.isArray(root.items) ? root.items : [];
  const now = Date.now();
  const out: CachedDailyPaper[] = [];
  const toList = (v: unknown): string[] => {
    if (Array.isArray(v)) return v.map((x) => String(x ?? '').trim()).filter(Boolean);
    if (typeof v === 'string') return v.split(/[、,，;；]+/).map((x) => x.trim()).filter(Boolean);
    return [];
  };
  for (const o of arr) {
    const id = String(o.id ?? '').trim();
    const title = String(o.title ?? '').trim();
    const pushDate = String(o.push_date ?? '').trim();
    if (!id || !title || !pushDate) continue;
    const journal = String(o.journal ?? '').trim();
    const abstractText = String(o.abstract ?? '').trim();
    const keywords = toList(o.keywords);
    const rawTags = toList(o.discipline_tags);
    const tags =
      rawTags.length > 0
        ? rawTags
        : parseDisciplineTagList(
            classifyLawDisciplinesCsv({
              title,
              organizer: journal,
              requirements: `${abstractText} ${keywords.join(' ')}`,
            })
          );
    out.push({
      id,
      pushDate,
      title,
      authors: toList(o.authors),
      journal,
      publishYear: Number(o.publish_year) || 0,
      issue: String(o.issue ?? '').trim(),
      abstract: abstractText,
      keywords,
      disciplineTags: tags,
      syncedAt: now,
    });
  }
  return out;
}
