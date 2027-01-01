import { createHash } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { sanitizeApiKey } from '../shared/apiConfigShareCodec';
import { classifyLawDisciplinesCsv, parseDisciplineTagList } from '../shared/lawDisciplineClassifier';
import type { CachedDailyPaper } from '../shared/types';

export const PKULAW_MCP_JOURNAL_ENDPOINT = 'https://apim-gateway.pkulaw.com/pkulaw-legal-journal/mcp';

const INLINE_URL_RE = /https?:\/\/[^\s)\]}'"<>，。；、]+/gi;
const NON_ARTICLE_TITLE_RE =
  /(?:征稿启事|征文启事|征文通知|总目录|年度总目录|本刊声明|稿约|投稿须知|投稿指南|勘误|更正启事|致谢审稿|刊物简介)$/;

let refreshNonce = 0;

export interface CoreJournalEntry {
  id: number;
  name: string;
  aliases: string[];
  enabled: boolean;
}

export interface RawJournalArticle {
  title: string;
  authors: string[];
  journal: string;
  publishYear: number;
  issue: string;
  abstract: string;
  keywords: string[];
}

const FALLBACK_CORE_JOURNALS: CoreJournalEntry[] = [
  { id: 1, name: '中国法学', aliases: [], enabled: true },
  { id: 2, name: '法学研究', aliases: [], enabled: true },
  { id: 3, name: '中外法学', aliases: [], enabled: true },
  { id: 4, name: '比较法研究', aliases: [], enabled: true },
  { id: 5, name: '法学', aliases: [], enabled: true },
  { id: 6, name: '清华法学', aliases: [], enabled: true },
  { id: 7, name: '法商研究', aliases: [], enabled: true },
  { id: 8, name: '法学家', aliases: [], enabled: true },
  { id: 9, name: '现代法学', aliases: [], enabled: true },
  { id: 10, name: '法制与社会发展', aliases: [], enabled: true },
  { id: 11, name: '政法论坛', aliases: [], enabled: true },
  { id: 12, name: '法律科学（西北政法大学学报）', aliases: ['法律科学'], enabled: true },
  { id: 13, name: '法学评论', aliases: [], enabled: true },
  { id: 14, name: '当代法学', aliases: [], enabled: true },
  { id: 15, name: '环球法律评论', aliases: [], enabled: true },
  { id: 16, name: '东方法学', aliases: [], enabled: true },
  { id: 17, name: '中国刑事法杂志', aliases: [], enabled: true },
  { id: 18, name: '政治与法律', aliases: [], enabled: true },
  { id: 19, name: '法学论坛', aliases: [], enabled: true },
  { id: 20, name: '华东政法大学学报', aliases: [], enabled: true },
];

function stripInlineUrls(text: string): string {
  return (text || '').replace(INLINE_URL_RE, '').replace(/\s+/g, ' ').trim();
}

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

export function buildPaperFingerprint(title: string, journal: string): string {
  const cleanTitle = (title || '')
    .trim()
    .toLowerCase()
    .replace(/[\s《》""''‘’、，。！？：；（）()【】\[\]\-—·.,!?:;]/g, '');
  return `${normalizeJournalName(journal)}::${cleanTitle}`;
}

function buildStablePaperId(title: string, journal: string, publishYear: number, issue: string): string {
  const fp = `${buildPaperFingerprint(title, journal)}::${publishYear}::${(issue || '').trim()}`;
  const hash = createHash('sha256').update(fp, 'utf8').digest('hex').slice(0, 14);
  return `paper_${hash}`;
}

function getBeijingDateString(now: Date = new Date()): string {
  const bj = new Date(now.getTime() + 8 * 60 * 60 * 1000);
  return bj.toISOString().slice(0, 10);
}

function loadCoreJournals(): CoreJournalEntry[] {
  const candidates = [
    join(process.resourcesPath || '', 'config', 'core-journals.json'),
    resolve(__dirname, '..', '..', '..', 'config', 'core-journals.json'),
    resolve(__dirname, '..', '..', 'config', 'core-journals.json'),
    resolve(process.cwd(), '..', 'config', 'core-journals.json'),
    resolve(process.cwd(), 'config', 'core-journals.json'),
  ];
  for (const p of candidates) {
    if (!p || !existsSync(p)) continue;
    try {
      const parsed = JSON.parse(readFileSync(p, 'utf8')) as { journals?: Array<Record<string, unknown>> };
      const list = (parsed.journals || [])
        .map((j, idx): CoreJournalEntry | null => {
          const name = String(j.name ?? '').trim();
          if (!name) return null;
          const aliases = Array.isArray(j.aliases)
            ? j.aliases.map((a) => String(a ?? '').trim()).filter(Boolean)
            : [];
          return {
            id: Number(j.id) || idx + 1,
            name,
            aliases,
            enabled: j.enabled !== false,
          };
        })
        .filter((x): x is CoreJournalEntry => x !== null && x.enabled);
      if (list.length > 0) return list;
    } catch {
      // fallback
    }
  }
  return FALLBACK_CORE_JOURNALS;
}

class JournalWhitelist {
  readonly enabledJournals: CoreJournalEntry[];
  private readonly exactMap = new Map<string, CoreJournalEntry>();
  private readonly baseMap = new Map<string, CoreJournalEntry>();

  constructor(journals: CoreJournalEntry[]) {
    this.enabledJournals = journals.filter((j) => j.enabled !== false);
    for (const j of this.enabledJournals) {
      for (const c of [j.name, ...j.aliases]) {
        const norm = normalizeJournalName(c);
        if (norm) this.exactMap.set(norm, j);
        const stripped = norm.replace(/\([^)]*\)/g, '').trim();
        if (stripped && !this.baseMap.has(stripped)) {
          this.baseMap.set(stripped, j);
        }
      }
    }
  }

  match(journalName: string): CoreJournalEntry | null {
    const norm = normalizeJournalName(journalName);
    if (!norm) return null;
    const direct = this.exactMap.get(norm);
    if (direct) return direct;
    const stripped = norm.replace(/\([^)]*\)/g, '').trim();
    if (stripped) {
      return this.exactMap.get(stripped) || this.baseMap.get(stripped) || null;
    }
    return null;
  }
}

export function parseMcpResponseJson(raw: string): Record<string, unknown> | null {
  const trimmed = (raw || '').trim();
  if (!trimmed) return null;
  if (trimmed.startsWith('{')) {
    try {
      return JSON.parse(trimmed) as Record<string, unknown>;
    } catch {
      return null;
    }
  }

  let lastValid: Record<string, unknown> | null = null;
  let dataLines: string[] = [];
  const flush = () => {
    const payload = dataLines.join('\n').trim();
    dataLines = [];
    if (!payload || payload === '[DONE]') return;
    try {
      const obj = JSON.parse(payload) as Record<string, unknown>;
      if ('result' in obj || 'error' in obj) {
        lastValid = obj;
      } else if (!lastValid) {
        lastValid = obj;
      }
    } catch {
      // ignore non-JSON SSE chunks
    }
  };

  for (const line of trimmed.split(/\r?\n/)) {
    const t = line.trim();
    if (t.startsWith('data:')) {
      dataLines.push(t.slice(5).trim());
    } else if (!t) {
      flush();
    }
  }
  flush();
  if (lastValid) return lastValid;

  const idx = trimmed.indexOf('{');
  if (idx >= 0) {
    try {
      return JSON.parse(trimmed.slice(idx)) as Record<string, unknown>;
    } catch {
      return null;
    }
  }
  return null;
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
  return /^\d{1,2}$/.test(s) ? `第${s}期` : s;
}

function parseArticlesFromJsonValue(parsed: unknown, fallbackJournal: string): RawJournalArticle[] {
  if (!parsed || typeof parsed !== 'object') return [];
  const obj = parsed as Record<string, unknown>;
  const dataObj =
    obj.data && typeof obj.data === 'object' && !Array.isArray(obj.data)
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

  return rawList
    .map((r): RawJournalArticle | null => {
      const title = String(r.title ?? r.article_title ?? r.name ?? '').replace(/\s+/g, ' ').trim();
      if (!title) return null;
      const rawJournal = r.journal ?? r.journal_name ?? r.periodical ?? r.publication ?? r.source ?? fallbackJournal;
      const journalVal =
        rawJournal && typeof rawJournal === 'object'
          ? String((rawJournal as Record<string, unknown>).name ?? (rawJournal as Record<string, unknown>).title ?? fallbackJournal)
          : String(rawJournal ?? fallbackJournal);
      return {
        title,
        authors: cleanStringList(r.authors ?? r.author ?? r.author_names ?? r.creators),
        journal: journalVal.replace(/\s+/g, ' ').trim(),
        publishYear: parseYear(r.publish_year ?? r.year ?? r.pub_year ?? r.publish_date ?? r.date),
        issue: normalizeIssue(r.issue ?? r.issue_no ?? r.period ?? r.issue_number ?? r.volume_issue),
        abstract: String(r.abstract ?? r.summary ?? r.article_summary ?? r.abstract_text ?? '')
          .replace(/\s+/g, ' ')
          .trim(),
        keywords: cleanStringList(r.keywords ?? r.keyword),
      };
    })
    .filter((x): x is RawJournalArticle => x !== null);
}

export function parsePkulawArticlesPayload(rawOutput: string, fallbackJournal = ''): RawJournalArticle[] {
  const trimmed = (rawOutput || '').trim();
  if (!trimmed) return [];

  const jsonStart = trimmed.search(/[\[{]/);
  if (jsonStart >= 0) {
    try {
      const parsed = JSON.parse(trimmed.slice(jsonStart));
      const items = parseArticlesFromJsonValue(parsed, fallbackJournal);
      if (items.length > 0) return items;
      if (parsed && typeof parsed === 'object' && (parsed as Record<string, unknown>).total === 0) {
        return [];
      }
    } catch {
      // fall through to text parser
    }
  }

  const lines = trimmed.split(/\r?\n/);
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
        publishYear: 0,
        issue: '',
        abstract: '',
        keywords: [],
      };
      continue;
    }
    if (!cur) continue;
    if (/^https?:\/\//i.test(line)) continue;
    if (/^关键词[：:]/.test(line)) {
      cur.keywords = cleanStringList(line.replace(/^关键词[：:]/, ''));
      continue;
    }
    if (/^摘要[：:]/.test(line)) {
      cur.abstract = line.replace(/^摘要[：:]/, '').trim();
      continue;
    }
    const metaMatch = line.match(/^(.+?)\s+([^\s]+)\s+((?:19|20)\d{2})(?:\s+(第?\d+期?))?$/);
    if (metaMatch && !cur.publishYear) {
      cur.authors = cleanStringList(metaMatch[1]);
      cur.journal = metaMatch[2].trim() || fallbackJournal;
      cur.publishYear = Number(metaMatch[3]);
      cur.issue = normalizeIssue(metaMatch[4] || '');
    }
  }
  flush();
  return items;
}

async function postMcpJsonRpc(cleanKey: string, body: Record<string, unknown>): Promise<Record<string, unknown>> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 28_000);
  try {
    const res = await fetch(PKULAW_MCP_JOURNAL_ENDPOINT, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json; charset=UTF-8',
        Accept: 'application/json, text/event-stream',
        Authorization: `Bearer ${cleanKey}`,
        'User-Agent': 'xtu-law-assistant-desktop/2.3',
      },
      body: JSON.stringify(body),
      signal: controller.signal,
    });
    const raw = await res.text();
    if (res.status === 401 || res.status === 403) {
      throw new Error(`北大法宝 Token 无效或已过期（HTTP ${res.status}），请检查后重新粘贴`);
    }
    if (res.status === 429) {
      throw new Error('北大法宝接口请求过于频繁或积分额度不足（HTTP 429）');
    }
    if (!res.ok) {
      throw new Error(`北大法宝接口返回 HTTP ${res.status}：${raw.slice(0, 120)}`);
    }
    const parsed = parseMcpResponseJson(raw);
    if (!parsed) {
      throw new Error('未能解析北大法宝 MCP 响应内容');
    }
    const errObj = parsed.error as Record<string, unknown> | undefined;
    if (errObj) {
      throw new Error(`北大法宝鉴权或调用失败：${String(errObj.message || errObj.code || '未知错误')}`);
    }
    return parsed;
  } finally {
    clearTimeout(timer);
  }
}

function extractToolText(result: Record<string, unknown>): string {
  const content = result.content;
  if (!Array.isArray(content)) return '';
  return content
    .map((c) => (c && typeof c === 'object' ? String((c as Record<string, unknown>).text ?? '') : ''))
    .filter(Boolean)
    .join('\n')
    .trim();
}

/**
 * 0 积分连通性测试：调用 MCP `tools/list` 校验 Token 有效性及法学期刊工具权限
 */
export async function testPkulawConnection(apiKey: string): Promise<string> {
  const cleanKey = sanitizeApiKey(apiKey);
  if (!cleanKey) {
    throw new Error('请先粘贴北大法宝 MCP Access Token');
  }
  const resp = await postMcpJsonRpc(cleanKey, {
    jsonrpc: '2.0',
    id: 1,
    method: 'tools/list',
    params: {},
  });
  const result = resp.result as Record<string, unknown> | undefined;
  if (!result) {
    throw new Error('北大法宝接口返回格式异常，请稍后重试');
  }
  const tools = Array.isArray(result.tools) ? (result.tools as Array<Record<string, unknown>>) : [];
  const hasJournal = tools.some((t) => String(t.name || '') === 'search_journal_articles');
  if (!hasJournal && tools.length === 0) {
    throw new Error('Token 已连通，但未检测到法学期刊检索工具权限（search_journal_articles）');
  }
  return '北大法宝 MCP 连通成功！前往「每日论文」点击刷新即可即时拉取最新核心论文';
}

function pickRotatedJournals(enabled: CoreJournalEntry[], seed: number, maxQueries: number): CoreJournalEntry[] {
  if (enabled.length <= maxQueries) return enabled;
  const topTier = enabled.filter((j) => j.id <= 25);
  const broadTier = enabled.filter((j) => j.id > 25);
  const topQuota = Math.min(topTier.length, Math.ceil(maxQueries * 0.6));
  const broadQuota = Math.min(broadTier.length, maxQueries - topQuota);

  const pickFrom = (pool: CoreJournalEntry[], count: number, mul: number): CoreJournalEntry[] => {
    if (pool.length === 0 || count <= 0) return [];
    const start = Math.abs(Math.floor(seed * mul)) % pool.length;
    return Array.from({ length: count }, (_, idx) => pool[(start + idx) % pool.length]);
  };

  const pickedTop = pickFrom(topTier, topQuota, 3);
  const pickedBroad = pickFrom(broadTier, broadQuota, 7);
  const out: CoreJournalEntry[] = [];
  const maxLen = Math.max(pickedTop.length, pickedBroad.length);
  for (let i = 0; i < maxLen; i++) {
    if (i < pickedTop.length) out.push(pickedTop[i]);
    if (i < pickedBroad.length) out.push(pickedBroad[i]);
  }
  return out.slice(0, maxQueries);
}

function selectPapersFromCandidates(params: {
  candidates: RawJournalArticle[];
  whitelist: JournalWhitelist;
  existingIds: Set<string>;
  existingFps: Set<string>;
  pushDate: string;
  refYear: number;
  targetCount: number;
  maxPerJournal: number;
}): CachedDailyPaper[] {
  const now = Date.now();
  const seenBatchFps = new Set<string>();
  const scored: Array<{ item: CachedDailyPaper; score: number }> = [];

  for (const raw of params.candidates) {
    const title = stripInlineUrls(raw.title);
    if (!title || NON_ARTICLE_TITLE_RE.test(title)) continue;
    if (raw.authors.length === 0) continue;

    const matched = params.whitelist.match(raw.journal);
    if (!matched) continue;
    if (raw.publishYear < params.refYear - 2 || raw.publishYear > params.refYear) continue;

    const canonicalJournal = matched.name;
    const fp = buildPaperFingerprint(title, canonicalJournal);
    const id = buildStablePaperId(title, canonicalJournal, raw.publishYear, raw.issue);
    if (params.existingIds.has(id) || params.existingFps.has(fp) || seenBatchFps.has(fp)) continue;
    seenBatchFps.add(fp);

    const keywords = Array.from(new Set(raw.keywords.map(stripInlineUrls).filter(Boolean))).slice(0, 8);
    const abstractText = stripInlineUrls(raw.abstract);
    const disciplineTags = parseDisciplineTagList(
      classifyLawDisciplinesCsv({
        title,
        organizer: canonicalJournal,
        requirements: `${abstractText} ${keywords.join(' ')}`,
      })
    );

    const item: CachedDailyPaper = {
      id,
      pushDate: params.pushDate,
      title,
      authors: raw.authors,
      journal: canonicalJournal,
      publishYear: raw.publishYear,
      issue: raw.issue,
      abstract: abstractText,
      keywords,
      disciplineTags: disciplineTags.length > 0 ? disciplineTags : ['法学综合'],
      syncedAt: now,
    };

    let score = (raw.publishYear - (params.refYear - 2)) * 10;
    if (abstractText.length >= 40) score += 8;
    if (keywords.length > 0) score += 4;
    if (matched.id <= 25) score += 3;
    scored.push({ item, score });
  }

  scored.sort((a, b) => b.score - a.score || b.item.publishYear - a.item.publishYear);

  const selected: CachedDailyPaper[] = [];
  const perJournal = new Map<string, number>();
  const deferred: CachedDailyPaper[] = [];

  for (const entry of scored) {
    if (selected.length >= params.targetCount) break;
    const cnt = perJournal.get(entry.item.journal) ?? 0;
    if (cnt < params.maxPerJournal) {
      selected.push(entry.item);
      perJournal.set(entry.item.journal, cnt + 1);
    } else {
      deferred.push(entry.item);
    }
  }
  for (const item of deferred) {
    if (selected.length >= params.targetCount) break;
    selected.push(item);
  }
  return selected.slice(0, params.targetCount);
}

/**
 * 直连北大法宝官方 MCP 网关实时拉取最新 10 篇核心期刊法学论文（近三年 + 74 刊白名单 + 本地去重 + 零外链）
 */
export async function fetchRealtimePapersWithPkulaw(
  apiKey: string,
  existingPapers: CachedDailyPaper[],
  targetCount = 10,
  maxJournalQueries = 14
): Promise<CachedDailyPaper[]> {
  const cleanKey = sanitizeApiKey(apiKey);
  if (!cleanKey) {
    throw new Error('请先在「设置 → 搜索与 AI 增强配置」填入北大法宝 MCP Token');
  }

  const whitelist = new JournalWhitelist(loadCoreJournals());
  const pushDate = getBeijingDateString();
  const refYear = Number(pushDate.slice(0, 4)) || new Date().getFullYear();
  const startYear = refYear - 2;
  const endYear = refYear;

  const existingIds = new Set<string>();
  const existingFps = new Set<string>();
  for (const p of existingPapers) {
    if (p.id) existingIds.add(p.id);
    existingFps.add(buildPaperFingerprint(p.title, p.journal));
  }

  refreshNonce += 1;
  const seed = Math.floor(Date.now() / 1000) + refreshNonce * 97;
  const targetJournals = pickRotatedJournals(whitelist.enabledJournals, seed, maxJournalQueries);

  const candidates: RawJournalArticle[] = [];
  let lastError: Error | null = null;
  let queried = 0;

  for (const journal of targetJournals) {
    queried += 1;
    try {
      const resp = await postMcpJsonRpc(cleanKey, {
        jsonrpc: '2.0',
        id: Date.now(),
        method: 'tools/call',
        params: {
          name: 'search_journal_articles',
          arguments: {
            search_type: 'keyword',
            journal_name: journal.name,
            start_year: String(startYear),
            end_year: String(endYear),
            sort: 'year_desc',
            page_size: 10,
          },
          _meta: { progressToken: 1 },
        },
      });
      const result = resp.result as Record<string, unknown> | undefined;
      if (result) {
        if (result.isError) {
          const errText = extractToolText(result) || '北大法宝工具调用返回错误';
          throw new Error(errText);
        }
        let batch: RawJournalArticle[] = [];
        if (result.structuredContent) {
          batch = parseArticlesFromJsonValue(result.structuredContent, journal.name);
        }
        if (batch.length === 0) {
          const text = extractToolText(result);
          if (text) batch = parsePkulawArticlesPayload(text, journal.name);
        }
        candidates.push(...batch);
      }
    } catch (err) {
      const e = err instanceof Error ? err : new Error(String(err));
      lastError = e;
      if (/401|403|无效|鉴权|Token|额度/i.test(e.message)) {
        throw e;
      }
    }

    if (queried >= 5) {
      const probe = selectPapersFromCandidates({
        candidates,
        whitelist,
        existingIds,
        existingFps,
        pushDate,
        refYear,
        targetCount,
        maxPerJournal: 2,
      });
      if (probe.length >= targetCount) return probe;
    }
  }

  const selected = selectPapersFromCandidates({
    candidates,
    whitelist,
    existingIds,
    existingFps,
    pushDate,
    refYear,
    targetCount,
    maxPerJournal: 2,
  });
  if (selected.length === 0 && lastError) {
    throw lastError;
  }
  return selected;
}
