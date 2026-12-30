/**
 * 中国法学 12 大标准学科加权分类与 AI 幻觉纠偏引擎（与云端 src/parsers/cfp-yuanbao.ts、Android LawDisciplineClassifier.kt 100% 同步）：
 * - 标题与主办方命中权重 +5，正文/征稿要求命中权重 +1；
 * - 专门防范大模型照抄提示词模板无脑输出「民商法」：仅当文本确实出现民商法要素时才采信 AI 的「民商法」标签。
 */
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
  [
    '知识产权',
    ['知识产权', '版权', '著作权', '专利', '商标', '商业秘密', '地理标志', 'AIGC'],
  ],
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

const STANDARD_SET: ReadonlySet<string> = new Set(STANDARD_LAW_DISCIPLINES);

export function normalizeDisciplineTag(raw: string): StandardLawDiscipline | null {
  const s = (raw || '').trim();
  if (!s || /^null$/i.test(s)) return null;
  if (STANDARD_SET.has(s)) return s as StandardLawDiscipline;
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

export function parseDisciplineTagList(raw: string): string[] {
  return Array.from(
    new Set(
      (raw || '')
        .split(/[,、，;；/]+/)
        .map((t) => t.trim())
        .filter((t) => Boolean(t) && !/^null$/i.test(t))
    )
  );
}

function containsKeyword(haystackLower: string, kw: string): boolean {
  const kwLower = kw.toLowerCase();
  if (/^[a-z]+$/.test(kwLower)) {
    const escaped = kwLower.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    return new RegExp(`(?<![a-z0-9])${escaped}(?![a-z0-9])`).test(haystackLower);
  }
  return haystackLower.includes(kwLower);
}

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
      if (containsKeyword(headLower, kw)) score += 5;
      else if (containsKeyword(bodyLower, kw)) score += 1;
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

  if (ranked.length > 0) {
    return ranked.slice(0, maxTags);
  }

  const safeCandidates = normalizedCandidates.filter((c) => c !== '民商法');
  return safeCandidates.length > 0 ? safeCandidates.slice(0, maxTags) : ['法学综合'];
}

export function classifyLawDisciplinesCsv(params: {
  title: string;
  organizer?: string;
  requirements?: string;
  fullText?: string;
  candidateTagsCsv?: string;
  maxTags?: number;
}): string {
  return classifyLawDisciplines({
    ...params,
    candidateTags: parseDisciplineTagList(params.candidateTagsCsv || ''),
  }).join(',');
}
