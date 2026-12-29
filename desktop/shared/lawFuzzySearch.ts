/**
 * 面向中国法学学科体系的模糊与语义扩展检索引擎（与 Android 端 LawFuzzySearch.kt 100% 同步）：
 * 1. 支持 13 个法学部门法上下位词与同义词自动扩展（如搜「民商法」命中破产、公司、合同、数据财产权等）；
 * 2. 支持常见法学简称（民诉、刑诉、行诉、知产、数法、涉外、国安）；
 * 3. 支持多关键词 AND 空格拆分、大小写无关、子序列跳字匹配与 1 字手误容错。
 */

interface DisciplineCluster {
  canonical: string;
  aliases: string[];
  concepts: string[];
}

const CLUSTERS: DisciplineCluster[] = [
  {
    canonical: '民商法',
    aliases: ['民商法', '民商', '民商事', '私法'],
    concepts: [
      '民法', '商法', '民法典', '破产', '公司法', '公司', '合同', '债法', '债权',
      '物权', '担保', '侵权', '人格权', '婚姻', '家庭', '家事', '继承', '股权',
      '股东', '证券', '期货', '保险', '票据', '信托', '海商', '商事', '仲裁',
      '营商环境', '违约', '意思表示', '代理', '善意取得', '抵押', '质押', '保证',
      '借贷', '房产', '不动产', '数据财产权', '数据的法律性质', '数据法', '企业重整',
      '执行', '执前', '调解', '买卖', '租赁', '合伙', '独资', '商业秘密', '财产权',
    ],
  },
  {
    canonical: '民法',
    aliases: ['民法', '民法学', '民事', '民法典'],
    concepts: [
      '民商法', '合同', '物权', '侵权', '人格权', '婚姻', '家庭', '家事', '继承',
      '担保', '债法', '债权', '意思表示', '违约', '代理', '善意取得', '隐私',
      '个人信息', '数据财产权', '数据的法律性质', '不动产', '民间借贷', '诉讼时效',
    ],
  },
  {
    canonical: '商法',
    aliases: ['商法', '商法学', '商事'],
    concepts: [
      '民商法', '公司', '破产', '破产审判', '破产法', '股权', '股东', '证券',
      '保险', '票据', '信托', '海商', '商事仲裁', '仲裁', '企业', '营商环境',
      '重整', '清算', '合规', '商事调解', '资本市场', '并购',
    ],
  },
  {
    canonical: '刑法',
    aliases: ['刑法', '刑法学', '刑事', '犯罪学'],
    concepts: [
      '犯罪', '刑罚', '量刑', '刑事', '正当防卫', '共同犯罪', '故意', '过失',
      '诈骗', '电信诈骗', '帮信', '贪污', '受贿', '职务犯罪', '经济犯罪',
      '网络犯罪', '轻罪', '死刑', '认罪认罚', '国家安全', '总体国家安全观',
      '刑事合规', '企业合规', '恐怖主义', '走私', '洗钱', '刑法修正案', '罪名',
    ],
  },
  {
    canonical: '诉讼法',
    aliases: ['诉讼法', '诉讼', '程序法', '民诉', '刑诉', '行诉', '司法制度'],
    concepts: [
      '民事诉讼', '刑事诉讼', '行政诉讼', '证据', '证明', '执行', '执前',
      '破产审判', '审判', '裁判', '司法', '法院', '法官', '检察', '公益诉讼',
      '仲裁', '调解', '枫桥', '再审', '上诉', '管辖', '既判力', '案外人',
      '认罪认罚', '司法理念', '诉源治理', '抓前端', '治未病', '司法应用',
    ],
  },
  {
    canonical: '宪法行政法',
    aliases: ['宪法行政法', '宪法', '行政法', '公法', '宪行'],
    concepts: [
      '合宪性', '备案审查', '基本权利', '人权', '立法', '法治政府', '依法行政',
      '行政处罚', '行政许可', '行政复议', '行政诉讼', '国家赔偿', '监察',
      '纪检', '政务', '国家治理', '社会治理', '基层治理', '国家安全',
      '总体国家安全观', '枫桥经验', '公权力', '规范性文件',
    ],
  },
  {
    canonical: '经济法',
    aliases: ['经济法', '经法', '财税法', '金融法', '竞争法'],
    concepts: [
      '反垄断', '反不正当竞争', '平台经济', '数字经济', '经济高质量发展',
      '金融', '银行', '证券', '财税', '税法', '消费者', '市场监管', '价格',
      '宏观调控', '营商环境', '法经', '法律和经济', '破产', '国企', '央企',
      '信用风险', '民营经济',
    ],
  },
  {
    canonical: '知识产权',
    aliases: ['知识产权', '知产', 'IP', '知识产权法'],
    concepts: [
      '版权', '著作权', '专利', '商标', '商业秘密', '地理标志', '反不正当竞争',
      'AIGC', '数据', '数据法', '算法', '开源', '标准必要专利', '技术合同',
      '文化创意', '数字版权',
    ],
  },
  {
    canonical: '数字法',
    aliases: ['数字法', '数字法学', '数法', '网络法', '人工智能法', 'AI法', '数据法'],
    concepts: [
      '人工智能', 'AI', '大模型', '生成式', '数据', '数据法', '数据要素',
      '数据治理', '数据产权', '算法', '网络', '互联网', '电子商务', '区块链',
      '个人信息', '隐私', '平台', '数字经济', '数智', '法律科技', '智慧司法',
      '跨境数据', '人工智能司法',
    ],
  },
  {
    canonical: '国际法',
    aliases: ['国际法', '涉外', '涉外法治', '国际公法', '国际私法', '国际经济法'],
    concepts: [
      '涉外', '跨境', '国际商事', '国际仲裁', '仲裁', 'WTO', '条约', '海商',
      '海洋法', '非洲法', '一带一路', '外商投资', '出口管制', '制裁', '反制裁',
      '域外适用', '国际司法协助', '重器', '全球治理', '国际经贸',
    ],
  },
  {
    canonical: '法理法史',
    aliases: ['法理法史', '法理学', '法理', '法史', '法律史', '法哲学'],
    concepts: [
      '习近平法治思想', '自主法学知识体系', '法学方法论', '法律解释', '法律论证',
      '传统法律文化', '中华法系', '法律文化', '法社会学', '法治现代化',
      '司法理念', '语言权力', '隐形语言', '学术生涯', '智库', '论文写作', '枫桥经验',
    ],
  },
  {
    canonical: '环境资源法',
    aliases: ['环境法', '环境资源法', '环资法', '生态法'],
    concepts: [
      '环境', '生态', '环保', '双碳', '碳排放', '气候', '能源', '绿色',
      '自然资源', '长江', '黄河', '污染', '环境公益诉讼',
    ],
  },
  {
    canonical: '劳动法',
    aliases: ['劳动法', '劳动与社会保障法', '社保法', '劳动社会法'],
    concepts: [
      '劳动', '劳资', '用工', '新就业形态', '平台用工', '骑手', '社保',
      '社会保障', '工伤', '竞业限制', '劳动仲裁', '解雇', '裁员', '薪酬',
    ],
  },
];

export const QUICK_DISCIPLINE_QUERIES = [
  '民商法', '刑法', '诉讼法', '数字法', '知识产权', '涉外法治', '宪法行政法',
];

function normalize(text: string): string {
  return text
    .toLowerCase()
    .replace(/（/g, '(')
    .replace(/）/g, ')')
    .replace(/：/g, ':')
    .replace(/[\u3000\t\r\n]+/g, ' ')
    .trim();
}

function expandLegalTerms(token: string): Set<string> {
  const result = new Set<string>();
  for (const cluster of CLUSTERS) {
    const normAliases = cluster.aliases.map(normalize);
    const normConcepts = cluster.concepts.map(normalize);
    const aliasMatched = normAliases.some(
      (a) => a === token || (token.length >= 2 && (a.includes(token) || token.includes(a)))
    );
    if (aliasMatched) {
      for (const a of normAliases) result.add(a);
      for (const c of normConcepts) result.add(c);
    }
  }
  if (token === 'ai') {
    ['人工智能', '大模型', '生成式', '算法', '数智'].forEach((t) => result.add(t));
  } else if (token === '人工智能') {
    ['ai', 'aigc', '大模型', '算法', '数字法'].forEach((t) => result.add(t));
  } else if (token === 'ip') {
    ['知识产权', '版权', '著作权', '专利', '商标'].forEach((t) => result.add(t));
  }
  return result;
}

function isFuzzySubsequence(needle: string, haystack: string): boolean {
  if (!needle || haystack.length < needle.length) return false;
  const maxSpan = needle.length * 6 + 4;
  const firstChar = needle[0];
  for (let startIdx = 0; startIdx < haystack.length; startIdx++) {
    if (haystack[startIdx] !== firstChar) continue;
    let ni = 1;
    let hi = startIdx + 1;
    while (ni < needle.length && hi < haystack.length && hi - startIdx <= maxSpan) {
      if (haystack[hi] === needle[ni]) ni++;
      hi++;
    }
    if (ni === needle.length) return true;
  }
  return false;
}

function hasOneCharTypoMatch(token: string, haystack: string): boolean {
  const len = token.length;
  if (haystack.length < len) return false;
  for (let start = 0; start <= haystack.length - len; start++) {
    let diff = 0;
    for (let i = 0; i < len; i++) {
      if (haystack[start + i] !== token[i]) {
        diff++;
        if (diff > 1) break;
      }
    }
    if (diff === 1) return true;
  }
  return false;
}

function scoreSingleToken(token: string, haystack: string): number {
  if (haystack.includes(token)) return 100;
  const expanded = expandLegalTerms(token);
  let semanticHits = 0;
  for (const term of expanded) {
    if (term && haystack.includes(term)) semanticHits++;
  }
  if (semanticHits > 0) return Math.min(92, 58 + semanticHits * 6);
  if (token.length >= 2 && isFuzzySubsequence(token, haystack)) return 35;
  if (token.length >= 3 && hasOneCharTypoMatch(token, haystack)) return 28;
  return 0;
}

export function matchLawFuzzyScore(rawQuery: string, ...fields: string[]): number {
  const query = normalize(rawQuery);
  if (!query) return 1;
  const haystack = normalize(fields.filter(Boolean).join(' '));
  if (!haystack) return 0;

  const tokens = query.split(/[\s,，、/+]+/).filter(Boolean);
  if (tokens.length === 0) return 1;

  let totalScore = 0;
  for (const token of tokens) {
    const score = scoreSingleToken(token, haystack);
    if (score === 0) return 0;
    totalScore += score;
  }
  return totalScore;
}

export function expandedDisciplineLabel(rawQuery: string): string | null {
  const q = normalize(rawQuery);
  if (!q) return null;
  const tokens = q.split(/[\s,，、/+]+/).filter(Boolean);
  if (tokens.some((t) => t === 'ai' || t === '人工智能')) return '数字法';
  if (tokens.some((t) => t === 'ip')) return '知识产权';
  const hit = CLUSTERS.find((cluster) =>
    cluster.aliases.some((alias) => {
      const normAlias = normalize(alias);
      return tokens.some(
        (tok) => tok === normAlias || (tok.length >= 2 && (normAlias.includes(tok) || tok.includes(normAlias)))
      );
    })
  );
  return hit?.canonical ?? null;
}
