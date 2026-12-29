import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';
import * as cheerio from 'cheerio';
import { beijingNowIso, sleep } from '../adapters/xtu-law.ts';

export type TargetAudience = '研究生可投' | '在校学生' | '不限对象' | '待确认';

export const VALID_TARGET_AUDIENCES: ReadonlySet<string> = new Set<TargetAudience>([
  '研究生可投',
  '在校学生',
  '不限对象',
  '待确认',
]);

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
  target_audience?: TargetAudience;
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

export interface AudienceEvaluation {
  eligible: boolean;
  target_audience: TargetAudience;
  exclude_kind?: 'audience' | 'noise';
  exclude_reason?: string;
  matched_evidence?: string;
}

export interface CfpDryRunDroppedSample {
  id: string;
  title: string;
  category: string;
  organizer: string;
  deadline: string | null;
  exclude_kind: 'audience' | 'noise';
  exclude_reason: string;
  matched_evidence: string;
  source_url: string;
}

export interface CfpDryRunReport {
  mode: 'offline_audit' | 'live_yuanbao_dry_run';
  query_count: number;
  before_count: number;
  after_count: number;
  dropped_total: number;
  dropped_by_audience: number;
  dropped_by_noise: number;
  audience_breakdown: Record<TargetAudience, number>;
  kept_items: CfpItem[];
  dropped_samples: CfpDryRunDroppedSample[];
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

// ============================================================================
// 目标受众精准判定与双层硬过滤引擎（面向在读硕士研究生 / 在校学生 / 不限对象）
// ============================================================================

const NOISE_TITLE_RE =
  /(?:获奖名单|获奖公示|评审结果|入围名单|喜报|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告|论文刊目|杂志介绍|投稿要求[、,，]?论文格式是什么|征文颁奖|专题培训|大讲堂第)/;

const NOISE_SEO_DOMAIN_RE =
  /(?:xueshuzixun\.com|istpei\.com|uuqikan\.com|lunwencheng\.com)/i;

const NOISE_CONTENT_RE =
  /(?:非征文通知|本文为新闻报道|该页面为个人简介|未提供会议[、,，]期刊或比赛的具体征文信息|学术讲座[，,]无明确投稿要求|评选出获奖论文|举行了[^。\n]{0,40}征文颁奖|本次会议为研讨会[，,]无明确征文要求|文章来源《[^》]+》\d{4}年第\d+期|注释及参考文献已略|一般项目阶段性成果|征稿体裁为小说[^。\n]{0,15}散文[^。\n]{0,15}诗歌|面向[^。\n]{0,18}相关单位征集[^。\n]{0,18}(?:活动方案|论坛方案)|报送材料为选题汇总表（盖章)/;

const NON_CFP_RECAP_REQ_RE =
  /(?:无明确(?:字数|格式|投稿|征文)|原文未明确提及(?:字数|格式|投稿)|投稿要求未在原文中明确|文章投稿要求未在原文中明确)/;

const CFP_TITLE_SIGNAL_RE = /(?:征文|征稿|约稿|选题|论文大赛|征集|投稿)/;

// 明确拒绝硕士/在读研究生投稿的强排除句式（最高优先级）
const EXPLICIT_REJECT_MASTER_RE =
  /(?:不接受|不含|不包括|谢绝|暂不受理)(?:在读)?(?:硕士|研究生|学生)(?:独作|独立投稿|申报|投稿|参评|参加)?|硕士(?:研究生|生)?(?:不得|不可|不能)(?:申报|投稿|参评|参加)/;

// 明确包含在读硕士 / 硕博 / 研究生 / 本硕博的白名单信号（注意负向后行断言避免把“博士研究生”误当成普通“研究生”）
const MASTER_OR_GRAD_INCLUDE_RE =
  /(?:在读硕士|硕士研究生|硕士生|硕博(?:研究生|生|论坛|征文|学术)?|本硕博|研究生组|研究生论坛|法学研究生|硕士[、,，/与和及]博士|博士[、,，/与和及]硕士|硕士及以上|硕士以上|(?<!博士)研究生)/;

// 明确包含高校在校学生的信号
const STUDENT_INCLUDE_RE =
  /(?:在校学生|在校大学生|高校在校生|本硕博在校生|全国高校学生|高校学生|法学院校学生|法科学生|在校法学生|全国大学生(?:版权|法学|法治)?征文)/;

// 明确面向全社会 / 不限身份 / 理论界与实务界共同征文的开放信号
const OPEN_AUDIENCE_RE =
  /(?:不限对象|不限身份|不限职称|不限学历|身份不限|对象不限|面向全社会|面向社会各界|社会各界(?:人士)?|法学理论界[和与及]实务界|理论界[和与及]实务界|理论[与和]实务界|学界[和与及]实务界|法学研究者[和与及]实务人员|广大法学(?:法律)?工作者|高校师生[、,，与和及](?:法律)?实务|面向海内外(?:专家)?学者|欢迎广大(?:作者|学者|师生|研究者)|国内外(?:专家)?学者|产学研)/;

// 1) 仅限博士生（未包含硕士/硕博）
const PHD_ONLY_RE =
  /(?:(?:仅限|限|只面向|专面向|面向(?:全国|海内外|高校|各大高校)?|征稿对象[：:]\s*|参会对象[：:]\s*|参赛对象[：:]\s*)(?:在读)?博士(?:研究生|生|候选人|后)(?:[、,，与和及](?:在读)?博士后)?|(?:在读)?博士(?:研究生|生)(?:学术)?(?:论坛|专场|研讨会|征文|工作坊|沙龙))/;

// 2) 仅限高校教师 / 副高以上职称 / 处级以上行政职务
const FACULTY_OR_TITLE_ONLY_RE =
  /(?:(?:须|需|应|要求)?具有(?:副高|高级|正高|副高级|正高级|中级以上)(?:及以上|以上)?(?:专业技术)?职称|(?:副高|高级|正高)(?:及以上|以上)职称|(?:处级|厅级|局级)(?:及以上|以上)(?:行政)?职务|(?:仅限|只面向|限于|仅接受|只接受|面向(?:全国|全省|全校|各)?)(?:高校|法学院校?)?(?:在职)?(?:专任)?教师(?![、,，/与和及]?(?:学生|研究生|硕士))|(?:仅限|限于|仅接受|只接受)(?:具有)?(?:博士学位|副教授|教授|讲师及以上|副高以上|科研人员|教职工))/;

// 3) 仅限实务界（法官 / 检察官 / 律师 / 仲裁员 / 政法干警 / 实务人员）
const PRACTITIONER_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国|全省|全市|全区|系统内?|本市|本省|本院|全体)?)(?:广大)?(?:执业)?(?:律师|法官|检察官|仲裁员|公证员|司法行政(?:人员|干警)|法院干警|检察干警|政法干警|实务(?:界|人员|工作者)|法律实务人员|企业法务|公司法务|合规官)|(?:执业律师|法官|检察官|仲裁员)(?:专场|征文活动|实务论坛|论文评选)|要求具有丰富的?(?:仲裁|审判|检察|律师|执业|实务)[^。\n]{0,12}经验)/;

// 4) 仅限本科生专场（未包含研究生/硕博/本硕博）
const UNDERGRAD_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国|全省|全校|高校|各高校|本院)?)(?:在校)?本科生(?![、,，/与和及]?(?:硕士|研究生|硕博))|本科生(?:专场|学术论坛|征文|论文大赛|学术年会|研讨会))/;

export function normalizeTargetAudience(raw: unknown): TargetAudience | null {
  const s = String(raw || '').trim();
  if (VALID_TARGET_AUDIENCES.has(s)) return s as TargetAudience;
  if (/研究生|硕士|硕博/.test(s)) return '研究生可投';
  if (/在校生|在校学生|大学生/.test(s)) return '在校学生';
  if (/不限|全社会|开放/.test(s)) return '不限对象';
  if (/待确认|未知/.test(s)) return '待确认';
  return null;
}

/**
 * 精准判定征文是否满足「在读硕士研究生 / 在校学生 / 不限对象」硬约束，并输出标准化 target_audience 标签：
 * - 命中排除规则（仅限博士生 / 仅限高校教师或副高以上职称 / 仅限实务界 / 仅限本科生专场 / 明显非征文噪声）→ eligible=false
 * - 文本未写明身份限制 → 默认保留并归为「待确认」（或沿用大模型确认的「不限对象」），绝不误杀公开征文。
 */
export function evaluateCfpAudience(params: {
  title: string;
  organizer?: string;
  requirements?: string;
  fullText?: string;
  sourceUrl?: string;
  deadline?: string | null;
  email?: string;
  llmAudience?: string;
}): AudienceEvaluation {
  const title = (params.title || '').trim();
  const organizer = (params.organizer || '').trim();
  const requirements = (params.requirements || '').trim();
  const fullText = (params.fullText || '').trim();
  const sourceUrl = (params.sourceUrl || '').trim();
  const combined = [title, requirements, fullText].filter(Boolean).join('\n');

  // 0. 明显非学术征文噪声（获奖喜报、个人主页、新闻回顾、SEO 期刊中介页等）
  const noiseTitleHit = title.match(NOISE_TITLE_RE);
  if (noiseTitleHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '非正在征稿的学术征文（获奖/旧闻/介绍页）',
      matched_evidence: noiseTitleHit[0],
    };
  }
  const noiseDomainHit = sourceUrl.match(NOISE_SEO_DOMAIN_RE);
  if (noiseDomainHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '第三方期刊导航/中介页面而非征稿启事',
      matched_evidence: noiseDomainHit[0],
    };
  }
  const noiseContentHit = combined.match(NOISE_CONTENT_RE);
  if (noiseContentHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '非个人学术论文征文（新闻/个人简介/机构方案或非法律文学稿）',
      matched_evidence: noiseContentHit[0],
    };
  }
  // 无截稿日且标题无“征文/征稿/选题”且正文/摘要明确说明“无明确投稿要求”的会议回顾/新闻
  if (
    !params.deadline &&
    !CFP_TITLE_SIGNAL_RE.test(title) &&
    NON_CFP_RECAP_REQ_RE.test(requirements)
  ) {
    const recapHit = requirements.match(NON_CFP_RECAP_REQ_RE);
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '会议新闻回顾或已发表文章（无征稿/投稿信息）',
      matched_evidence: recapHit?.[0] || '无明确投稿要求',
    };
  }

  // 1. 最高优先级硬排除：正文明确声明“不接受/不含硕士或研究生投稿”
  const explicitReject = combined.match(EXPLICIT_REJECT_MASTER_RE);
  if (explicitReject) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'audience',
      exclude_reason: '明确排除在读硕士/研究生投稿',
      matched_evidence: explicitReject[0],
    };
  }

  const hasMasterInclude =
    MASTER_OR_GRAD_INCLUDE_RE.test(combined) || /研究生院/.test(organizer);
  const hasStudentInclude = STUDENT_INCLUDE_RE.test(combined);
  const hasOpenInclude = OPEN_AUDIENCE_RE.test(combined);

  // 2. 四类目标受众硬排除检查（当文本未同时包含硕士/研究生/全社会开放信号时剔除）
  if (!hasMasterInclude) {
    const phdHit = combined.match(PHD_ONLY_RE);
    if (phdHit && !hasOpenInclude) {
      return {
        eligible: false,
        target_audience: '待确认',
        exclude_kind: 'audience',
        exclude_reason: '仅限博士生/博士后专场',
        matched_evidence: phdHit[0],
      };
    }

    const facultyHit = combined.match(FACULTY_OR_TITLE_ONLY_RE);
    if (facultyHit && !hasOpenInclude) {
      return {
        eligible: false,
        target_audience: '待确认',
        exclude_kind: 'audience',
        exclude_reason: '仅限高校教师或高级职称/领导职务',
        matched_evidence: facultyHit[0],
      };
    }

    const practitionerHit = combined.match(PRACTITIONER_ONLY_RE);
    if (practitionerHit && !hasOpenInclude && !hasStudentInclude) {
      return {
        eligible: false,
        target_audience: '待确认',
        exclude_kind: 'audience',
        exclude_reason: '仅限实务界人员（律师/法官/检察官/仲裁员等）',
        matched_evidence: practitionerHit[0],
      };
    }

    const undergradHit = combined.match(UNDERGRAD_ONLY_RE);
    if (undergradHit && !hasOpenInclude) {
      return {
        eligible: false,
        target_audience: '待确认',
        exclude_kind: 'audience',
        exclude_reason: '仅限本科生专场',
        matched_evidence: undergradHit[0],
      };
    }
  }

  // 3. 正向受众标签归类（未写明限制默认归为“待确认”并保留，防止误杀）
  let targetAudience: TargetAudience;
  if (hasMasterInclude) {
    targetAudience = '研究生可投';
  } else if (hasStudentInclude) {
    targetAudience = '在校学生';
  } else if (hasOpenInclude) {
    targetAudience = '不限对象';
  } else {
    targetAudience = normalizeTargetAudience(params.llmAudience) ?? '待确认';
  }

  return {
    eligible: true,
    target_audience: targetAudience,
  };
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
 * 增量合并 + 受众硬约束复检 + 跨站语义去重 + 过期清理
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

    const evalRes = evaluateCfpAudience({
      title: item.title,
      organizer: item.organizer,
      requirements: item.requirements,
      sourceUrl: item.source_url,
      deadline: item.deadline,
      email: item.email,
      llmAudience: item.target_audience,
    });
    if (!evalRes.eligible) {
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
    result.push({
      ...item,
      email: item.email === 'null' ? '' : item.email,
      target_audience: evalRes.target_audience,
    });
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
  const validCnt =
    config.max_results_per_query <= 10
      ? 10
      : Math.min(50, Math.ceil(config.max_results_per_query / 10) * 10);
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

export function fallbackExtractCfp(hit: SearchHit, detailText: string): CfpItem | null {
  const combined = `${hit.title}\n${hit.snippet}\n${detailText}`;
  if (!/(?:征文|征稿|约稿|选题|论文大赛|学术年会|论坛)/.test(combined)) {
    return null;
  }
  const audienceEval = evaluateCfpAudience({
    title: hit.title,
    organizer: hit.site,
    requirements: hit.snippet,
    fullText: detailText,
    sourceUrl: hit.url,
  });
  if (!audienceEval.eligible) {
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
    target_audience: audienceEval.target_audience,
  };
}

async function extractCfpWithLlm(
  hit: SearchHit,
  detailText: string,
  config: CfpPipelineConfig
): Promise<CfpItem | null> {
  // 先跑一次零耗时规则前置过滤，命中明确排除受众或噪声直接跳过 LLM 调用省额度
  const preCheck = evaluateCfpAudience({
    title: hit.title,
    organizer: hit.site,
    requirements: hit.snippet,
    fullText: detailText,
    sourceUrl: hit.url,
  });
  if (!preCheck.eligible) {
    return null;
  }

  if (!config.llm_api_key) {
    return fallbackExtractCfp(hit, detailText);
  }

  const prompt = [
    '你是法学学术征文信息严格清洗助手（服务对象为在读法学硕士研究生）。请判断下面网页是否为【正在征稿且在读硕士研究生可参与的法学学术论文征文、法学期刊征稿、高校法学论文大赛或法学学术年会/论坛征文通知】。',
    '【强制剔除条件】命中以下任意一项必须直接输出 {"valid": false}：',
    '1. 非正在征稿：获奖名单/喜报/评审结果公示、会议回顾/新闻报道、个人简介、学术讲座通知、期刊简介导航页、政府民意/金点子征集、招标/招聘/培训广告；',
    '2. 目标受众不符：明确仅限博士生/博士后（不含硕士）、仅限高校教师或副高/高级以上职称/处级以上职务、仅限实务界（如仅限法官/检察官/律师/仲裁员）、仅限本科生专场（不含研究生），或仅面向单位征集活动方案而非个人投稿论文。',
    '【保留原则】只要包含「在读硕士研究生 / 硕博研究生 / 研究生 / 在校学生」，或面向全社会「不限对象 / 理论与实务界」，或正文未写明身份限制（避免误杀），均应保留。',
    '若符合保留条件，只输出合法 JSON：',
    '{"valid":true,"title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":["民商法"],"deadline":"YYYY-MM-DD 或 null","email":"","requirements":"简要字数/格式/参与对象要求（100字内）","target_audience":"研究生可投|在校学生|不限对象|待确认"}',
    '强制要求：截稿日期若原文未明确写明必须填 null，邮箱未写明填空串，严禁编造！正文未写明身份限制时 target_audience 填 "待确认"。',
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

    const cleanTitle = String(parsed.title || hit.title).trim();
    const cleanRequirements = String(parsed.requirements || '').trim();
    const cleanEmail = String(parsed.email || '').trim();

    // 二次受众硬约束复核，防止大模型遗漏排除条款
    const postCheck = evaluateCfpAudience({
      title: cleanTitle,
      organizer: String(parsed.organizer || '').trim(),
      requirements: cleanRequirements,
      fullText: detailText,
      sourceUrl: hit.url,
      deadline: /^\d{4}-\d{2}-\d{2}$/.test(String(parsed.deadline || '').trim())
        ? String(parsed.deadline).trim()
        : null,
      email: cleanEmail === 'null' ? '' : cleanEmail,
      llmAudience: String(parsed.target_audience || ''),
    });
    if (!postCheck.eligible) return null;

    const cat = String(parsed.category || hit.category);
    const category: CfpItem['category'] =
      cat === '期刊' || cat === '比赛' || cat === '会议' ? cat : hit.category;
    const rawDeadline = parsed.deadline ? String(parsed.deadline).trim() : '';
    const deadline = /^\d{4}-\d{2}-\d{2}$/.test(rawDeadline) ? rawDeadline : null;
    const tags = Array.isArray(parsed.discipline_tags)
      ? parsed.discipline_tags.map(String).filter(Boolean)
      : hit.defaultTags;

    return {
      id: makeCfpId(hit.url, cleanTitle),
      title: cleanTitle,
      category,
      organizer: String(parsed.organizer || '').trim(),
      discipline_tags: tags.length > 0 ? tags : hit.defaultTags,
      deadline,
      email: cleanEmail === 'null' ? '' : cleanEmail,
      requirements: cleanRequirements,
      source_url: hit.url,
      publish_date: hit.publishDate || beijingNowIso().slice(0, 10),
      target_audience: postCheck.target_audience,
    };
  } catch {
    return fallbackExtractCfp(hit, detailText);
  }
}

/**
 * 干跑审计模式：不覆盖磁盘文件，对比过滤前后的数量变化、受众分布以及逐条剔除样本
 */
export function auditCfpItemsDryRun(
  items: CfpItem[],
  queryCount: number,
  mode: 'offline_audit' | 'live_yuanbao_dry_run' = 'offline_audit'
): CfpDryRunReport {
  const kept: CfpItem[] = [];
  const dropped: CfpDryRunDroppedSample[] = [];
  const breakdown: Record<TargetAudience, number> = {
    研究生可投: 0,
    在校学生: 0,
    不限对象: 0,
    待确认: 0,
  };

  for (const item of items) {
    const evalRes = evaluateCfpAudience({
      title: item.title,
      organizer: item.organizer,
      requirements: item.requirements,
      sourceUrl: item.source_url,
      deadline: item.deadline,
      email: item.email,
      llmAudience: item.target_audience,
    });
    if (evalRes.eligible) {
      breakdown[evalRes.target_audience]++;
      kept.push({
        ...item,
        email: item.email === 'null' ? '' : item.email,
        target_audience: evalRes.target_audience,
      });
    } else {
      dropped.push({
        id: item.id,
        title: item.title,
        category: item.category,
        organizer: item.organizer,
        deadline: item.deadline,
        exclude_kind: evalRes.exclude_kind || 'audience',
        exclude_reason: evalRes.exclude_reason || '不符合目标受众条件',
        matched_evidence: evalRes.matched_evidence || '',
        source_url: item.source_url,
      });
    }
  }

  return {
    mode,
    query_count: queryCount,
    before_count: items.length,
    after_count: kept.length,
    dropped_total: dropped.length,
    dropped_by_audience: dropped.filter((d) => d.exclude_kind === 'audience').length,
    dropped_by_noise: dropped.filter((d) => d.exclude_kind === 'noise').length,
    audience_breakdown: breakdown,
    kept_items: kept,
    dropped_samples: dropped,
  };
}

export async function dryRunLawCfps(
  config: CfpPipelineConfig,
  inputPath: string
): Promise<CfpDryRunReport> {
  const existing: CfpsPayload = existsSync(inputPath)
    ? JSON.parse(readFileSync(inputPath, 'utf-8'))
    : { updated_at: '', items: [] };

  if (!config.yuanbao_api_key) {
    return auditCfpItemsDryRun(existing.items, config.queries.length, 'offline_audit');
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
      console.warn(`[cfp-dry-run] 查询失败 "${spec.query}": ${(err as Error).message}`);
    }
    await sleep(config.request_delay_ms);
  }

  // 将现有快照与本轮元宝搜索新命中一起做干跑评估（不写盘）
  const rawCandidates: CfpItem[] = [...existing.items];
  const seenUrls = new Set(existing.items.map((x) => normalizeUrl(x.source_url)));
  for (const hit of hitsByUrl.values()) {
    const u = normalizeUrl(hit.url);
    if (seenUrls.has(u)) continue;
    seenUrls.add(u);
    rawCandidates.push({
      id: makeCfpId(hit.url, hit.title),
      title: hit.title,
      category: hit.category,
      organizer: hit.site || '',
      discipline_tags: hit.defaultTags,
      deadline: null,
      email: '',
      requirements: `${hit.snippet}\n${hit.content.slice(0, 600)}`.trim(),
      source_url: hit.url,
      publish_date: hit.publishDate || beijingNowIso().slice(0, 10),
    });
  }

  return auditCfpItemsDryRun(rawCandidates, config.queries.length, 'live_yuanbao_dry_run');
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
    console.warn('[cfp-yuanbao] 未设置 YUANBAO_API_KEY，保留现有/内置征文库并执行受众清洗，跳过在线检索。');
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

  const existingUrls = new Set(existing.items.map((item) => normalizeUrl(item.source_url)));
  const newHits = [...hitsByUrl.values()].filter((hit) => {
    if (existingUrls.has(normalizeUrl(hit.url))) return false;
    const pre = evaluateCfpAudience({
      title: hit.title,
      organizer: hit.site,
      requirements: hit.snippet,
      fullText: hit.content,
      sourceUrl: hit.url,
    });
    return pre.eligible;
  });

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
