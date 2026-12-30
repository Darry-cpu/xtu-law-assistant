import test from 'node:test';
import assert from 'node:assert/strict';
import {
  parseLectureTitle,
  fixCrossYearDate,
  parseXtuListPage,
  mergeLecturesIncremental,
  type LectureItem,
} from '../src/adapters/xtu-law.ts';
import { readFileSync } from 'node:fs';
import YAML from 'yaml';
import {
  extractDocumentAttachments,
  mergeDocumentsIncremental,
  parseBodaDocumentDetailPage,
  parseBodaDocumentListPage,
  tagNoticeByTitle,
  tagRuleByTitle,
  type NoticeOrRuleItem,
} from '../src/adapters/xtu-notices-rules.ts';
import {
  auditCfpItemsDryRun,
  classifyLawDisciplines,
  dedupeCfpItems,
  evaluateCfpAudience,
  mergeAndPruneCfps,
  type CfpItem,
} from '../src/parsers/cfp-yuanbao.ts';
import {
  buildJournalWhitelistIndex,
  buildPaperFingerprint,
  isWithinRecentThreeYears,
  loadCoreJournals,
  mergeDailyPapersArchive,
  parsePkulawArticlesPayload,
  selectDailyPapersFromCandidates,
  syncDailyCorePapers,
  type PushedPapersHistory,
  type RawJournalArticle,
} from '../src/adapters/pkulaw-papers.ts';

test('parseLectureTitle handles Shaofeng series, English speakers, and巡讲', () => {
  const a = parseLectureTitle('【韶风法学名家讲坛】2026年第93期 舒洪水：总体国家安全观与智库文章写作');
  assert.equal(a.series, '韶风法学名家讲坛 2026年第93期');
  assert.equal(a.speaker, '舒洪水');
  assert.equal(a.title, '总体国家安全观与智库文章写作');

  const b = parseLectureTitle('【韶风法学名家讲坛】2026年第90期 Maud Piers：Ai与仲裁：仲裁参与者的责任界定');
  assert.equal(b.speaker, 'Maud Piers');
  assert.equal(b.title, 'Ai与仲裁：仲裁参与者的责任界定');

  const c = parseLectureTitle('2026年上海法官进高校系列巡讲 邹杰：执行工作如何做好“抓前端、治未病”');
  assert.equal(c.series, '2026年上海法官进高校系列巡讲');
  assert.equal(c.speaker, '邹杰');
  assert.equal(c.title, '执行工作如何做好“抓前端、治未病”');
});

test('fixCrossYearDate rolls December announcement of January event into next year', () => {
  assert.equal(fixCrossYearDate('1月8日 19:00', '2026-12-28'), '2027-01-08 19:00');
  assert.equal(fixCrossYearDate('12月30日 14:30', '2026-12-23'), '2026-12-30 14:30');
  assert.equal(fixCrossYearDate('2027年3月15日 09:00', '2026-12-28'), '2027-03-15 09:00');
});

test('parseXtuListPage extracts items and reverse pagination next link', () => {
  const html = `
    <ul>
      <li><a href="../info/1094/8315.htm" title="【韶风法学名家讲坛】2026年第93期 舒洪水：总体国家安全观与智库文章写作">短标题</a><span>2026-12-23</span></li>
    </ul>
    <span class="p_next"><a href="xsyg/24.htm">下页</a></span>
  `;
  const { entries, nextPageUrl } = parseXtuListPage(html, 'https://law.xtu.edu.cn/s/xsyg.htm');
  assert.equal(entries.length, 1);
  assert.equal(entries[0].id, 'xtu_law_8315');
  assert.equal(entries[0].publishDate, '2026-12-23');
  assert.equal(nextPageUrl, 'https://law.xtu.edu.cn/s/xsyg/24.htm');
});

test('mergeLecturesIncremental preserves historical lectures and previously parsed event_time', () => {
  const oldItem: LectureItem = {
    id: 'xtu_law_8000',
    title: '旧讲座',
    raw_title: '旧讲座',
    series: '',
    speaker: '张三',
    publish_date: '2026-09-15',
    event_time: '2026-09-18 19:00',
    location: '法学院模拟法庭',
    meeting_id: '',
    poster_url: '',
    poster_urls: [],
    source_url: 'https://law.xtu.edu.cn/info/1094/8000.htm',
    is_review: false,
    time_source: 'POSTER_VISION',
    parse_confidence: 'high',
  };
  const updatedOld: LectureItem = { ...oldItem, event_time: '', location: '', time_source: 'UNKNOWN', parse_confidence: 'low' };
  const merged = mergeLecturesIncremental([oldItem], [updatedOld]);
  assert.equal(merged.length, 1);
  assert.equal(merged[0].event_time, '2026-09-18 19:00');
  assert.equal(merged[0].location, '法学院模拟法庭');
});

test('mergeAndPruneCfps keeps ongoing items, dedupes reprints, and prunes old expired items', () => {
  const base: CfpItem = {
    id: 'cfp_1',
    title: '2027年中国法学会民法学研究会年会征文启事',
    category: '会议',
    organizer: '中国法学会民法学研究会',
    discipline_tags: ['民商法'],
    deadline: '2027-04-30',
    email: 'a@law.org.cn',
    requirements: '',
    source_url: 'https://a.example.com/1',
    publish_date: '2026-12-20',
  };
  const reprint: CfpItem = {
    ...base,
    id: 'cfp_2',
    title: '转发：2027年中国法学会民法学研究会年会征文启事',
    source_url: 'https://b.example.com/2',
  };
  const expired: CfpItem = {
    ...base,
    id: 'cfp_3',
    title: '已过期旧征文',
    organizer: '某机构',
    deadline: '2026-12-10',
    source_url: 'https://c.example.com/3',
  };
  const res = mergeAndPruneCfps([base, expired], [reprint], '2026-12-29', 7);
  assert.equal(res.length, 1);
  assert.equal(res[0].deadline, '2027-04-30');
  assert.equal(res[0].target_audience, '待确认');
});

test('config/cfp-queries.yaml keeps total queries <= 15 for Yuanbao 2000/month free quota', () => {
  const cfg = YAML.parse(readFileSync('config/cfp-queries.yaml', 'utf-8')) as {
    queries: Array<{ category: string; query: string }>;
  };
  assert.ok(Array.isArray(cfg.queries));
  assert.ok(cfg.queries.length >= 8 && cfg.queries.length <= 15, `Expected <=15 queries, got ${cfg.queries.length}`);
  // 必须包含面向研究生/硕博和法学会年会的高命中检索词
  const joined = cfg.queries.map((q) => q.query).join('\n');
  assert.match(joined, /法学研究生论坛/);
  assert.match(joined, /硕博/);
  assert.match(joined, /法学会/);
});

test('evaluateCfpAudience enforces master/student/open hard constraints and avoids false kills', () => {
  // 1) 明确保留：在读硕士 / 硕博 / 本硕博 / 研究生组
  const rMaster = evaluateCfpAudience({
    title: '第三届全国法学研究生论坛征文启事',
    requirements: '面向全国高校在读硕士研究生及博士研究生征稿',
  });
  assert.equal(rMaster.eligible, true);
  assert.equal(rMaster.target_audience, '研究生可投');

  const rGroup = evaluateCfpAudience({
    title: '第三届全国“法经科学”杯论文大赛',
    requirements: '设本科生组、研究生组、教师与实务组',
  });
  assert.equal(rGroup.eligible, true);
  assert.equal(rGroup.target_audience, '研究生可投');

  // 2) 明确保留：在校学生
  const rStudent = evaluateCfpAudience({
    title: '高校法科学生法治论文征集',
    requirements: '面向全国高校在校学生征文',
  });
  assert.equal(rStudent.eligible, true);
  assert.equal(rStudent.target_audience, '在校学生');

  // 3) 明确保留：不限对象 / 面向全社会 / 理论与实务界
  const rOpen = evaluateCfpAudience({
    title: '2027年人工智能法治研讨会征文',
    requirements: '面向法学理论界与实务界公开征稿，不限身份与职称',
  });
  assert.equal(rOpen.eligible, true);
  assert.equal(rOpen.target_audience, '不限对象');

  // 4) 避免误杀：正文未写明身份限制 -> 默认归为“待确认”并保留
  const rUnspecified = evaluateCfpAudience({
    title: '《法学》2027年度重点选题征稿启事',
    requirements: '偏重紧贴前沿热点，字数约1.6万-2.4万字，遵循《法学引注手册》。',
  });
  assert.equal(rUnspecified.eligible, true);
  assert.equal(rUnspecified.target_audience, '待确认');

  // 5) 严格剔除：仅限博士生（特别验证“博士研究生”不被误判为普通“研究生”！）
  const rPhd = evaluateCfpAudience({
    title: '第十届全国法学博士生学术论坛征文通知',
    requirements: '本次论坛仅限全国高校在读博士研究生参加',
  });
  assert.equal(rPhd.eligible, false);
  assert.equal(rPhd.exclude_kind, 'audience');

  // 6) 严格剔除：仅限高校教师或副高以上职称/行政职务
  const rTitle = evaluateCfpAudience({
    title: '天津市法学会专项课题申报通知',
    requirements: '须具有高级以上职称或处级以上行政职务',
  });
  assert.equal(rTitle.eligible, false);
  assert.equal(rTitle.exclude_kind, 'audience');

  const rFaculty = evaluateCfpAudience({
    title: '高校法学专任教师教学研究征文',
    requirements: '征稿对象：仅限高校在职专任教师，不接受在读硕士独作投稿',
  });
  assert.equal(rFaculty.eligible, false);
  assert.equal(rFaculty.exclude_kind, 'audience');

  // 7) 严格剔除：仅限实务界
  const rPractitioner = evaluateCfpAudience({
    title: '仲裁实务征文研讨会',
    requirements: '面向全市律师仲裁员和律师，要求具有丰富的仲裁案件办理经验的人员报名',
  });
  assert.equal(rPractitioner.eligible, false);
  assert.equal(rPractitioner.exclude_kind, 'audience');

  // 8) 严格剔除：仅限本科生专场（全国高校本科生 -> audience；全校本科生 -> scope）
  const rUndergrad = evaluateCfpAudience({
    title: '法治赋能十五五主题征文',
    requirements: '面向全国高校本科生举办主题征文活动',
  });
  assert.equal(rUndergrad.eligible, false);
  assert.equal(rUndergrad.exclude_kind, 'audience');

  const rCampusUndergrad = evaluateCfpAudience({
    title: '法治赋能十五五主题征文',
    requirements: '面向全校本科生举办主题征文活动',
  });
  assert.equal(rCampusUndergrad.eligible, false);
  assert.equal(rCampusUndergrad.exclude_kind, 'scope');

  // 9) 地域硬约束：保留中国大陆、中国香港、中国澳门；严格排除台湾地区及海外国家/地区
  const rHk = evaluateCfpAudience({
    title: '香港大学法律学院2027年大湾区商事仲裁学术研讨会征文启事',
    organizer: '香港大学法律学院',
    requirements: '面向中国大陆及港澳高校法学硕博研究生公开征稿',
    sourceUrl: 'https://www.law.hku.hk/cfp/2027-arbitration',
  });
  assert.equal(rHk.eligible, true);
  assert.equal(rHk.target_audience, '研究生可投');

  const rMacau = evaluateCfpAudience({
    title: '澳门大学法学院跨境数据法治研讨会征文启事',
    organizer: '澳门大学法学院',
    requirements: '欢迎两岸四地及海内外法学研究者投稿',
    sourceUrl: 'https://fll.um.edu.mo/cfp-2027',
  });
  assert.equal(rMacau.eligible, true);

  const rTaiwan = evaluateCfpAudience({
    title: '2027法律研討會徵稿啟事',
    organizer: '國立臺灣大學法律學院',
    requirements: '面向碩博研究生徵稿',
    sourceUrl: 'https://researcher.tw/cfp',
  });
  assert.equal(rTaiwan.eligible, false);
  assert.equal(rTaiwan.exclude_kind, 'region');

  const rIndia = evaluateCfpAudience({
    title: '2nd National Essay Writing Competition 2.0, DNLU Jabalpur',
    organizer: 'DNLU Jabalpur, Erudite Legal',
    requirements: 'Essays of 4,000-7,000 words on law and economics. Fee is ₹300.',
    sourceUrl: 'https://lawbhoomi.com/legal-opportunities-2026',
  });
  assert.equal(rIndia.eligible, false);
  assert.equal(rIndia.exclude_kind, 'region');

  const rUk = evaluateCfpAudience({
    title: 'Call for Papers: UCL Journal of Law and Jurisprudence, Volume 16 (2027)',
    organizer: 'UCL Journal of Law and Jurisprudence',
    requirements: 'Manuscripts must be original.',
    sourceUrl: 'https://advocatecouncilofindia.org/ucl-cfp',
  });
  assert.equal(rUk.eligible, false);
  assert.equal(rUk.exclude_kind, 'region');

  // 10) 纯法学学科硬约束：严格排除管理学、经济学、历史学、哲学、国际关系与泛人文社科
  const rMgmt = evaluateCfpAudience({
    title: '改革开放以来的理论创新与实践经验总结',
    organizer: '《管理世界》编委会、北京大学光华管理学院、清华大学经济管理学院',
    requirements: '征文须为原创中文作品，字数15000字以上',
    sourceUrl: 'http://www.mwm.net.cn/web/xq?docId=6360',
  });
  assert.equal(rMgmt.eligible, false);
  assert.equal(rMgmt.exclude_kind, 'discipline');

  const rEcon = evaluateCfpAudience({
    title: '第四届“中国农业制度案例研讨会”征文通知',
    organizer: '华南农业大学经济管理学院',
    requirements: '选题源自中国“三农”实践，参照农业经济体例',
    sourceUrl: 'https://cem.scau.edu.cn/2026/1228/page.htm',
  });
  assert.equal(rEcon.eligible, false);
  assert.equal(rEcon.exclude_kind, 'discipline');

  const rHistory = evaluateCfpAudience({
    title: '第十六届中国地方志学术年会征文通知',
    organizer: '中国地方志工作办公室 中国地方志学会',
    requirements: '未公开发表的原创学术文章',
    sourceUrl: 'https://www.cssn.cn/zjzg/t20261228.shtml',
  });
  assert.equal(rHistory.eligible, false);
  assert.equal(rHistory.exclude_kind, 'discipline');

  const rPanHumanities = evaluateCfpAudience({
    title: '“社文杯”粤港澳大湾区大学生(人文社科)学术征文比赛暨国际青年论坛',
    organizer: '香港法治发展交流协会、《大湾区社科前沿》编辑部、《南方法学》编辑部',
    requirements: '全体高校在读学生，本硕博分组评奖',
    sourceUrl: 'https://seiguan.com/callfs/8137.html',
  });
  assert.equal(rPanHumanities.eligible, false);
  assert.equal(rPanHumanities.exclude_kind, 'discipline');

  const rGenSocialSci = evaluateCfpAudience({
    title: '《青海社会科学》2027年重点选题',
    organizer: '青海省社会科学院',
    requirements: '《青海社会科学》是综合性人文社会科学学术期刊，欢迎投稿',
    sourceUrl: 'http://www.tibetology.ac.cn/2026-12/28/content.htm',
  });
  assert.equal(rGenSocialSci.eligible, false);
  assert.equal(rGenSocialSci.exclude_kind, 'discipline');

  // 正牌法学交叉学科（如经济法/法经科学）必须保留，避免误杀
  const rLawEcon = evaluateCfpAudience({
    title: '第三届全国“法经科学”杯论文大赛暨青年学术论坛征文',
    organizer: '《法律和经济科学》编辑部、四川数字经济与法治研究中心',
    requirements: '设研究生组，聚焦中国自主法学知识体系、数字法治与反垄断',
    sourceUrl: 'https://www.ealegal.cn/',
  });
  assert.equal(rLawEcon.eligible, true);
  assert.equal(rLawEcon.target_audience, '研究生可投');

  // 11) 开放范围硬约束：排除外校校内/转发通道、地方律协内部专场及已召开会议新闻综述；保留湘大本校与全国开放征文
  const rOtherForward = evaluateCfpAudience({
    title: '郑州大学关于组织参加大学生水利普法创意大赛的通知',
    organizer: '共青团郑州大学委员会',
    requirements: '面向全日制在校硕士研究生和博士研究生',
    sourceUrl: 'https://www5.zzu.edu.cn/tuan/info/1022/21457.htm',
  });
  assert.equal(rOtherForward.eligible, false);
  assert.equal(rOtherForward.exclude_kind, 'scope');

  const rCampusOnly = evaluateCfpAudience({
    title: '2027年法学院研究生学术征文比赛',
    organizer: '某大学法学院',
    requirements: '仅限本校全日制在读研究生参加，优秀论文推荐校内评优',
    sourceUrl: 'https://law.other.edu.cn/2027.htm',
  });
  assert.equal(rCampusOnly.eligible, false);
  assert.equal(rCampusOnly.exclude_kind, 'scope');

  const rXtuOwn = evaluateCfpAudience({
    title: '湘潭大学法学学部2027年研究生学术征文比赛',
    organizer: '湘潭大学法学学部',
    requirements: '面向本校全日制在读法学研究生征文',
    sourceUrl: 'https://fxxb.xtu.edu.cn/info/1091/9999.htm',
  });
  assert.equal(rXtuOwn.eligible, true);

  const rLocalBar = evaluateCfpAudience({
    title: '【刑诉专委】关于开展“刑事诉讼法修改草案专题交流会”主题征文及案例征集的通知',
    organizer: '成都市律师协会',
    requirements: '围绕刑事诉讼法修改草案提交主题征文与实务案例',
    sourceUrl: 'https://www.cdlawyers.org.cn/123',
  });
  assert.equal(rLocalBar.eligible, false);
  assert.equal(rLocalBar.exclude_kind, 'audience');

  const rRecap = evaluateCfpAudience({
    title: '第四届科技法学本硕博学术研讨会',
    organizer: '西南政法大学',
    requirements: '设置学生论坛、专家论坛等环节，围绕科技法学前沿问题交流研讨。',
    sourceUrl: 'https://www.cq.chinanews.com.cn/news/2026/1226/39-54879.html',
    deadline: null,
    email: '',
  });
  assert.equal(rRecap.eligible, false);
  assert.equal(rRecap.exclude_kind, 'noise');
});

test('dedupeCfpItems merges cross-source duplicates and prefers official domain', () => {
  const officialCopyright: CfpItem = {
    id: 'cfp_copyright_15',
    title: '第十五届全国大学生版权征文活动',
    category: '比赛',
    organizer: '国家版权局指导、中国版权协会主办',
    discipline_tags: ['知识产权'],
    deadline: '2027-03-15',
    email: 'zhengwen@csccn.org.cn',
    requirements: '面向全国高校本硕博在校生征稿。',
    source_url: 'https://www.ncac.gov.cn/',
    publish_date: '2026-12-15',
    target_audience: '研究生可投',
  };
  const variantCopyright: CfpItem = {
    id: 'cfp_yb_dup1',
    title: '关于开展第十五届全国大学生版权征文活动的通知',
    category: '比赛',
    organizer: '国家版权局',
    discipline_tags: ['知识产权'],
    deadline: '2027-03-15',
    email: '',
    requirements: '全国大学生版权征文通知',
    source_url: 'https://news.sohu.com/a/12345',
    publish_date: '2026-12-20',
    target_audience: '待确认',
  };
  const officialWhac: CfpItem = {
    id: 'cfp_whac_official',
    title: '武汉仲裁委员会“新修订仲裁法实施思考”主题征文',
    category: '会议',
    organizer: '武汉仲裁委员会',
    discipline_tags: ['民商法'],
    deadline: '2027-03-31',
    email: 'zw@whac.org.cn',
    requirements: '面向法学理论界与实务界公开征集仲裁法实施论文，字数1000-5000字。',
    source_url: 'https://www.whac.org.cn/cfp/2027',
    publish_date: '2026-12-24',
    target_audience: '不限对象',
  };
  const newsWhac: CfpItem = {
    id: 'cfp_20f93ee7',
    title: '武仲启动“我与武仲”主题征文活动',
    category: '会议',
    organizer: '武汉仲裁委员会(武汉国际仲裁中心)',
    discipline_tags: ['民商法'],
    deadline: '2027-03-31',
    email: 'zw@whac.org.cn',
    requirements: '征文设两个方向：“我与武仲30年”和“新修订仲裁法实施思考”。',
    source_url: 'https://3g.cjn.cn/Detail?id=5744032',
    publish_date: '2026-12-24',
    target_audience: '不限对象',
  };

  const { kept, duplicates } = dedupeCfpItems([variantCopyright, officialCopyright, newsWhac, officialWhac]);
  assert.equal(kept.length, 2);
  assert.equal(duplicates.length, 2);
  assert.ok(kept.some((x) => x.id === 'cfp_copyright_15'));
  assert.ok(kept.some((x) => x.id === 'cfp_whac_official'));
});

test('classifyLawDisciplines overrides hallucinated 民商法 and classifies administrative/environmental/arbitration accurately', () => {
  // 用户截图真实案例：行政法学研究会年会，即便 AI 误报 ["民商法"] 也必须纠偏为 宪法行政法
  assert.deepEqual(
    classifyLawDisciplines({
      title: '安徽省法学会行政法学研究会2027年学术年会征文通知',
      organizer: '安徽省法学会行政法学研究会',
      candidateTags: ['民商法'],
    }),
    ['宪法行政法']
  );

  // 武仲仲裁征文（含国际仲裁中心）：不应被标为民商法，应识别为 诉讼法 / 国际法
  assert.deepEqual(
    classifyLawDisciplines({
      title: '武仲启动“我与武仲”主题征文活动',
      organizer: '武汉仲裁委员会(武汉国际仲裁中心)',
      requirements: '围绕新修订仲裁法实施思考撰文',
      candidateTags: ['民商法'],
    }),
    ['诉讼法', '国际法']
  );

  // 长江保护法治研究：识别为 环境资源法
  assert.deepEqual(
    classifyLawDisciplines({
      title: '长江保护法治研究投稿指南',
      organizer: '长江保护法治研究编辑部',
      candidateTags: ['民商法'],
    }),
    ['环境资源法']
  );

  // 综合法治评论专栏（无民商法证据）：过滤幻觉民商法，回退为 法学综合
  assert.deepEqual(
    classifyLawDisciplines({
      title: '《法眼》征稿启事',
      organizer: '新法治报评论专栏《法眼》',
      requirements: '立足法治视角，聚焦社会热点与公共议题',
      candidateTags: ['民商法'],
    }),
    ['法学综合']
  );

  // 真正的民商法征文必须准确保留 民商法
  assert.deepEqual(
    classifyLawDisciplines({
      title: '2027年中国法学会民法学研究会暨公司法破产重整论坛征文',
      organizer: '中国法学会民法学研究会',
      candidateTags: ['民商法'],
    }),
    ['民商法']
  );
});

test('auditCfpItemsDryRun summarizes kept breakdown and dropped samples accurately', () => {
  const sample: CfpItem[] = [
    {
      id: '1',
      title: '法学硕士研究生学术论坛征文',
      category: '会议',
      organizer: '某法学院',
      discipline_tags: ['法学综合'],
      deadline: '2027-05-01',
      email: 'a@b.cn',
      requirements: '面向在读硕士研究生',
      source_url: 'https://example.com/1',
      publish_date: '2026-12-28',
    },
    {
      id: '2',
      title: '仅限律师仲裁实务研讨',
      category: '会议',
      organizer: '律协',
      discipline_tags: ['民商法'],
      deadline: '2027-05-01',
      email: '',
      requirements: '面向全市执业律师征稿',
      source_url: 'https://example.com/2',
      publish_date: '2026-12-28',
    },
  ];
  const rep = auditCfpItemsDryRun(sample, 14);
  assert.equal(rep.before_count, 2);
  assert.equal(rep.after_count, 1);
  assert.equal(rep.dropped_by_audience, 1);
  assert.equal(rep.audience_breakdown['研究生可投'], 1);
});

test('parseBodaDocumentListPage detects pinned old-date items, external WeChat links, and reverse pagination', () => {
  const html = `
    <ul>
      <li><a href="https://mp.weixin.qq.com/s/pinnedNotice1" title="湘潭大学法学学部2027年硕士研究生招生简章">招生简章</a><span class="time">2026-10-10</span></li>
      <li><a href="info/1091/8338.htm" style="font-weight:bold;color:#f50a0a;" title="法学学部2027年博士研究生招生综合能力考核成绩公示">博士公示</a><span class="time">2026-12-28</span></li>
      <li><a href="info/1091/8282.htm" title="常规较新通知">常规较新通知</a><span class="time">2026-12-25</span></li>
    </ul>
    <a href="tzgg/30.htm">下页</a>
  `;
  const { entries, nextPageUrl } = parseBodaDocumentListPage(html, 'https://fxxb.xtu.edu.cn/tzgg.htm', 'notice', 1);
  assert.equal(entries.length, 3);
  assert.equal(entries[0].isPinned, true); // 2026-10-10 早于后续 2026-12-28 -> 置顶识别成功！
  assert.equal(entries[0].isExternal, true);
  assert.equal(entries[1].isPinned, true); // 加粗标红 -> 置顶识别成功！
  assert.equal(entries[1].id, 'xtu_notice_8338');
  assert.equal(entries[2].isPinned, false);
  assert.equal(nextPageUrl, 'https://fxxb.xtu.edu.cn/tzgg/30.htm');
});

test('extractDocumentAttachments and parseBodaDocumentDetailPage resolve download.jsp, office/pdf links, and vsb PDF iframe', () => {
  const html = `
    <html><head><title>本科毕业论文管理手册-法学学部</title></head><body>
      <h1>湘潭大学法学学部本科毕业论文管理手册</h1>
      <div class="v_news_content">
        <p>各位同学请按要求提交学位论文。</p>
        <p><a href="../__local/A/12/rule.pdf">学位授予实施办法.pdf</a></p>
        <script>showVsbpdfIframe("/__local/B/34/embedded.pdf", 800, 600);</script>
      </div>
      <ul>
        <li>附件【<a href="/system/_content/download.jsp?urltype=news.DownloadAttachUrl&owner=1&wbfileid=99"><img src="/icon_doc.gif"></a><a href="/system/_content/download.jsp?urltype=news.DownloadAttachUrl&owner=1&wbfileid=99">申报表.docx</a>】</li>
        <li>附件【<a href="/system/_content/download.jsp?urltype=news.DownloadAttachUrl&owner=1&wbfileid=100">成绩汇总.xlsx</a>】</li>
        <li><a href="/system/_content/download.jsp?urltype=news.DownloadAttachUrl&owner=1&wbfileid=999"></a></li>
      </ul>
    </body></html>
  `;
  const detail = parseBodaDocumentDetailPage(html, 'https://fxxb.xtu.edu.cn/info/1121/8059.htm', '短标题');
  assert.equal(detail.fullTitle, '湘潭大学法学学部本科毕业论文管理手册');
  assert.match(detail.summary, /按要求提交学位论文/);
  assert.equal(detail.attachments.length, 4);
  assert.deepEqual(
    detail.attachments.map((a) => a.ext),
    ['pdf', 'docx', 'xlsx', 'pdf']
  );
  assert.ok(detail.attachments.every((a) => a.url.startsWith('https://fxxb.xtu.edu.cn/')));

  // Direct attachment extraction sanity: split icon+text anchor upgrades filename & ext, empty orphan skipped
  const atts = extractDocumentAttachments(html, 'https://fxxb.xtu.edu.cn/info/1121/8059.htm');
  assert.equal(atts[1].name, '申报表.docx');
  assert.equal(atts[1].ext, 'docx');
  assert.equal(atts[1].url, 'https://fxxb.xtu.edu.cn/system/_content/download.jsp?urltype=news.DownloadAttachUrl&owner=1&wbfileid=99');
});

test('tagNoticeByTitle, tagRuleByTitle, and mergeDocumentsIncremental work as expected', () => {
  assert.deepEqual(tagNoticeByTitle('法学学部2027年硕士研究生招生综合成绩公示'), ['招生', '公示']);
  assert.deepEqual(tagNoticeByTitle('关于2026年研究生国家奖学金评选的通知'), ['奖助']);
  assert.deepEqual(tagNoticeByTitle('湘潭大学法学刊物《金盾》第十一期征稿启事'), ['学术征稿']);
  assert.deepEqual(tagNoticeByTitle('关于组织开展2027年返家乡社会实践活动的通知'), ['活动']);

  assert.deepEqual(tagRuleByTitle('湘潭大学法学学部推荐优秀应届本科毕业生免试攻读研究生实施细则'), ['本科生', '推免转专业']);
  assert.deepEqual(tagRuleByTitle('法学一级学科硕士学位授予标准'), ['硕士', '学位授予']);
  assert.deepEqual(tagRuleByTitle('关于支持博士生科研成长的二十条举措'), ['博士']);
  assert.deepEqual(tagRuleByTitle('湘潭大学法学学部本科毕业论文管理手册'), ['本科生', '毕业论文']);

  const oldRule: NoticeOrRuleItem = {
    id: 'xtu_rule_100',
    channel: 'rule',
    title: '旧规章',
    publish_date: '2025-05-01',
    is_pinned: true,
    tags: ['硕士'],
    summary: '原有摘要',
    content_html: '<p>原有正文</p>',
    attachments: [{ name: 'old.pdf', url: 'https://fxxb.xtu.edu.cn/old.pdf', ext: 'pdf' }],
    source_url: 'https://fxxb.xtu.edu.cn/info/1121/100.htm',
    is_external: false,
  };
  const newRule: NoticeOrRuleItem = {
    id: 'xtu_rule_200',
    channel: 'rule',
    title: '新置顶规章',
    publish_date: '2024-09-01',
    is_pinned: true,
    tags: ['推免转专业'],
    summary: '新摘要',
    content_html: '<p>新正文</p>',
    attachments: [],
    source_url: 'https://fxxb.xtu.edu.cn/info/1121/200.htm',
    is_external: false,
  };
  const merged = mergeDocumentsIncremental([oldRule], [newRule], new Set(['xtu_rule_200']));
  assert.equal(merged.length, 2);
  assert.equal(merged[0].id, 'xtu_rule_200'); // 新置顶排首位
  assert.equal(merged[0].is_pinned, true);
  assert.equal(merged[1].id, 'xtu_rule_100'); // 旧规章取消置顶但保留
  assert.equal(merged[1].is_pinned, false);
});

test('pkulaw daily papers: whitelist name+aliases, 3-year window, history dedupe, 10-item cap & zero URLs', async () => {
  const cfg = loadCoreJournals('config/core-journals.json');
  assert.equal(cfg.journals.length, 74);

  const whitelist = buildJournalWhitelistIndex(cfg.journals);
  // 1) 白名单匹配同时兼容 name 与 aliases，以及中英文刊名
  assert.equal(whitelist.match('中国法学')?.name, '中国法学');
  assert.equal(whitelist.match('法律科学')?.name, '法律科学（西北政法大学学报）');
  assert.equal(whitelist.match('法律科学（西北政法大学学报）')?.name, '法律科学（西北政法大学学报）');
  assert.equal(whitelist.match('科技与法律')?.name, '科技与法律（中英文）');
  assert.equal(whitelist.match('china legal science')?.name, 'China Legal Science');
  assert.equal(whitelist.match('某非核心普刊'), null);

  // 2) 近三年发表年份过滤（2026 年基准 -> 2024~2026）
  assert.equal(isWithinRecentThreeYears(2026, 2026), true);
  assert.equal(isWithinRecentThreeYears(2024, 2026), true);
  assert.equal(isWithinRecentThreeYears(2023, 2026), false);
  assert.equal(isWithinRecentThreeYears(2027, 2026), false);

  // 3) 构造 16 条候选：含白名单别名、超 3 年旧文、非白名单、已推送历史重复、总目录噪声、12 条有效候选
  const history: PushedPapersHistory = {
    updated_at: '2026-12-29T00:00:00Z',
    entries: [
      {
        id: 'paper_old_pushed',
        fingerprint: buildPaperFingerprint('已推送过的旧论文标题', '中国法学'),
        push_date: '2026-12-29',
        title: '已推送过的旧论文标题',
        journal: '中国法学',
        publish_year: 2026,
      },
    ],
  };

  const candidates: RawJournalArticle[] = [
    // 应被剔除：非白名单期刊
    {
      title: '非核心期刊文章不应入选',
      authors: ['甲'],
      journal: '地方普法月刊',
      publish_year: 2026,
      issue: '第1期',
      abstract: '测试摘要',
      keywords: ['普法'],
    },
    // 应被剔除：超过近三年（2023）
    {
      title: '2023年的历史论文不应入选',
      authors: ['乙'],
      journal: '中国法学',
      publish_year: 2023,
      issue: '第2期',
      abstract: '历史文章',
      keywords: ['民法'],
    },
    // 应被剔除：历史已推送去重
    {
      title: '已推送过的旧论文标题',
      authors: ['丙'],
      journal: '中国法学',
      publish_year: 2026,
      issue: '第4期',
      abstract: '重复推送测试',
      keywords: ['刑法'],
    },
    // 应被剔除：总目录/征稿启事非论文条目
    {
      title: '《法学研究》第四十八卷（2026年）总目录',
      authors: [],
      journal: '法学研究',
      publish_year: 2026,
      issue: '第6期',
      abstract: '',
      keywords: [],
    },
    // 12 篇合规候选（含 alias「法律科学」）
    ...[
      ['中国犯罪参与体系单一制的规范属性论证成', '黄明儒', '中国法学', 2026, '第5期', '刑法规范属性与单一正犯体系研究'],
      ['亲属扶养的理论构造及规范展开', '夏江皓', '中国法学', 2026, '第5期', '民法典婚姻家庭编亲属扶养规则展开'],
      ['“适当联系”国际民事管辖权的规制功能与制度展开', '黄志慧', '法学研究', 2026, '第6期', '涉外法治与国际民事管辖权研究'],
      ['“金析为证”的实践省察与风险规制', '郭华', '中外法学', 2026, '第5期', '刑事诉讼资金查控证据规则研究'],
      ['刑事速裁程序的实践困境与二元化模式', '赵欣', '中外法学', 2026, '第5期', '刑事速裁程序诉讼目的与二元化构造'],
      ['《生态环境法典》与气候法学理论体系的建构', '秦天宝', '法律科学', 2026, '第4期', '生态环境法典与气候法学理论体系构建'],
      ['刑事案件事实的综合判断', '张明楷', '法律科学', 2026, '第4期', '刑法不法与责任事实综合判断'],
      ['人工智能训练数据合法性判断的规范构造', '申荣荣', '行政法学研究', 2026, '第6期', '数字法治与人工智能训练数据治理'],
      ['实质性化解行政争议的制度因应与法治保障', '江必新', '行政法学研究', 2026, '第6期', '行政诉讼实质性化解行政争议机制'],
      ['反垄断法视域下平台算法共谋的规制路径', '王健', '比较法研究', 2025, '第3期', '反垄断与平台经济法算法共谋规制'],
      ['生成式人工智能作品的著作权归属研究', '吴汉东', '知识产权', 2025, '第2期', '人工智能生成内容与著作权法制度'],
      ['数字时代个人信息保护的民事救济体系', '程啸', '清华法学', 2024, '第6期', '民法典个人信息保护与数据法益'],
    ].map(([title, author, journal, year, issue, abs]) => ({
      title: String(title),
      authors: [String(author)],
      journal: String(journal),
      publish_year: Number(year),
      issue: String(issue),
      abstract: String(abs),
      keywords: ['法学研究'],
    })),
  ];

  const selected = selectDailyPapersFromCandidates({
    candidates,
    whitelist,
    history,
    pushDate: '2026-12-30',
    dailyCount: 10,
  });

  // 严格截断 10 篇
  assert.equal(selected.length, 10);
  // 白名单别名规范化为标准刊名
  const lawSci = selected.find((p) => p.title.includes('生态环境法典'));
  assert.ok(lawSci);
  assert.equal(lawSci.journal, '法律科学（西北政法大学学报）');
  assert.ok(lawSci.discipline_tags.includes('环境资源法'));
  // 严格不含任何外部 URL 字段，仅保留规定 10 字段
  const expectedKeys = [
    'abstract',
    'authors',
    'discipline_tags',
    'id',
    'issue',
    'journal',
    'keywords',
    'publish_year',
    'push_date',
    'title',
  ];
  for (const p of selected) {
    assert.deepEqual(Object.keys(p).sort(), expectedKeys);
    assert.equal(p.push_date, '2026-12-30');
  }

  // 4) 30 天归档窗口与按 push_date 倒序
  const archive = mergeDailyPapersArchive(
    [
      { ...selected[0], id: 'paper_expired_day', push_date: '2026-11-15' },
      { ...selected[1], id: 'paper_recent_day', push_date: '2026-12-20' },
    ],
    selected.slice(0, 2),
    '2026-12-30',
    30
  );
  assert.equal(archive.items.some((i) => i.id === 'paper_expired_day'), false);
  assert.equal(archive.items.some((i) => i.id === 'paper_recent_day'), true);
  assert.equal(archive.items[0].push_date, '2026-12-30');

  // 5) CLI 文本与 JSON 解析均自动剥离外部 URL
  const parsedFromText = parsePkulawArticlesPayload(
    `- 中国犯罪参与体系单一制的规范属性论证成\n  黄明儒 中国法学 2026 第5期\n  https://www.pkulaw.com/qikan/abc.html?way=mcp\n  关键词：犯罪参与体系、刑法规范属性`,
    '中国法学'
  );
  assert.equal(parsedFromText.length, 1);
  assert.equal(parsedFromText[0].publish_year, 2026);
  assert.equal(parsedFromText[0].issue, '第5期');
  assert.equal('url' in parsedFromText[0], false);

  // 6) 未配置 PKULAW_MCP_AUTHORIZATION 时优雅跳过不报错
  const skippedRes = await syncDailyCorePapers({ authorization: '', dryRun: true });
  assert.equal(skippedRes.skipped, true);
});
