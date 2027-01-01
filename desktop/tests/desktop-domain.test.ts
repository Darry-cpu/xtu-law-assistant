import assert from 'node:assert/strict';
import test from 'node:test';
import {
  availableYearCodes,
  defaultYearForDate,
  pacingAdvice,
  yearCodeForEventDate,
} from '../dist-electron/shared/academicYearRule.js';
import {
  decodeShareCode,
  detectClipboardCandidate,
  encodeShareCode,
  encodeShareMessage,
  sanitizeApiKey,
} from '../dist-electron/shared/apiConfigShareCodec.js';
import { expandedDisciplineLabel, matchLawFuzzyScore } from '../dist-electron/shared/lawFuzzySearch.js';
import {
  dedupeCachedCfps,
  evaluateCfpAudience,
  sanitizeDisplayText,
  sanitizeRequirements,
} from '../dist-electron/shared/cfpAudienceFilter.js';
import { classifyLawDisciplines } from '../dist-electron/shared/lawDisciplineClassifier.js';
import {
  parseDailyPapersJsonPayload,
  parseNoticesJsonPayload,
  parseRulesJsonPayload,
  tagNoticeByTitle,
  tagRuleByTitle,
} from '../dist-electron/electron/store.js';
import { daysUntilDeadline, resolveLectureStatus } from '../dist-electron/shared/lectureStatus.js';
import { extractDeadlineIso, looksLikeCfpClipboard, parseOfflineCfpRegex } from '../dist-electron/electron/cfpParser.js';
import { parseMcpResponseJson, parsePkulawArticlesPayload } from '../dist-electron/electron/pkulawPapers.js';
import { extractLectureScheduleFromOcrText, normalizeWinRtChineseOcrText } from '../dist-electron/electron/ocr.js';
import {
  computeAhashFromLuma64,
  evaluateL1Verification,
  hammingDistance,
  sanitizeFileName,
} from '../dist-electron/electron/photoArchive.js';
import {
  buildDownloadCandidates,
  isNewerVersion,
  parseWindowsReleaseJson,
} from '../dist-electron/electron/updater.js';

test('LawFuzzySearch: broad civil/commercial cluster & typo tolerance', () => {
  assert.equal(expandedDisciplineLabel('民商法'), '民商法');
  assert.ok(matchLawFuzzyScore('民商法', '公司法修订与破产重整实践') > 0);
  assert.ok(matchLawFuzzyScore('民商法', '数据的法律性质与数据法的体系', '齐爱民') > 0);
  assert.ok(matchLawFuzzyScore('刑法', '总体国家安全观下的涉外犯罪治理') > 0);
  assert.ok(matchLawFuzzyScore('数字法', '人工智能大模型算法合规与个人信息保护') > 0);
  assert.equal(matchLawFuzzyScore('海商法', '完全无关的宪法史讲座'), 0);
});

test('AcademicYearRule: Sep 1 to Jun 30 rollover and pacing advice', () => {
  assert.equal(defaultYearForDate(new Date(2026, 8, 1)).yearCode, '2026-2027'); // Sep 1
  assert.equal(defaultYearForDate(new Date(2027, 5, 30)).yearCode, '2026-2027'); // Jun 30
  assert.equal(defaultYearForDate(new Date(2027, 6, 15)).isSummerBreak, true); // Jul 15
  assert.equal(yearCodeForEventDate('2026-12-27'), '2026-2027');
  assert.equal(yearCodeForEventDate('2027-03-10'), '2026-2027');
  assert.ok(availableYearCodes(new Date(2026, 11, 29), ['2022-2023']).includes('2022-2023'));
  assert.match(pacingAdvice(8, 8, '2026-2027', new Date(2026, 11, 29)), /已达标/);
  assert.match(pacingAdvice(2, 8, '2026-2027', new Date(2027, 5, 10)), /仅剩 20 天/);
});

test('LectureStatusResolver: upcoming, ongoing, ended, unknown, deadline countdown', () => {
  const now = new Date(2026, 11, 29, 15, 0, 0); // 2026-12-29 15:00
  assert.equal(resolveLectureStatus('2026-12-30 19:00', '2026-12-28', false, now), 'UPCOMING');
  assert.equal(resolveLectureStatus('2026-12-29 14:30', '2026-12-28', false, now), 'ONGOING');
  assert.equal(resolveLectureStatus('2026-12-27 19:00', '2026-12-25', false, now), 'ENDED');
  assert.equal(resolveLectureStatus('', '2026-12-28', false, now), 'UNKNOWN_TIME');
  assert.equal(resolveLectureStatus('', '2026-12-28', true, now), 'ENDED');
  assert.equal(daysUntilDeadline('2026-12-31', now), 2);
  assert.equal(daysUntilDeadline('2026-12-28', now), -1);
});

test('ApiConfigShareCodec: Android v1.3 XTULAW_CFG_V1 interoperability & clipboard sniffer', () => {
  assert.equal(sanitizeApiKey('Authorization: Bearer "sk-abc1234567890123456789"'), 'sk-abc1234567890123456789');

  const code = encodeShareCode({
    yuanbaoApiKey: 'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4',
    yuanbaoApiUrl: 'https://api.wsa.cloud.tencent.com/SearchPro',
    byokApiKey: 'sk-deepseek-test-key-1234567890',
    byokBaseUrl: 'https://api.deepseek.com/v1',
    byokTextModel: 'deepseek-chat',
    byokVisionModel: '', // DeepSeek has no vision model, must stay empty
  });
  assert.ok(code.startsWith('XTULAW_CFG_V1:'));
  const decoded = decodeShareCode(encodeShareMessage({
    yuanbaoApiKey: 'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4',
    yuanbaoApiUrl: 'https://api.wsa.cloud.tencent.com/SearchPro',
    byokApiKey: 'sk-deepseek-test-key-1234567890',
    byokBaseUrl: 'https://api.deepseek.com/v1',
    byokTextModel: 'deepseek-chat',
    byokVisionModel: '',
  }));
  assert.ok(decoded);
  assert.equal(decoded.yuanbaoApiKey, 'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4');
  assert.equal(decoded.byokTextModel, 'deepseek-chat');
  assert.equal(decoded.byokVisionModel, '');

  const c1 = detectClipboardCandidate(code, { yuanbaoApiKey: '', byokApiKey: '' });
  assert.equal(c1?.kind, 'shareCode');
  const c2 = detectClipboardCandidate('0123456789abcdef0123456789abcdef.AbCdEf1234567890', {
    yuanbaoApiKey: '',
    byokApiKey: '',
  });
  assert.equal(c2?.kind, 'zhipuKey');
  const c3 = detectClipboardCandidate('a0b1c2d3e4f5a0b1c2d3e4f5a0b1c2d3', {
    yuanbaoApiKey: '',
    byokApiKey: '',
  });
  assert.equal(c3?.kind, 'yuanbaoHexKey');
  assert.equal(detectClipboardCandidate('https://mp.weixin.qq.com/s/abcdef1234567890', { yuanbaoApiKey: '', byokApiKey: '' }), null);
});

test('CFP offline parser: filters phone status bar & extracts deadline/email/category', () => {
  assert.equal(looksLikeCfpClipboard('XTULAW_CFG_V1:eyJ5ayI6IjEyMzQifQ'), false);
  assert.equal(looksLikeCfpClipboard('https://mp.weixin.qq.com/s/xyz12345'), true);
  assert.equal(looksLikeCfpClipboard('第十届数字法学征文启事，投稿邮箱 law@xtu.edu.cn，截稿日期2027年3月15日'), true);

  const sampleOcr = [
    '13:56',
    '2026年12月28日 13:50',
    '关于举办2027年湘潭大学民商法学术年会暨征文启事',
    '主办单位：湘潭大学法学学部',
    '投稿截止：2027年4月20日',
    '投稿邮箱：xtulaw_cfp@163.com',
    '欢迎各位师生围绕公司法与数据财产权投稿。',
  ].join('\n');

  const draft = parseOfflineCfpRegex(sampleOcr);
  assert.equal(draft.title, '关于举办2027年湘潭大学民商法学术年会暨征文启事');
  assert.equal(draft.deadline, '2027-04-20');
  assert.equal(draft.email, 'xtulaw_cfp@163.com');
  assert.equal(draft.category, '会议');
  assert.match(draft.disciplineTags, /民商法/);

  assert.equal(extractDeadlineIso('征文截止日期：3月18日', new Date(2026, 11, 29)), '2027-03-18');
});

test('Offline poster OCR schedule extraction: time, room, meeting ID & cross-year rollover', () => {
  const posterOcr = [
    '湘潭大学法学学部 韶风法学名家讲坛2026年第94期',
    '数据的法律性质与数据法的体系',
    '时 间：2026年12月27日晚上19:00',
    '地 点：法学楼东附楼一楼模拟法庭',
    '主讲人：齐爱民 教授',
    '腾讯会议：865-234-910',
  ].join('\n');

  const ext = extractLectureScheduleFromOcrText(posterOcr, '2026-12-24');
  assert.equal(ext.eventTime, '2026-12-27 19:00');
  assert.equal(ext.location, '法学楼东附楼一楼模拟法庭');
  assert.equal(ext.meetingId, '865234910');

  const rollover = extractLectureScheduleFromOcrText('时间：1月8日下午3点半\n地点：法学楼711会议室', '2026-12-28');
  assert.equal(rollover.eventTime, '2027-01-08 15:30');
  assert.equal(rollover.location, '法学楼711会议室');

  // WinRT OCR CJK spaced output normalization
  const winRtRaw = '时 间 ： 2 0 2 6 年 1 2 月 2 7 日 晚 上 1 9 ： 0 0\n地 点 ： 法 学 楼 主 楼 2 0 2 会 议 室\nEmail: law_cfp@xtu.edu.cn';
  const normalized = normalizeWinRtChineseOcrText(winRtRaw);
  const winRtExt = extractLectureScheduleFromOcrText(normalized, '2026-12-25');
  assert.equal(winRtExt.eventTime, '2026-12-27 19:00');
  assert.equal(winRtExt.location, '法学楼主楼202会议室');
  assert.match(normalized, /law_cfp@xtu\.edu\.cn/);
});

test('PhotoArchive L1 verification: aHash, hamming distance, EXIF & duplicate detection', () => {
  const gradient = Array.from({ length: 64 }, (_, i) => i * 4);
  const hashA = computeAhashFromLuma64(gradient);
  const hashB = computeAhashFromLuma64(gradient.map((v, i) => (i === 0 ? v + 1 : v)));
  assert.equal(hashA.length, 16);
  assert.equal(hammingDistance(hashA, hashB), 0);

  const now = new Date(2026, 11, 29, 19, 30, 0).getTime();
  const ok = evaluateL1Verification({
    exifTimeMs: now - 30 * 60_000,
    eventDateIso: '2026-12-29',
    nowMs: now,
    newAhash: hashA,
    existingFingerprints: [],
  });
  assert.equal(ok.status, 'VERIFIED');

  const dup = evaluateL1Verification({
    exifTimeMs: now - 30 * 60_000,
    eventDateIso: '2026-12-29',
    nowMs: now,
    newAhash: hashA,
    existingFingerprints: [{ indexInYear: 1, title: '旧讲座', ahashHex: hashB }],
  });
  assert.equal(dup.status, 'PENDING_REVIEW');
  assert.equal(dup.duplicate?.title, '旧讲座');

  const noExif = evaluateL1Verification({
    exifTimeMs: null,
    eventDateIso: '2026-12-29',
    nowMs: now,
    newAhash: hashA,
    existingFingerprints: [],
  });
  assert.equal(noExif.status, 'PENDING_REVIEW');
  assert.equal(sanitizeFileName('a/b:c*d?e'), 'a_b_c_d_e');
});

test('Updater: version comparison, Windows asset selection & 5 China mirrors', () => {
  assert.equal(isNewerVersion('v1.4.0', '1.3.0'), true);
  assert.equal(isNewerVersion('1.3.0', '1.3.0'), false);
  assert.equal(isNewerVersion('1.2.9', '1.3.0'), false);

  const info = parseWindowsReleaseJson(
    JSON.stringify({
      tag_name: 'v1.4.0',
      name: '湘大法学助手 v1.4.0',
      body: '## 新特性\n- 支持 Windows 原生离线 OCR',
      html_url: 'https://github.com/Darry-cpu/xtu-law-assistant/releases/tag/v1.4.0',
      published_at: '2027-01-05T08:00:00Z',
      assets: [
        { name: 'app-v1.4.0.apk', size: 24_000_000, browser_download_url: 'https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v1.4.0/app.apk' },
        { name: 'xtu-law-assistant-win-setup.exe', size: 78_000_000, browser_download_url: 'https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v1.4.0/xtu-law-assistant-win-setup.exe' },
      ],
    }),
    '1.3.0'
  );
  assert.ok(info);
  assert.equal(info.versionName, '1.4.0');
  assert.match(info.downloadUrl, /win-setup\.exe$/);

  const mirrors = buildDownloadCandidates(info.downloadUrl);
  assert.equal(mirrors.length, 6);
  assert.match(mirrors[0].url, /^https:\/\/gh-proxy\.org\//);
  assert.equal(mirrors[5].url, info.downloadUrl);
});

test('CfpAudienceFilter (desktop): enforces master/student/open rules consistently', () => {
  assert.equal(
    evaluateCfpAudience({ title: '全国法学研究生论坛征文', requirements: '面向在读硕士研究生' }).targetAudience,
    '研究生可投'
  );
  assert.equal(
    evaluateCfpAudience({ title: '全国博士生法学论坛征文', requirements: '仅限在读博士研究生投稿' }).eligible,
    false
  );
  assert.equal(
    evaluateCfpAudience({ title: '仲裁实务征文', requirements: '面向全市执业律师征稿' }).eligible,
    false
  );
  assert.equal(
    evaluateCfpAudience({ title: '高校专项课题通知', requirements: '须具有副高级以上职称' }).eligible,
    false
  );
  assert.equal(
    evaluateCfpAudience({ title: '法学院主题征文', requirements: '面向全校本科生征文' }).eligible,
    false
  );
  const openDefault = evaluateCfpAudience({ title: '《法学》2027重点选题征稿', requirements: '1.5万字以上' });
  assert.equal(openDefault.eligible, true);
  assert.equal(openDefault.targetAudience, '待确认');

  // 地域与纯法学学科硬约束
  assert.equal(
    evaluateCfpAudience({
      title: '香港大学法律学院商事仲裁征文启事',
      organizer: '香港大学法律学院',
      requirements: '面向法学硕博研究生',
      sourceUrl: 'https://www.law.hku.hk/cfp',
    }).eligible,
    true
  );
  assert.equal(
    evaluateCfpAudience({
      title: '澳门大学法学院跨境数据法治研讨会征文',
      organizer: '澳门大学法学院',
      sourceUrl: 'https://fll.um.edu.mo/cfp',
    }).eligible,
    true
  );
  assert.equal(
    evaluateCfpAudience({
      title: '2027法律研討會徵稿',
      sourceUrl: 'https://researcher.tw/cfp',
    }).excludeKind,
    'region'
  );
  assert.equal(
    evaluateCfpAudience({
      title: 'Call for Papers: UCL Journal of Law and Jurisprudence',
      organizer: 'UCL',
      sourceUrl: 'https://advocatecouncilofindia.org/ucl',
    }).excludeKind,
    'region'
  );
  assert.equal(
    evaluateCfpAudience({
      title: '改革开放以来的理论创新与实践经验总结',
      organizer: '《管理世界》编委会、北京大学光华管理学院',
      sourceUrl: 'http://www.mwm.net.cn/web/xq',
    }).excludeKind,
    'discipline'
  );
  assert.equal(
    evaluateCfpAudience({
      title: '第十六届中国地方志学术年会征文通知',
      organizer: '中国地方志学会',
      sourceUrl: 'https://www.cssn.cn/zjzg/1.shtml',
    }).excludeKind,
    'discipline'
  );
  assert.equal(
    evaluateCfpAudience({
      title: '“社文杯”粤港澳大湾区大学生(人文社科)学术征文比赛',
      organizer: '香港法治发展交流协会、《大湾区社科前沿》编辑部',
      sourceUrl: 'https://seiguan.com/callfs/8137.html',
    }).excludeKind,
    'discipline'
  );

  // 开放范围、地方律协与跨源语义去重
  assert.equal(
    evaluateCfpAudience({
      title: '郑州大学关于组织参加大学生水利普法创意大赛的通知',
      organizer: '共青团郑州大学委员会',
      requirements: '面向全日制在校硕士研究生',
      sourceUrl: 'https://www5.zzu.edu.cn/tuan/info/1022/21457.htm',
    }).excludeKind,
    'scope'
  );
  assert.equal(
    evaluateCfpAudience({
      title: '【刑诉专委】关于开展“刑事诉讼法修改草案专题交流会”主题征文及案例征集的通知',
      organizer: '成都市律师协会',
      requirements: '围绕刑事诉讼法修改草案提交主题征文',
      sourceUrl: 'https://www.cdlawyers.org.cn/1',
    }).excludeKind,
    'audience'
  );

  const deduped = dedupeCachedCfps([
    {
      id: 'cfp_dup_news',
      title: '关于开展第十五届全国大学生版权征文活动的通知',
      category: '比赛',
      organizer: '国家版权局',
      disciplineTags: '知识产权',
      deadline: '2027-03-15',
      email: '',
      requirements: '全国大学生版权征文',
      sourceUrl: 'https://news.sohu.com/a/1',
      publishDate: '2026-12-20',
      isManualWechat: false,
      syncedAt: 1,
      targetAudience: '待确认',
    },
    {
      id: 'cfp_copyright_15',
      title: '第十五届全国大学生版权征文活动',
      category: '比赛',
      organizer: '国家版权局指导、中国版权协会主办',
      disciplineTags: '知识产权',
      deadline: '2027-03-15',
      email: 'zhengwen@csccn.org.cn',
      requirements: '面向全国高校本硕博在校生',
      sourceUrl: 'https://www.ncac.gov.cn/',
      publishDate: '2026-12-15',
      isManualWechat: false,
      syncedAt: 1,
      targetAudience: '研究生可投',
    },
  ]);
  assert.equal(deduped.length, 1);
  assert.equal(deduped[0].id, 'cfp_copyright_15');

  // 字段净化：去除 Markdown 星号、截断日期及提示词占位符
  assert.equal(sanitizeDisplayText('**江苏省法学会   (2026-12'), '江苏省法学会');
  assert.equal(sanitizeRequirements('100字以内字数/引注/邮件命名要求'), '');
  assert.equal(sanitizeRequirements('投稿要求**'), '');
});

test('Desktop Notices & Rules parsing: tags, attachments & URL scheme safety', () => {
  assert.deepEqual(tagNoticeByTitle('法学学部2027年硕士研究生招生综合成绩公示'), ['招生', '公示']);
  assert.deepEqual(tagRuleByTitle('法学一级学科硕士学位授予标准'), ['硕士', '学位授予']);

  const notices = parseNoticesJsonPayload(
    JSON.stringify({
      items: [
        {
          id: 'xtu_notice_8338',
          title: '博士生招生考核成绩公示',
          publish_date: '2026-12-28',
          is_pinned: true,
          tags: [],
          summary: '考核成绩如下',
          content_html: '<p>正文</p>',
          attachments: [
            { name: '成绩表.xlsx', url: 'https://fxxb.xtu.edu.cn/a.xlsx', ext: 'xlsx' },
            { name: '恶意链接', url: 'javascript:alert(1)', ext: 'pdf' },
          ],
          source_url: 'https://fxxb.xtu.edu.cn/info/1091/8338.htm',
          is_external: false,
        },
      ],
    })
  );
  assert.equal(notices.length, 1);
  assert.equal(notices[0].attachments.length, 1); // javascript: attachment stripped!
  assert.equal(notices[0].attachments[0].ext, 'xlsx');
  assert.match(notices[0].tags, /招生/);
  assert.match(notices[0].tags, /公示/);

  const rules = parseRulesJsonPayload(
    JSON.stringify({
      items: [
        {
          id: 'xtu_rule_8059',
          title: '湘潭大学法学学部本科毕业论文管理手册',
          publish_date: '2026-10-27',
          is_pinned: false,
          tags: [],
          summary: '论文规范',
          content_html: '<p>正文</p>',
          attachments: [{ name: '模板.zip', url: 'https://fxxb.xtu.edu.cn/t.zip', ext: 'zip' }],
          source_url: 'https://fxxb.xtu.edu.cn/info/1121/8059.htm',
          is_external: false,
        },
      ],
    })
  );
  assert.equal(rules.length, 1);
  assert.match(rules[0].tags, /本科生/);
  assert.match(rules[0].tags, /毕业论文/);
});

test('LawDisciplineClassifier (desktop): fixes hallucinated 民商法 and classifies accurately', () => {
  assert.deepEqual(
    classifyLawDisciplines({
      title: '安徽省法学会行政法学研究会2027年学术年会征文通知',
      organizer: '安徽省法学会行政法学研究会',
      candidateTags: ['民商法'],
    }),
    ['宪法行政法']
  );
  assert.deepEqual(
    classifyLawDisciplines({
      title: '长江保护法治研究投稿指南',
      organizer: '长江保护法治研究编辑部',
      candidateTags: ['民商法'],
    }),
    ['环境资源法']
  );
  assert.deepEqual(
    classifyLawDisciplines({
      title: '《法眼》征稿启事',
      organizer: '新法治报评论专栏',
      candidateTags: ['民商法'],
    }),
    ['法学综合']
  );
});

test('Desktop Daily Papers parsing: pure metadata, auto-discipline fallback & zero URLs', () => {
  const papers = parseDailyPapersJsonPayload(
    JSON.stringify({
      items: [
        {
          id: 'paper_001',
          push_date: '2026-12-30',
          title: '中国犯罪参与体系单一制的规范属性论证成',
          authors: ['黄明儒'],
          journal: '中国法学',
          publish_year: 2026,
          issue: '第5期',
          abstract: '围绕刑法规范属性与二元形式单一正犯体系展开论证。',
          keywords: ['犯罪参与体系', '刑法规范属性'],
          discipline_tags: ['刑法'],
        },
        {
          id: 'paper_002',
          push_date: '2026-12-30',
          title: '实质性化解行政争议的制度因应与法治保障',
          authors: ['江必新'],
          journal: '行政法学研究',
          publish_year: 2026,
          issue: '第6期',
          abstract: '系统总结新时代行政诉讼实质性化解行政争议的制度经验。',
          keywords: ['行政诉讼'],
        },
      ],
    })
  );
  assert.equal(papers.length, 2);
  assert.equal(papers[0].journal, '中国法学');
  assert.deepEqual(papers[0].authors, ['黄明儒']);
  assert.deepEqual(papers[0].disciplineTags, ['刑法']);
  assert.ok(papers[1].disciplineTags.includes('宪法行政法'));
  assert.equal('url' in papers[0], false);
  assert.equal('sourceUrl' in papers[0], false);
});

test('PKULaw MCP SSE/JSON parsing & share code pkulawApiKey round-trip', () => {
  const sse = [
    'event: message',
    'data: {"jsonrpc":"2.0","id":1,"result":{"tools":[{"name":"search_journal_articles"}]}}',
  ].join('\n');
  const parsed = parseMcpResponseJson(sse);
  assert.ok(parsed && typeof parsed.result === 'object');

  const articles = parsePkulawArticlesPayload(
    JSON.stringify({
      items: [
        {
          title: '民法典合同编通则司法解释评析',
          authors: ['王利明'],
          journal: '中国法学',
          publish_year: 2026,
          issue: '3',
          abstract: '系统分析合同编通则司法解释的制度创新。',
          keywords: ['民法典', '合同编'],
        },
      ],
    }),
    '中国法学'
  );
  assert.equal(articles.length, 1);
  assert.equal(articles[0].issue, '第3期');

  const code = encodeShareCode({
    yuanbaoApiKey: '',
    yuanbaoApiUrl: '',
    byokApiKey: '',
    byokBaseUrl: '',
    byokTextModel: '',
    byokVisionModel: '',
    pkulawApiKey: 'Bearer pkulaw_demo_token_9876543210',
  });
  const decoded = decodeShareCode(code);
  assert.ok(decoded);
  assert.equal(decoded?.pkulawApiKey, 'pkulaw_demo_token_9876543210');
});
