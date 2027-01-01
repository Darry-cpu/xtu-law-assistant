import { contextBridge, ipcRenderer } from 'electron';
import type {
  AppSettings,
  AppStateBundle,
  AppUpdateInfo,
  DownloadProgress,
  MainTab,
  ParsedCfpDraft,
  PosterAiExtract,
  ProcessedPhotoResult,
  SharedApiConfig,
  TrackStatus,
} from '../shared/types';

export interface XtuDesktopApi {
  getState: () => Promise<AppStateBundle>;
  syncLectures: (preferDirectWebsite: boolean) => Promise<{ ok: boolean; message: string }>;
  syncCfps: () => Promise<{ ok: boolean; message: string; needYuanbaoKey?: boolean }>;
  syncPapers: () => Promise<{ ok: boolean; message: string }>;
  toggleLectureInterested: (lectureId: string) => Promise<AppStateBundle>;
  parseLecturePoster: (lectureId: string) => Promise<{ extract: PosterAiExtract; state: AppStateBundle }>;
  addLectureToCalendar: (lectureId: string) => Promise<{ ok: boolean; state: AppStateBundle }>;
  updateCfpTrack: (cfpId: string, status: TrackStatus, note: string) => Promise<AppStateBundle>;
  updateCfpDisciplineTags: (cfpId: string, tags: string[]) => Promise<AppStateBundle>;
  addCfpToCalendar: (cfpId: string) => Promise<{ ok: boolean; state: AppStateBundle }>;
  parseCfpText: (raw: string) => Promise<ParsedCfpDraft>;
  parseCfpImage: (dataUrl: string, mimeType: string) => Promise<ParsedCfpDraft>;
  saveManualCfp: (draft: ParsedCfpDraft) => Promise<AppStateBundle>;
  deleteManualCfp: (cfpId: string) => Promise<AppStateBundle>;
  markNoticeRead: (noticeId: string) => Promise<AppStateBundle>;
  toggleNoticeBookmark: (noticeId: string) => Promise<AppStateBundle>;
  toggleNoticePin: (noticeId: string) => Promise<{ pinned: boolean; state: AppStateBundle }>;
  markAllNoticesRead: () => Promise<{ count: number; state: AppStateBundle }>;
  markRuleRead: (ruleId: string) => Promise<AppStateBundle>;
  toggleRuleBookmark: (ruleId: string) => Promise<AppStateBundle>;
  toggleRulePin: (ruleId: string) => Promise<{ pinned: boolean; state: AppStateBundle }>;
  markPaperRead: (paperId: string) => Promise<AppStateBundle>;
  togglePaperBookmark: (paperId: string) => Promise<AppStateBundle>;
  updatePaperNote: (paperId: string, note: string) => Promise<AppStateBundle>;
  pickAndPrepareCheckinPhoto: (yearCode: string, eventDate: string) => Promise<ProcessedPhotoResult | null>;
  prepareCheckinPhotoFromDataUrl: (
    dataUrl: string,
    yearCode: string,
    eventDate: string
  ) => Promise<ProcessedPhotoResult>;
  deleteTempPhoto: (filePath: string) => Promise<void>;
  commitCheckin: (payload: {
    yearCode: string;
    lectureId: string | null;
    title: string;
    speaker: string;
    eventDate: string;
    location: string;
    reflectionNote: string;
    photo: ProcessedPhotoResult;
  }) => Promise<AppStateBundle>;
  updateCheckin: (payload: {
    id: number;
    title: string;
    speaker: string;
    location: string;
    eventDate: string;
    reflectionNote: string;
  }) => Promise<AppStateBundle>;
  deleteCheckin: (id: number) => Promise<AppStateBundle>;
  readPhotoDataUrl: (photoPath: string) => Promise<string>;
  exportYearZip: (yearCode: string) => Promise<{ cancelled?: boolean; zipPath?: string; count?: number }>;
  restoreBackupZip: () => Promise<{
    cancelled?: boolean;
    importedCheckins?: number;
    restoredPhotos?: number;
    state?: AppStateBundle;
  }>;
  updateSettings: (patch: Partial<AppSettings>) => Promise<AppStateBundle>;
  saveAndTestYuanbao: (apiUrl: string, apiKey: string) => Promise<{ ok: boolean; message: string; state: AppStateBundle }>;
  saveAndTestByok: (
    baseUrl: string,
    apiKey: string,
    textModel: string,
    visionModel: string
  ) => Promise<{ ok: boolean; message: string; state: AppStateBundle }>;
  saveAndTestPkulaw: (apiKey: string) => Promise<{ ok: boolean; message: string; state: AppStateBundle }>;
  importSharedConfig: (config: SharedApiConfig) => Promise<{
    yuanbaoResult?: { ok: boolean; message: string };
    byokResult?: { ok: boolean; message: string };
    pkulawResult?: { ok: boolean; message: string };
    state: AppStateBundle;
  }>;
  checkForUpdate: () => Promise<AppUpdateInfo | null>;
  startUpdateDownload: (info: AppUpdateInfo) => Promise<{ installerPath: string }>;
  cancelUpdateDownload: () => Promise<void>;
  launchInstaller: (installerPath: string) => Promise<void>;
  createDesktopShortcut: () => Promise<{ ok: boolean; shortcutPath: string; message: string }>;
  openExternal: (url: string) => Promise<void>;
  copyToClipboard: (text: string) => Promise<void>;
  readClipboardText: () => Promise<string>;
  readClipboardImageDataUrl: () => Promise<string | null>;
  windowMinimize: () => void;
  windowToggleMaximize: () => void;
  windowClose: () => void;
  onStateUpdated: (cb: (state: AppStateBundle) => void) => () => void;
  onNavigateRequest: (cb: (req: { tab: MainTab; openCheckin?: boolean; quickCheckin: boolean }) => void) => () => void;
  onClipboardCfpDetected: (cb: (text: string) => void) => () => void;
  onWindowFocused: (cb: () => void) => () => void;
  onUpdateProgress: (cb: (prog: DownloadProgress) => void) => () => void;
}

const api: XtuDesktopApi = {
  getState: () => ipcRenderer.invoke('app:getState'),
  syncLectures: (preferDirect) => ipcRenderer.invoke('sync:lectures', preferDirect),
  syncCfps: () => ipcRenderer.invoke('sync:cfps'),
  syncPapers: () => ipcRenderer.invoke('sync:papers'),
  toggleLectureInterested: (id) => ipcRenderer.invoke('lecture:toggleInterested', id),
  parseLecturePoster: (id) => ipcRenderer.invoke('lecture:parsePoster', id),
  addLectureToCalendar: (id) => ipcRenderer.invoke('lecture:addCalendar', id),
  updateCfpTrack: (id, status, note) => ipcRenderer.invoke('cfp:updateTrack', id, status, note),
  updateCfpDisciplineTags: (id, tags) => ipcRenderer.invoke('cfp:updateDisciplineTags', id, tags),
  addCfpToCalendar: (id) => ipcRenderer.invoke('cfp:addCalendar', id),
  parseCfpText: (raw) => ipcRenderer.invoke('cfp:parseText', raw),
  parseCfpImage: (dataUrl, mime) => ipcRenderer.invoke('cfp:parseImage', dataUrl, mime),
  saveManualCfp: (draft) => ipcRenderer.invoke('cfp:saveManual', draft),
  deleteManualCfp: (id) => ipcRenderer.invoke('cfp:deleteManual', id),
  markNoticeRead: (id) => ipcRenderer.invoke('notice:markRead', id),
  toggleNoticeBookmark: (id) => ipcRenderer.invoke('notice:toggleBookmark', id),
  toggleNoticePin: (id) => ipcRenderer.invoke('notice:togglePin', id),
  markAllNoticesRead: () => ipcRenderer.invoke('notice:markAllRead'),
  markRuleRead: (id) => ipcRenderer.invoke('rule:markRead', id),
  toggleRuleBookmark: (id) => ipcRenderer.invoke('rule:toggleBookmark', id),
  toggleRulePin: (id) => ipcRenderer.invoke('rule:togglePin', id),
  markPaperRead: (id) => ipcRenderer.invoke('paper:markRead', id),
  togglePaperBookmark: (id) => ipcRenderer.invoke('paper:toggleBookmark', id),
  updatePaperNote: (id, note) => ipcRenderer.invoke('paper:updateNote', id, note),
  pickAndPrepareCheckinPhoto: (yearCode, eventDate) =>
    ipcRenderer.invoke('checkin:pickPhoto', yearCode, eventDate),
  prepareCheckinPhotoFromDataUrl: (dataUrl, yearCode, eventDate) =>
    ipcRenderer.invoke('checkin:preparePhotoDataUrl', dataUrl, yearCode, eventDate),
  deleteTempPhoto: (filePath) => ipcRenderer.invoke('checkin:deleteTempPhoto', filePath),
  commitCheckin: (payload) => ipcRenderer.invoke('checkin:commit', payload),
  updateCheckin: (payload) => ipcRenderer.invoke('checkin:update', payload),
  deleteCheckin: (id) => ipcRenderer.invoke('checkin:delete', id),
  readPhotoDataUrl: (photoPath) => ipcRenderer.invoke('checkin:readPhotoDataUrl', photoPath),
  exportYearZip: (yearCode) => ipcRenderer.invoke('checkin:exportZip', yearCode),
  restoreBackupZip: () => ipcRenderer.invoke('checkin:restoreZip'),
  updateSettings: (patch) => ipcRenderer.invoke('settings:update', patch),
  saveAndTestYuanbao: (apiUrl, apiKey) => ipcRenderer.invoke('settings:saveAndTestYuanbao', apiUrl, apiKey),
  saveAndTestByok: (baseUrl, apiKey, textModel, visionModel) =>
    ipcRenderer.invoke('settings:saveAndTestByok', baseUrl, apiKey, textModel, visionModel),
  saveAndTestPkulaw: (apiKey) => ipcRenderer.invoke('settings:saveAndTestPkulaw', apiKey),
  importSharedConfig: (config) => ipcRenderer.invoke('settings:importSharedConfig', config),
  checkForUpdate: () => ipcRenderer.invoke('updater:check'),
  startUpdateDownload: (info) => ipcRenderer.invoke('updater:download', info),
  cancelUpdateDownload: () => ipcRenderer.invoke('updater:cancel'),
  launchInstaller: (installerPath) => ipcRenderer.invoke('updater:install', installerPath),
  createDesktopShortcut: () => ipcRenderer.invoke('sys:createDesktopShortcut'),
  openExternal: (url) => ipcRenderer.invoke('sys:openExternal', url),
  copyToClipboard: (text) => ipcRenderer.invoke('sys:copyText', text),
  readClipboardText: () => ipcRenderer.invoke('sys:readText'),
  readClipboardImageDataUrl: () => ipcRenderer.invoke('sys:readImage'),
  windowMinimize: () => ipcRenderer.send('win:minimize'),
  windowToggleMaximize: () => ipcRenderer.send('win:toggleMaximize'),
  windowClose: () => ipcRenderer.send('win:close'),
  onStateUpdated: (cb) => {
    const handler = (_e: Electron.IpcRendererEvent, state: AppStateBundle) => cb(state);
    ipcRenderer.on('app:stateUpdated', handler);
    return () => ipcRenderer.removeListener('app:stateUpdated', handler);
  },
  onNavigateRequest: (cb) => {
    const handler = (
      _e: Electron.IpcRendererEvent,
      req: { tab: MainTab; openCheckin?: boolean; quickCheckin: boolean }
    ) => cb(req);
    ipcRenderer.on('app:navigate', handler);
    return () => ipcRenderer.removeListener('app:navigate', handler);
  },
  onClipboardCfpDetected: (cb) => {
    const handler = (_e: Electron.IpcRendererEvent, text: string) => cb(text);
    ipcRenderer.on('app:clipboardCfp', handler);
    return () => ipcRenderer.removeListener('app:clipboardCfp', handler);
  },
  onWindowFocused: (cb) => {
    const handler = () => cb();
    ipcRenderer.on('app:focused', handler);
    return () => ipcRenderer.removeListener('app:focused', handler);
  },
  onUpdateProgress: (cb) => {
    const handler = (_e: Electron.IpcRendererEvent, prog: DownloadProgress) => cb(prog);
    ipcRenderer.on('updater:progress', handler);
    return () => ipcRenderer.removeListener('updater:progress', handler);
  },
};

contextBridge.exposeInMainWorld('xtuDesktop', api);
