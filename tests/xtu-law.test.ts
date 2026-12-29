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
  auditCfpItemsDryRun,
  evaluateCfpAudience,
  mergeAndPruneCfps,
  type CfpItem,
} from '../src/parsers/cfp-yuanbao.ts';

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

  // 8) 严格剔除：仅限本科生专场
  const rUndergrad = evaluateCfpAudience({
    title: '法治赋能十五五主题征文',
    requirements: '面向全校本科生举办主题征文活动',
  });
  assert.equal(rUndergrad.eligible, false);
  assert.equal(rUndergrad.exclude_kind, 'audience');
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
