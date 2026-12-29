import { app, safeStorage } from 'electron';
import { copyFileSync, existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { defaultYearForDate, parseYearCode } from '../shared/academicYearRule';
import { sanitizeApiKey } from '../shared/apiConfigShareCodec';
import { evaluateCfpAudience } from '../shared/cfpAudienceFilter';
import {
  DEFAULT_SETTINGS,
  DEFAULT_YUANBAO_URL,
  type AcademicYearGoal,
  type AppSettings,
  type AppStateBundle,
  type CachedCfp,
  type CachedLecture,
  type CfpUserState,
  type CfpWithState,
  type LectureCheckin,
  type LectureUserState,
  type LectureWithState,
  type TrackStatus,
} from '../shared/types';

interface PersistedDatabase {
  schemaVersion: number;
  lectures: CachedLecture[];
  lectureStates: Record<string, LectureUserState>;
  cfps: CachedCfp[];
  cfpStates: Record<string, CfpUserState>;
  goals: Record<string, AcademicYearGoal>;
  checkins: LectureCheckin[];
  nextCheckinId: number;
  settings: Omit<AppSettings, 'byokApiKey' | 'yuanbaoApiKey'> & {
    byokApiKeyEnc: string;
    yuanbaoApiKeyEnc: string;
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
    const { byokApiKey: _b, yuanbaoApiKey: _y, ...rest } = DEFAULT_SETTINGS;
    return {
      schemaVersion: 1,
      lectures: [],
      lectureStates: {},
      cfps: [],
      cfpStates: {},
      goals: {},
      checkins: [],
      nextCheckinId: 1,
      settings: {
        ...rest,
        byokApiKeyEnc: '',
        yuanbaoApiKeyEnc: '',
      },
    };
  }

  private loadFromDisk(): PersistedDatabase {
    if (!existsSync(this.dbPath)) return this.createEmptyDb();
    try {
      const raw = JSON.parse(readFileSync(this.dbPath, 'utf8')) as Partial<PersistedDatabase>;
      const base = this.createEmptyDb();
      return {
        ...base,
        ...raw,
        lectures: Array.isArray(raw.lectures) ? raw.lectures : [],
        lectureStates: raw.lectureStates && typeof raw.lectureStates === 'object' ? raw.lectureStates : {},
        cfps: Array.isArray(raw.cfps) ? raw.cfps : [],
        cfpStates: raw.cfpStates && typeof raw.cfpStates === 'object' ? raw.cfpStates : {},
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
    const tmp = `${this.dbPath}.tmp`;
    try {
      writeFileSync(tmp, json, 'utf8');
      renameSync(tmp, this.dbPath);
    } catch {
      // Windows 杀软或索引服务短暂占用 renameSync 时兜底直写，避免丢配置/打卡数据
      writeFileSync(this.dbPath, json, 'utf8');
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
      };
    });
  }

  upsertCfps(items: CachedCfp[]): void {
    const byId = new Map<string, CachedCfp>(this.db.cfps.map((c) => [c.id, c]));
    for (const item of items) {
      byId.set(item.id, item);
    }
    // 清理旧缓存中不符合受众规则且未被用户手工收录或追踪的远端征文
    for (const [id, cfp] of byId.entries()) {
      const tracked = this.db.cfpStates[id]?.trackStatus && this.db.cfpStates[id].trackStatus !== 'NONE';
      if (cfp.isManualWechat || tracked) continue;
      const ev = evaluateCfpAudience({
        title: cfp.title,
        organizer: cfp.organizer,
        requirements: cfp.requirements,
        sourceUrl: cfp.sourceUrl,
        deadline: cfp.deadline,
        llmAudience: cfp.targetAudience,
      });
      if (!ev.eligible) {
        byId.delete(id);
      } else if (!cfp.targetAudience) {
        byId.set(id, { ...cfp, targetAudience: ev.targetAudience });
      }
    }
    this.db.cfps = [...byId.values()];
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
    const evalRes = evaluateCfpAudience({
      title,
      organizer,
      requirements,
      sourceUrl,
      deadline,
      llmAudience: String(o.target_audience ?? ''),
    });
    if (!evalRes.eligible) continue;

    out.push({
      id,
      title,
      category,
      organizer,
      disciplineTags: tags || '法学综合',
      deadline,
      email: String(o.email ?? '').trim() === 'null' ? '' : String(o.email ?? '').trim(),
      requirements,
      sourceUrl,
      publishDate: String(o.publish_date ?? '').trim(),
      isManualWechat: false,
      syncedAt: now,
      targetAudience: evalRes.targetAudience,
    });
  }
  return out;
}
