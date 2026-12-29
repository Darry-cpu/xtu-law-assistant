import test from 'node:test';
import assert from 'node:assert/strict';
import {
  parseLectureTitle,
  fixCrossYearDate,
  parseXtuListPage,
  mergeLecturesIncremental,
  type LectureItem,
} from '../src/adapters/xtu-law.ts';
import { mergeAndPruneCfps, type CfpItem } from '../src/parsers/cfp-yuanbao.ts';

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
});
