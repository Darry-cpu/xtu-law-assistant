import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';
import * as cheerio from 'cheerio';
import { beijingNowIso, sleep } from '../adapters/xtu-law.ts';

export interface CfpItem {
  id: string;
  title: string;
  category: '会议' | '期刊' | '比赛';
  organizer: string;
  discipline_tags: string[];
  deadline: string | null;
  email: string;
  requirements: string;
  source_url: string;
  publish_date: string;
}

export interface CfpsPayload {
  updated_at: string;
  items: CfpItem[];
}

export interface CfpQuerySpec {
  category: '会议' | '期刊' | '比赛';
  query: string;
  default_tags: string[];
}

export interface CfpPipelineConfig {
  endpoint: string;
  yuanbao_api_key: string;
  freshness: string;
  max_results_per_query: number;
  fetch_detail_max_chars: number;
  request_delay_ms: number;
  llm_base_url: string;
  llm_api_key: string;
  llm_model: string;
  expired_grace_days: number;
  max_items: number;
  queries: CfpQuerySpec[];
}

interface SearchHit {
  title: string;
  url: string;
  snippet: string;
  content: string;
  site: string;
  publishDate: string;
  category: '会议' | '期刊' | '比赛';
  defaultTags: string[];
}

export function normalizeUrl(url: string): string {
  try {
    const u = new URL(url.trim());
    u.hash = '';
    for (const key of ['utm_source', 'utm_medium', 'utm_campaign', 'spm', 'from']) {
      u.searchParams.delete(key);
    }
    return u.toString().replace(/\/+$/, '');
  } catch {
    return url.trim();
  }
}

export function normalizeTitleKey(title: string): string {
  return title
    .replace(/^(?:转发|转|通知|公告|重磅)\s*[:：\-—]?\s*/g, '')
    .replace(/[【】\[\]（）()《》“”"'·\s,，.。:：\-—]/g, '')
    .toLowerCase();
}

export function makeCfpId(url: string, title: string): string {
  const hash = createHash('sha256')
    .update(`${normalizeUrl(url)}|${normalizeTitleKey(title)}`)
    .digest('hex')
    .slice(0, 8);
  return `cfp_${hash}`;
}

export function isExpiredBeyondGrace(
  deadline: string | null,
  todayIso: string,
  graceDays: number
): boolean {
  if (!deadline || !/^\d{4}-\d{2}-\d{2}$/.test(deadline)) return false;
  const dTs = Date.parse(`${deadline}T23:59:59+08:00`);
  const todayTs = Date.parse(`${todayIso}T00:00:00+08:00`);
  if (Number.isNaN(dTs) || Number.isNaN(todayTs)) return false;
  return todayTs - dTs > graceDays * 24 * 60 * 60 * 1000;
}

/**
 * 增量合并 + 跨站语义去重（URL 归一 / 标题归一 / 同主办方+同截稿日归并）+ 过期清理
 */
export function mergeAndPruneCfps(
  existing: CfpItem[],
  incoming: CfpItem[],
  todayIso: string,
  graceDays = 7,
  maxItems = 200
): CfpItem[] {
  const result: CfpItem[] = [];
  const seenUrls = new Set<string>();
  const seenTitles = new Set<string>();
  const seenOrgDeadline = new Set<string>();

  const combined = [...incoming, ...existing];
  for (const item of combined) {
    if (isExpiredBeyondGrace(item.deadline, todayIso, graceDays)) {
      continue;
    }
    const urlKey = normalizeUrl(item.source_url);
    const titleKey = normalizeTitleKey(item.title);
    const orgKey = item.organizer && item.deadline
      ? `${normalizeTitleKey(item.organizer)}|${item.deadline}`
      : '';

    if (urlKey && seenUrls.has(urlKey)) continue;
    if (titleKey && seenTitles.has(titleKey)) continue;
    if (orgKey && seenOrgDeadline.has(orgKey)) continue;

    if (urlKey) seenUrls.add(urlKey);
    if (titleKey) seenTitles.add(titleKey);
    if (orgKey) seenOrgDeadline.add(orgKey);
    result.push(item);
  }

  return result
    .sort((a, b) => {
      if (a.deadline && b.deadline && a.deadline !== b.deadline) {
        return a.deadline.localeCompare(b.deadline);
      }
      if (a.deadline && !b.deadline) return -1;
      if (!a.deadline && b.deadline) return 1;
      return (b.publish_date || '').localeCompare(a.publish_date || '');
    })
    .slice(0, maxItems);
}

async function queryYuanbaoSearch(
  spec: CfpQuerySpec,
  config: CfpPipelineConfig
): Promise<SearchHit[]> {
  const validCnt = config.max_results_per_query <= 10 ? 10 : Math.min(50, Math.ceil(config.max_results_per_query / 10) * 10);
  const res = await fetch(config.endpoint, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      Authorization: `Bearer ${config.yuanbao_api_key.replace(/^Bearer\s+/i, '').trim()}`,
    },
    body: JSON.stringify({
      Query: spec.query,
      Freshness: config.freshness,
      Cnt: validCnt,
      NeedContent: true,
    }),
    signal: AbortSignal.timeout(25000),
  });
  if (!res.ok) {
    throw new Error(`Yuanbao Search HTTP ${res.status}`);
  }
  const data = (await res.json()) as Record<string, unknown>;
  const resp = (data.Response as Record<string, unknown> | undefined) || data;
  const errObj = resp.Error as Record<string, unknown> | undefined;
  if (errObj) {
    throw new Error(`Yuanbao API Error (${errObj.Code}): ${errObj.Message}`);
  }
  const rawList = (resp.Pages as unknown[]) || (resp.results as unknown[]) || [];

  const hits: SearchHit[] = [];
  for (const raw of rawList) {
    const obj = typeof raw === 'string' ? safeParse(raw) : (raw as Record<string, unknown>);
    if (!obj) continue;
    const display = obj.display as Record<string, unknown> | undefined;
    const title = String(display?.title || obj.title || obj.Title || '').trim();
    const url = String(display?.url || obj.url || obj.Url || obj.link || '').trim();
    const snippet = String(obj.passage || obj.snippet || obj.Summary || '').trim();
    const content = String(obj.content || '').trim();
    const site = String(obj.site || '').trim();
    const rawDate = String(display?.date || obj.date || obj.publish_date || '').trim();
    const dm = rawDate.match(/(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})/);
    const publishDate = dm ? `${dm[1]}-${dm[2].padStart(2, '0')}-${dm[3].padStart(2, '0')}` : '';
    if (title && url) {
      hits.push({
        title,
        url,
        snippet,
        content,
        site,
        publishDate,
        category: spec.category,
        defaultTags: spec.default_tags,
      });
    }
  }
  return hits;
}

function safeParse(s: string): Record<string, unknown> | null {
  try {
    return JSON.parse(s) as Record<string, unknown>;
  } catch {
    return null;
  }
}

async function fetchDetailText(url: string, maxChars: number): Promise<string> {
  try {
    const res = await fetch(url, {
      headers: {
        'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
      },
      signal: AbortSignal.timeout(10000),
    });
    if (!res.ok) return '';
    const html = await res.text();
    const $ = cheerio.load(html);
    $('script, style, nav, footer, header, iframe').remove();
    return $('body').text().replace(/\s+/g, ' ').trim().slice(0, maxChars);
  } catch {
    return '';
  }
}

function fallbackExtractCfp(hit: SearchHit, detailText: string): CfpItem | null {
  const combined = `${hit.title}\n${hit.snippet}\n${detailText}`;
  if (!/(?:征文|征稿|约稿|选题|论文大赛|学术年会|论坛)/.test(combined)) {
    return null;
  }
  const deadlineMatch = combined.match(
    /(?:截稿|截止|投稿截止|征文截止)[^0-9]{0,12}(20\d{2})\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})/
  );
  const deadline = deadlineMatch
    ? `${deadlineMatch[1]}-${deadlineMatch[2].padStart(2, '0')}-${deadlineMatch[3].padStart(2, '0')}`
    : null;
  const emailMatch = combined.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/);
  return {
    id: makeCfpId(hit.url, hit.title),
    title: hit.title,
    category: hit.category,
    organizer: hit.site || '',
    discipline_tags: hit.defaultTags,
    deadline,
    email: emailMatch ? emailMatch[0] : '',
    requirements: hit.snippet.slice(0, 160),
    source_url: hit.url,
    publish_date: hit.publishDate || beijingNowIso().slice(0, 10),
  };
}

async function extractCfpWithLlm(
  hit: SearchHit,
  detailText: string,
  config: CfpPipelineConfig
): Promise<CfpItem | null> {
  if (!config.llm_api_key) {
    return fallbackExtractCfp(hit, detailText);
  }
  const prompt = [
    '你是法学学术征文信息严格清洗助手。请判断下面网页是否为【正在征稿的法学学术论文征文、法学期刊征稿、高校法学论文大赛或法学学术年会/论坛征文通知】。',
    '严格剔除以下非学术征文内容，命中任意一项必须输出 {"valid": false}：获奖名单/评审结果公示、政府“法治为民办实事/金点子/普法意见”公开征集、招标采购、招聘、商业广告、培训招生、会议新闻回顾或旧闻总结。',
    '若确为有效学术征文，只输出合法 JSON：',
    '{"valid":true,"title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":["民商法"],"deadline":"YYYY-MM-DD 或 null","email":"","requirements":"简要字数/格式/投稿要求（100字内）"}',
    '强制要求：截稿日期若原文未明确写明必须填 null，严禁编造！',
    `标题：${hit.title}`,
    `链接：${hit.url}`,
    `默认分类：${hit.category}，参考标签：${hit.defaultTags.join('、')}`,
    `摘要：${hit.snippet}`,
    `正文节选：${detailText || '(未能抓到正文，仅参考标题与摘要)'}`,
  ].join('\n');

  try {
    const res = await fetch(`${config.llm_base_url.replace(/\/+$/, '')}/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${config.llm_api_key}`,
      },
      body: JSON.stringify({
        model: config.llm_model,
        temperature: 0.1,
        messages: [{ role: 'user', content: prompt }],
      }),
      signal: AbortSignal.timeout(30000),
    });
    if (!res.ok) return fallbackExtractCfp(hit, detailText);

    const json = (await res.json()) as { choices?: Array<{ message?: { content?: string } }> };
    const text = json.choices?.[0]?.message?.content || '';
    const s = text.indexOf('{');
    const e = text.lastIndexOf('}');
    if (s === -1 || e <= s) return fallbackExtractCfp(hit, detailText);
    const parsed = JSON.parse(text.slice(s, e + 1)) as Record<string, unknown>;
    if (!parsed.valid) return null;

    const cat = String(parsed.category || hit.category);
    const category: CfpItem['category'] =
      cat === '期刊' || cat === '比赛' || cat === '会议' ? cat : hit.category;
    const rawDeadline = parsed.deadline ? String(parsed.deadline).trim() : '';
    const deadline = /^\d{4}-\d{2}-\d{2}$/.test(rawDeadline) ? rawDeadline : null;
    const tags = Array.isArray(parsed.discipline_tags)
      ? parsed.discipline_tags.map(String).filter(Boolean)
      : hit.defaultTags;

    return {
      id: makeCfpId(hit.url, String(parsed.title || hit.title)),
      title: String(parsed.title || hit.title).trim(),
      category,
      organizer: String(parsed.organizer || '').trim(),
      discipline_tags: tags.length > 0 ? tags : hit.defaultTags,
      deadline,
      email: String(parsed.email || '').trim(),
      requirements: String(parsed.requirements || '').trim(),
      source_url: hit.url,
      publish_date: hit.publishDate || beijingNowIso().slice(0, 10),
    };
  } catch {
    return fallbackExtractCfp(hit, detailText);
  }
}

export async function syncLawCfps(
  config: CfpPipelineConfig,
  outputPath: string
): Promise<CfpsPayload> {
  const todayIso = beijingNowIso().slice(0, 10);
  const existing: CfpsPayload = existsSync(outputPath)
    ? JSON.parse(readFileSync(outputPath, 'utf-8'))
    : { updated_at: '', items: [] };

  if (!config.yuanbao_api_key) {
    console.warn('[cfp-yuanbao] 未设置 YUANBAO_API_KEY，保留现有/内置征文库，跳过在线检索。');
    const pruned = mergeAndPruneCfps(
      existing.items,
      [],
      todayIso,
      config.expired_grace_days,
      config.max_items
    );
    const payload: CfpsPayload = {
      updated_at: existing.updated_at || beijingNowIso(),
      items: pruned,
    };
    mkdirSync(dirname(outputPath), { recursive: true });
    writeFileSync(outputPath, JSON.stringify(payload, null, 2) + '\n', 'utf-8');
    return payload;
  }

  const hitsByUrl = new Map<string, SearchHit>();
  for (const spec of config.queries) {
    try {
      const hits = await queryYuanbaoSearch(spec, config);
      for (const h of hits) {
        const key = normalizeUrl(h.url);
        if (!hitsByUrl.has(key)) hitsByUrl.set(key, h);
      }
    } catch (err) {
      console.warn(`[cfp-yuanbao] 查询失败 "${spec.query}": ${(err as Error).message}`);
    }
    await sleep(config.request_delay_ms);
  }

  // 增量跳过已入库 URL 与明显非学术噪声（如获奖公示、政府民意/金点子征集），仅对新发现的学术征文抓正文与大模型清洗，并启用 4 并发大幅缩短 GitHub Actions 耗时
  const noiseTitleRe = /(?:获奖名单|获奖公示|评审结果|入围名单|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告)/;
  const existingUrls = new Set(existing.items.map((item) => normalizeUrl(item.source_url)));
  const newHits = [...hitsByUrl.values()].filter(
    (hit) => !existingUrls.has(normalizeUrl(hit.url)) && !noiseTitleRe.test(hit.title)
  );
  const incoming: CfpItem[] = [];
  const concurrency = 4;
  let cursor = 0;

  async function worker(): Promise<void> {
    while (cursor < newHits.length) {
      const hit = newHits[cursor++];
      const detailText =
        hit.content.slice(0, config.fetch_detail_max_chars) ||
        (await fetchDetailText(hit.url, config.fetch_detail_max_chars));
      const item = await extractCfpWithLlm(hit, detailText, config);
      if (item) incoming.push(item);
      await sleep(150);
    }
  }

  await Promise.all(Array.from({ length: Math.min(concurrency, newHits.length) }, () => worker()));

  const merged = mergeAndPruneCfps(
    existing.items,
    incoming,
    todayIso,
    config.expired_grace_days,
    config.max_items
  );

  const payload: CfpsPayload = {
    updated_at: beijingNowIso(),
    items: merged,
  };
  mkdirSync(dirname(outputPath), { recursive: true });
  writeFileSync(outputPath, JSON.stringify(payload, null, 2) + '\n', 'utf-8');
  return payload;
}
