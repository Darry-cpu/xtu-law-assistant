import * as cheerio from 'cheerio';
import { createHash } from 'node:crypto';
import { formatIsoDate, parseIsoDate } from '../shared/academicYearRule';
import { sanitizeApiKey } from '../shared/apiConfigShareCodec';
import {
  dedupeCachedCfps,
  evaluateCfpAudience,
  inferAudienceForManual,
  sanitizeDisplayText,
  sanitizeEmail,
  sanitizeRequirements,
} from '../shared/cfpAudienceFilter';
import { classifyLawDisciplinesCsv } from '../shared/lawDisciplineClassifier';
import {
  DEFAULT_YUANBAO_URL,
  type AppSettings,
  type CachedCfp,
  type ParsedCfpDraft,
} from '../shared/types';
import { recognizeImageBufferWithWindowsOcr } from './ocr';
import {
  extractChatCompletionContent,
  extractJsonObjectText,
  httpGetText,
  httpPostJson,
  resolveChatCompletionsEndpoint,
} from './sync';

const URL_REGEX = /https?:\/\/[^\s"'<>，。；！？、）】》”’]+/;
const EMAIL_REGEX = /[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/;
const NOISE_TITLE_REGEX =
  /(?:获奖名单|获奖公示|评审结果|入围名单|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告)/;

const DISCIPLINE_KEYWORDS: Record<string, string[]> = {
  民商法: ['民法', '商法', '民商', '合同', '侵权', '公司法', '破产', '婚姻家庭', '物权', '担保'],
  刑法: ['刑法', '犯罪', '刑事', '量刑', '认罪认罚', '国家安全'],
  诉讼法: ['诉讼', '仲裁', '证据', '执行', '调解', '司法制度', '检察', '枫桥'],
  宪法行政法: ['宪法', '行政法', '行政诉讼', '政府', '国家治理', '监察', '人权'],
  数字法: ['人工智能', 'AI', '数据', '数字法', '算法', '网络法', '大模型', '平台', '隐私', '个人信息'],
  经济法: ['经济法', '反垄断', '金融', '财税', '营商环境', '竞争法', '消费者'],
  知识产权: ['知识产权', '版权', '著作权', '专利', '商标'],
  国际法: ['国际法', '涉外法治', '跨境', '海商', 'WTO', '国际商事'],
  法理法史: ['法理', '法史', '法律文化', '法哲学', '习近平法治思想', '自主法学知识体系'],
};

const TINY_PROBE_PNG_DATA_URI =
  'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAIAAAD8GO2jAAAAN0lEQVR4nO3RwQ0AMAjDwJT9d05HMB9+vgGCZF7bXJrT9XhgwR8gEyETIRMhEyETIRMhEyEThXzH8QM9OMM6fAAAAABJRU5ErkJggg==';

export function extractFirstUrl(text: string): string {
  const m = text.match(URL_REGEX);
  return m ? m[0].replace(/[)\]},.;!?'"]+$/, '') : '';
}

export function looksLikeCfpClipboard(text: string): boolean {
  const clean = (text || '').trim();
  if (clean.length < 10) return false;
  if (clean.includes('XTULAW_CFG_V1:')) return false;
  if (clean.includes('mp.weixin.qq.com')) return true;
  const keywords = ['征文', '征稿', '截稿', '投稿邮箱', '选题指南', '论文大赛', '学术年会', '法学'];
  return keywords.filter((k) => clean.includes(k)).length >= 2;
}

function pad2(n: number): string {
  return String(n).padStart(2, '0');
}

export function extractDeadlineIso(text: string, today: Date = new Date()): string {
  const validIso = (y: number, m: number, d: number): string | null => {
    const iso = `${y}-${pad2(m)}-${pad2(d)}`;
    return parseIsoDate(iso) ? iso : null;
  };

  const labeled = text.match(
    /(?:截稿|截止|投稿截止|征文截止|截止日期|截稿时间)[^0-9]{0,14}(20\d{2})\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})/
  );
  if (labeled) {
    const iso = validIso(Number(labeled[1]), Number(labeled[2]), Number(labeled[3]));
    if (iso) return iso;
  }

  const labeledMd = text.match(
    /(?:截稿|截止|投稿截止|征文截止|截止日期|截稿时间)[^0-9]{0,14}(\d{1,2})\s*月\s*(\d{1,2})\s*日?/
  );
  if (labeledMd) {
    const m = Number(labeledMd[1]);
    const d = Number(labeledMd[2]);
    let year = today.getFullYear();
    const candidate = new Date(year, m - 1, d);
    if (candidate.getMonth() === m - 1 && candidate.getDate() === d) {
      if ((today.getTime() - candidate.getTime()) / 86_400_000 > 180) {
        year += 1;
      }
      const iso = validIso(year, m, d);
      if (iso) return iso;
    }
  }

  const matches = [...text.matchAll(/(202[5-9]|203\d)\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})\s*日?(?:前|止|截稿)?/g)];
  const last = matches[matches.length - 1];
  if (last) {
    const iso = validIso(Number(last[1]), Number(last[2]), Number(last[3]));
    if (iso) return iso;
  }
  return '';
}

export function parseOfflineCfpRegex(
  text: string,
  sourceUrl = '',
  preferredTitle = ''
): ParsedCfpDraft {
  const clean = text.replace(/[\r\n]+/g, '\n').trim();
  const candidateLines = clean
    .split('\n')
    .map((line) => line.trim().replace(/^标题[:：]\s*/, ''))
    .filter(
      (line) =>
        line.length >= 6 &&
        !/^https?:\/\//i.test(line) &&
        !/^\d{1,2}:\d{2}\b/.test(line) &&
        !/^(?:20\d{2}[年\-/.]\d{1,2}[月\-/.]\d{1,2}|\d{1,2}月\d{1,2}日)\s*(?:\d{1,2}:\d{2})?$/.test(line) &&
        !/^(?:微信|公众号|原创|点击蓝字关注|阅读原文|在看|赞|分享|收藏)/.test(line)
    );
  const cfpHintRe = /(?:征文|征稿|约稿|启事|通知|公告|大赛|论坛|年会|研讨会|选题指南)/;
  const bestLine =
    candidateLines.find((l) => l.length >= 8 && l.length <= 72 && cfpHintRe.test(l)) ||
    candidateLines.find((l) => l.length >= 8) ||
    candidateLines[0] ||
    '';
  const title = (preferredTitle || bestLine).slice(0, 80);

  const category: '会议' | '期刊' | '比赛' = /(?:期刊|学报|编辑部|法学评论|选题指南|常年征稿)/.test(clean)
    ? '期刊'
    : /(?:大赛|比赛|竞赛|杯|征文活动|研究生论坛)/.test(clean)
      ? '比赛'
      : '会议';

  const deadline = extractDeadlineIso(clean);
  const email = clean.match(EMAIL_REGEX)?.[0] ?? '';
  const orgMatch = clean.match(/(?:主办单位|主办方|主办|承办单位|指导单位)\s*[:：]\s*([^\n。；;]{2,40})/);
  const organizer = orgMatch?.[1]?.trim() ?? '';

  const reqMatch = sanitizeRequirements(
    clean.match(/(?:字数|体例|引注|邮件主题|命名|投稿要求)[^\n。]{0,90}/)?.[0] ?? ''
  );
  const requirements = reqMatch || sanitizeDisplayText(clean.replace(URL_REGEX, '')).slice(0, 120);
  const disciplineTags = classifyLawDisciplinesCsv({
    title,
    organizer,
    requirements,
    fullText: clean,
  });

  return {
    title,
    category,
    organizer,
    disciplineTags,
    deadline,
    email,
    requirements,
    sourceUrl,
    parseMethodNote: '',
    targetAudience: inferAudienceForManual({ title, organizer, text: clean }),
  };
}

function parseAiCfpResponse(
  respText: string,
  sourceUrl: string,
  methodNote: string,
  fullSourceText = ''
): ParsedCfpDraft {
  const content = extractChatCompletionContent(respText);
  const jsonStr = extractJsonObjectText(content);
  if (!jsonStr) throw new Error(`模型未返回有效 JSON：${content.slice(0, 100)}`);
  const obj = JSON.parse(jsonStr) as Record<string, unknown>;
  const opt = (k: string) => {
    const v = String(obj[k] ?? '').trim();
    return v && v !== 'null' ? v : '';
  };
  const rawCat = opt('category');
  const category: '会议' | '期刊' | '比赛' =
    rawCat === '期刊' || rawCat === '比赛' || rawCat === '会议' ? rawCat : '会议';
  const tags = Array.isArray(obj.discipline_tags)
    ? obj.discipline_tags.map((t) => String(t || '').trim()).filter((t) => t && t !== 'null')
    : [];
  const rawDl = opt('deadline');
  const deadline = /^\d{4}-\d{2}-\d{2}$/.test(rawDl) ? rawDl : '';

  const cleanTitle = sanitizeDisplayText(opt('title'));
  const cleanOrg = sanitizeDisplayText(opt('organizer'));
  const cleanReq = sanitizeRequirements(opt('requirements'));
  return {
    title: cleanTitle,
    category,
    organizer: cleanOrg,
    disciplineTags: classifyLawDisciplinesCsv({
      title: cleanTitle,
      organizer: cleanOrg,
      requirements: cleanReq,
      fullText: fullSourceText,
      candidateTagsCsv: tags.join(','),
    }),
    deadline,
    email: sanitizeEmail(opt('email')),
    requirements: cleanReq,
    sourceUrl,
    parseMethodNote: methodNote,
    targetAudience: inferAudienceForManual({
      title: cleanTitle,
      organizer: cleanOrg,
      text: cleanReq,
      llmAudience: opt('target_audience'),
    }),
  };
}

async function parseWithByokTextModel(
  combinedText: string,
  sourceUrl: string,
  settings: AppSettings
): Promise<ParsedCfpDraft> {
  const prompt = [
    '请从下面法学征文通知中抽取结构化信息，仅输出一个合法 JSON 对象：',
    '{"title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或空串","email":"","requirements":"100字以内字数/引注/邮件命名要求","target_audience":"研究生可投|在校学生|不限对象|待确认"}',
    '学科标签 discipline_tags 必须根据原文从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中如实选 1~3 个（无法细分填["法学综合"]，严禁一律填民商法！）。',
    '规则：未写明截稿日期必须填空串，严禁猜测！未写明身份限制时 target_audience 填 "待确认"。',
    '原文：',
    combinedText.slice(0, 3500),
  ].join('\n');

  const resp = await httpPostJson(
    resolveChatCompletionsEndpoint(settings.byokBaseUrl),
    settings.byokApiKey,
    {
      model: settings.byokTextModel.trim(),
      temperature: 0.1,
      messages: [{ role: 'user', content: prompt }],
    },
    30_000
  );
  return parseAiCfpResponse(resp, sourceUrl, `✓ 已由 ${settings.byokTextModel} 精准解析`, combinedText);
}

export async function parseCfpTextOrUrl(rawInput: string, settings: AppSettings): Promise<ParsedCfpDraft> {
  const trimmed = rawInput.trim();
  const foundUrl = extractFirstUrl(trimmed);
  let fetchedTitle = '';
  let fetchedBody = '';
  let fetchHint = '';

  if (foundUrl && trimmed.length < 280) {
    const html = await httpGetText(foundUrl, 12_000);
    if (html) {
      const $ = cheerio.load(html);
      const rawTitle =
        $('#activity-name').first().text().trim() ||
        $('meta[property="og:title"]').attr('content')?.trim() ||
        $('h1, title').first().text().trim() ||
        '';
      const contentNode = $('#js_content, .v_news_content, article, main').first();
      const target = contentNode.length > 0 ? contentNode : $('body');
      target.find('script, style, nav, footer').remove();
      const rawBody = target.text().replace(/\s+/g, ' ').trim().slice(0, 3600);

      const blocked =
        rawBody.includes('环境异常') ||
        rawBody.includes('完成验证') ||
        rawTitle.includes('微信公众平台') ||
        rawBody.length < 40;
      if (blocked) {
        fetchHint = '微信网页触发安全验证，建议直接粘贴正文或拖入/粘贴征文截图识别';
      } else {
        fetchedTitle = rawTitle;
        fetchedBody = rawBody;
      }
    } else {
      fetchHint = '网页直连超时，已基于现有文本解析；可粘贴正文或截图补充';
    }
  }

  const combinedText = [
    fetchedTitle ? `标题：${fetchedTitle}` : '',
    fetchedBody ? `正文：${fetchedBody}` : trimmed,
  ]
    .filter(Boolean)
    .join('\n')
    .trim();

  const offlineDraft = parseOfflineCfpRegex(combinedText, foundUrl, fetchedTitle);

  if (sanitizeApiKey(settings.byokApiKey) && combinedText.length >= 16) {
    try {
      const aiDraft = await parseWithByokTextModel(combinedText, foundUrl, settings);
      if (aiDraft.title) {
        return {
          ...aiDraft,
          sourceUrl: aiDraft.sourceUrl || foundUrl,
          parseMethodNote: fetchHint ? `AI 已解析（${fetchHint}）` : aiDraft.parseMethodNote,
        };
      }
    } catch {
      // fall through to offline
    }
  }

  return {
    ...offlineDraft,
    parseMethodNote:
      fetchHint ||
      (sanitizeApiKey(settings.byokApiKey)
        ? 'AI 响应超时，已自动降级为离线规则提取'
        : '✓ 离线规则已提取完成（无需 API Key，核对后保存即可）'),
  };
}

/**
 * 智能解析征文截图（AI 视觉优先 → Windows 原生离线中文 OCR 免 Key 兜底 → 纯文本 AI 如 DeepSeek 自动二次精读！）
 */
export async function parseCfpImageSmart(
  imageBuffer: Buffer,
  mimeType: string,
  settings: AppSettings
): Promise<ParsedCfpDraft> {
  const cleanKey = sanitizeApiKey(settings.byokApiKey);
  const hasVisionAi = Boolean(cleanKey && settings.byokVisionModel.trim());
  let aiFailureHint = '';

  if (hasVisionAi) {
    try {
      const dataUri = `data:${mimeType || 'image/png'};base64,${imageBuffer.toString('base64')}`;
      const prompt = [
        '你是法学征文截图识别助手。请从图片中提取会议/期刊/比赛征文的关键信息。',
        '仅输出一个合法 JSON 对象，不要包含额外解释：',
        '{"title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或空串","email":"","requirements":"100字以内字数/体例/命名要求","target_audience":"研究生可投|在校学生|不限对象|待确认"}',
        '学科标签 discipline_tags 必须根据图片实际主题从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中如实选 1~3 个（严禁默认填民商法！）。',
        '规则：未写明截稿日期必须填空串，禁止编造！未写明身份限制时 target_audience 填 "待确认"。',
      ].join('\n');

      const resp = await httpPostJson(
        resolveChatCompletionsEndpoint(settings.byokBaseUrl),
        cleanKey,
        {
          model: settings.byokVisionModel.trim(),
          temperature: 0.1,
          messages: [
            {
              role: 'user',
              content: [
                { type: 'text', text: prompt },
                { type: 'image_url', image_url: { url: dataUri } },
              ],
            },
          ],
        },
        45_000
      );
      const draft = parseAiCfpResponse(resp, '', `✓ 已由 ${settings.byokVisionModel} 从截图识别完成`);
      if (draft.title) return draft;
    } catch (err) {
      aiFailureHint = (err as Error).message?.slice(0, 40) || '请求失败';
    }
  }

  const ext = mimeType.includes('jpeg') || mimeType.includes('jpg') ? '.jpg' : '.png';
  const ocrText = await recognizeImageBufferWithWindowsOcr(imageBuffer, ext);
  if (ocrText.length < 6) {
    throw new Error(
      aiFailureHint
        ? `AI 识图失败（${aiFailureHint}），且图片中未识别出清晰中文文字`
        : '未从图片中识别出清晰文字，请换一张更清晰的征文截图'
    );
  }

  if (cleanKey && settings.byokTextModel.trim()) {
    try {
      const textAi = await parseWithByokTextModel(ocrText, '', settings);
      if (textAi.title) {
        return {
          ...textAi,
          parseMethodNote: `✓ Windows 离线识字 + ${settings.byokTextModel} 整理完成`,
        };
      }
    } catch {
      // fall through
    }
  }

  const offline = parseOfflineCfpRegex(ocrText);
  return {
    ...offline,
    parseMethodNote: aiFailureHint
      ? 'AI 接口暂不可用，已自动切换为 Windows 本地离线识图提取（免 Key 免费）'
      : '✓ Windows 本地离线中文 OCR 已提取完成（免配置免费，请核对标题与截稿日）',
  };
}

export async function testByokConnection(settings: AppSettings): Promise<string> {
  const cleanKey = sanitizeApiKey(settings.byokApiKey);
  if (!cleanKey) throw new Error('请先填写 AI API Key');
  const endpoint = resolveChatCompletionsEndpoint(settings.byokBaseUrl);

  const textResp = await httpPostJson(
    endpoint,
    cleanKey,
    {
      model: settings.byokTextModel.trim(),
      max_tokens: 16,
      messages: [{ role: 'user', content: '只回复 OK' }],
    },
    20_000
  );
  extractChatCompletionContent(textResp);

  const visionModel = settings.byokVisionModel.trim();
  if (!visionModel) {
    return `文本模型（${settings.byokTextModel}）连通成功！当前未配置识图模型（截图自动走 Windows 离线中文 OCR）`;
  }

  try {
    const visionResp = await httpPostJson(
      endpoint,
      cleanKey,
      {
        model: visionModel,
        max_tokens: 16,
        messages: [
          {
            role: 'user',
            content: [
              { type: 'text', text: '回复 OK' },
              { type: 'image_url', image_url: { url: TINY_PROBE_PNG_DATA_URI } },
            ],
          },
        ],
      },
      25_000
    );
    extractChatCompletionContent(visionResp);
    return `全部连通成功！文本（${settings.byokTextModel}）✓ · 识图（${visionModel}）✓`;
  } catch (err) {
    const reason = (err as Error).message?.slice(0, 80) || '不支持图片输入';
    throw new Error(`文本模型连通 ✓，但识图模型（${visionModel}）失败：${reason}`);
  }
}

interface RawYuanbaoHit {
  title: string;
  url: string;
  snippet: string;
  content: string;
  publishDate: string;
  site: string;
}

const DESKTOP_YUANBAO_QUERIES: Array<{ category: '会议' | '期刊' | '比赛'; query: string; defaultTags: string }> = [
  { category: '会议', query: '中国 法学院 法学研究生论坛 硕博 征文启事 截稿', defaultTags: '法学综合' },
  { category: '会议', query: '中国法学会 民商法学 刑法学 学术年会 征文启事 截稿', defaultTags: '民商法,刑法' },
  { category: '会议', query: '数字法学 人工智能法治 涉外法治 法学院 征文启事', defaultTags: '数字法,国际法' },
  { category: '期刊', query: '法律评论 法学集刊 法学核心 征稿启事 截稿', defaultTags: '法学综合' },
  { category: '比赛', query: '高校 法学院 香港 澳门 法学 征文大赛 征文启事', defaultTags: '法学综合' },
];

export function parseYuanbaoOfficialResponse(respText: string, isMcp = false): RawYuanbaoHit[] {
  let payloadText = respText;
  if (isMcp && !respText.trimStart().startsWith('{')) {
    const dataLine = respText
      .split('\n')
      .map((l) => l.trim())
      .filter((l) => l.startsWith('data:'))
      .map((l) => l.slice(5).trim())
      .reverse()
      .find((l) => l.startsWith('{'));
    if (dataLine) payloadText = dataLine;
  }

  let root: Record<string, unknown>;
  try {
    root = JSON.parse(payloadText) as Record<string, unknown>;
  } catch {
    throw new Error('元宝接口返回了非 JSON 内容，请确认接口地址为 https://api.wsa.cloud.tencent.com/SearchPro');
  }

  if (isMcp) {
    const rpcErr = root.error as { message?: string } | undefined;
    if (rpcErr) throw new Error(`MCP 错误：${rpcErr.message || '未知错误'}`);
    const result = root.result as { isError?: boolean; content?: Array<{ text?: string }> } | undefined;
    if (result?.isError) {
      throw new Error(`元宝搜索返回错误：${result.content?.[0]?.text || ''}`);
    }
    const innerText = result?.content?.[0]?.text || '';
    if (!innerText.trim()) return [];
    root = JSON.parse(innerText) as Record<string, unknown>;
  }

  const resObj = (root.Response as Record<string, unknown> | undefined) ?? root;
  const errObj = resObj.Error as { Code?: string; Message?: string } | undefined;
  if (errObj) {
    throw new Error(`元宝 API 报错（${errObj.Code}）：${errObj.Message}`);
  }
  const pages = Array.isArray(resObj.Pages) ? resObj.Pages : [];
  const out: RawYuanbaoHit[] = [];
  for (const rawItem of pages) {
    let obj: Record<string, unknown> | null = null;
    if (typeof rawItem === 'string') {
      try {
        obj = JSON.parse(rawItem) as Record<string, unknown>;
      } catch {
        continue;
      }
    } else if (rawItem && typeof rawItem === 'object') {
      obj = rawItem as Record<string, unknown>;
    }
    if (!obj) continue;
    const display = (obj.display as Record<string, unknown> | undefined) ?? {};
    const title = String(display.title || obj.title || '').trim();
    const url = String(display.url || obj.url || '').trim();
    const snippet = String(obj.passage || obj.snippet || '').trim();
    const content = String(obj.content || '').trim();
    const publishDate = String(display.date || obj.date || '').trim();
    const site = String(obj.site || '').trim();
    if (title && url) out.push({ title, url, snippet, content, publishDate, site });
  }
  return out;
}

async function executeYuanbaoSearch(
  endpoint: string,
  apiKey: string,
  query: string,
  freshness: string,
  cnt: number,
  needContent: boolean
): Promise<RawYuanbaoHit[]> {
  const validCnt = cnt <= 10 ? 10 : cnt <= 20 ? 20 : cnt <= 30 ? 30 : cnt <= 40 ? 40 : 50;
  const isMcp = /\/Mcp$/i.test(endpoint.replace(/\/+$/, ''));
  const body = isMcp
    ? {
        jsonrpc: '2.0',
        id: 1,
        method: 'tools/call',
        params: {
          name: 'SearchPro',
          arguments: { Query: query, Cnt: validCnt, Freshness: freshness, NeedContent: needContent },
        },
      }
    : { Query: query, Cnt: validCnt, Freshness: freshness, NeedContent: needContent };

  const resp = await httpPostJson(
    endpoint,
    apiKey,
    body,
    25_000,
    isMcp ? 'application/json, text/event-stream' : 'application/json'
  );
  return parseYuanbaoOfficialResponse(resp, isMcp);
}

export async function testYuanbaoConnection(endpoint: string, apiKey: string): Promise<string> {
  const cleanKey = sanitizeApiKey(apiKey);
  if (!cleanKey) throw new Error('请先填写元宝搜索 API Key（从腾讯云元宝搜索控制台复制）');
  const url = endpoint.trim() || DEFAULT_YUANBAO_URL;
  const hits = await executeYuanbaoSearch(url, cleanKey, '法学 征文启事', 'd30', 10, false);
  return `元宝搜索连通成功！测试返回 ${hits.length} 条公开结果`;
}

export async function fetchLatestLawCfpsWithYuanbao(settings: AppSettings): Promise<CachedCfp[]> {
  const cleanKey = sanitizeApiKey(settings.yuanbaoApiKey);
  if (!cleanKey) throw new Error('NEED_YUANBAO_KEY');
  const endpoint = settings.yuanbaoApiUrl.trim() || DEFAULT_YUANBAO_URL;
  const now = Date.now();
  const today = formatIsoDate(new Date());
  const seenUrls = new Set<string>();
  const results: CachedCfp[] = [];
  let lastError: string | null = null;
  let aiRefineCalls = 0;

  for (const preset of DESKTOP_YUANBAO_QUERIES) {
    let pages: RawYuanbaoHit[] = [];
    try {
      pages = await executeYuanbaoSearch(endpoint, cleanKey, preset.query, 'd30', 10, true);
    } catch (err) {
      lastError = (err as Error).message;
      continue;
    }

    for (const page of pages) {
      const cleanUrl = page.url.trim().split('#')[0].replace(/\/+$/, '');
      if (!cleanUrl || seenUrls.has(cleanUrl)) continue;
      seenUrls.add(cleanUrl);

      if (!/(?:征文|征稿|约稿|选题|论文|年会|论坛|大赛)/.test(page.title + page.snippet)) continue;
      if (NOISE_TITLE_REGEX.test(page.title)) continue;
      const preEval = evaluateCfpAudience({
        title: page.title,
        organizer: page.site,
        requirements: page.snippet,
        fullText: page.content,
        sourceUrl: cleanUrl,
      });
      if (!preEval.eligible) continue;

      const combined = [
        `标题：${page.title}`,
        page.snippet ? `摘要：${page.snippet}` : '',
        page.content ? `正文：${page.content.slice(0, 3200)}` : '',
      ]
        .filter(Boolean)
        .join('\n');

      let draft = parseOfflineCfpRegex(combined, cleanUrl, page.title);
      if (
        sanitizeApiKey(settings.byokApiKey) &&
        page.content.length >= 60 &&
        aiRefineCalls < 8
      ) {
        aiRefineCalls++;
        try {
          const judgePrompt = [
            '你是严格的法学学术征文准入裁判（唯一服务对象：中国湖南【湘潭大学】在读法学硕士研究生）。',
            '请核查：1.正在公开征集学术论文（非已召开新闻/获奖通报/SEO问答）；2.主办方位于中国大陆/香港/澳门；3.纯法学学科；4.开放范围包含湘大（非仅限外校本校/外校转发）；5.硕士可投（非地方律协面向执业律师/仅限博士/高级职称/本科生）。',
            '仅输出合法 JSON：{"valid":true,"reject_reason":"","title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或空串","email":"","requirements":"简述字数/引注/参与对象要求","target_audience":"研究生可投|在校学生|不限对象|待确认"}',
            '学科标签 discipline_tags 必须根据原文从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中选 1~3 个（严禁默认填民商法！）。',
            '原文：',
            combined.slice(0, 3500),
          ].join('\n');
          const resp = await httpPostJson(
            resolveChatCompletionsEndpoint(settings.byokBaseUrl),
            settings.byokApiKey,
            {
              model: settings.byokTextModel.trim(),
              temperature: 0.1,
              messages: [{ role: 'user', content: judgePrompt }],
            },
            25_000
          );
          const content = extractChatCompletionContent(resp);
          const jsonStr = extractJsonObjectText(content);
          if (jsonStr) {
            const parsedObj = JSON.parse(jsonStr) as Record<string, unknown>;
            if (parsedObj.valid === false) continue;
            draft = parseAiCfpResponse(resp, cleanUrl, '✓ BYOK 六维精审', combined);
          }
        } catch {
          // keep regex draft
        }
      }

      const finalTitle = sanitizeDisplayText(draft.title || page.title);
      if (finalTitle.length < 5) continue;
      const dl = /^\d{4}-\d{2}-\d{2}$/.test(draft.deadline) ? draft.deadline : null;
      const finalOrg = sanitizeDisplayText(draft.organizer || page.site).slice(0, 50);
      const finalReq = sanitizeRequirements(draft.requirements) || sanitizeDisplayText(page.snippet).slice(0, 160);
      const cleanEmail = sanitizeEmail(draft.email);
      const postEval = evaluateCfpAudience({
        title: finalTitle,
        organizer: finalOrg,
        requirements: finalReq,
        fullText: page.content,
        sourceUrl: cleanUrl,
        deadline: dl,
        email: cleanEmail,
        llmAudience: draft.targetAudience,
      });
      if (!postEval.eligible) continue;

      const hash = createHash('sha256').update(`${cleanUrl}|${finalTitle}`).digest('hex').slice(0, 8);
      const dm = page.publishDate.match(/(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})/);
      const pubDate = dm ? `${dm[1]}-${dm[2].padStart(2, '0')}-${dm[3].padStart(2, '0')}` : today;

      results.push({
        id: `cfp_yb_${hash}`,
        title: finalTitle,
        category: draft.category || preset.category,
        organizer: finalOrg,
        disciplineTags: classifyLawDisciplinesCsv({
          title: finalTitle,
          organizer: finalOrg,
          requirements: finalReq,
          fullText: page.content,
          candidateTagsCsv: draft.disciplineTags,
        }),
        deadline: dl,
        email: cleanEmail,
        requirements: finalReq,
        sourceUrl: cleanUrl,
        publishDate: pubDate,
        isManualWechat: false,
        syncedAt: now,
        targetAudience: postEval.targetAudience,
      });
    }
  }

  if (results.length === 0 && lastError) throw new Error(lastError);
  return dedupeCachedCfps(results);
}
