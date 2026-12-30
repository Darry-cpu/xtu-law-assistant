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

export const STANDARD_LAW_DISCIPLINES = [
  '宪法行政法',
  '民商法',
  '刑法',
  '诉讼法',
  '数字法',
  '经济法',
  '知识产权',
  '国际法',
  '环境资源法',
  '社会法',
  '法理法史',
  '法学综合',
] as const;

export type StandardLawDiscipline = (typeof STANDARD_LAW_DISCIPLINES)[number];

const DISCIPLINE_RULES: Array<[StandardLawDiscipline, string[]]> = [
  [
    '宪法行政法',
    [
      '宪法', '行政法', '行政诉讼', '行政复议', '行政处罚', '行政许可', '行政协议',
      '法治政府', '政府治理', '依法行政', '司法行政', '国家治理', '监察法', '纪检监察',
      '人权', '立法法', '地方立法', '基层治理', '社会治理', '国家赔偿', '政务公开', '公法', '行政执法',
    ],
  ],
  [
    '民商法',
    [
      '民法', '商法', '民商', '民法典', '合同法', '合同编', '侵权责任', '侵权法',
      '公司法', '公司治理', '破产法', '破产重整', '婚姻家庭', '继承法', '物权',
      '担保法', '人格权', '信托法', '票据法', '保险法', '证券法', '股权', '债权', '商事',
    ],
  ],
  [
    '刑法',
    [
      '刑法', '犯罪', '刑事', '量刑', '认罪认罚', '监狱法', '刑罚',
      '国家安全', '反腐', '受贿', '渎职', '涉黑', '禁毒', '死刑', '正当防卫', '刑民交叉',
    ],
  ],
  [
    '诉讼法',
    [
      '诉讼法', '民事诉讼', '刑事诉讼', '行政诉讼', '民诉', '刑诉', '行诉',
      '仲裁', '证据法', '执行法', '强制执行', '调解', '司法制度', '司法改革',
      '检察', '审判', '法律监督', '侦查监督', '枫桥经验', '公证', '法律适用', '律师制度',
    ],
  ],
  [
    '数字法',
    [
      '人工智能', 'AI', '大模型', '生成式', '数据法', '数据治理', '数据权益', '数据安全',
      '数字法', '数智', '算法', '网络法', '网络安全', '平台治理', '隐私', '个人信息',
      '区块链', '自动驾驶', '法律科技', '智慧司法', '科技法', '信息法', '数字经济',
    ],
  ],
  [
    '经济法',
    [
      '经济法', '反垄断', '反不正当竞争', '竞争法', '金融法', '金融法治', '财税', '税法',
      '营商环境', '消费者权益', '市场监管', '宏观调控', '新质生产力', '法经', '法治企业', '企业合规', '银行法',
    ],
  ],
  ['知识产权', ['知识产权', '版权', '著作权', '专利', '商标', '商业秘密', '地理标志', 'AIGC']],
  [
    '国际法',
    [
      '国际法', '涉外法治', '跨境', '海商', '海洋法', 'WTO', '国际商事', '国际投资',
      '国际仲裁', '一带一路', '自贸区', '自贸港', '国际私法', '国际经济法', '国际公法', '粤港澳大湾区',
    ],
  ],
  [
    '环境资源法',
    [
      '环境法', '环境资源', '生态环境', '生态文明', '长江保护', '黄河保护', '环境保护',
      '环保', '双碳', '碳排放', '气候变化', '能源法', '自然资源', '矿产资源', '水利', '绿色法治',
    ],
  ],
  [
    '社会法',
    [
      '劳动法', '劳动关系', '新就业形态', '社会保障', '社会法', '工会',
      '未成年人保护', '妇女权益', '老年人权益', '卫生法', '医事法', '医疗法', '教育法', '体育法',
    ],
  ],
  [
    '法理法史',
    [
      '法理', '法史', '法律史', '法律文化', '法治文化', '红色法治', '法哲学',
      '习近平法治思想', '自主法学知识体系', '法学教育', '法治人才', '法学方法论', '法社会学', '中华优秀传统法律文化',
    ],
  ],
];

const STANDARD_DISCIPLINE_SET: ReadonlySet<string> = new Set(STANDARD_LAW_DISCIPLINES);

export function normalizeDisciplineTag(raw: string): StandardLawDiscipline | null {
  const s = String(raw || '').trim();
  if (!s || /^null$/i.test(s)) return null;
  if (STANDARD_DISCIPLINE_SET.has(s)) return s as StandardLawDiscipline;
  if (/宪法|行政法|监察|公法|立法|人权|司法行政/.test(s)) return '宪法行政法';
  if (/民商|民法|商法|公司|破产|合同|物权|侵权|婚姻/.test(s)) return '民商法';
  if (/刑法|刑事|犯罪|监狱/.test(s)) return '刑法';
  if (/诉讼|仲裁|证据|司法|检察|审判|调解|枫桥/.test(s)) return '诉讼法';
  if (/数字|数据|人工智能|AI|科技法|网络|信息法|算法/i.test(s)) return '数字法';
  if (/经济法|金融|财税|税法|竞争|反垄断|法经|营商/.test(s)) return '经济法';
  if (/知识产权|版权|著作权|专利|商标/.test(s)) return '知识产权';
  if (/国际|涉外|海商|海洋|WTO/i.test(s)) return '国际法';
  if (/环境|生态|资源|水利|能源|双碳|长江|黄河/.test(s)) return '环境资源法';
  if (/社会法|劳动|社保|医事|卫生|教育法|体育法|未成年/.test(s)) return '社会法';
  if (/法理|法史|法律史|法哲学|法律文化|法治文化|法学教育|比较法/.test(s)) return '法理法史';
  if (/综合|法学/.test(s)) return '法学综合';
  return null;
}

function containsDisciplineKeyword(haystackLower: string, kw: string): boolean {
  const kwLower = kw.toLowerCase();
  if (/^[a-z]+$/.test(kwLower)) {
    const escaped = kwLower.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    return new RegExp(`(?<![a-z0-9])${escaped}(?![a-z0-9])`).test(haystackLower);
  }
  return haystackLower.includes(kwLower);
}

/**
 * 12 大标准法学学科加权分类与 AI 幻觉纠偏：
 * 标题/主办方命中 +5，正文/要求命中 +1；严防大模型抄模板无脑填「民商法」。
 */
export function classifyLawDisciplines(params: {
  title: string;
  organizer?: string;
  requirements?: string;
  fullText?: string;
  candidateTags?: string[];
  maxTags?: number;
}): StandardLawDiscipline[] {
  const maxTags = params.maxTags ?? 3;
  const headLower = `${params.title || ''}\n${params.organizer || ''}`.toLowerCase();
  const bodyLower = `${params.requirements || ''}\n${params.fullText || ''}`.toLowerCase();

  const scores = new Map<StandardLawDiscipline, number>();
  for (const [discipline, keywords] of DISCIPLINE_RULES) {
    let score = 0;
    for (const kw of keywords) {
      if (containsDisciplineKeyword(headLower, kw)) score += 5;
      else if (containsDisciplineKeyword(bodyLower, kw)) score += 1;
    }
    if (score > 0) scores.set(discipline, score);
  }

  const ranked = [...scores.entries()]
    .sort((a, b) => b[1] - a[1])
    .map(([d]) => d);

  const normalizedCandidates = Array.from(
    new Set(
      (params.candidateTags || [])
        .map((t) => normalizeDisciplineTag(t))
        .filter((t): t is StandardLawDiscipline => t !== null)
    )
  );
  const topScore = ranked.length > 0 ? scores.get(ranked[0]) || 0 : 0;

  if (topScore >= 5) {
    const result: StandardLawDiscipline[] = [];
    for (const d of ranked) {
      const sc = scores.get(d) || 0;
      if (result.length === 0 || sc >= 2) {
        result.push(d);
      }
      if (result.length >= maxTags) break;
    }
    for (const c of normalizedCandidates) {
      if (result.length >= maxTags) break;
      if (c !== '法学综合' && !result.includes(c) && (scores.get(c) || 0) > 0) {
        result.push(c);
      }
    }
    return result.slice(0, maxTags);
  }

  if (ranked.length > 0) return ranked.slice(0, maxTags);

  const safeCandidates = normalizedCandidates.filter((c) => c !== '民商法');
  return safeCandidates.length > 0 ? safeCandidates.slice(0, maxTags) : ['法学综合'];
}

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
  canonical_event?: string;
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
  vision_base_url?: string;
  vision_api_key?: string;
  vision_model?: string;
  audit_cache_file?: string;
  expired_grace_days: number;
  max_items: number;
  queries: CfpQuerySpec[];
}

export type CfpExcludeKind = 'region' | 'discipline' | 'scope' | 'audience' | 'noise' | 'duplicate';

export interface AudienceEvaluation {
  eligible: boolean;
  target_audience: TargetAudience;
  exclude_kind?: CfpExcludeKind;
  exclude_reason?: string;
  matched_evidence?: string;
}

export interface CfpDryRunDroppedSample {
  id: string;
  title: string;
  category: string;
  organizer: string;
  deadline: string | null;
  exclude_kind: CfpExcludeKind;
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
  dropped_by_region: number;
  dropped_by_discipline: number;
  dropped_by_scope: number;
  dropped_by_audience: number;
  dropped_by_noise: number;
  dropped_by_duplicate: number;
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
// 法学征文四重严格过滤引擎：
// 1. 噪声/非征稿过滤（获奖名单、会议新闻综述、期刊目录要目、文艺副刊、SEO 中介页）
// 2. 地域硬约束（仅限中国大陆、香港、澳门发布，严格排除台湾及所有其他国家/地区）
// 3. 纯法学学科硬约束（必须是法学征文，严格排除管理学、经济学、历史学、哲学等泛人文社科）
// 4. 目标受众硬约束（面向在读硕士研究生 / 在校学生 / 不限对象）
// ============================================================================

const NOISE_TITLE_RE =
  /(?:获奖名单|获奖公示|评审结果|入围名单|喜报|优秀论文(?:的)?(?:通报|公示|名单|评选结果)|收稿方向有哪些|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告|论文刊目|杂志介绍|投稿要求[、,，]?论文格式是什么|征文颁奖|专题培训|大讲堂第|要目$|总目录$|文艺副刊|优秀文章分享|研讨会综述|会议综述|在[^，。；\s]{2,14}(?:召开|举办|举行|闭幕|开幕|召開|舉辦|舉行|閉幕|開幕)|承办[^，。；\s]{2,24}(?:学术年会|研讨会|论坛)|^徵稿曆$|打開[｢「]徵稿曆)/;

const NOISE_SEO_DOMAIN_RE =
  /(?:xueshu\.com\.cn|xueshuzixun\.com|istpei\.com|uuqikan\.com|lunwencheng\.com|mlunwen\.com|yueqikan\.com|baike\.baidu\.com|58qikan\.com|fabiao\.com\.cn|qikan\.com\.cn)/i;

const NOISE_CONTENT_RE =
  /(?:非征文通知|本文为新闻报道|该页面为个人简介|未提供会议[、,，]期刊或比赛的具体征文信息|学术讲座[，,]无明确投稿要求|评选出获奖论文|举行了[^。\n]{0,40}征文颁奖|会议为优秀论文作者代表颁奖|在年会征文中获奖|本次会议为研讨会[，,]无明确征文要求|文章来源《[^》]+》\d{4}年第\d+期|注释及参考文献已略|一般项目阶段性成果|征稿体裁为小说[^。\n]{0,15}散文[^。\n]{0,15}诗歌|面向[^。\n]{0,18}相关单位征集[^。\n]{0,18}(?:活动方案|论坛方案)|报送材料为选题汇总表（盖章|申报主体为企业[、,，]机构或法务部门)/;

const NON_CFP_RECAP_REQ_RE =
  /(?:正文未写明具体字数|无明确(?:字数|格式|投稿|征文)|原文未明确提及(?:字数|格式|投稿)|投稿要求未在原文中明确|文章投稿要求未在原文中明确|投稿要求未在摘要中明确说明|可能接受学术论文投稿|设置[^。\n]{0,24}(?:主旨报告|专家论坛|学生论坛|专题交流)[^。\n]{0,24}环节|会议旨在推动[^。\n]{0,40}高质量发展)/;

const CFP_TITLE_SIGNAL_RE = /(?:征文|征稿|约稿|选题|论文大赛|征集|投稿|Call\s+for\s+Papers)/i;

// --- 地域硬约束（仅限中国大陆、中国香港、中国澳门） ---
const ALLOWED_CN_HK_MO_HOST_RE = /\.(?:cn|hk|mo)$/i;

const NON_CN_HK_MO_TLD_RE =
  /\.(?:tw|in|uk|us|au|ca|sg|jp|kr|de|fr|nl|ch|eu|my|nz|ru|za|br|it|es|se|no|fi|dk|be|at|ie|il|ph|vn|th|id|pk|bd|ng|ke|ae|mx|ar|cl|pl|cz|hu|gr|pt|tr|ua|kz|ro|bg|hr|rs|si|sk|lt|lv|ee)$/i;

const OVERSEAS_KNOWN_DOMAIN_RE =
  /(?:researcher\.tw|lawbhoomi\.com|livelaw\.in|barandbench\.com|advocatecouncilofindia\.org|thelawcademy\.in|scconline\.com|lawctopus\.com|legalbites\.in|ejiltalk\.org|opiniojuris\.org|verfassungsblog\.de|iconnectblog\.com|academicpositions\.com|h-net\.org|upenn\.edu|ox\.ac\.uk|cam\.ac\.uk|ucl\.ac\.uk|harvard\.edu|yale\.edu|stanford\.edu|nus\.edu\.sg|smu\.edu\.sg)/i;

const CN_HK_MO_ANCHOR_RE =
  /(?:中国|中華|北京|上海|天津|重庆|河北|山西|辽宁|吉林|黑龙江|江苏|浙江|安徽|福建|江西|山东|河南|湖北|湖南|广东|海南|四川|贵州|云南|陕西|甘肃|青海|内蒙古|广西|西藏|宁夏|新疆|深圳|广州|杭州|南京|武汉|成都|西安|长沙|湘潭|苏州|厦门|大连|青岛|香港|澳門|澳门|粤港澳|大湾区|横琴|法学会|人民法院|人民检察院|司法部|最高法|最高检|全国人大|Hong\s*Kong|HKU|CUHK|CityU|PolyU|HKBU|Macau|Macao|University\s+of\s+Macau|Peking\s+University|Tsinghua|Renmin\s+University|Fudan|Wuhan\s+University|CUPL|ECUPL|SWUPL|ZUEL|NWUPL)/i;

const TAIWAN_PUBLISHER_RE =
  /(?:台湾(?:省|地区)?(?:大学|高校|法学|研讨会|征稿|研討會|徵稿)|台灣|臺灣|臺北|台北(?:大學|大学|市)|臺中|台中(?:市)|臺南|台南(?:市)|高雄(?:市|大學)|新竹|國立(?:臺灣|台灣|政治|成功|中正|清華|陽明交通|中央|中興|中山)大學|東吳大學|輔仁大學|世新大學|銘傳大學|中央研究院|中研院|成大至善|新台幣|NT\$|\bTWD\b)/i;

const OVERSEAS_CURRENCY_RE = /(?:₹|Rs\.\s*\d|\bINR\b|\bUSD\b|\bGBP\b|\bEUR\b|\bAUD\b|\bCAD\b|\bSGD\b|\bJPY\b|\bKRW\b|£\s*\d|€\s*\d)/;

const OVERSEAS_PUBLISHER_RE =
  /(?:\b(?:NLU|DNLU|NLSIU|NALSAR|NUJS|Jabalpur|Delhi|Mumbai|Bengaluru|Kolkata|Advocate\s+Council\s+of\s+India|India|Indian|UCL|Oxford|Cambridge|Harvard|Yale|Stanford|Columbia\s+Law|NYU\s+Law|London|New\s+York|Washington\s+D\.?C\.?|Tokyo|Seoul|Singapore|NUS\s+Law|SMU\s+Law|Melbourne|Sydney|Toronto|Geneva|Leiden|Heidelberg|Munich|Frankfurt|FernUniversit[aä]t|Max\s+Planck|United\s+Kingdom|United\s+States|Germany|France|Japan|Korea|Australia|Canada)\b|印度|新加坡国立大学|伦敦大学学院|牛津大学|剑桥大学|哈佛大学|耶鲁大学|斯坦福大学|东京大学|首尔大学|德国哈根大学|美国法学会|英国法学会|欧洲法学会)/i;

// 即使经国内高校网站转发，只要标题本身明确为境外/台湾高校或协会主办的征文（非中外双边联合论坛），亦按地域排除
const FORWARDED_FOREIGN_TITLE_RE =
  /(?:英国|美国|德国|法国|日本|韩国|印度|新加坡|澳大利亚|加拿大|瑞士|荷兰|意大利|西班牙|俄罗斯|欧洲|北美|台湾|台灣)[^，。；\s]{0,16}(?:大学|大學|学院|學院|法学院|法学会|法學會|研讨会|研討會|年会|年會|论坛|論壇|期刊)/;
const BILATERAL_CN_FOREIGN_RE = /(?:中德|中美|中日|中英|中法|中欧|中俄|中新|中韩|中外|中国[^，。]{0,8}[与和及])/;

const HAS_CJK_RE = /[\u4e00-\u9fff]/;

// --- 纯法学学科硬约束（严格排除管理学、经济学、历史学、哲学等泛人文社科） ---
const STRICT_LAW_SIGNAL_RE =
  /(?:法学|法律|法治|法规|法典|法制|司法|立法|执法|普法|宪法|行政法|民法|商法|民商法|民商事|刑法|刑事|犯罪学|诉讼法|民事诉讼|刑事诉讼|行政诉讼|证据法|仲裁法|仲裁|调解|检察|法院|法官|律师|公证|监狱法|刑罚|反垄断|反不正当竞争|知识产权|版权|著作权|专利法|商标法|数据法|网络法|科技法|环境法|环境资源法|劳动法|税法|财税法|海商法|国际法|国际私法|国际经济法|涉外法治|法理|法史|法哲学|法律文化|纪检监察学|人权|政法|法学院|法学学部|法学会|法律评论|法商研究|枫桥经验|法经|禁毒法|审判|破产法|公司法|合同法|侵权责任|物权|人格权|担保法|婚姻家庭法|证券法|金融法|保险法|海洋法|军事法|卫生法|体育法|教育法|法律硕士|法硕|法律适用|法律服务|法务|\bLaw\b|\bLegal\b|\bJurisprudence\b)/i;

// 标题本身具有明确法学身份（用于保护“经济法学”“法商研究”“法学教育”“法律史”等正牌法学交叉学科）
const TITLE_CORE_LAW_RE =
  /(?:法学|法律|法治|法规|法典|法制|司法|立法|执法|普法|宪法|行政法|民法|商法|民商|刑法|刑事|犯罪|诉讼|证据法|仲裁|检察|法院|法官|律师|监狱法|刑罚|反垄断|知识产权|版权|著作权|专利法|商标法|数据法|网络法|科技法|环境资源法|劳动法|税法|海商法|国际法|涉外法治|法理|法史|政法|法经|禁毒|枫桥经验|法商|审判|破产法|公司法|合同法|侵权|物权|人权|\bLaw\b|\bLegal\b|\bJurisprudence\b)/i;

const PAN_HUMANITIES_TITLE_RE =
  /(?:人文社科|人文社会科学|哲学社会科学|社科综合|社文杯|社科杯|社会科学(?:版|辑刊|论坛|征稿|重点选题|杂志|学报)?|地方志|技术哲学|哲学大会|历史学|中国史|世界史|近代史|现代史|古代史|党史|考古|文博|管理世界|经营与管理|工商管理|企业管理|管理学|管理科学|公共管理|行政管理|财务管理|会计学?|审计学?|经济学|新结构经济学|宏观经济|微观经济|产业经济|农业经济|农业制度|能源金融|气候金融|金融AI|金融学|经济数学|优选法|统筹法|数字出版|新闻传播|国际关系|国际政治|地缘政治|亚太国家与区域|文学|中文系|语言学|翻译学|艺术学|教育学|心理学|社会学|人类学|民族学|图书情报|档案学|人工智能\+产业)/i;

const NON_LAW_ORGANIZER_RE =
  /(?:经济管理学院|管理学院|商学院|光华管理学院|经济学院|金融学院|新结构经济学|历史学院|历史系|文学院|中文系|哲学系|哲学院|新闻学院|传播学院|国际关系学院|南洋研究院|公共管理学院|社会学院|教育学院|心理学院|《管理世界》|经营与管理|地方志工作办公室|地方志学会|社会科学(?:杂志|编辑部|院)|藏学研究中心|科技日报|音像与数字出版协会|优选法统筹法|数智金融联合实验室|国际技术哲学学会|技术哲学)/i;

const LAW_ORGANIZER_RE =
  /(?:法学院|法学学部|法学会|政法|司法|法院|检察|仲裁|法律|法治|版权|律师|监狱|警官学院|公安大学|人权研究中心|法学研究所)/i;

const PAN_HUMANITIES_CONTENT_RE =
  /(?:综合性人文社会科学(?:学术)?期刊|大型综合性社会科学期刊|哲学社会科学综合性期刊|全国中文系研究生|近代史青年学者|经济管理类(?:学术)?期刊|金融AI创新项目|提交项目申报书及证明材料)/;

// --- 开放范围硬约束（排除仅限他校校内、外校转发通知、仅限外省市内部/地方律协内部） ---
const XTU_OR_HUNAN_RE = /(?:湘潭大学|湘大|湖南省法学会|湖南(?:省)?高校)/;

// 某外校转发全国/省级赛事通知（如“郑州大学关于组织参加大学生水利普法创意大赛的通知”）
const OTHER_SCHOOL_FORWARD_RE =
  /^[^，。；\s]{2,14}(?:大学|学院|高校|团委|研究生院|法学院|党委学工部|学生处)关于(?:组织|开展|推荐|做好)[^，。]{0,14}(?:参加|参与|申报|报送)/;

// 明确限本校/全校/本院在校生（非面向全国高校、非湘大本校）
const CAMPUS_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向)(?:本校|全校|我校|本院|我院|全院)(?:全体|全日制)?(?:在读|在校)?(?:学生|研究生|师生|同学|硕士|博士|本科生)|(?:本校|全校|我校|本院|我院)(?:全体|全日制)?(?:在校|在读)(?:学生|研究生|师生|同学)|校内(?:征文|初赛|选拔赛|预赛|评选)|(?:仅限|只面向|限于)(?!全国|各|高校|院校|海内外|国内外)[\u4e00-\u9fff]{2,10}(?:大学|学院)(?:法学院)?(?:全体|全日制)?(?:在读|在校)?(?:学生|研究生|师生|硕士|本科生))/;

const NATIONWIDE_OPEN_SCOPE_RE =
  /(?:面向全国|全国(?:范围|各地|各高校|高校)|海内外|社会各界|公开征稿|不限校内外|各兄弟院校)/;

// 地方律师协会 / 律师专业委员会内部征文（若未与法学会/法学院联办且未明确欢迎高校研究生/学术界，则默认属于本地执业律师专场）
const LOCAL_BAR_ASSOC_RE =
  /(?:(?:省|市|区|县)律师协会|律协|刑诉专委|民商专委|民事专委|刑事专委|行政专委|律师工作委员会)/;

const ACADEMIC_CO_ORG_RE =
  /(?:法学会|法学院|法学学部|政法大学|政法学院|法学研究所|仲裁委员会)/;

const ACADEMIC_OR_STUDENT_WELCOME_RE =
  /(?:高校|法学院校?|研究生|硕士|在校(?:学生|大学生)|理论界|法学学者|科研院所|社会各界|全国法学|高校师生)/;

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
  /(?:(?:仅限|限|只面向|专面向|面向(?:全国(?:各)?(?:高校)?|海内外|高校|各大高校)?|征稿对象[：:]\s*|参会对象[：:]\s*|参赛对象[：:]\s*)(?:在读)?博士(?:研究生|生|候选人|后)(?:[、,，与和及](?:在读)?博士后)?|(?:在读)?博士(?:研究生|生)(?:学术)?(?:论坛|专场|研讨会|年会|征文|工作坊|沙龙))/;

// 2) 仅限高校教师 / 副高以上职称 / 处级以上行政职务
const FACULTY_OR_TITLE_ONLY_RE =
  /(?:(?:须|需|应|要求)?具有(?:副高|高级|正高|副高级|正高级|中级以上)(?:及以上|以上)?(?:专业技术)?职称|(?:副高|高级|正高)(?:及以上|以上)职称|(?:处级|厅级|局级)(?:及以上|以上)(?:行政)?职务|(?:仅限|只面向|限于|仅接受|只接受|面向(?:全国|全省|全校|各)?)(?:高校|法学院校?)?(?:在职)?(?:专任)?教师(?![、,，/与和及]?(?:学生|研究生|硕士))|(?:仅限|限于|仅接受|只接受)(?:具有)?(?:博士学位|副教授|教授|讲师及以上|副高以上|科研人员|教职工))/;

// 3) 仅限实务界（法官 / 检察官 / 律师 / 仲裁员 / 政法干警 / 实务人员）
const PRACTITIONER_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国|全省|全市|全区|系统内?|本市|本省|本院|全体)?)(?:广大)?(?:执业)?(?:律师|法官|检察官|仲裁员|公证员|司法行政(?:人员|干警)|法院干警|检察干警|政法干警|实务(?:界|人员|工作者)|法律实务人员|企业法务|公司法务|合规官)|(?:执业律师|法官|检察官|仲裁员)(?:专场|征文活动|实务论坛|论文评选)|要求具有丰富的?(?:仲裁|审判|检察|律师|执业|实务)[^。\n]{0,12}经验)/;

// 4) 仅限本科生专场（未包含研究生/硕博/本硕博）
const UNDERGRAD_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国(?:各)?(?:高校)?|全省|全校|高校|各高校|本院)?)(?:在校)?本科生(?![、,，/与和及]?(?:硕士|研究生|硕博))|本科生(?:专场|学术论坛|征文|论文大赛|学术年会|研讨会))/;

export function normalizeTargetAudience(raw: unknown): TargetAudience | null {
  const s = String(raw || '').trim();
  if (VALID_TARGET_AUDIENCES.has(s)) return s as TargetAudience;
  if (/研究生|硕士|硕博/.test(s)) return '研究生可投';
  if (/在校生|在校学生|大学生/.test(s)) return '在校学生';
  if (/不限|全社会|开放/.test(s)) return '不限对象';
  if (/待确认|未知/.test(s)) return '待确认';
  return null;
}

function extractHostname(rawUrl: string): string {
  try {
    return new URL(rawUrl.trim()).hostname.toLowerCase();
  } catch {
    return '';
  }
}

/**
 * 四重严格过滤（噪声 + 仅限中国大陆/香港/澳门地域 + 必须纯法学学科 + 目标受众），并输出标准化 target_audience 标签。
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
  const hostname = extractHostname(sourceUrl);
  const titleAndOrg = [title, organizer].filter(Boolean).join('\n');
  const combined = [title, organizer, requirements, fullText].filter(Boolean).join('\n');

  // 1. 地域硬约束优先检查：仅限中国大陆、中国香港、中国澳门发布，严格排除台湾及所有其他国家/地区
  const isAllowedRegionalDomain = ALLOWED_CN_HK_MO_HOST_RE.test(hostname);
  const hasCnHkMoAnchor = isAllowedRegionalDomain || CN_HK_MO_ANCHOR_RE.test(titleAndOrg);

  const nonAllowedTldHit = hostname.match(NON_CN_HK_MO_TLD_RE);
  if (nonAllowedTldHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '非中国大陆及港澳地区站点发布（境外/台湾域名）',
      matched_evidence: hostname,
    };
  }
  const overseasDomainHit = sourceUrl.match(OVERSEAS_KNOWN_DOMAIN_RE);
  if (overseasDomainHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '境外或台湾地区征文网站发布',
      matched_evidence: overseasDomainHit[0],
    };
  }
  const taiwanHit = combined.match(TAIWAN_PUBLISHER_RE);
  if (taiwanHit && !isAllowedRegionalDomain) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '非中国大陆及港澳地区（台湾地区发布）',
      matched_evidence: taiwanHit[0],
    };
  }
  const overseasCurrencyHit = combined.match(OVERSEAS_CURRENCY_RE);
  if (overseasCurrencyHit && !hasCnHkMoAnchor) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '非中国大陆及港澳地区（境外币种/境外机构发布）',
      matched_evidence: overseasCurrencyHit[0],
    };
  }
  // 标题完全不含中文且缺乏中国大陆/香港/澳门域名或机构锚点 -> 境外英文征文直接剔除
  if (!HAS_CJK_RE.test(title) && !hasCnHkMoAnchor) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '境外外文征文（非中国大陆/香港/澳门机构发布）',
      matched_evidence: title.slice(0, 60),
    };
  }
  const forwardedForeignHit = title.match(FORWARDED_FOREIGN_TITLE_RE);
  if (forwardedForeignHit && !BILATERAL_CN_FOREIGN_RE.test(title)) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '境外/台湾高校或机构发布的征文（国内网站转发）',
      matched_evidence: forwardedForeignHit[0],
    };
  }
  const overseasOrgHit = titleAndOrg.match(OVERSEAS_PUBLISHER_RE);
  if (overseasOrgHit && !hasCnHkMoAnchor) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'region',
      exclude_reason: '境外高校或国际组织独立发布（非中国大陆/港澳主办）',
      matched_evidence: overseasOrgHit[0],
    };
  }

  // 2. 明显非学术征文噪声（获奖喜报、会议新闻综述、期刊要目、文艺副刊、SEO 中介页等）
  const noiseTitleHit = title.match(NOISE_TITLE_RE);
  if (noiseTitleHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '非正在征稿的学术征文（获奖/会议新闻/要目/文艺副刊）',
      matched_evidence: noiseTitleHit[0],
    };
  }
  const noiseDomainHit = sourceUrl.match(NOISE_SEO_DOMAIN_RE);
  if (noiseDomainHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '第三方期刊导航/中介或百科页面而非征稿启事',
      matched_evidence: noiseDomainHit[0],
    };
  }
  const noiseContentHit = combined.match(NOISE_CONTENT_RE);
  if (noiseContentHit) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '非个人学术论文征文（新闻/颁奖/企业案例/机构方案或非法律文学稿）',
      matched_evidence: noiseContentHit[0],
    };
  }
  const hasCleanEmail = Boolean(
    params.email && /[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/.test(params.email)
  );
  if (
    !params.deadline &&
    !hasCleanEmail &&
    NON_CFP_RECAP_REQ_RE.test(requirements)
  ) {
    const recapHit = requirements.match(NON_CFP_RECAP_REQ_RE);
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'noise',
      exclude_reason: '会议新闻回顾或已发表文章（无截稿日与投稿方式）',
      matched_evidence: recapHit?.[0] || '无明确投稿要求',
    };
  }

  // 2. 纯法学学科硬约束：必须是法学征文，严格排除管理学、经济学、历史学、哲学等泛人文社科
  const titleHasCoreLaw = TITLE_CORE_LAW_RE.test(title);
  const orgIsLaw = LAW_ORGANIZER_RE.test(organizer);

  // 2a. 明确自标为“人文社科 / 综合性人文社会科学期刊 / 经管史哲”且标题本身不是法学专场
  const panContentHit = combined.match(PAN_HUMANITIES_CONTENT_RE);
  if (panContentHit && !titleHasCoreLaw) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'discipline',
      exclude_reason: '泛人文社科或非纯法学综合类征文/期刊',
      matched_evidence: panContentHit[0],
    };
  }
  const panTitleHit = title.match(PAN_HUMANITIES_TITLE_RE);
  if (panTitleHit && !titleHasCoreLaw) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'discipline',
      exclude_reason: '非纯法学征文（管理学/经济学/历史学/哲学等泛人文社科）',
      matched_evidence: panTitleHit[0],
    };
  }
  // 2b. 主办方明确是经管/历史/哲学/国关/出版/综合性社科机构且无法学院/法学会联合主办，标题又无明确法学词
  const nonLawOrgHit = organizer.match(NON_LAW_ORGANIZER_RE);
  if (nonLawOrgHit && !orgIsLaw && !titleHasCoreLaw) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'discipline',
      exclude_reason: '主办方为非纯法学院系/机构（管理/经济/历史/国关/泛社科）',
      matched_evidence: nonLawOrgHit[0],
    };
  }
  // 2c. 正向必含法学信号：标题、主办方与征稿要求均缺少任何明确法学/法律词汇 -> 剔除
  const lawSignalScope = [title, organizer, requirements].filter(Boolean).join('\n');
  if (!STRICT_LAW_SIGNAL_RE.test(lawSignalScope)) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'discipline',
      exclude_reason: '缺少明确法学/法律学科要素（非纯法学征文）',
      matched_evidence: title.slice(0, 40),
    };
  }

  // 2.5 开放范围硬约束：排除外校校内封闭征文、外校转发通知、以及未面向高校的地方律协内部专场
  const isXtuOrHunan = XTU_OR_HUNAN_RE.test(combined);
  const isNationwideOpen = NATIONWIDE_OPEN_SCOPE_RE.test(combined);

  if (!isXtuOrHunan) {
    const otherSchoolForwardHit = title.match(OTHER_SCHOOL_FORWARD_RE);
    if (otherSchoolForwardHit) {
      return {
        eligible: false,
        target_audience: '待确认',
        exclude_kind: 'scope',
        exclude_reason: '外校校内转发通知（应保留主办方原版，排除他校校内通道）',
        matched_evidence: otherSchoolForwardHit[0],
      };
    }
    const campusOnlyHit = combined.match(CAMPUS_ONLY_RE);
    if (campusOnlyHit && !isNationwideOpen) {
      return {
        eligible: false,
        target_audience: '待确认',
        exclude_kind: 'scope',
        exclude_reason: '仅限他校校内师生参加（非面向全国高校开放）',
        matched_evidence: campusOnlyHit[0],
      };
    }
  }

  const localBarHit = titleAndOrg.match(LOCAL_BAR_ASSOC_RE);
  if (localBarHit && !ACADEMIC_CO_ORG_RE.test(organizer) && !ACADEMIC_OR_STUDENT_WELCOME_RE.test(combined)) {
    return {
      eligible: false,
      target_audience: '待确认',
      exclude_kind: 'audience',
      exclude_reason: '地方律师协会/律师专委会内部征文（面向执业律师，未向高校研究生开放）',
      matched_evidence: localBarHit[0],
    };
  }

  // 3. 最高优先级受众硬排除：正文明确声明“不接受/不含硕士或研究生投稿”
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

  // 4. 四类目标受众硬排除检查（当文本未同时包含硕士/研究生/全社会开放信号时剔除）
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

  // 5. 正向受众标签归类（未写明限制默认归为“待确认”并保留，防止误杀）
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

/**
 * 剥离公文包装壳（「关于开展/举办/组织参加…的通知/启事/活动」），提取核心征文事件指纹，用于跨来源语义去重。
 */
export function extractCanonicalEventKey(title: string, canonicalEvent?: string): string {
  let s = (canonicalEvent && canonicalEvent.trim().length >= 5 ? canonicalEvent : title).trim();
  s = s
    .replace(/\s*[（(]\d{4}-\d{2}(?:-\d{2})?[）)]?$/g, '')
    .replace(/^(?:转发|转|通知|公告|重磅|倒计时\d+天|【[^】]{1,14}】)\s*[:：\-—]?\s*/g, '')
    .replace(/^[^，。]{0,24}?关于(?:开展|举办|召开|组织参加|组织开展|征集|公开征集|启动)\s*/g, '')
    .replace(/(?:的?(?:征文|征稿|投稿)?(?:预通知|活动通知|征集通知|通知|启事|公告|指南|征文活动|活动))+$/g, '')
    .replace(/(?:征文|征稿|投稿)$/g, '')
    .replace(/[【】\[\]（）()《》“”"'·\s,，.。:：\-—]/g, '')
    .toLowerCase();
  return s || normalizeTitleKey(title);
}

const ORG_ALIAS_MAP: Array<[RegExp, string]> = [
  [/武汉仲裁委员会|武汉国际仲裁中心|武仲/g, '武汉仲裁委员会'],
  [/北京仲裁委员会|北仲/g, '北京仲裁委员会'],
  [/中国国际经济贸易仲裁委员会|贸仲/g, '中国国际经济贸易仲裁委员会'],
  [/上海仲裁委员会|上仲/g, '上海仲裁委员会'],
  [/广州仲裁委员会|广仲/g, '广州仲裁委员会'],
  [/深圳国际仲裁院|深国仲/g, '深圳国际仲裁院'],
];

export function normalizeOrganizerCore(organizer: string, title = ''): string[] {
  let merged = `${organizer || ''} ${title || ''}`
    .replace(/（/g, '(')
    .replace(/）/g, ')')
    .replace(/\([^)]*\)/g, ' ');
  for (const [re, canonical] of ORG_ALIAS_MAP) {
    merged = merged.replace(re, ` ${canonical} `);
  }
  const tokens = (organizer || '')
    .replace(/（/g, '(')
    .replace(/）/g, ')')
    .replace(/\([^)]*\)/g, '')
    .split(/[、,，/；;\s]+/)
    .map((t) =>
      t
        .replace(/(?:指导|主办|承办|协办|编辑部|编委会)$/g, '')
        .trim()
        .toLowerCase()
    )
    .filter((t) => t.length >= 3);

  const canonicalHits: string[] = [];
  for (const [, canonical] of ORG_ALIAS_MAP) {
    if (merged.includes(canonical)) canonicalHits.push(canonical.toLowerCase());
  }
  return Array.from(new Set([...canonicalHits, ...tokens]));
}

export function bigramJaccard(a: string, b: string): number {
  if (!a || !b) return 0;
  if (a === b) return 1;
  if (a.length < 2 || b.length < 2) return 0;
  const setA = new Set<string>();
  const setB = new Set<string>();
  for (let i = 0; i < a.length - 1; i++) setA.add(a.slice(i, i + 2));
  for (let i = 0; i < b.length - 1; i++) setB.add(b.slice(i, i + 2));
  let inter = 0;
  for (const g of setA) {
    if (setB.has(g)) inter++;
  }
  const union = setA.size + setB.size - inter;
  return union === 0 ? 0 : inter / union;
}

export function areDuplicateCfps(a: CfpItem, b: CfpItem): string | null {
  const urlA = normalizeUrl(a.source_url);
  const urlB = normalizeUrl(b.source_url);
  if (urlA && urlB && urlA === urlB) return '相同原文链接';

  const keyA = extractCanonicalEventKey(a.title, a.canonical_event);
  const keyB = extractCanonicalEventKey(b.title, b.canonical_event);
  if (keyA && keyB) {
    if (keyA === keyB) return `相同核心活动名「${keyA.slice(0, 18)}」`;
    const shorter = keyA.length <= keyB.length ? keyA : keyB;
    const longer = keyA.length <= keyB.length ? keyB : keyA;
    if (shorter.length >= 8 && longer.includes(shorter)) {
      return `同活动转发/变体标题「${shorter.slice(0, 18)}」`;
    }
    if (shorter.length >= 8 && bigramJaccard(keyA, keyB) >= 0.66) {
      return `高相似征文标题（重复收录）`;
    }
  }

  const emailA = (a.email || '').trim().toLowerCase();
  const emailB = (b.email || '').trim().toLowerCase();
  if (emailA && emailB && emailA === emailB) {
    if (!a.deadline || !b.deadline || a.deadline === b.deadline) {
      return `相同投稿邮箱 ${emailA}`;
    }
  }

  if (a.deadline && b.deadline && a.deadline === b.deadline) {
    const orgsA = normalizeOrganizerCore(a.organizer, a.title);
    const orgsB = normalizeOrganizerCore(b.organizer, b.title);
    const sharedOrg = orgsA.find((o) => orgsB.includes(o));
    if (sharedOrg) {
      return `同主办方(${sharedOrg})且同截稿日(${a.deadline})`;
    }
  }

  return null;
}

const OFFICIAL_DOMAIN_RE = /\.(?:gov\.cn|edu\.cn|org\.cn|ac\.cn|edu\.hk|edu\.mo)$|chinalaw\.org\.cn|whac\.org\.cn/i;
const NEWS_PORTAL_DOMAIN_RE = /(?:sohu\.com|sina\.com|sina\.cn|toutiao\.com|163\.com|qq\.com|cjn\.cn|chinanews\.com\.cn)/i;

export function cfpQualityScore(item: CfpItem): number {
  let score = 0;
  const host = extractHostname(item.source_url);
  if (OFFICIAL_DOMAIN_RE.test(host)) score += 30;
  else if (!NEWS_PORTAL_DOMAIN_RE.test(host) && host) score += 10;
  if (item.deadline && /^\d{4}-\d{2}-\d{2}$/.test(item.deadline)) score += 20;
  if (item.email && item.email !== 'null') score += 15;
  if (item.target_audience && item.target_audience !== '待确认') score += 12;
  if ((item.organizer || '').trim().length >= 4) score += 8;
  if ((item.requirements || '').trim().length >= 40) score += 6;
  if (!/^关于(?:开展|组织)/.test(item.title)) score += 4;
  return score;
}

export function sanitizeEmail(raw: unknown): string {
  const s = String(raw || '').trim();
  if (!s || /^null$/i.test(s)) return '';
  const m = s.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/);
  return m ? m[0] : '';
}

function mergeDuplicatePair(winner: CfpItem, loser: CfpItem): CfpItem {
  return {
    ...winner,
    organizer: winner.organizer || loser.organizer,
    deadline: winner.deadline || loser.deadline,
    email: sanitizeEmail(winner.email) || sanitizeEmail(loser.email),
    requirements:
      (winner.requirements || '').length >= (loser.requirements || '').length
        ? winner.requirements
        : loser.requirements,
    target_audience:
      winner.target_audience && winner.target_audience !== '待确认'
        ? winner.target_audience
        : loser.target_audience || winner.target_audience,
    canonical_event: winner.canonical_event || loser.canonical_event,
  };
}

/**
 * 跨源语义去重：按质量优先级保留主办方官网原版，丢弃外校转发/媒体转述/标题变体重复项，并补全缺失字段。
 */
export function dedupeCfpItems(items: CfpItem[]): {
  kept: CfpItem[];
  duplicates: Array<{ dropped: CfpItem; reason: string }>;
} {
  const ranked = [...items].sort((a, b) => cfpQualityScore(b) - cfpQualityScore(a));
  const kept: CfpItem[] = [];
  const duplicates: Array<{ dropped: CfpItem; reason: string }> = [];

  for (const item of ranked) {
    let matchedIdx = -1;
    let matchedReason = '';
    for (let i = 0; i < kept.length; i++) {
      const reason = areDuplicateCfps(kept[i], item);
      if (reason) {
        matchedIdx = i;
        matchedReason = reason;
        break;
      }
    }
    if (matchedIdx >= 0) {
      kept[matchedIdx] = mergeDuplicatePair(kept[matchedIdx], item);
      duplicates.push({ dropped: item, reason: matchedReason });
    } else {
      kept.push(item);
    }
  }
  return { kept, duplicates };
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
 * 增量合并 + 四重硬约束复检 + 跨源语义去重 + 过期清理
 */
export function mergeAndPruneCfps(
  existing: CfpItem[],
  incoming: CfpItem[],
  todayIso: string,
  graceDays = 7,
  maxItems = 200
): CfpItem[] {
  const eligible: CfpItem[] = [];

  for (const item of [...incoming, ...existing]) {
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

    eligible.push({
      ...item,
      discipline_tags: classifyLawDisciplines({
        title: item.title,
        organizer: item.organizer,
        requirements: item.requirements,
        candidateTags: item.discipline_tags,
      }),
      email: sanitizeEmail(item.email),
      target_audience: evalRes.target_audience,
    });
  }

  const { kept } = dedupeCfpItems(eligible);

  return kept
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

const BAD_CFP_IMG_RE =
  /(?:\/tpl\/|\/template\/|logo|icon|banner|nav|head|footer|bg|btn|arrow|close|share|weixin|qrcode|fileTypeImages|spacer|avatar)/i;

interface FetchedDetail {
  text: string;
  imageUrls: string[];
}

async function fetchDetailWithImages(url: string, maxChars: number): Promise<FetchedDetail> {
  try {
    const res = await fetch(url, {
      headers: {
        'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
      },
      signal: AbortSignal.timeout(10000),
    });
    if (!res.ok) return { text: '', imageUrls: [] };
    const html = await res.text();
    const $ = cheerio.load(html);
    const $scope = $('#js_content, .v_news_content, #vsb_content, .wp_articlecontent, article, main').first();
    const $root = $scope.length > 0 ? $scope : $('body');
    $root.find('script, style, nav, footer, header, iframe').remove();

    const imageUrls: string[] = [];
    $root.find('img').each((_, img) => {
      if (imageUrls.length >= 2) return;
      const rawSrc = (
        $(img).attr('orisrc') ||
        $(img).attr('data-src') ||
        $(img).attr('src') ||
        ''
      ).trim();
      if (!rawSrc || rawSrc.startsWith('data:') || /\.(?:svg|gif)(?:\?|$)/i.test(rawSrc) || BAD_CFP_IMG_RE.test(rawSrc)) {
        return;
      }
      try {
        const abs = new URL(rawSrc, url).toString();
        if (!imageUrls.includes(abs)) imageUrls.push(abs);
      } catch {
        // ignore invalid image URL
      }
    });

    const text = $root.text().replace(/\s+/g, ' ').trim().slice(0, maxChars);
    return { text, imageUrls };
  } catch {
    return { text: '', imageUrls: [] };
  }
}

/**
 * 调用免费视觉大模型（默认智谱 glm-4v-flash）识别征文海报/长图中的参与对象、开放范围、截稿日期与投稿邮箱。
 */
async function extractCfpPosterTextWithVision(
  imageUrls: string[],
  pageUrl: string,
  config: CfpPipelineConfig
): Promise<string> {
  const visionKey = (config.vision_api_key || config.llm_api_key || '').trim();
  if (!visionKey || imageUrls.length === 0) return '';
  const visionBase = (config.vision_base_url || config.llm_base_url || 'https://open.bigmodel.cn/api/paas/v4').replace(/\/+$/, '');
  const visionModel = (config.vision_model || 'glm-4v-flash').trim();
  const excerpts: string[] = [];

  for (const imgUrl of imageUrls.slice(0, 2)) {
    try {
      const origin = new URL(pageUrl).origin;
      const imgRes = await fetch(imgUrl, {
        headers: {
          'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
          Referer: `${origin}/`,
        },
        signal: AbortSignal.timeout(12000),
      });
      if (!imgRes.ok) continue;
      const contentType = (imgRes.headers.get('content-type') || 'image/jpeg').split(';')[0].trim();
      if (!contentType.startsWith('image/')) continue;
      const buf = Buffer.from(await imgRes.arrayBuffer());
      // 跳过过小的装饰图标（<12KB）或超大图片（>6MB）
      if (buf.byteLength < 12 * 1024 || buf.byteLength > 6 * 1024 * 1024) continue;

      const dataUri = `data:${contentType};base64,${buf.toString('base64')}`;
      const vRes = await fetch(`${visionBase}/chat/completions`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${visionKey}`,
        },
        body: JSON.stringify({
          model: visionModel,
          temperature: 0.1,
          messages: [
            {
              role: 'user',
              content: [
                {
                  type: 'text',
                  text: '请忠实提取这张法学征文通知图片中的关键文字，重点逐字保留：1) 征文标题与主办方；2) 参与对象/征稿对象/开放范围（明确说明是全国高校、本校校内、律师实务还是不限身份）；3) 截稿日期；4) 投稿邮箱与字数格式要求。若图片不是征文通知正文（如风景图/会议合影/二维码），直接回复“无征文正文”。',
                },
                { type: 'image_url', image_url: { url: dataUri } },
              ],
            },
          ],
        }),
        signal: AbortSignal.timeout(35000),
      });
      if (!vRes.ok) continue;
      const vJson = (await vRes.json()) as { choices?: Array<{ message?: { content?: string } }> };
      const ocr = (vJson.choices?.[0]?.message?.content || '').trim();
      if (ocr && !ocr.includes('无征文正文') && ocr.length >= 20) {
        excerpts.push(ocr.slice(0, 1400));
      }
    } catch {
      // ignore single poster vision failure
    }
  }
  return excerpts.join('\n');
}

interface CfpAuditCacheEntry {
  schema_version: number;
  audited_at: string;
  valid: boolean;
  reject_kind?: string;
  reject_reason?: string;
  item?: CfpItem;
}

const CFP_AUDIT_CACHE_VERSION = 2;

function loadAuditCache(cacheFile?: string): Record<string, CfpAuditCacheEntry> {
  if (!cacheFile || !existsSync(cacheFile)) return {};
  try {
    return JSON.parse(readFileSync(cacheFile, 'utf-8')) as Record<string, CfpAuditCacheEntry>;
  } catch {
    return {};
  }
}

function saveAuditCache(cacheFile: string | undefined, cache: Record<string, CfpAuditCacheEntry>): void {
  if (!cacheFile) return;
  try {
    mkdirSync(dirname(cacheFile), { recursive: true });
    writeFileSync(cacheFile, JSON.stringify(cache, null, 2) + '\n', 'utf-8');
  } catch {
    // ignore cache write error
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
    discipline_tags: classifyLawDisciplines({
      title: hit.title,
      organizer: hit.site || '',
      requirements: hit.snippet,
      fullText: detailText,
      candidateTags: hit.defaultTags,
    }),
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
): Promise<{ item: CfpItem | null; rejectKind?: string; rejectReason?: string }> {
  // 先跑一次零耗时规则前置过滤，命中明确排除受众、地域、非纯法学、校内限投或噪声直接跳过 LLM 调用省额度
  const preCheck = evaluateCfpAudience({
    title: hit.title,
    organizer: hit.site,
    requirements: hit.snippet,
    fullText: detailText,
    sourceUrl: hit.url,
  });
  if (!preCheck.eligible) {
    return { item: null, rejectKind: preCheck.exclude_kind, rejectReason: preCheck.exclude_reason };
  }

  const effectiveLlmKey = (config.llm_api_key || config.vision_api_key || '').trim();
  if (!effectiveLlmKey) {
    return { item: fallbackExtractCfp(hit, detailText) };
  }

  const prompt = [
    '你是极其严格的法学学术征文准入裁判（唯一服务对象：中国湖南【湘潭大学】在读法学硕士研究生）。',
    '请仔细阅读完整正文（含海报识图文字），严格核查以下【6 项刚性条件】，只要命中任意 1 项不符必须输出 valid=false：',
    '1. 正在征稿(is_active_cfp)：必须是正在公开征集学术论文的征文/征稿/比赛通知；凡已召开会议新闻/综述、获奖公示、期刊要目、文艺副刊、讲座通知、SEO中介页、企业案例申报，一律 false；',
    '2. 地域合规(region_allowed)：主办方必须位于【中国大陆、中国香港或中国澳门】；凡台湾地区、海外高校/国际组织独立发布（即使由国内高校网站转发，如英国/美国/印度/新加坡大学征稿），一律 false；',
    '3. 纯法学学科(is_pure_law)：必须是专门的法学/法律/法治/部门法征文；凡管理学、经济学、金融学、历史学、地方志、哲学、国际关系、新闻出版、社会学以及“人文社科/综合性社会科学”期刊或比赛，一律 false；',
    '4. 开放范围(open_scope)：判断【湘潭大学】学生是否具备投稿资格——如果仅限外校本校师生（如“面向全校学生”“我校在校生”“XX大学关于组织参加…的通知”）、或仅限外省市本地内部单位/会员，必须判 open_scope="仅限外校校内" 或 "仅限外省市内部" 且 valid=false；',
    '5. 身份准入(xtu_master_eligible)：湘潭大学在读法学硕士研究生能否直接作为独立作者或第一作者投稿——凡地方律师协会面向执业律师、仅限法院/检察院干警、仅限博士生/博士后、仅限高校教师/副高以上职称、仅限本科生专场的，一律 false；若面向全国研究生/硕博/高校在校生/全社会理论与实务界，或正文未写明身份限制（避免误杀），则 true；',
    '6. 规范事件名(canonical_event)：去掉“关于开展/举办/转发/通知/预通知”等公文外壳后提炼出最简洁的核心活动名（如“第十五届全国大学生版权征文活动”），用于合并跨网站重复征文。',
    '只输出一个合法 JSON 对象，禁止任何 Markdown 解释：',
    '{"valid":true,"reject_kind":"none|region|discipline|scope|audience|noise","reject_reason":"","is_active_cfp":true,"region_allowed":true,"is_pure_law":true,"open_scope":"全国开放|湖南或湘大可投|仅限外校校内|仅限外省市内部|待确认","xtu_master_eligible":true,"eligibility_evidence":"原文中关于参与对象或开放范围的原话摘录(50字内)","canonical_event":"","title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或 null","email":"","requirements":"简要字数/格式/参与对象要求（100字内）","target_audience":"研究生可投|在校学生|不限对象|待确认"}',
    '学科标签 discipline_tags 必须根据原文从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中如实选 1~3 个（无法细分填["法学综合"]，严禁一律填民商法！）。',
    '强制要求：截稿日期若原文未明确写明必须填 null，邮箱未写明填空串，严禁编造！正文未写明身份限制时 target_audience 填 "待确认"。',
    `标题：${hit.title}`,
    `链接：${hit.url}`,
    `来源站点：${hit.site || '未知'}`,
    `默认分类：${hit.category}，参考标签：${hit.defaultTags.join('、')}`,
    `摘要：${hit.snippet}`,
    `完整正文与海报识图：${detailText || '(未能抓到正文，仅参考标题与摘要)'}`,
  ].join('\n');

  try {
    const res = await fetch(`${config.llm_base_url.replace(/\/+$/, '')}/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${effectiveLlmKey}`,
      },
      body: JSON.stringify({
        model: config.llm_model,
        temperature: 0.1,
        messages: [{ role: 'user', content: prompt }],
      }),
      signal: AbortSignal.timeout(30000),
    });
    if (!res.ok) return { item: fallbackExtractCfp(hit, detailText) };

    const json = (await res.json()) as { choices?: Array<{ message?: { content?: string } }> };
    const text = json.choices?.[0]?.message?.content || '';
    const s = text.indexOf('{');
    const e = text.lastIndexOf('}');
    if (s === -1 || e <= s) return { item: fallbackExtractCfp(hit, detailText) };
    const parsed = JSON.parse(text.slice(s, e + 1)) as Record<string, unknown>;

    const openScope = String(parsed.open_scope || '').trim();
    const rejectedByStructuredGates =
      !parsed.valid ||
      parsed.is_active_cfp === false ||
      parsed.region_allowed === false ||
      parsed.is_pure_law === false ||
      parsed.xtu_master_eligible === false ||
      openScope === '仅限外校校内' ||
      openScope === '仅限外省市内部';
    if (rejectedByStructuredGates) {
      return {
        item: null,
        rejectKind: String(parsed.reject_kind || (openScope.startsWith('仅限') ? 'scope' : 'audience')),
        rejectReason: String(parsed.reject_reason || parsed.eligibility_evidence || 'AI 六维准入裁判判定不符合湘大法学硕士投稿条件'),
      };
    }

    const cleanTitle = String(parsed.title || hit.title).trim();
    const cleanRequirements = String(parsed.requirements || '').trim();
    const cleanEmail = sanitizeEmail(parsed.email);
    const canonicalEvent = String(parsed.canonical_event || '').trim();
    const evidence = String(parsed.eligibility_evidence || '').trim();

    // 二次确定性规则复核（纳入 AI 摘录的 eligibility_evidence），防止大模型漏判硬约束
    const postCheck = evaluateCfpAudience({
      title: cleanTitle,
      organizer: String(parsed.organizer || '').trim(),
      requirements: [cleanRequirements, evidence].filter(Boolean).join(' '),
      fullText: detailText,
      sourceUrl: hit.url,
      deadline: /^\d{4}-\d{2}-\d{2}$/.test(String(parsed.deadline || '').trim())
        ? String(parsed.deadline).trim()
        : null,
      email: cleanEmail === 'null' ? '' : cleanEmail,
      llmAudience: String(parsed.target_audience || ''),
    });
    if (!postCheck.eligible) {
      return { item: null, rejectKind: postCheck.exclude_kind, rejectReason: postCheck.exclude_reason };
    }

    const cat = String(parsed.category || hit.category);
    const category: CfpItem['category'] =
      cat === '期刊' || cat === '比赛' || cat === '会议' ? cat : hit.category;
    const rawDeadline = parsed.deadline ? String(parsed.deadline).trim() : '';
    const deadline = /^\d{4}-\d{2}-\d{2}$/.test(rawDeadline) ? rawDeadline : null;
    const rawLlmTags = Array.isArray(parsed.discipline_tags)
      ? parsed.discipline_tags.map(String).filter(Boolean)
      : [];
    const verifiedTags = classifyLawDisciplines({
      title: cleanTitle,
      organizer: String(parsed.organizer || '').trim(),
      requirements: cleanRequirements,
      fullText: detailText,
      candidateTags: rawLlmTags,
    });

    return {
      item: {
        id: makeCfpId(hit.url, cleanTitle),
        title: cleanTitle,
        category,
        organizer: String(parsed.organizer || '').trim(),
        discipline_tags: verifiedTags,
        deadline,
        email: cleanEmail === 'null' ? '' : cleanEmail,
        requirements: cleanRequirements,
        source_url: hit.url,
        publish_date: hit.publishDate || beijingNowIso().slice(0, 10),
        target_audience: postCheck.target_audience,
        ...(canonicalEvent ? { canonical_event: canonicalEvent } : {}),
      },
    };
  } catch {
    return { item: fallbackExtractCfp(hit, detailText) };
  }
}

/**
 * 干跑审计模式：不覆盖磁盘文件，对比过滤（含语义去重）前后的数量变化、受众分布以及逐条剔除样本
 */
export function auditCfpItemsDryRun(
  items: CfpItem[],
  queryCount: number,
  mode: 'offline_audit' | 'live_yuanbao_dry_run' = 'offline_audit'
): CfpDryRunReport {
  const passedRule: CfpItem[] = [];
  const dropped: CfpDryRunDroppedSample[] = [];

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
      passedRule.push({
        ...item,
        discipline_tags: classifyLawDisciplines({
          title: item.title,
          organizer: item.organizer,
          requirements: item.requirements,
          candidateTags: item.discipline_tags,
        }),
        email: sanitizeEmail(item.email),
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

  const { kept, duplicates } = dedupeCfpItems(passedRule);
  for (const dup of duplicates) {
    dropped.push({
      id: dup.dropped.id,
      title: dup.dropped.title,
      category: dup.dropped.category,
      organizer: dup.dropped.organizer,
      deadline: dup.dropped.deadline,
      exclude_kind: 'duplicate',
      exclude_reason: '跨源语义去重（已保留信息更完整的官方原版）',
      matched_evidence: dup.reason,
      source_url: dup.dropped.source_url,
    });
  }

  const breakdown: Record<TargetAudience, number> = {
    研究生可投: 0,
    在校学生: 0,
    不限对象: 0,
    待确认: 0,
  };
  for (const item of kept) {
    breakdown[item.target_audience || '待确认']++;
  }

  return {
    mode,
    query_count: queryCount,
    before_count: items.length,
    after_count: kept.length,
    dropped_total: dropped.length,
    dropped_by_region: dropped.filter((d) => d.exclude_kind === 'region').length,
    dropped_by_discipline: dropped.filter((d) => d.exclude_kind === 'discipline').length,
    dropped_by_scope: dropped.filter((d) => d.exclude_kind === 'scope').length,
    dropped_by_audience: dropped.filter((d) => d.exclude_kind === 'audience').length,
    dropped_by_noise: dropped.filter((d) => d.exclude_kind === 'noise').length,
    dropped_by_duplicate: dropped.filter((d) => d.exclude_kind === 'duplicate').length,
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

  const auditCache = loadAuditCache(config.audit_cache_file);
  const existingUrls = new Set(existing.items.map((item) => normalizeUrl(item.source_url)));
  const newHits = [...hitsByUrl.values()].filter((hit) => {
    const uKey = normalizeUrl(hit.url);
    if (existingUrls.has(uKey)) return false;
    const cached = auditCache[uKey];
    if (cached && cached.schema_version === CFP_AUDIT_CACHE_VERSION && !cached.valid) {
      return false;
    }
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
  let visionCalls = 0;
  const maxVisionCallsPerRun = 12;

  async function worker(): Promise<void> {
    while (cursor < newHits.length) {
      const hit = newHits[cursor++];
      const uKey = normalizeUrl(hit.url);
      const cached = auditCache[uKey];
      if (cached && cached.schema_version === CFP_AUDIT_CACHE_VERSION && cached.valid && cached.item) {
        incoming.push(cached.item);
        continue;
      }

      // 优先融合元宝返回正文与原网页抓取（同时抽取海报/长图链接，解决“资格藏在图里”的痛点）
      let detailText = hit.content.slice(0, config.fetch_detail_max_chars);
      let imageUrls: string[] = [];
      if (detailText.length < 400) {
        const fetched = await fetchDetailWithImages(hit.url, config.fetch_detail_max_chars);
        if (fetched.text.length > detailText.length) {
          detailText = fetched.text;
        }
        imageUrls = fetched.imageUrls;
      }

      // 若文字正文偏短或未见截稿/对象说明且页面含海报长图，自动调用免费多模态大模型（glm-4v-flash）精读图片正文
      const needsVisionOcr =
        imageUrls.length > 0 &&
        visionCalls < maxVisionCallsPerRun &&
        (detailText.length < 360 || !/(?:截稿|截止|对象|面向|邮箱)/.test(detailText));
      if (needsVisionOcr) {
        visionCalls++;
        const posterText = await extractCfpPosterTextWithVision(imageUrls, hit.url, config);
        if (posterText) {
          detailText = [detailText, `【海报/长图识图文字】\n${posterText}`]
            .filter(Boolean)
            .join('\n')
            .slice(0, config.fetch_detail_max_chars + 1600);
        }
      }

      const judged = await extractCfpWithLlm(hit, detailText, config);
      auditCache[uKey] = {
        schema_version: CFP_AUDIT_CACHE_VERSION,
        audited_at: beijingNowIso(),
        valid: Boolean(judged.item),
        ...(judged.rejectKind ? { reject_kind: judged.rejectKind } : {}),
        ...(judged.rejectReason ? { reject_reason: judged.rejectReason } : {}),
        ...(judged.item ? { item: judged.item } : {}),
      };
      if (judged.item) incoming.push(judged.item);
      await sleep(150);
    }
  }

  await Promise.all(Array.from({ length: Math.min(concurrency, newHits.length) }, () => worker()));
  saveAuditCache(config.audit_cache_file, auditCache);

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
