export type MainTab = 'LECTURES' | 'AFFAIRS' | 'CFPS';

export type ThemeMode = 'system' | 'light' | 'dark';

export type ThemeAccent = 'CLASSIC_BLUE' | 'XTU_RED';

export type TrackStatus = 'NONE' | 'WATCHING' | 'DRAFTING' | 'SUBMITTED' | 'ACCEPTED';

export const TRACK_STATUS_LABELS: Record<TrackStatus, string> = {
  NONE: '未追踪',
  WATCHING: '关注中',
  DRAFTING: '拟写中',
  SUBMITTED: '已投稿',
  ACCEPTED: '已录用',
};

export type VerifyStatus = 'VERIFIED' | 'PENDING_REVIEW';

export interface CachedLecture {
  id: string;
  title: string;
  rawTitle: string;
  series: string;
  speaker: string;
  publishDate: string;
  eventTime: string;
  location: string;
  meetingId: string;
  posterUrl: string;
  posterUrls: string[];
  sourceUrl: string;
  isReview: boolean;
  timeSource: string;
  parseConfidence: string;
  syncedAt: number;
}

export interface LectureUserState {
  lectureId: string;
  isInterested: boolean;
  calendarAdded: boolean;
  notifiedUpcoming: boolean;
  updatedAt: number;
}

export interface LectureWithState {
  lecture: CachedLecture;
  userState: LectureUserState | null;
  isInterested: boolean;
  calendarAdded: boolean;
}

export type TargetAudience = '研究生可投' | '在校学生' | '不限对象' | '待确认';

export interface CachedCfp {
  id: string;
  title: string;
  category: '会议' | '期刊' | '比赛';
  organizer: string;
  disciplineTags: string; // comma separated
  deadline: string | null;
  email: string;
  requirements: string;
  sourceUrl: string;
  publishDate: string;
  isManualWechat: boolean;
  syncedAt: number;
  targetAudience?: TargetAudience;
}

export interface CfpUserState {
  cfpId: string;
  trackStatus: TrackStatus;
  personalNote: string;
  calendarAdded: boolean;
  lastNotifiedStage: number; // 999 = never, 7, 3, 1
  updatedAt: number;
  customDisciplineTags?: string;
}

export interface CfpWithState {
  cfp: CachedCfp;
  userState: CfpUserState | null;
  trackStatus: TrackStatus;
  personalNote: string;
  calendarAdded: boolean;
  effectiveDisciplineTags: string;
}

export interface DocumentAttachment {
  name: string;
  url: string;
  ext: string;
}

export interface CachedNotice {
  id: string;
  title: string;
  publishDate: string;
  isPinned: boolean;
  tags: string; // comma separated
  summary: string;
  contentHtml: string;
  attachments: DocumentAttachment[];
  sourceUrl: string;
  isExternal: boolean;
  syncedAt: number;
}

export interface NoticeUserState {
  noticeId: string;
  isRead: boolean;
  isBookmarked: boolean;
  isUserPinned: boolean;
  updatedAt: number;
}

export interface NoticeWithState {
  notice: CachedNotice;
  userState: NoticeUserState | null;
  isRead: boolean;
  isBookmarked: boolean;
  isUserPinned: boolean;
}

export interface CachedRule {
  id: string;
  title: string;
  publishDate: string;
  isPinned: boolean;
  tags: string; // comma separated
  summary: string;
  contentHtml: string;
  attachments: DocumentAttachment[];
  sourceUrl: string;
  isExternal: boolean;
  syncedAt: number;
}

export interface RuleUserState {
  ruleId: string;
  isRead: boolean;
  isBookmarked: boolean;
  isUserPinned: boolean;
  updatedAt: number;
}

export interface RuleWithState {
  rule: CachedRule;
  userState: RuleUserState | null;
  isRead: boolean;
  isBookmarked: boolean;
  isUserPinned: boolean;
}

export interface CachedDailyPaper {
  id: string;
  pushDate: string; // YYYY-MM-DD
  title: string;
  authors: string[];
  journal: string;
  publishYear: number;
  issue: string;
  abstract: string;
  keywords: string[];
  disciplineTags: string[];
  syncedAt: number;
}

export interface PaperUserState {
  paperId: string;
  isRead: boolean;
  isBookmarked: boolean;
  personalNote: string;
  updatedAt: number;
}

export interface DailyPaperWithState {
  paper: CachedDailyPaper;
  userState: PaperUserState | null;
  isRead: boolean;
  isBookmarked: boolean;
  personalNote: string;
}

export interface AcademicYearGoal {
  yearCode: string;
  startDate: string;
  endDate: string;
  targetCount: number;
}

export interface LectureCheckin {
  id: number;
  yearCode: string;
  lectureId: string | null;
  title: string;
  speaker: string;
  eventDate: string;
  location: string;
  photoPath: string;
  photoDataUrl?: string;
  photoAhash: string;
  exifTime: number | null;
  verifyStatus: VerifyStatus;
  verifyNote: string;
  reflectionNote: string;
  createdAt: number;
}

export interface ProcessedPhotoResult {
  savedPath: string;
  previewDataUrl: string;
  ahashHex: string;
  exifTimeMs: number | null;
  verifyStatus: VerifyStatus;
  verifyNote: string;
  similarCheckinIndex: number | null;
  similarCheckinTitle: string | null;
}

export interface ParsedCfpDraft {
  title: string;
  category: '会议' | '期刊' | '比赛';
  organizer: string;
  disciplineTags: string;
  deadline: string;
  email: string;
  requirements: string;
  sourceUrl: string;
  parseMethodNote: string;
  targetAudience?: TargetAudience;
}

export interface PosterAiExtract {
  eventTime: string;
  location: string;
  meetingId: string;
  sourceLabel?: string;
}

export interface AppSettings {
  byokBaseUrl: string;
  byokApiKey: string;
  byokTextModel: string;
  byokVisionModel: string;
  yuanbaoApiUrl: string;
  yuanbaoApiKey: string;
  pkulawApiKey: string;
  themeAccent: ThemeAccent;
  dockIconOnly: boolean;
  themeMode: ThemeMode;
  onboardingCompleted: boolean;
  skippedUpdateVersion: string;
  dataRepoSlug: string;
  directCrawlFallback: boolean;
  defaultTargetCount: number;
  countVerifiedOnly: boolean;
  enableClipboardPrompt: boolean;
  minimizeToTray: boolean;
  autoLaunchOnStartup: boolean;
  lastSyncTimeMs: number;
  lastSyncSource: string;
}

export const DEFAULT_YUANBAO_URL = 'https://api.wsa.cloud.tencent.com/SearchPro';
export const DEFAULT_BYOK_BASE_URL = 'https://open.bigmodel.cn/api/paas/v4';
export const DEFAULT_DATA_REPO_SLUG = 'Darry-cpu/xtu-law-assistant';

export const DEFAULT_SETTINGS: AppSettings = {
  byokBaseUrl: DEFAULT_BYOK_BASE_URL,
  byokApiKey: '',
  byokTextModel: 'glm-4-flash-250414',
  byokVisionModel: 'glm-4v-flash',
  yuanbaoApiUrl: DEFAULT_YUANBAO_URL,
  yuanbaoApiKey: '',
  pkulawApiKey: '',
  themeAccent: 'CLASSIC_BLUE',
  dockIconOnly: false,
  themeMode: 'system',
  onboardingCompleted: false,
  skippedUpdateVersion: '',
  dataRepoSlug: DEFAULT_DATA_REPO_SLUG,
  directCrawlFallback: true,
  defaultTargetCount: 8,
  countVerifiedOnly: false,
  enableClipboardPrompt: true,
  minimizeToTray: true,
  autoLaunchOnStartup: false,
  lastSyncTimeMs: 0,
  lastSyncSource: '内置离线快照',
};

export interface SharedApiConfig {
  yuanbaoApiKey: string;
  yuanbaoApiUrl: string;
  byokApiKey: string;
  byokBaseUrl: string;
  byokTextModel: string;
  byokVisionModel: string;
  pkulawApiKey?: string;
}

export type ClipboardKeyCandidate =
  | { kind: 'shareCode'; config: SharedApiConfig; summary: string }
  | { kind: 'zhipuKey'; key: string }
  | { kind: 'openAiStyleKey'; key: string }
  | { kind: 'yuanbaoHexKey'; key: string };

export interface AppUpdateInfo {
  versionName: string;
  tagName: string;
  title: string;
  changelog: string;
  downloadUrl: string;
  releasePageUrl: string;
  assetSizeBytes: number;
  publishedAt: string;
}

export interface DownloadProgress {
  downloadedBytes: number;
  totalBytes: number;
  sourceLabel: string;
  speedBytesPerSec: number;
  percent: number;
}

export interface AppStateBundle {
  versionName: string;
  lectures: LectureWithState[];
  cfps: CfpWithState[];
  notices: NoticeWithState[];
  rules: RuleWithState[];
  dailyPapers: DailyPaperWithState[];
  goals: AcademicYearGoal[];
  checkins: LectureCheckin[];
  settings: AppSettings;
}

export interface PendingCheckinPrefill {
  lectureId?: string;
  title: string;
  speaker: string;
  eventDate: string;
  location: string;
}
