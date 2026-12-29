import type { TargetAudience } from './types';

export const VALID_TARGET_AUDIENCES: ReadonlySet<string> = new Set<TargetAudience>([
  '研究生可投',
  '在校学生',
  '不限对象',
  '待确认',
]);

export interface AudienceEvaluation {
  eligible: boolean;
  targetAudience: TargetAudience;
  excludeKind?: 'audience' | 'noise';
  excludeReason?: string;
  matchedEvidence?: string;
}

const NOISE_TITLE_RE =
  /(?:获奖名单|获奖公示|评审结果|入围名单|喜报|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告|论文刊目|杂志介绍|投稿要求[、,，]?论文格式是什么|征文颁奖|专题培训|大讲堂第)/;

const NOISE_SEO_DOMAIN_RE =
  /(?:xueshuzixun\.com|istpei\.com|uuqikan\.com|lunwencheng\.com)/i;

const NOISE_CONTENT_RE =
  /(?:非征文通知|本文为新闻报道|该页面为个人简介|未提供会议[、,，]期刊或比赛的具体征文信息|学术讲座[，,]无明确投稿要求|评选出获奖论文|举行了[^。\n]{0,40}征文颁奖|本次会议为研讨会[，,]无明确征文要求|文章来源《[^》]+》\d{4}年第\d+期|注释及参考文献已略|一般项目阶段性成果|征稿体裁为小说[^。\n]{0,15}散文[^。\n]{0,15}诗歌|面向[^。\n]{0,18}相关单位征集[^。\n]{0,18}(?:活动方案|论坛方案)|报送材料为选题汇总表（盖章)/;

const NON_CFP_RECAP_REQ_RE =
  /(?:无明确(?:字数|格式|投稿|征文)|原文未明确提及(?:字数|格式|投稿)|投稿要求未在原文中明确|文章投稿要求未在原文中明确)/;

const CFP_TITLE_SIGNAL_RE = /(?:征文|征稿|约稿|选题|论文大赛|征集|投稿)/;

const EXPLICIT_REJECT_MASTER_RE =
  /(?:不接受|不含|不包括|谢绝|暂不受理)(?:在读)?(?:硕士|研究生|学生)(?:独作|独立投稿|申报|投稿|参评|参加)?|硕士(?:研究生|生)?(?:不得|不可|不能)(?:申报|投稿|参评|参加)/;

const MASTER_OR_GRAD_INCLUDE_RE =
  /(?:在读硕士|硕士研究生|硕士生|硕博(?:研究生|生|论坛|征文|学术)?|本硕博|研究生组|研究生论坛|法学研究生|硕士[、,，/与和及]博士|博士[、,，/与和及]硕士|硕士及以上|硕士以上|(?<!博士)研究生)/;

const STUDENT_INCLUDE_RE =
  /(?:在校学生|在校大学生|高校在校生|本硕博在校生|全国高校学生|高校学生|法学院校学生|法科学生|在校法学生|全国大学生(?:版权|法学|法治)?征文)/;

const OPEN_AUDIENCE_RE =
  /(?:不限对象|不限身份|不限职称|不限学历|身份不限|对象不限|面向全社会|面向社会各界|社会各界(?:人士)?|法学理论界[和与及]实务界|理论界[和与及]实务界|理论[与和]实务界|学界[和与及]实务界|法学研究者[和与及]实务人员|广大法学(?:法律)?工作者|高校师生[、,，与和及](?:法律)?实务|面向海内外(?:专家)?学者|欢迎广大(?:作者|学者|师生|研究者)|国内外(?:专家)?学者|产学研)/;

const PHD_ONLY_RE =
  /(?:(?:仅限|限|只面向|专面向|面向(?:全国|海内外|高校|各大高校)?|征稿对象[：:]\s*|参会对象[：:]\s*|参赛对象[：:]\s*)(?:在读)?博士(?:研究生|生|候选人|后)(?:[、,，与和及](?:在读)?博士后)?|(?:在读)?博士(?:研究生|生)(?:学术)?(?:论坛|专场|研讨会|征文|工作坊|沙龙))/;

const FACULTY_OR_TITLE_ONLY_RE =
  /(?:(?:须|需|应|要求)?具有(?:副高|高级|正高|副高级|正高级|中级以上)(?:及以上|以上)?(?:专业技术)?职称|(?:副高|高级|正高)(?:及以上|以上)职称|(?:处级|厅级|局级)(?:及以上|以上)(?:行政)?职务|(?:仅限|只面向|限于|仅接受|只接受|面向(?:全国|全省|全校|各)?)(?:高校|法学院校?)?(?:在职)?(?:专任)?教师(?![、,，/与和及]?(?:学生|研究生|硕士))|(?:仅限|限于|仅接受|只接受)(?:具有)?(?:博士学位|副教授|教授|讲师及以上|副高以上|科研人员|教职工))/;

const PRACTITIONER_ONLY_RE =
  /(?:(?:仅限|只面向|限于|面向(?:全国|全省|全市|全区|系统内?|本市|本省|本院|全体)?)(?:广大)?(?:执业)?(?:律师|法官|检察官|仲裁员|公证员|司法行政(?:人员|干警)|法院干警|检察干警|政法干警|实务(?:界|人员|工作者)|法律实务人员|企业法务|公司法务|合规官)|(?:执业律师|法官|检察官|仲裁员)(?:专场|征文活动|实务论坛|论文评选)|要求具有丰富的?(?:仲裁|审判|检察|律师|执业|实务)[^。\n]{0,12}经验)/;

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

export function evaluateCfpAudience(params: {
  title: string;
  organizer?: string;
  requirements?: string;
  fullText?: string;
  sourceUrl?: string;
  deadline?: string | null;
  llmAudience?: string;
}): AudienceEvaluation {
  const title = (params.title || '').trim();
  const organizer = (params.organizer || '').trim();
  const requirements = (params.requirements || '').trim();
  const fullText = (params.fullText || '').trim();
  const sourceUrl = (params.sourceUrl || '').trim();
  const combined = [title, requirements, fullText].filter(Boolean).join('\n');

  const noiseTitleHit = title.match(NOISE_TITLE_RE);
  if (noiseTitleHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '非正在征稿的学术征文', matchedEvidence: noiseTitleHit[0] };
  }
  const noiseDomainHit = sourceUrl.match(NOISE_SEO_DOMAIN_RE);
  if (noiseDomainHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '第三方期刊导航页', matchedEvidence: noiseDomainHit[0] };
  }
  const noiseContentHit = combined.match(NOISE_CONTENT_RE);
  if (noiseContentHit) {
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '非个人学术论文征文', matchedEvidence: noiseContentHit[0] };
  }
  if (!params.deadline && !CFP_TITLE_SIGNAL_RE.test(title) && NON_CFP_RECAP_REQ_RE.test(requirements)) {
    const recapHit = requirements.match(NON_CFP_RECAP_REQ_RE);
    return { eligible: false, targetAudience: '待确认', excludeKind: 'noise', excludeReason: '会议新闻回顾或已发表文章', matchedEvidence: recapHit?.[0] || '无明确投稿要求' };
  }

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
