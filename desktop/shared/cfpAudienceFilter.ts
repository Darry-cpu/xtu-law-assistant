import type { CachedCfp, TargetAudience } from './types';

export const VALID_TARGET_AUDIENCES: ReadonlySet<string> = new Set<TargetAudience>([
  '研究生可投',
  '在校学生',
  '不限对象',
  '待确认',
]);

export type CfpExcludeKind = 'region' | 'discipline' | 'scope' | 'audience' | 'noise' | 'duplicate';

export interface AudienceEvaluation {
  eligible: boolean;
  targetAudience: TargetAudience;
  excludeKind?: CfpExcludeKind;
  excludeReason?: string;
  matchedEvidence?: string;
}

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

const OVERSEAS_CURRENCY_RE =
  /(?:₹|Rs\.\s*\d|\bINR\b|\bUSD\b|\bGBP\b|\bEUR\b|\bAUD\b|\bCAD\b|\bSGD\b|\bJPY\b|\bKRW\b|£\s*\d|€\s*\d)/;

const OVERSEAS_PUBLISHER_RE =
  /(?:\b(?:NLU|DNLU|NLSIU|NALSAR|NUJS|Jabalpur|Delhi|Mumbai|Bengaluru|Kolkata|Advocate\s+Council\s+of\s+India|India|Indian|UCL|Oxford|Cambridge|Harvard|Yale|Stanford|Columbia\s+Law|NYU\s+Law|London|New\s+York|Washington\s+D\.?C\.?|Tokyo|Seoul|Singapore|NUS\s+Law|SMU\s+Law|Melbourne|Sydney|Toronto|Geneva|Leiden|Heidelberg|Munich|Frankfurt|FernUniversit[aä]t|Max\s+Planck|United\s+Kingdom|United\s+States|Germany|France|Japan|Korea|Australia|Canada)\b|印度|新加坡国立大学|伦敦大学学院|牛津大学|剑桥大学|哈佛大学|耶鲁大学|斯坦福大学|东京大学|首尔大学|德国哈根大学|美国法学会|英国法学会|欧洲法学会)/i;

const FORWARDED_FOREIGN_TITLE_RE =
  /(?:英国|美国|德国|法国|日本|韩国|印度|新加坡|澳大利亚|加拿大|瑞士|荷兰|意大利|西班牙|俄罗斯|欧洲|北美|台湾|台灣)[^，。；\s]{0,16}(?:大学|大學|学院|學院|法学院|法学会|法學會|研讨会|研討會|年会|年會|论坛|論壇|期刊)/;
const BILATERAL_CN_FOREIGN_RE = /(?:中德|中美|中日|中英|中法|中欧|中俄|中新|中韩|中外|中国[^，。]{0,8}[与和及])/;

const HAS_CJK_RE = /[\u4e00-\u9fff]/;

// --- 噪声过滤 ---
const NOISE_TITLE_RE =
  /(?:获奖名单|获奖公示|评审结果|入围名单|喜报|优秀论文(?:的)?(?:通报|公示|名单|评选结果)|收稿方向有哪些|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告|论文刊目|杂志介绍|投稿要求[、,，]?论文格式是什么|征文颁奖|专题培训|大讲堂第|要目$|总目录$|文艺副刊|优秀文章分享|研讨会综述|会议综述|在[^，。；\s]{2,14}(?:召开|举办|举行|闭幕|开幕|召開|舉辦|舉行|閉幕|開幕)|承办[^，。；\s]{2,24}(?:学术年会|研讨会|论坛)|^徵稿曆$|打開[｢「]徵稿曆)/;

const NOISE_SEO_DOMAIN_RE =
  /(?:xueshu\.com\.cn|xueshuzixun\.com|istpei\.com|uuqikan\.com|lunwencheng\.com|mlunwen\.com|yueqikan\.com|baike\.baidu\.com|58qikan\.com|fabiao\.com\.cn|qikan\.com\.cn)/i;

const NOISE_CONTENT_RE =
  /(?:非征文通知|本文为新闻报道|该页面为个人简介|未提供会议[、,，]期刊或比赛的具体征文信息|学术讲座[，,]无明确投稿要求|评选出获奖论文|举行了[^。\n]{0,40}征文颁奖|会议为优秀论文作者代表颁奖|在年会征文中获奖|本次会议为研讨会[，,]无明确征文要求|文章来源《[^》]+》\d{4}年第\d+期|注释及参考文献已略|一般项目阶段性成果|征稿体裁为小说[^。\n]{0,15}散文[^。\n]{0,15}诗歌|面向[^。\n]{0,18}相关单位征集[^。\n]{0,18}(?:活动方案|论坛方案)|报送材料为选题汇总表（盖章|申报主体为企业[、,，]机构或法务部门)/;

const NON_CFP_RECAP_REQ_RE =
  /(?:正文未写明具体字数|无明确(?:字数|格式|投稿|征文)|原文未明确提及(?:字数|格式|投稿)|投稿要求未在原文中明确|文章投稿要求未在原文中明确|投稿要求未在摘要中明确说明|可能接受学术论文投稿|设置[^。\n]{0,24}(?:主旨报告|专家论坛|学生论坛|专题交流)[^。\n]{0,24}环节|会议旨在推动[^。\n]{0,40}高质量发展)/;

const EMAIL_EXTRACT_RE = /[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/;

const CFP_TITLE_SIGNAL_RE = /(?:征文|征稿|约稿|选题|论文大赛|征集|投稿|Call\s+for\s+Papers)/i;

// --- 纯法学学科硬约束（严格排除管理学、经济学、历史学、哲学等泛人文社科） ---
const STRICT_LAW_SIGNAL_RE =
  /(?:法学|法律|法治|法规|法典|法制|司法|立法|执法|普法|宪法|行政法|民法|商法|民商法|民商事|刑法|刑事|犯罪学|诉讼法|民事诉讼|刑事诉讼|行政诉讼|证据法|仲裁法|仲裁|调解|检察|法院|法官|律师|公证|监狱法|刑罚|反垄断|反不正当竞争|知识产权|版权|著作权|专利法|商标法|数据法|网络法|科技法|环境法|环境资源法|劳动法|税法|财税法|海商法|国际法|国际私法|国际经济法|涉外法治|法理|法史|法哲学|法律文化|纪检监察学|人权|政法|法学院|法学学部|法学会|法律评论|法商研究|枫桥经验|法经|禁毒法|审判|破产法|公司法|合同法|侵权责任|物权|人格权|担保法|婚姻家庭法|证券法|金融法|保险法|海洋法|军事法|卫生法|体育法|教育法|法律硕士|法硕|法律适用|法律服务|法务|\bLaw\b|\bLegal\b|\bJurisprudence\b)/i;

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

// --- 开放范围硬约束（排除外校校内封闭征文、外校转发通知、地方律协内部专场） ---
const XTU_OR_HUNAN_RE = /(?:湘潭大学|湘大|湖南省法学会|湖南(?:省)?高校)/;

const OTHER_SCHOOL_FORWARD_RE =
  /^[^，。；\s]{2,14}(?:大学|学院|高校|团委|研究生院|法学院|党委学工部|学生处)关于(?:组织|开展|推荐|做好)[^，。]{0,14}(?:参加|参与|申报|报送)/;

const CAMPUS_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向)(?:本校|全校|我校|本院|我院|全院)(?:全体|全日制)?(?:在读|在校)?(?:学生|研究生|师生|同学|硕士|博士|本科生)|(?:本校|全校|我校|本院|我院)(?:全体|全日制)?(?:在校|在读)(?:学生|研究生|师生|同学)|校内(?:征文|初赛|选拔赛|预赛|评选)|(?:仅限|只面向|限于)(?!全国|各|高校|院校|海内外|国内外)[\u4e00-\u9fff]{2,10}(?:大学|学院)(?:法学院)?(?:全体|全日制)?(?:在读|在校)?(?:学生|研究生|师生|硕士|本科生))/;

const NATIONWIDE_OPEN_SCOPE_RE =
  /(?:面向全国|全国(?:范围|各地|各高校|高校)|海内外|社会各界|公开征稿|不限校内外|各兄弟院校)/;

const LOCAL_BAR_ASSOC_RE =
  /(?:(?:省|市|区|县)律师协会|律协|刑诉专委|民商专委|民事专委|刑事专委|行政专委|律师工作委员会)/;

const ACADEMIC_CO_ORG_RE =
  /(?:法学会|法学院|法学学部|政法大学|政法学院|法学研究所|仲裁委员会)/;

const ACADEMIC_OR_STUDENT_WELCOME_RE =
  /(?:高校|法学院校?|研究生|硕士|在校(?:学生|大学生)|理论界|法学学者|科研院所|社会各界|全国法学|高校师生)/;

const ORG_ALIAS_MAP: Array<[RegExp, string]> = [
  [/武汉仲裁委员会|武汉国际仲裁中心|武仲/g, '武汉仲裁委员会'],
  [/北京仲裁委员会|北仲/g, '北京仲裁委员会'],
  [/中国国际经济贸易仲裁委员会|贸仲/g, '中国国际经济贸易仲裁委员会'],
  [/上海仲裁委员会|上仲/g, '上海仲裁委员会'],
  [/广州仲裁委员会|广仲/g, '广州仲裁委员会'],
  [/深圳国际仲裁院|深国仲/g, '深圳国际仲裁院'],
];

const OFFICIAL_DOMAIN_RE =
  /\.(?:gov\.cn|edu\.cn|org\.cn|ac\.cn|edu\.hk|edu\.mo)$|chinalaw\.org\.cn|whac\.org\.cn/i;
const NEWS_PORTAL_DOMAIN_RE =
  /(?:sohu\.com|sina\.com|sina\.cn|toutiao\.com|163\.com|qq\.com|cjn\.cn|chinanews\.com\.cn)/i;

// --- 目标受众硬约束 ---
const EXPLICIT_REJECT_MASTER_RE =
  /(?:不接受|不含|不包括|谢绝|暂不受理)(?:在读)?(?:硕士|研究生|学生)(?:独作|独立投稿|申报|投稿|参评|参加)?|硕士(?:研究生|生)?(?:不得|不可|不能)(?:申报|投稿|参评|参加)/;

const MASTER_OR_GRAD_INCLUDE_RE =
  /(?:在读硕士|硕士研究生|硕士生|硕博(?:研究生|生|论坛|征文|学术)?|本硕博|研究生组|研究生论坛|法学研究生|硕士[、,，/与和及]博士|博士[、,，/与和及]硕士|硕士及以上|硕士以上|(?<!博士)研究生)/;

const STUDENT_INCLUDE_RE =
  /(?:在校学生|在校大学生|高校在校生|本硕博在校生|全国高校学生|高校学生|法学院校学生|法科学生|在校法学生|全国大学生(?:版权|法学|法治)?征文)/;

const OPEN_AUDIENCE_RE =
  /(?:不限对象|不限身份|不限职称|不限学历|身份不限|对象不限|面向全社会|面向社会各界|社会各界(?:人士)?|法学理论界[和与及]实务界|理论界[和与及]实务界|理论[与和]实务界|学界[和与及]实务界|法学研究者[和与及]实务人员|广大法学(?:法律)?工作者|高校师生[、,，与和及](?:法律)?实务|面向海内外(?:专家)?学者|欢迎广大(?:作者|学者|师生|研究者)|国内外(?:专家)?学者|产学研)/;

const PHD_ONLY_RE =
  /(?:(?:仅限|限|只面向|专面向|面向(?:全国(?:各)?(?:高校)?|海内外|高校|各大高校)?|征稿对象[：:]\s*|参会对象[：:]\s*|参赛对象[：:]\s*)(?:在读)?博士(?:研究生|生|候选人|后)(?:[、,，与和及](?:在读)?博士后)?|(?:在读)?博士(?:研究生|生)(?:学术)?(?:论坛|专场|研讨会|年会|征文|工作坊|沙龙))/;

const FACULTY_OR_TITLE_ONLY_RE =
  /(?:(?:须|需|应|要求)?具有(?:副高|高级|正高|副高级|正高级|中级以上)(?:及以上|以上)?(?:专业技术)?职称|(?:副高|高级|正高)(?:及以上|以上)职称|(?:处级|厅级|局级)(?:及以上|以上)(?:行政)?职务|(?:仅限|只面向|限于|仅接受|只接受|面向(?:全国|全省|全校|各)?)(?:高校|法学院校?)?(?:在职)?(?:专任)?教师(?![、,，/与和及]?(?:学生|研究生|硕士))|(?:仅限|限于|仅接受|只接受)(?:具有)?(?:博士学位|副教授|教授|讲师及以上|副高以上|科研人员|教职工))/;

const PRACTITIONER_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国|全省|全市|全区|系统内?|本市|本省|本院|全体)?)(?:广大)?(?:执业)?(?:律师|法官|检察官|仲裁员|公证员|司法行政(?:人员|干警)|法院干警|检察干警|政法干警|实务(?:界|人员|工作者)|法律实务人员|企业法务|公司法务|合规官)|(?:执业律师|法官|检察官|仲裁员)(?:专场|征文活动|实务论坛|论文评选)|要求具有丰富的?(?:仲裁|审判|检察|律师|执业|实务)[^。\n]{0,12}经验)/;

const UNDERGRAD_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国(?:各)?(?:高校)?|全省|全校|高校|各高校|本院)?)(?:在校)?本科生(?![、,，/与和及]?(?:硕士|研究生|硕博))|本科生(?:专场|学术论坛|征文|论文大赛|学术年会|研讨会))/;

function extractHostname(rawUrl: string): string {
  try {
    return new URL(rawUrl.trim()).hostname.toLowerCase();
  } catch {
    return '';
  }
}

export function normalizeTargetAudience(raw: unknown): TargetAudience | null {
  const s = String(raw || '').trim();
  if (VALID_TARGET_AUDIENCES.has(s)) return s as TargetAudience;
  if (/研究生|硕士|硕博/.test(s)) return '研究生可投';
  if (/在校生|在校学生|大学生/.test(s)) return '在校学生';
  if (/不限|全社会|开放/.test(s)) return '不限对象';
  if (/待确认|未知/.test(s)) return '待确认';
  return null;
}

export function sanitizeEmail(raw: unknown): string {
  const s = String(raw || '').trim();
  if (!s || /^null$/i.test(s)) return '';
  return s.match(EMAIL_EXTRACT_RE)?.[0] ?? '';
}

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

  // 1. 地域硬约束（仅限中国大陆、中国香港、中国澳门）
  const isAllowedRegionalDomain = ALLOWED_CN_HK_MO_HOST_RE.test(hostname);
  const hasCnHkMoAnchor = isAllowedRegionalDomain || CN_HK_MO_ANCHOR_RE.test(titleAndOrg);

  if (NON_CN_HK_MO_TLD_RE.test(hostname)) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '非中国大陆及港澳地区站点发布（境外/台湾域名）', matchedEvidence: hostname };
  }
  const overseasDomainHit = sourceUrl.match(OVERSEAS_KNOWN_DOMAIN_RE);
  if (overseasDomainHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '境外或台湾地区征文网站发布', matchedEvidence: overseasDomainHit[0] };
  }
  const taiwanHit = combined.match(TAIWAN_PUBLISHER_RE);
  if (taiwanHit && !isAllowedRegionalDomain) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '非中国大陆及港澳地区（台湾地区发布）', matchedEvidence: taiwanHit[0] };
  }
  const forwardedForeignHit = title.match(FORWARDED_FOREIGN_TITLE_RE);
  if (forwardedForeignHit && !BILATERAL_CN_FOREIGN_RE.test(title)) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '境外/台湾高校或机构发布的征文（国内网站转发）', matchedEvidence: forwardedForeignHit[0] };
  }
  if (!hasCnHkMoAnchor) {
    const currencyHit = combined.match(OVERSEAS_CURRENCY_RE);
    if (currencyHit) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '非中国大陆及港澳地区（境外币种/境外机构发布）', matchedEvidence: currencyHit[0] };
    }
    if (!HAS_CJK_RE.test(title)) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '境外外文征文（非中国大陆/香港/澳门机构发布）', matchedEvidence: title.slice(0, 60) };
    }
    const overseasOrgHit = titleAndOrg.match(OVERSEAS_PUBLISHER_RE);
    if (overseasOrgHit) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'region', excludeReason: '境外高校或国际组织独立发布（非中国大陆/港澳主办）', matchedEvidence: overseasOrgHit[0] };
    }
  }

  // 2. 非征文噪声过滤
  const noiseTitleHit = title.match(NOISE_TITLE_RE);
  if (noiseTitleHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '非正在征稿的学术征文', matchedEvidence: noiseTitleHit[0] };
  }
  const noiseDomainHit = sourceUrl.match(NOISE_SEO_DOMAIN_RE);
  if (noiseDomainHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '第三方期刊导航/中介或百科页面', matchedEvidence: noiseDomainHit[0] };
  }
  const noiseContentHit = combined.match(NOISE_CONTENT_RE);
  if (noiseContentHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '非个人学术论文征文', matchedEvidence: noiseContentHit[0] };
  }
  if (!params.deadline && !sanitizeEmail(params.email) && NON_CFP_RECAP_REQ_RE.test(requirements)) {
    const recapHit = requirements.match(NON_CFP_RECAP_REQ_RE);
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '会议新闻回顾或已发表文章', matchedEvidence: recapHit?.[0] || '无明确投稿要求' };
  }

  // 3. 纯法学学科硬约束
  const titleHasCoreLaw = TITLE_CORE_LAW_RE.test(title);
  const orgIsLaw = LAW_ORGANIZER_RE.test(organizer);

  if (!titleHasCoreLaw) {
    const panContentHit = combined.match(PAN_HUMANITIES_CONTENT_RE);
    if (panContentHit) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'discipline', excludeReason: '泛人文社科或非纯法学综合类征文/期刊', matchedEvidence: panContentHit[0] };
    }
    const panTitleHit = title.match(PAN_HUMANITIES_TITLE_RE);
    if (panTitleHit) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'discipline', excludeReason: '非纯法学征文（管理学/经济学/历史学/哲学等泛人文社科）', matchedEvidence: panTitleHit[0] };
    }
    if (!orgIsLaw) {
      const nonLawOrgHit = organizer.match(NON_LAW_ORGANIZER_RE);
      if (nonLawOrgHit) {
        return { eligible: false, targetAudience: '待确认', excludeKind: 'discipline', excludeReason: '主办方为非纯法学院系/机构（管理/经济/历史/国关/泛社科）', matchedEvidence: nonLawOrgHit[0] };
      }
    }
  }
  const lawSignalScope = [title, organizer, requirements].filter(Boolean).join('\n');
  if (!STRICT_LAW_SIGNAL_RE.test(lawSignalScope)) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'discipline', excludeReason: '缺少明确法学/法律学科要素（非纯法学征文）', matchedEvidence: title.slice(0, 40) };
  }

  // 3.5 开放范围硬约束：排除外校校内封闭征文、外校转发通知与地方律协内部专场
  const isXtuOrHunan = XTU_OR_HUNAN_RE.test(combined);
  const isNationwideOpen = NATIONWIDE_OPEN_SCOPE_RE.test(combined);
  if (!isXtuOrHunan) {
    const forwardHit = title.match(OTHER_SCHOOL_FORWARD_RE);
    if (forwardHit) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'scope', excludeReason: '外校校内转发通知（应保留主办方原版，排除他校校内通道）', matchedEvidence: forwardHit[0] };
    }
    const campusHit = combined.match(CAMPUS_ONLY_RE);
    if (campusHit && !isNationwideOpen) {
      return { eligible: false, targetAudience: '待确认', excludeKind: 'scope', excludeReason: '仅限他校校内师生参加（非面向全国高校开放）', matchedEvidence: campusHit[0] };
    }
  }
  const localBarHit = titleAndOrg.match(LOCAL_BAR_ASSOC_RE);
  if (localBarHit && !ACADEMIC_CO_ORG_RE.test(organizer) && !ACADEMIC_OR_STUDENT_WELCOME_RE.test(combined)) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'audience', excludeReason: '地方律师协会/律师专委会内部征文（面向执业律师，未向高校研究生开放）', matchedEvidence: localBarHit[0] };
  }

  // 4. 目标受众硬约束
  const explicitReject = combined.match(EXPLICIT_REJECT_MASTER_RE);
  if (explicitReject) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'audience', excludeReason: '明确排除在读硕士/研究生投稿', matchedEvidence: explicitReject[0] };
  }

  const hasMasterInclude = MASTER_OR_GRAD_INCLUDE_RE.test(combined) || /研究生院/.test(organizer);
  const hasStudentInclude = STUDENT_INCLUDE_RE.test(combined);
  const hasOpenInclude = OPEN_AUDIENCE_RE.test(combined);

  if (!hasMasterInclude) {
    if (!hasOpenInclude) {
      const phdHit = combined.match(PHD_ONLY_RE);
      if (phdHit) return { eligible: false, targetAudience: '待确认', excludeKind: 'audience', excludeReason: '仅限博士生/博士后专场', matchedEvidence: phdHit[0] };
      const facultyHit = combined.match(FACULTY_OR_TITLE_ONLY_RE);
      if (facultyHit) return { eligible: false, targetAudience: '待确认', excludeKind: 'audience', excludeReason: '仅限高校教师或高级职称/领导职务', matchedEvidence: facultyHit[0] };
      const undergradHit = combined.match(UNDERGRAD_ONLY_RE);
      if (undergradHit) return { eligible: false, targetAudience: '待确认', excludeKind: 'audience', excludeReason: '仅限本科生专场', matchedEvidence: undergradHit[0] };
    }
    if (!hasOpenInclude && !hasStudentInclude) {
      const pracHit = combined.match(PRACTITIONER_ONLY_RE);
      if (pracHit) return { eligible: false, targetAudience: '待确认', excludeKind: 'audience', excludeReason: '仅限实务界人员', matchedEvidence: pracHit[0] };
    }
  }

  const targetAudience: TargetAudience = hasMasterInclude
    ? '研究生可投'
    : hasStudentInclude
      ? '在校学生'
      : hasOpenInclude
        ? '不限对象'
        : normalizeTargetAudience(params.llmAudience) ?? '待确认';

  return { eligible: true, targetAudience };
}

export function inferAudienceForManual(params: {
  title: string;
  organizer?: string;
  text?: string;
  llmAudience?: string;
}): TargetAudience {
  const combined = [params.title, params.text || ''].filter(Boolean).join('\n');
  if (MASTER_OR_GRAD_INCLUDE_RE.test(combined) || /研究生院/.test(params.organizer || '')) return '研究生可投';
  if (STUDENT_INCLUDE_RE.test(combined)) return '在校学生';
  if (OPEN_AUDIENCE_RE.test(combined)) return '不限对象';
  return normalizeTargetAudience(params.llmAudience) ?? '待确认';
}

// --- 跨源语义去重引擎 ---
function normalizeUrl(url: string): string {
  try {
    const u = new URL(url.trim());
    u.hash = '';
    for (const k of ['utm_source', 'utm_medium', 'utm_campaign', 'spm', 'from']) {
      u.searchParams.delete(k);
    }
    return u.toString().replace(/\/+$/, '');
  } catch {
    return url.trim().split('#')[0].replace(/\/+$/, '');
  }
}

export function sanitizeDisplayText(raw: unknown): string {
  return String(raw || '')
    .replace(/\*{1,3}|__|#{1,6}\s*/g, '')
    .replace(/\s*[（(]\d{4}-\d{2}(?:-\d{2})?[）)]?$/g, '')
    .replace(/\s+/g, ' ')
    .trim();
}

export function sanitizeRequirements(raw: unknown): string {
  const clean = sanitizeDisplayText(raw);
  if (clean.length <= 6 && /^(?:投稿要求|征文要求|征稿要求|无|暂无)[:：]?$/.test(clean)) return '';
  if (/^100字以内字数\/引注\/邮件命名要求$/.test(clean)) return '';
  return clean;
}

export function extractCanonicalEventKey(title: string): string {
  const s = title
    .trim()
    .replace(/\s*[（(]\d{4}-\d{2}(?:-\d{2})?[）)]?$/g, '')
    .replace(/^(?:转发|转|通知|公告|重磅|倒计时\d+天|【[^】]{1,14}】)\s*[:：\-—]?\s*/g, '')
    .replace(/^[^，。]{0,24}?关于(?:开展|举办|召开|组织参加|组织开展|征集|公开征集|启动)\s*/g, '')
    .replace(/(?:的?(?:征文|征稿|投稿)?(?:预通知|活动通知|征集通知|通知|启事|公告|指南|征文活动|活动))+$/g, '')
    .replace(/(?:征文|征稿|投稿)$/g, '')
    .replace(/[【】\[\]（）()《》“”"'·\s,，.。:：\-—]/g, '')
    .toLowerCase();
  return s || title.replace(/[【】\[\]（）()《》“”"'·\s,，.。:：\-—]/g, '').toLowerCase();
}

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
    .map((t) => t.replace(/(?:指导|主办|承办|协办|编辑部|编委会)$/g, '').trim().toLowerCase())
    .filter((t) => t.length >= 3);
  const canonicalHits = ORG_ALIAS_MAP
    .filter(([, canonical]) => merged.includes(canonical))
    .map(([, canonical]) => canonical.toLowerCase());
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
  for (const g of setA) if (setB.has(g)) inter++;
  const union = setA.size + setB.size - inter;
  return union === 0 ? 0 : inter / union;
}

export function areDuplicateCachedCfps(a: CachedCfp, b: CachedCfp): string | null {
  const urlA = normalizeUrl(a.sourceUrl);
  const urlB = normalizeUrl(b.sourceUrl);
  if (urlA && urlB && urlA === urlB) return '相同原文链接';

  const keyA = extractCanonicalEventKey(a.title);
  const keyB = extractCanonicalEventKey(b.title);
  if (keyA && keyB) {
    if (keyA === keyB) return '相同核心活动名';
    const [shorter, longer] = keyA.length <= keyB.length ? [keyA, keyB] : [keyB, keyA];
    if (shorter.length >= 8 && longer.includes(shorter)) return '同活动转发/变体标题';
    if (shorter.length >= 8 && bigramJaccard(keyA, keyB) >= 0.66) return '高相似征文标题';
  }

  const emailA = sanitizeEmail(a.email).toLowerCase();
  const emailB = sanitizeEmail(b.email).toLowerCase();
  if (emailA && emailB && emailA === emailB) {
    if (!a.deadline || !b.deadline || a.deadline === b.deadline) return '相同投稿邮箱';
  }

  if (a.deadline && b.deadline && a.deadline === b.deadline) {
    const orgsA = normalizeOrganizerCore(a.organizer, a.title);
    const orgsB = normalizeOrganizerCore(b.organizer, b.title);
    if (orgsA.some((o) => orgsB.includes(o))) return '同主办方且同截稿日';
  }
  return null;
}

export function cfpQualityScore(item: CachedCfp, isProtected = false): number {
  let score = isProtected ? 1000 : 0;
  const host = extractHostname(item.sourceUrl);
  if (OFFICIAL_DOMAIN_RE.test(host)) score += 30;
  else if (host && !NEWS_PORTAL_DOMAIN_RE.test(host)) score += 10;
  if (item.deadline && /^\d{4}-\d{2}-\d{2}$/.test(item.deadline)) score += 20;
  if (sanitizeEmail(item.email)) score += 15;
  if (item.targetAudience && item.targetAudience !== '待确认') score += 12;
  if ((item.organizer || '').trim().length >= 4) score += 8;
  if ((item.requirements || '').trim().length >= 40) score += 6;
  if (!/^关于(?:开展|组织)/.test(item.title)) score += 4;
  return score;
}

export function dedupeCachedCfps(
  items: CachedCfp[],
  isProtectedFn?: (item: CachedCfp) => boolean
): CachedCfp[] {
  const isProtected = (c: CachedCfp) => Boolean(c.isManualWechat || (isProtectedFn ? isProtectedFn(c) : false));
  const ranked = [...items].sort((a, b) => cfpQualityScore(b, isProtected(b)) - cfpQualityScore(a, isProtected(a)));
  const kept: CachedCfp[] = [];
  for (const item of ranked) {
    const dupIdx = kept.findIndex((k) => areDuplicateCachedCfps(k, item) !== null);
    if (dupIdx >= 0 && !isProtected(item)) {
      const winner = kept[dupIdx];
      kept[dupIdx] = {
        ...winner,
        organizer: winner.organizer || item.organizer,
        deadline: winner.deadline || item.deadline,
        email: sanitizeEmail(winner.email) || sanitizeEmail(item.email),
        requirements:
          winner.requirements.length >= item.requirements.length ? winner.requirements : item.requirements,
        targetAudience:
          winner.targetAudience && winner.targetAudience !== '待确认'
            ? winner.targetAudience
            : item.targetAudience || winner.targetAudience,
      };
    } else {
      kept.push({ ...item, email: sanitizeEmail(item.email) });
    }
  }
  return kept;
}
