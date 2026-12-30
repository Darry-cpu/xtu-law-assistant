import { execFile } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import { promisify } from 'node:util';
import { classifyLawDisciplines } from '../parsers/cfp-yuanbao.ts';

const execFileAsync = promisify(execFile);

export interface CoreJournalEntry {
  id: number;
  name: string;
  aliases: string[];
  language: 'zh' | 'en' | string;
  enabled: boolean;
}

export interface CoreJournalsConfig {
  source: string;
  total: number;
  journals: CoreJournalEntry[];
}

export interface DailyPaperItem {
  id: string;
  push_date: string;         // YYYY-MM-DD (北京时间)
  title: string;
  authors: string[];
  journal: string;
  publish_year: number;
  issue: string;
  abstract: string;
  keywords: string[];
  discipline_tags: string[];
}

export interface DailyPapersPayload {
  updated_at: string;
  source: string;
  total_days: number;
  items: DailyPaperItem[];
}

export interface PushedPaperHistoryEntry {
  id: string;
  fingerprint: string;
  push_date: string;
  title: string;
  journal: string;
  publish_year: number;
}

export interface PushedPapersHistory {
  updated_at: string;
  entries: PushedPaperHistoryEntry[];
}

export interface RawJournalArticle {
  id?: string;
  title: string;
  authors: string[];
  journal: string;
  publish_year: number;
  issue: string;
  abstract: string;
  keywords: string[];
}

export interface DailyPapersSyncOptions {
  journalsConfigPath?: string;
  outputPath?: string;
  historyPath?: string;
  pushDate?: string;             // 默认北京时间今日 YYYY-MM-DD
  dailyCount?: number;           // 默认 10
  retentionDays?: number;        // 默认 30
  maxJournalQueries?: number;    // 每次最多查询的期刊数，默认 16
  pageSize?: number;             // 每次 CLI 查询 page_size（最大 20），默认 10
  authorization?: string;        // 仅来自环境变量 PKULAW_MCP_AUTHORIZATION
  dryRun?: boolean;
  force?: boolean;               // 当日已满 dailyCount 篇时是否强制追加刷新
  fetcher?: (journalQuery: string, startYear: number, endYear: number, pageSize: number) => Promise<RawJournalArticle[]>;
}

export interface DailyPapersSyncResult {
  skipped: boolean;
  reason?: string;
  push_date: string;
  selected: DailyPaperItem[];
  payload: DailyPapersPayload;
  queried_journals: string[];
}

/** 获取北京时间（UTC+8）YYYY-MM-DD */
export function getBeijingDateString(now: Date = new Date()): string {
  const bj = new Date(now.getTime() + 8 * 60 * 60 * 1000);
  return bj.toISOString().slice(0, 10);
}

/** 获取北京时间 ISO 8601 字符串（+08:00），与仓库其它数据管道保持一致 */
export function getBeijingNowIso(now: Date = new Date()): string {
  const bj = new Date(now.getTime() + 8 * 60 * 60 * 1000);
  return bj.toISOString().replace('Z', '+08:00');
}

const INLINE_URL_RE = /https?:\/\/[^\s)\]}'"<>，。；、]+/gi;

function stripInlineUrls(text: string): string {
  return (text || '').replace(INLINE_URL_RE, '').replace(/\s+/g, ' ').trim();
}

function redactSecretOutput(text: string, authorization: string): string {
  let safe = text || '';
  const rawToken = normalizeAuthorizationHeader(authorization).replace(/^bearer\s+/i, '').trim();
  if (rawToken.length >= 6) {
    safe = safe.split(rawToken).join('***');
  }
  return safe.replace(/Bearer\s+\S+/gi, 'Bearer ***');
}

/** 归一化刊名：统一全角/半角括号、空白、书名号及大小写，便于精确匹配白名单 name 与 aliases */
export function normalizeJournalName(raw: string): string {
  return (raw || '')
    .trim()
    .replace(/[《》<>「」『』""''【】]/g, '')
    .replace(/（/g, '(')
    .replace(/）/g, ')')
    .replace(/[·•・]/g, '')
    .replace(/\s+/g, ' ')
    .toLowerCase();
}

export function loadCoreJournals(configPath = 'config/core-journals.json'): CoreJournalsConfig {
  const raw = readFileSync(configPath, 'utf-8');
  return JSON.parse(raw) as CoreJournalsConfig;
}

export interface JournalWhitelistIndex {
  enabledJournals: CoreJournalEntry[];
  match(journalName: string): CoreJournalEntry | null;
}

/** 构建白名单匹配索引，同时兼容 core-journals.json 中的 name 与 aliases */
export function buildJournalWhitelistIndex(journals: CoreJournalEntry[]): JournalWhitelistIndex {
  const enabledJournals = journals.filter((j) => j.enabled !== false);
  const exactMap = new Map<string, CoreJournalEntry>();
  const baseNameMap = new Map<string, CoreJournalEntry>();

  for (const j of enabledJournals) {
    const candidates = [j.name, ...(Array.isArray(j.aliases) ? j.aliases : [])];
    for (const c of candidates) {
      const norm = normalizeJournalName(c);
      if (norm) exactMap.set(norm, j);
      // 同时记录去掉括号副题的基名（仅在不冲突时生效），如「法律科学（西北政法大学学报）」->「法律科学」
      const stripped = norm.replace(/\([^)]*\)/g, '').trim();
      if (stripped && !baseNameMap.has(stripped)) {
        baseNameMap.set(stripped, j);
      }
    }
  }

  return {
    enabledJournals,
    match(journalName: string): CoreJournalEntry | null {
      const norm = normalizeJournalName(journalName);
      if (!norm) return null;
      const direct = exactMap.get(norm);
      if (direct) return direct;
      const stripped = norm.replace(/\([^)]*\)/g, '').trim();
      if (stripped && exactMap.has(stripped)) return exactMap.get(stripped)!;
      if (stripped && baseNameMap.has(stripped)) return baseNameMap.get(stripped)!;
      return null;
    },
  };
}

/** 近三年发表年份判断（如当前 2026 年，保留 2024、2025、2026 三年） */
export function isWithinRecentThreeYears(publishYear: number, referenceYear: number): boolean {
  if (!Number.isInteger(publishYear) || publishYear <= 0) return false;
  return publishYear >= referenceYear - 2 && publishYear <= referenceYear;
}

/** 论文去重指纹（标题 + 刊名归一化，防同篇不同 ID 重复推送） */
export function buildPaperFingerprint(title: string, journal: string): string {
  const cleanTitle = (title || '')
    .trim()
    .toLowerCase()
    .replace(/[\s《》""''‘’、，。！？：；（）()【】\[\]\-—·.,!?:;]/g, '');
  const cleanJournal = normalizeJournalName(journal);
  return `${cleanJournal}::${cleanTitle}`;
}

export function buildStablePaperId(title: string, journal: string, publishYear: number, issue: string): string {
  const fp = `${buildPaperFingerprint(title, journal)}::${publishYear}::${(issue || '').trim()}`;
  const hash = createHash('sha256').update(fp, 'utf-8').digest('hex').slice(0, 14);
  return `paper_${hash}`;
}

/**
 * 按日期确定性轮询 + 顶刊适度加权抽样目标期刊：
 * - 每天基于 pushDate 偏移轮询 74 本白名单期刊，保证不同日期覆盖不同期刊；
 * - 前 25 本顶刊（CLSCI/C刊）与其余 49 本（C扩/C集/北核/英文）按约 6:4 交错组合，兼顾权威性与多样性。
 */
export function selectDailyTargetJournals(
  journals: CoreJournalEntry[],
  pushDate: string,
  maxQueries = 16
): CoreJournalEntry[] {
  const enabled = journals.filter((j) => j.enabled !== false);
  if (enabled.length <= maxQueries) return enabled;

  const daySeed = Number(
    createHash('sha256').update(`xtu-daily-papers::${pushDate}`, 'utf-8').digest('hex').slice(0, 8)
  );
  // 用稳定整数哈希避免 NaN（16 进制转整型）
  const seedInt = parseInt(
    createHash('sha256').update(`xtu-daily-papers::${pushDate}`, 'utf-8').digest('hex').slice(0, 8),
    16
  );
  const effectiveSeed = Number.isFinite(daySeed) ? daySeed : seedInt;

  const topTier = enabled.filter((j) => j.id <= 25);
  const broadTier = enabled.filter((j) => j.id > 25);

  const topQuota = Math.min(topTier.length, Math.ceil(maxQueries * 0.6));
  const broadQuota = Math.min(broadTier.length, maxQueries - topQuota);

  const pickRotated = (pool: CoreJournalEntry[], count: number, offsetMul: number): CoreJournalEntry[] => {
    if (pool.length === 0 || count <= 0) return [];
    const start = Math.abs(Math.imul(seedInt, offsetMul) + (effectiveSeed % pool.length)) % pool.length;
    const out: CoreJournalEntry[] = [];
    for (let i = 0; i < count; i++) {
      out.push(pool[(start + i) % pool.length]);
    }
    return out;
  };

  const pickedTop = pickRotated(topTier, topQuota, 3);
  const pickedBroad = pickRotated(broadTier, broadQuota, 7);

  // 交错排布，确保即使前几轮就凑满 10 篇候选也能兼顾顶刊与多元期刊
  const interleaved: CoreJournalEntry[] = [];
  const maxLen = Math.max(pickedTop.length, pickedBroad.length);
  for (let i = 0; i < maxLen; i++) {
    if (i < pickedTop.length) interleaved.push(pickedTop[i]);
    if (i < pickedBroad.length) interleaved.push(pickedBroad[i]);
  }
  return interleaved.slice(0, maxQueries);
}

function cleanStringList(input: unknown): string[] {
  if (Array.isArray(input)) {
    return input
      .map((x) => {
        if (x && typeof x === 'object') {
          const rec = x as Record<string, unknown>;
          return String(rec.name ?? rec.author ?? rec.text ?? rec.label ?? '').trim();
        }
        return String(x ?? '').trim();
      })
      .filter((x) => x.length > 0 && x.toLowerCase() !== 'null');
  }
  if (typeof input === 'string') {
    return input
      .split(/[、,，;；|\n]+/)
      .map((x) => x.trim())
      .filter((x) => x.length > 0 && x.toLowerCase() !== 'null');
  }
  return [];
}

function parseYear(val: unknown): number {
  if (typeof val === 'number' && Number.isInteger(val)) return val;
  const m = String(val ?? '').match(/\b(19|20)\d{2}\b/);
  return m ? Number(m[0]) : 0;
}

function normalizeIssue(raw: unknown): string {
  const s = String(raw ?? '').trim();
  if (!s || s === 'null' || s === 'undefined') return '';
  if (/^\d{1,2}$/.test(s)) return `第${s}期`;
  return s;
}

/**
 * 解析 pkulaw-mcp search_journal_articles 返回的 JSON（或文本兜底）为标准 RawJournalArticle 列表。
 * 严格不提取、不保存任何外部 URL 链接。
 */
export function parsePkulawArticlesPayload(rawOutput: string, fallbackJournal = ''): RawJournalArticle[] {
  const trimmed = (rawOutput || '').trim();
  if (!trimmed) return [];

  // 1. 优先尝试解析 JSON（pkulaw-mcp 默认 --json 输出）
  let parsed: unknown = null;
  const jsonStart = trimmed.search(/[\[{]/);
  if (jsonStart >= 0) {
    try {
      parsed = JSON.parse(trimmed.slice(jsonStart));
    } catch {
      parsed = null;
    }
  }

  if (parsed && typeof parsed === 'object') {
    const obj = parsed as Record<string, unknown>;
    const dataObj = obj.data && typeof obj.data === 'object' && !Array.isArray(obj.data)
      ? (obj.data as Record<string, unknown>)
      : null;
    const rawList = (
      Array.isArray(parsed)
        ? parsed
        : Array.isArray(obj.items)
          ? obj.items
          : Array.isArray(obj.articles)
            ? obj.articles
            : Array.isArray(obj.results)
              ? obj.results
              : Array.isArray(obj.list)
                ? obj.list
                : Array.isArray(obj.records)
                  ? obj.records
                  : Array.isArray(obj.rows)
                    ? obj.rows
                    : Array.isArray(obj.papers)
                      ? obj.papers
                      : Array.isArray(obj.hits)
                        ? obj.hits
                        : Array.isArray(obj.data)
                          ? obj.data
                          : dataObj && Array.isArray(dataObj.items)
                            ? dataObj.items
                            : dataObj && Array.isArray(dataObj.articles)
                              ? dataObj.articles
                              : dataObj && Array.isArray(dataObj.results)
                                ? dataObj.results
                                : dataObj && Array.isArray(dataObj.list)
                                  ? dataObj.list
                                  : []
    ) as Array<Record<string, unknown>>;

    if (rawList.length > 0) {
      return rawList
        .map((r): RawJournalArticle | null => {
          const title = String(r.title ?? r.article_title ?? r.name ?? '').replace(/\s+/g, ' ').trim();
          if (!title) return null;
          const rawJournal = r.journal ?? r.journal_name ?? r.periodical ?? r.publication ?? r.source ?? fallbackJournal;
          const journalVal =
            rawJournal && typeof rawJournal === 'object'
              ? String((rawJournal as Record<string, unknown>).name ?? (rawJournal as Record<string, unknown>).title ?? fallbackJournal)
              : String(rawJournal ?? fallbackJournal);
          const journal = journalVal.replace(/\s+/g, ' ').trim();
          const authors = cleanStringList(r.authors ?? r.author ?? r.author_names ?? r.creators);
          const publish_year = parseYear(r.publish_year ?? r.year ?? r.pub_year ?? r.publish_date ?? r.date);
          const issue = normalizeIssue(r.issue ?? r.issue_no ?? r.period ?? r.issue_number ?? r.volume_issue);
          const abstractText = String(r.abstract ?? r.summary ?? r.article_summary ?? r.abstract_text ?? '')
            .replace(/\s+/g, ' ')
            .trim();
          const keywords = cleanStringList(r.keywords ?? r.keyword);
          const id = typeof r.id === 'string' && r.id.trim() ? r.id.trim() : undefined;
          return {
            id,
            title,
            authors,
            journal,
            publish_year,
            issue,
            abstract: abstractText,
            keywords,
          };
        })
        .filter((x): x is RawJournalArticle => x !== null);
    }

    // 兼容 MCP CallToolResult.content[].text 包装格式
    if (Array.isArray(obj.content)) {
      const joined = (obj.content as Array<Record<string, unknown>>)
        .map((c) => (typeof c.text === 'string' ? c.text : ''))
        .join('\n');
      if (joined.trim()) return parsePkulawArticlesText(joined, fallbackJournal);
    }

    if (typeof obj.total === 'number' && obj.total === 0) {
      return [];
    }
    const keys = Object.keys(obj);
    if (keys.length > 0) {
      console.warn(`[pkulaw-papers] 未识别的 JSON 结构（keys=${keys.join(',')}），尝试文本兜底解析`);
    }
  }

  return parsePkulawArticlesText(trimmed, fallbackJournal);
}

/** 兜底解析北大法宝 MCP 文本列表格式 */
export function parsePkulawArticlesText(text: string, fallbackJournal = ''): RawJournalArticle[] {
  const lines = (text || '').split(/\r?\n/);
  const items: RawJournalArticle[] = [];
  let cur: RawJournalArticle | null = null;

  const flush = () => {
    if (cur && cur.title) items.push(cur);
    cur = null;
  };

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) continue;
    if (line.startsWith('- ')) {
      flush();
      cur = {
        title: line.slice(2).trim(),
        authors: [],
        journal: fallbackJournal,
        publish_year: 0,
        issue: '',
        abstract: '',
        keywords: [],
      };
      continue;
    }
    if (!cur) continue;
    // 跳过外部 URL 行（严格不保留任何链接）
    if (/^https?:\/\//i.test(line)) continue;
    if (/^关键词[：:]/.test(line)) {
      cur.keywords = cleanStringList(line.replace(/^关键词[：:]/, ''));
      continue;
    }
    if (/^摘要[：:]/.test(line)) {
      cur.abstract = line.replace(/^摘要[：:]/, '').trim();
      continue;
    }
    // 解析元信息行，如：「黄明儒 中国法学 2026 第5期」
    const metaMatch = line.match(/^(.+?)\s+([^\s]+)\s+((?:19|20)\d{2})(?:\s+(第?\d+期?))?$/);
    if (metaMatch && !cur.publish_year) {
      cur.authors = cleanStringList(metaMatch[1]);
      cur.journal = metaMatch[2].trim() || fallbackJournal;
      cur.publish_year = Number(metaMatch[3]);
      cur.issue = normalizeIssue(metaMatch[4] || '');
    }
  }
  flush();
  return items;
}

const NON_ARTICLE_TITLE_RE =
  /(?:征稿启事|征文启事|征文通知|总目录|年度总目录|本刊声明|稿约|投稿须知|投稿指南|勘误|更正启事|致谢审稿|刊物简介)$/;

/**
 * 精选每日论文核心纯函数（便于单元测试 100% 覆盖）：
 * 1. 仅保留刊发于白名单（兼容 name & aliases）且发表年份在近三年内的学术论文（自动剔除总目录/征稿启事等非论文条目）；
 * 2. 按历史推送记录（id + title/journal 指纹）严格去重，并做批内去重；
 * 3. 单刊单日最多取 2 篇（优先保证刊物多样性），最终截断为 dailyCount（默认 10）篇；
 * 4. 复用 12 学科分类器自动打标，且严格输出纯题录+摘要字段（无外部 URL）。
 */
export function selectDailyPapersFromCandidates(params: {
  candidates: RawJournalArticle[];
  whitelist: JournalWhitelistIndex;
  history: PushedPapersHistory;
  pushDate: string;
  dailyCount?: number;
  maxPerJournal?: number;
}): DailyPaperItem[] {
  const dailyCount = params.dailyCount ?? 10;
  const maxPerJournal = params.maxPerJournal ?? 2;
  const refYear = Number(params.pushDate.slice(0, 4)) || new Date().getFullYear();

  const pushedIds = new Set<string>();
  const pushedFps = new Set<string>();
  for (const h of params.history.entries || []) {
    if (h.id) pushedIds.add(h.id);
    if (h.fingerprint) pushedFps.add(h.fingerprint);
  }

  const seenBatchFps = new Set<string>();
  const filtered: Array<{ item: DailyPaperItem; qualityScore: number }> = [];

  for (const raw of params.candidates) {
    const title = (raw.title || '').replace(/\s+/g, ' ').trim();
    if (!title || NON_ARTICLE_TITLE_RE.test(title)) continue;
    const authors = cleanStringList(raw.authors);
    if (authors.length === 0) continue;

    // 1. 白名单匹配（兼容 name 和 aliases）
    const matchedJournal = params.whitelist.match(raw.journal);
    if (!matchedJournal) continue;

    // 2. 近三年发表年份过滤
    if (!isWithinRecentThreeYears(raw.publish_year, refYear)) continue;

    const canonicalJournal = matchedJournal.name;
    const fp = buildPaperFingerprint(title, canonicalJournal);
    const id = buildStablePaperId(title, canonicalJournal, raw.publish_year, raw.issue);

    // 3. 历史去重 + 批内去重
    if (pushedIds.has(id) || pushedFps.has(fp) || seenBatchFps.has(fp)) continue;
    seenBatchFps.add(fp);

    const keywords = Array.from(
      new Set(cleanStringList(raw.keywords).map((k) => stripInlineUrls(k)).filter(Boolean))
    ).slice(0, 8);
    const cleanTitle = stripInlineUrls(title);
    const abstractText = stripInlineUrls(raw.abstract || '');
    const discipline_tags = classifyLawDisciplines({
      title: cleanTitle,
      organizer: canonicalJournal,
      requirements: `${abstractText} ${keywords.join(' ')}`,
    });

    const item: DailyPaperItem = {
      id,
      push_date: params.pushDate,
      title: cleanTitle,
      authors: cleanStringList(raw.authors),
      journal: canonicalJournal,
      publish_year: raw.publish_year,
      issue: normalizeIssue(raw.issue),
      abstract: abstractText,
      keywords,
      discipline_tags,
    };

    // 质量打分：越新越好 + 有摘要/关键词加分 + 顶刊适度加分
    let qualityScore = (raw.publish_year - (refYear - 2)) * 10;
    if (abstractText.length >= 40) qualityScore += 8;
    if (keywords.length > 0) qualityScore += 4;
    if (matchedJournal.id <= 25) qualityScore += 3;

    filtered.push({ item, qualityScore });
  }

  // 按质量降序排列，再按单刊限额（默认每刊最多 2 篇）挑选，保证 10 篇覆盖多种核心期刊
  filtered.sort((a, b) => b.qualityScore - a.qualityScore || b.item.publish_year - a.item.publish_year);

  const selected: DailyPaperItem[] = [];
  const journalCounts = new Map<string, number>();
  const deferred: DailyPaperItem[] = [];

  for (const entry of filtered) {
    if (selected.length >= dailyCount) break;
    const cnt = journalCounts.get(entry.item.journal) ?? 0;
    if (cnt < maxPerJournal) {
      selected.push(entry.item);
      journalCounts.set(entry.item.journal, cnt + 1);
    } else {
      deferred.push(entry.item);
    }
  }

  // 若受单刊限额影响不足 10 篇，从剩余合规候选中补足
  for (const item of deferred) {
    if (selected.length >= dailyCount) break;
    selected.push(item);
  }

  return selected.slice(0, dailyCount);
}

/** 合并并保留最近 retentionDays 天（默认 30 天）的每日论文归档，按 push_date 倒序 */
export function mergeDailyPapersArchive(
  existingItems: DailyPaperItem[],
  todayItems: DailyPaperItem[],
  pushDate: string,
  retentionDays = 30
): DailyPapersPayload {
  const cutoffMs = new Date(`${pushDate}T00:00:00Z`).getTime() - (retentionDays - 1) * 86400_000;
  const byId = new Map<string, DailyPaperItem>();

  for (const item of [...existingItems, ...todayItems]) {
    if (!item || !item.id || !item.title || !item.push_date) continue;
    const itemMs = new Date(`${item.push_date}T00:00:00Z`).getTime();
    if (Number.isFinite(itemMs) && itemMs < cutoffMs) continue;
    // 严格白名单字段并剥离任意内联外链，确保归档中零外部 URL
    byId.set(item.id, {
      id: item.id,
      push_date: item.push_date,
      title: stripInlineUrls(item.title),
      authors: Array.isArray(item.authors) ? item.authors : [],
      journal: item.journal,
      publish_year: item.publish_year,
      issue: item.issue || '',
      abstract: stripInlineUrls(item.abstract || ''),
      keywords: Array.isArray(item.keywords)
        ? Array.from(new Set(item.keywords.map((k) => stripInlineUrls(k)).filter(Boolean)))
        : [],
      discipline_tags: Array.isArray(item.discipline_tags) && item.discipline_tags.length > 0
        ? Array.from(new Set(item.discipline_tags))
        : ['法学综合'],
    });
  }

  const merged = Array.from(byId.values()).sort((a, b) => {
    if (a.push_date !== b.push_date) return b.push_date.localeCompare(a.push_date);
    if (a.publish_year !== b.publish_year) return b.publish_year - a.publish_year;
    return a.id.localeCompare(b.id);
  });

  const uniqueDays = new Set(merged.map((i) => i.push_date));
  return {
    updated_at: getBeijingNowIso(),
    source: '北大法宝核心法学期刊每日精选（近三年 · 74本核心刊白名单）',
    total_days: uniqueDays.size,
    items: merged,
  };
}

export function loadPushedPapersHistory(historyPath = 'data/pushed-papers-history.json'): PushedPapersHistory {
  if (!existsSync(historyPath)) {
    return { updated_at: '', entries: [] };
  }
  try {
    const parsed = JSON.parse(readFileSync(historyPath, 'utf-8')) as PushedPapersHistory;
    return {
      updated_at: parsed.updated_at || '',
      entries: Array.isArray(parsed.entries) ? parsed.entries : [],
    };
  } catch {
    return { updated_at: '', entries: [] };
  }
}

export function loadExistingDailyPapers(outputPath = 'data/daily-papers.json'): DailyPaperItem[] {
  if (!existsSync(outputPath)) return [];
  try {
    const parsed = JSON.parse(readFileSync(outputPath, 'utf-8')) as DailyPapersPayload;
    return Array.isArray(parsed.items) ? parsed.items : [];
  } catch {
    return [];
  }
}

function normalizeAuthorizationHeader(raw: string): string {
  const cleaned = (raw || '').trim().replace(/^["']|["']$/g, '').trim();
  if (!cleaned) return '';
  if (/^bearer\s+/i.test(cleaned)) return cleaned;
  return `Bearer ${cleaned}`;
}

/**
 * 通过官方 @pkulaw/mcp-cli 调用 search_journal_articles（鉴权严格通过环境变量 PKULAW_MCP_AUTHORIZATION）
 */
async function runPkulawCli(args: string[], authorization: string, timeoutMs = 45_000): Promise<string> {
  const normalizedAuth = normalizeAuthorizationHeader(authorization);
  const env = {
    ...process.env,
    PKULAW_MCP_AUTHORIZATION: normalizedAuth,
  };
  const isWin = process.platform === 'win32';
  // Node.js >=20.12.2 / 22 / 24 (CVE-2024-27980) 禁止 execFile 直接执行 .cmd；Windows 下通过 cmd.exe /d /s /c 安全调用 npx
  const bin = isWin ? (process.env.ComSpec || 'cmd.exe') : 'npx';
  const fullArgs = isWin
    ? ['/d', '/s', '/c', 'npx', '-y', '@pkulaw/mcp-cli', ...args]
    : ['-y', '@pkulaw/mcp-cli', ...args];
  const { stdout } = await execFileAsync(bin, fullArgs, {
    env,
    timeout: timeoutMs,
    maxBuffer: 8 * 1024 * 1024,
    windowsHide: true,
  });
  return stdout;
}

let initializedAuthHash = '';

async function ensurePkulawCliReady(authorization: string): Promise<void> {
  const normalizedAuth = normalizeAuthorizationHeader(authorization);
  const authHash = createHash('sha256').update(normalizedAuth, 'utf-8').digest('hex').slice(0, 16);
  if (initializedAuthHash === authHash) return;

  const cfgFile = join(homedir(), '.pkulaw', 'mcp', 'config.json');
  const toolsCache = join(homedir(), '.pkulaw', 'mcp', 'cache', 'tools.json');
  const hasJournalTool = () => {
    if (!existsSync(toolsCache)) return false;
    try {
      return readFileSync(toolsCache, 'utf-8').includes('search_journal_articles');
    } catch {
      return false;
    }
  };

  // Token 轮换或首次运行时重新执行 auth login，并对输出脱敏
  if (!existsSync(cfgFile) || !hasJournalTool() || initializedAuthHash !== authHash) {
    const loginOut = await runPkulawCli(['auth', 'login'], authorization, 90_000);
    if (loginOut.trim()) {
      console.log(`[pkulaw-papers] auth login 输出:\n${redactSecretOutput(loginOut.trim(), authorization)}`);
    }
  }
  if (!hasJournalTool()) {
    const updOut = await runPkulawCli(['tools', 'update'], authorization, 90_000);
    if (updOut.trim()) {
      console.log(`[pkulaw-papers] tools update 输出:\n${redactSecretOutput(updOut.trim(), authorization)}`);
    }
  }
  if (!hasJournalTool()) {
    throw new Error('PKULAW_CLI_TOOLS_CACHE_MISSING: 工具清单未包含 search_journal_articles，请检查 PKULAW_MCP_AUTHORIZATION 是否有效及网络连通性');
  }
  initializedAuthHash = authHash;
}

export async function fetchJournalArticlesViaPkulawCli(
  journalQuery: string,
  startYear: number,
  endYear: number,
  pageSize: number,
  authorization: string
): Promise<RawJournalArticle[]> {
  await ensurePkulawCliReady(authorization);
  const stdout = await runPkulawCli(
    [
      'search_journal_articles',
      '--search_type',
      'keyword',
      '--journal_name',
      journalQuery,
      '--start_year',
      String(startYear),
      '--end_year',
      String(endYear),
      '--sort',
      'year_desc',
      '--page_size',
      String(Math.max(1, Math.min(20, pageSize))),
      '--json',
    ],
    authorization
  );
  return parsePkulawArticlesPayload(stdout, journalQuery);
}

/**
 * 执行每日核心论文同步任务：
 * - 若未配置 PKULAW_MCP_AUTHORIZATION 且未提供自定义 fetcher，则优雅跳过不报错；
 * - 否则按日期轮询白名单期刊，过滤近三年 + 历史去重，精选 10 篇写入 data/daily-papers.json 与 data/pushed-papers-history.json。
 */
export async function syncDailyCorePapers(options: DailyPapersSyncOptions = {}): Promise<DailyPapersSyncResult> {
  const journalsConfigPath = options.journalsConfigPath || 'config/core-journals.json';
  const outputPath = options.outputPath || 'data/daily-papers.json';
  const historyPath = options.historyPath || 'data/pushed-papers-history.json';
  const pushDate = options.pushDate || getBeijingDateString();
  const dailyCount = options.dailyCount ?? 10;
  const retentionDays = options.retentionDays ?? 30;
  const maxJournalQueries = options.maxJournalQueries ?? 16;
  const pageSize = options.pageSize ?? 10;
  const authorization = (options.authorization ?? process.env.PKULAW_MCP_AUTHORIZATION ?? '').trim();

  const existingItems = loadExistingDailyPapers(outputPath);

  if (!authorization && !options.fetcher) {
    console.log('[pkulaw-papers] 未配置环境变量 PKULAW_MCP_AUTHORIZATION，优雅跳过核心论文同步。');
    return {
      skipped: true,
      reason: 'MISSING_PKULAW_MCP_AUTHORIZATION',
      push_date: pushDate,
      selected: [],
      payload: mergeDailyPapersArchive(existingItems, [], pushDate, retentionDays),
      queried_journals: [],
    };
  }

  const existingTodayCount = existingItems.filter((item) => item.push_date === pushDate).length;
  if (!options.force && !options.fetcher && existingTodayCount >= dailyCount) {
    console.log(`[pkulaw-papers] ${pushDate} 今日已推送 ${existingTodayCount} 篇，跳过重复拉取以节约额度。`);
    return {
      skipped: true,
      reason: 'ALREADY_PUSHED_TODAY',
      push_date: pushDate,
      selected: [],
      payload: mergeDailyPapersArchive(existingItems, [], pushDate, retentionDays),
      queried_journals: [],
    };
  }

  const config = loadCoreJournals(journalsConfigPath);
  const whitelist = buildJournalWhitelistIndex(config.journals);
  const history = loadPushedPapersHistory(historyPath);
  const targetJournals = selectDailyTargetJournals(whitelist.enabledJournals, pushDate, maxJournalQueries);

  const refYear = Number(pushDate.slice(0, 4)) || new Date().getFullYear();
  const startYear = refYear - 2;
  const endYear = refYear;

  const fetcher =
    options.fetcher ||
    ((q: string, sy: number, ey: number, ps: number) =>
      fetchJournalArticlesViaPkulawCli(q, sy, ey, ps, authorization));

  // 若走官方 CLI，在循环查刊前先一次性完成登录与工具清单初始化，认证失败时立即快速退出，避免重复重试 16 次
  if (!options.fetcher) {
    await ensurePkulawCliReady(authorization);
  }

  const targetDailyCount = options.force || options.fetcher
    ? dailyCount
    : Math.max(0, dailyCount - existingTodayCount);

  const allCandidates: RawJournalArticle[] = [];
  const queriedJournals: string[] = [];
  let fatalAuthOrQuotaError = false;

  for (const journal of targetJournals) {
    if (fatalAuthOrQuotaError) break;
    const queryNames = [journal.name, ...(Array.isArray(journal.aliases) ? journal.aliases : [])];
    let fetchedForJournal: RawJournalArticle[] = [];

    for (const qName of queryNames) {
      queriedJournals.push(qName);
      try {
        const rows = await fetcher(qName, startYear, endYear, pageSize);
        if (rows.length > 0) {
          fetchedForJournal = rows;
          break;
        }
      } catch (err) {
        const msg = redactSecretOutput(err instanceof Error ? err.message : String(err), authorization);
        console.warn(`[pkulaw-papers] 检索期刊「${qName}」失败，继续下一刊：${msg}`);
        if (/401|403|429|认证失败|余额不足|quota|unauthorized/i.test(msg)) {
          fatalAuthOrQuotaError = true;
          break;
        }
      }
    }

    allCandidates.push(...fetchedForJournal);

    // 提前检测是否已凑够充足的高多样性候选（至少覆盖 6 本有结果的核心期刊，确保每刊最多 2 篇、单日覆盖 >=5 本刊）
    const distinctSourceJournals = new Set(allCandidates.map((c) => normalizeJournalName(c.journal)).filter(Boolean));
    const minDistinctJournals = Math.min(targetJournals.length, Math.ceil(targetDailyCount / 2) + 1);
    if (allCandidates.length >= targetDailyCount * 3 && distinctSourceJournals.size >= minDistinctJournals) {
      const preview = selectDailyPapersFromCandidates({
        candidates: allCandidates,
        whitelist,
        history,
        pushDate,
        dailyCount: targetDailyCount,
      });
      const previewJournalCount = new Set(preview.map((p) => p.journal)).size;
      if (preview.length >= targetDailyCount && previewJournalCount >= Math.min(5, targetDailyCount)) break;
    }
  }

  const selected = selectDailyPapersFromCandidates({
    candidates: allCandidates,
    whitelist,
    history,
    pushDate,
    dailyCount: targetDailyCount,
  });

  const payload = mergeDailyPapersArchive(existingItems, selected, pushDate, retentionDays);

  if (!options.dryRun && (selected.length > 0 || !existsSync(outputPath))) {
    mkdirSync(dirname(outputPath), { recursive: true });
    writeFileSync(outputPath, JSON.stringify(payload, null, 2) + '\n', 'utf-8');

    if (selected.length > 0) {
      const nextHistory: PushedPapersHistory = {
        updated_at: getBeijingNowIso(),
        entries: [
          ...history.entries,
          ...selected.map((p) => ({
            id: p.id,
            fingerprint: buildPaperFingerprint(p.title, p.journal),
            push_date: p.push_date,
            title: p.title,
            journal: p.journal,
            publish_year: p.publish_year,
          })),
        ],
      };
      mkdirSync(dirname(historyPath), { recursive: true });
      writeFileSync(historyPath, JSON.stringify(nextHistory, null, 2) + '\n', 'utf-8');
    }
  } else if (!options.dryRun && selected.length === 0) {
    console.warn('[pkulaw-papers] 本次未新增任何论文，保留原有 data/daily-papers.json 不覆盖。');
  }

  return {
    skipped: false,
    push_date: pushDate,
    selected,
    payload,
    queried_journals: queriedJournals,
  };
}
