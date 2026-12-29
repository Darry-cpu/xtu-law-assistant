import * as cheerio from 'cheerio';
import { formatIsoDate } from '../shared/academicYearRule';
import { sanitizeApiKey } from '../shared/apiConfigShareCodec';
import type { AppSettings, CachedCfp, CachedLecture, PosterAiExtract } from '../shared/types';
import { extractLectureScheduleFromOcrText, recognizeImageBufferWithWindowsOcr } from './ocr';
import { DesktopStore, parseCfpsJsonPayload, parseLecturesJsonPayload } from './store';

const XTU_LIST_URL = 'https://law.xtu.edu.cn/s/xsyg.htm';
const XTU_FALLBACK_LIST_URL = 'https://fxxb.xtu.edu.cn/s/xsyg.htm';
const USER_AGENT =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

export function bustUrl(url: string, slotMinutes = 5): string {
  const slot = Math.floor(Date.now() / (slotMinutes * 60_000));
  const sep = url.includes('?') ? '&' : '?';
  return `${url}${sep}v=${slot}`;
}

export function buildMirrorUrls(repoSlug: string, relativeFilePath: string): string[] {
  const cleanSlug = repoSlug.trim().replace(/^https:\/\/github\.com\//i, '').replace(/^\/+|\/+$/g, '');
  if (!cleanSlug.includes('/')) return [];
  const cleanPath = relativeFilePath.replace(/^\/+/, '');
  const rawGithub = `https://raw.githubusercontent.com/${cleanSlug}/main/${cleanPath}`;
  return [
    `https://gh-proxy.org/${rawGithub}`,
    `https://hk.gh-proxy.org/${rawGithub}`,
    `https://cdn.jsdelivr.net/gh/${cleanSlug}@main/${cleanPath}`,
    `https://gh-proxy.com/${rawGithub}`,
    rawGithub,
  ];
}

export function resolveChatCompletionsEndpoint(rawBaseUrl: string): string {
  const clean = (rawBaseUrl || '').trim().replace(/\/+$/, '');
  const withScheme = !clean
    ? 'https://open.bigmodel.cn/api/paas/v4'
    : /^https?:\/\//i.test(clean)
      ? clean
      : `https://${clean}`;
  return /\/chat\/completions$/i.test(withScheme) ? withScheme : `${withScheme}/chat/completions`;
}

export function extractJsonObjectText(content: string): string | null {
  const stripped = content.replace(/<think>[\s\S]*?<\/think>/gi, '').trim();
  const fenced = stripped.match(/```(?:json)?\s*([\s\S]*?)```/i);
  const candidate = fenced ? fenced[1].trim() : stripped;
  const s = candidate.indexOf('{');
  const e = candidate.lastIndexOf('}');
  if (s === -1 || e <= s) return null;
  return candidate.slice(s, e + 1);
}

export function extractChatCompletionContent(respText: string): string {
  const root = JSON.parse(respText) as {
    error?: { message?: string };
    choices?: Array<{ message?: { content?: string | Array<{ text?: string }> } }>;
  };
  if (root.error?.message) throw new Error(root.error.message);
  const raw = root.choices?.[0]?.message?.content;
  if (typeof raw === 'string') return raw.trim();
  if (Array.isArray(raw)) {
    return raw.map((p) => p?.text || '').join('\n').trim();
  }
  throw new Error('模型未返回有效内容');
}

export async function httpGetText(url: string, timeoutMs = 8_000): Promise<string | null> {
  try {
    const res = await fetch(url, {
      headers: { 'User-Agent': USER_AGENT },
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!res.ok) return null;
    return await res.text();
  } catch {
    return null;
  }
}

export async function httpGetBuffer(url: string, timeoutMs = 15_000): Promise<Buffer | null> {
  try {
    const u = new URL(url);
    const res = await fetch(url, {
      headers: {
        'User-Agent': USER_AGENT,
        Referer: `${u.protocol}//${u.host}/`,
      },
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!res.ok) return null;
    return Buffer.from(await res.arrayBuffer());
  } catch {
    return null;
  }
}

export async function httpPostJson(
  endpoint: string,
  apiKey: string,
  bodyObj: unknown,
  timeoutMs = 35_000,
  acceptHeader = 'application/json'
): Promise<string> {
  const cleanKey = sanitizeApiKey(apiKey);
  const res = await fetch(endpoint, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      Accept: acceptHeader,
      Authorization: `Bearer ${cleanKey}`,
    },
    body: JSON.stringify(bodyObj),
    signal: AbortSignal.timeout(timeoutMs),
  });
  const text = await res.text();
  if (!res.ok) {
    const hint =
      res.status === 401
        ? '密钥无效或已过期（HTTP 401），请核对是否完整复制且无多余字符'
        : res.status === 403
          ? '无权限访问（HTTP 403），请确认已在控制台开通该服务'
          : res.status === 404
            ? '接口地址有误（HTTP 404），请检查接口 URL'
            : res.status === 429
              ? '请求过于频繁或额度不足（HTTP 429），请稍后重试'
              : `HTTP ${res.status}：${text.slice(0, 180)}`;
    throw new Error(hint);
  }
  return text;
}

export async function fetchLecturesFromMirrors(
  repoSlug: string
): Promise<{ items: CachedLecture[]; sourceLabel: string } | null> {
  for (const url of buildMirrorUrls(repoSlug, 'data/lectures.json')) {
    const text = await httpGetText(bustUrl(url), 5_000);
    if (!text) continue;
    try {
      const items = parseLecturesJsonPayload(text);
      if (items.length > 0) {
        return { items, sourceLabel: `云端镜像 (${new URL(url).host})` };
      }
    } catch {
      // try next mirror
    }
  }
  return null;
}

export async function fetchCfpsFromMirrors(
  repoSlug: string
): Promise<{ items: CachedCfp[]; sourceLabel: string } | null> {
  for (const url of buildMirrorUrls(repoSlug, 'data/cfps.json')) {
    const text = await httpGetText(bustUrl(url), 5_000);
    if (!text) continue;
    try {
      const items = parseCfpsJsonPayload(text);
      if (items.length > 0) {
        return { items, sourceLabel: `云端镜像 (${new URL(url).host})` };
      }
    } catch {
      // try next mirror
    }
  }
  return null;
}

function splitXtuTitle(rawTitle: string): { series: string; speaker: string; title: string } {
  const clean = rawTitle.replace(/\s+/g, ' ').replace(/-法学学部$/, '').trim();
  let series = '';
  let rest = clean;
  const bMatch = rest.match(/^【([^】]+)】\s*((?:20\d{2}\s*年)?第?\s*\d+\s*期)?\s*(.*)$/);
  if (bMatch) {
    series = [bMatch[1]?.trim(), bMatch[2]?.trim()].filter(Boolean).join(' ');
    rest = (bMatch[3] || '').trim();
  } else {
    const sMatch = rest.match(/^((?:20\d{2}年)?[^\s：:]{3,24}(?:讲坛|论坛|巡讲|沙龙|讲座|大讲堂)(?:\s*第?\d+期)?)\s+(.*)$/);
    if (sMatch) {
      series = sMatch[1].trim();
      rest = sMatch[2].trim();
    }
  }
  let speaker = '';
  let title = rest;
  const colonIdx = rest.search(/[：:]/);
  if (colonIdx >= 1 && colonIdx <= 26) {
    const sp = rest.slice(0, colonIdx).trim();
    const t = rest.slice(colonIdx + 1).trim();
    if (t.length >= 3 && !/^(?:关于|通知|预告|邀请|讲座|学术)/.test(sp)) {
      speaker = sp;
      title = t;
    }
  }
  return { series, speaker, title: title || clean };
}

export async function crawlXtuLawDirectly(
  maxPages = 2,
  cachedIdsWithPoster: Set<string> = new Set(),
  maxDetailFetches = 10
): Promise<{ items: CachedLecture[]; sourceLabel: string }> {
  const collected: CachedLecture[] = [];
  const seenUrls = new Set<string>();
  let currentUrl: string | null = XTU_LIST_URL;
  const now = Date.now();
  const idRegex = /\/info\/\d+\/(\d+)\.htm/i;
  const dateRegex = /(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})/;
  const badImgRegex = /(?:\/tpl\/|\/template\/|logo|icon|banner|nav|head|footer|bg|btn|arrow|close|share|weixin|qrcode)/i;
  let detailFetchCount = 0;

  for (let page = 1; page <= maxPages; page++) {
    if (!currentUrl) break;
    const html =
      (await httpGetText(currentUrl, 8_000)) ||
      (page === 1 ? await httpGetText(XTU_FALLBACK_LIST_URL, 8_000) : null);
    if (!html) break;

    const $ = cheerio.load(html);
    const listEntries: Array<{ url: string; rawTitle: string; pubDate: string }> = [];
    $('li').each((_, li) => {
      const a = $(li).find('a[href*="info/"]').first();
      const href = a.attr('href')?.trim();
      if (!href) return;
      let absUrl = '';
      try {
        absUrl = new URL(href, currentUrl!).toString();
      } catch {
        return;
      }
      if (!absUrl || seenUrls.has(absUrl)) return;
      seenUrls.add(absUrl);
      const rawTitle = (a.attr('title')?.trim() || a.text().trim()).replace(/\s+/g, ' ');
      if (rawTitle.length < 4) return;
      const dm = $(li).text().match(dateRegex);
      const pubDate = dm
        ? `${dm[1]}-${dm[2].padStart(2, '0')}-${dm[3].padStart(2, '0')}`
        : '';
      listEntries.push({ url: absUrl, rawTitle, pubDate });
    });

    for (let idx = 0; idx < listEntries.length; idx++) {
      const { url: detailUrl, rawTitle: listTitle, pubDate } = listEntries[idx];
      const idMatch = detailUrl.match(idRegex);
      const id = idMatch ? `xtu_law_${idMatch[1]}` : `xtu_law_${Math.abs(hashString(detailUrl))}`;
      const alreadyCached = cachedIdsWithPoster.has(id);
      const shouldFetchDetail = (!alreadyCached || (page === 1 && idx < 2)) && detailFetchCount < maxDetailFetches;

      let detailHtml: string | null = null;
      if (shouldFetchDetail) {
        detailFetchCount++;
        detailHtml = await httpGetText(detailUrl, 6_000);
      }

      let bestRawTitle = listTitle;
      const posters: string[] = [];
      let eventTime = '';
      let location = '';
      let meetingId = '';
      let isReview = ['成功举办', '顺利举行', '圆满结束', '通讯员'].some((k) => listTitle.includes(k));

      if (detailHtml) {
        const $d = cheerio.load(detailHtml);
        const hTitle = ($d('h1, .arti_title, title').first().text() || '')
          .replace(/\s+/g, ' ')
          .replace(/-法学学部$/, '')
          .trim();
        if (hTitle.length >= bestRawTitle.length) bestRawTitle = hTitle;

        const scope = $d('.v_news_content, #vsb_content, .wp_articlecontent').first();
        const rootScope = scope.length > 0 ? scope : $d('body');
        rootScope.find('img').each((_, img) => {
          const rawSrc = $d(img).attr('orisrc')?.trim() || $d(img).attr('src')?.trim() || '';
          if (!rawSrc || rawSrc.startsWith('data:') || /\.svg$/i.test(rawSrc) || badImgRegex.test(rawSrc)) return;
          try {
            const absImg = new URL(rawSrc, detailUrl).toString();
            if (!posters.includes(absImg)) posters.push(absImg);
          } catch {
            // ignore
          }
        });

        const bodyText = rootScope.text().replace(/\u00a0/g, ' ').trim();
        const ext = extractLectureScheduleFromOcrText(bodyText, pubDate);
        eventTime = ext.eventTime;
        location = ext.location;
        meetingId = ext.meetingId;
        isReview = ['成功举办', '顺利举行', '圆满结束', '通讯员'].some(
          (k) => bestRawTitle.includes(k) || bodyText.includes(k)
        );
      }

      const { series, speaker, title } = splitXtuTitle(bestRawTitle);
      collected.push({
        id,
        title,
        rawTitle: bestRawTitle,
        series,
        speaker,
        publishDate: pubDate || formatIsoDate(new Date()),
        eventTime,
        location,
        meetingId,
        posterUrl: posters[0] || '',
        posterUrls: posters,
        sourceUrl: detailUrl,
        isReview,
        timeSource: eventTime ? 'BODY_TEXT' : 'UNKNOWN',
        parseConfidence: eventTime ? 'high' : 'low',
        syncedAt: now,
      });
    }

    let nextHref: string | null = null;
    $('a').each((_, el) => {
      const t = $(el).text().replace(/\s+/g, '');
      if (t === '下页' || t === '下一页') {
        const h = $(el).attr('href')?.trim();
        if (h) {
          try {
            const abs = new URL(h, currentUrl!).toString();
            if (abs !== currentUrl) nextHref = abs;
          } catch {
            // ignore
          }
        }
      }
    });
    currentUrl = nextHref;
  }

  return { items: collected, sourceLabel: '湘大官网直连' };
}

function hashString(str: string): number {
  let h = 0;
  for (let i = 0; i < str.length; i++) {
    h = (h * 31 + str.charCodeAt(i)) | 0;
  }
  return h;
}

export async function syncLecturesAndMirrors(
  store: DesktopStore,
  preferDirectWebsite: boolean
): Promise<{ ok: boolean; message: string; lectureCount: number; cfpCount: number }> {
  const settings = store.getSettings();
  let lectureCount = 0;
  let cfpCount = 0;
  const sources: string[] = [];

  const pullFromMirrors = async () => {
    if (!settings.dataRepoSlug.trim()) return;
    const [lecRes, cfpRes] = await Promise.all([
      fetchLecturesFromMirrors(settings.dataRepoSlug).catch(() => null),
      fetchCfpsFromMirrors(settings.dataRepoSlug).catch(() => null),
    ]);
    if (lecRes && lecRes.items.length > 0) {
      store.mergeLecturesProtectingParsedSchedule(lecRes.items);
      lectureCount = lecRes.items.length;
      sources.push(lecRes.sourceLabel);
    }
    if (cfpRes && cfpRes.items.length > 0) {
      store.upsertCfps(cfpRes.items);
      cfpCount = cfpRes.items.length;
    }
  };

  const pullFromDirectWebsite = async (maxPages: number) => {
    const cachedIds = store.getLectureIdsWithPoster();
    const direct = await crawlXtuLawDirectly(maxPages, cachedIds).catch(() => null);
    if (direct && direct.items.length > 0) {
      store.mergeLecturesProtectingParsedSchedule(direct.items);
      lectureCount = direct.items.length;
      sources.push(direct.sourceLabel);
    }
  };

  if (preferDirectWebsite) {
    await pullFromDirectWebsite(2);
    if (lectureCount === 0) await pullFromMirrors();
  } else {
    await pullFromMirrors();
    if (lectureCount === 0 && settings.directCrawlFallback) {
      await pullFromDirectWebsite(1);
    }
  }

  if (lectureCount > 0 || cfpCount > 0) {
    const label = sources[0] || '湘大官网直连';
    store.updateSettings({ lastSyncTimeMs: Date.now(), lastSyncSource: label });
    const msg =
      `同步成功（${label}）：更新 ${lectureCount} 场讲座` + (cfpCount > 0 ? `、${cfpCount} 条征文` : '');
    return { ok: true, message: msg, lectureCount, cfpCount };
  }
  return {
    ok: false,
    message: '当前网络受限，继续展示本地离线快照',
    lectureCount: 0,
    cfpCount: 0,
  };
}

/**
 * 智能识别讲座海报（AI 视觉优先，未配 Key 或 AI 失败时自动使用 Windows 内置离线中文 OCR！）
 */
export async function parseLecturePosterSmart(
  lecture: CachedLecture,
  settings: AppSettings
): Promise<PosterAiExtract & { timeSource: string }> {
  if (!lecture.posterUrl) throw new Error('该讲座暂无海报图片');
  const rawBytes = await httpGetBuffer(lecture.posterUrl, 15_000);
  if (!rawBytes || rawBytes.length < 100) {
    throw new Error('下载海报图片失败，请检查网络连接');
  }

  const cleanKey = sanitizeApiKey(settings.byokApiKey);
  const hasVisionAi = Boolean(cleanKey && settings.byokVisionModel.trim());

  if (hasVisionAi) {
    try {
      const mime = /\.png(?:\?|$)/i.test(lecture.posterUrl) ? 'image/png' : 'image/jpeg';
      const dataUri = `data:${mime};base64,${rawBytes.toString('base64')}`;
      const prompt = [
        `你是湘潭大学法学学部讲座海报识别助手。该预告发布日期为：${lecture.publishDate || '未知'}。`,
        '请精准提取开讲时间、地点和腾讯会议号，仅输出一个合法 JSON，不要附带任何解释：',
        '{"event_time":"YYYY-MM-DD HH:mm 或空串","location":"地点或空串","meeting_id":"纯数字会议号或空串"}',
        '若海报未写明请填空串，禁止编造。',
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
      const content = extractChatCompletionContent(resp);
      const jsonStr = extractJsonObjectText(content);
      if (jsonStr) {
        const obj = JSON.parse(jsonStr) as Record<string, unknown>;
        const eventTime = String(obj.event_time ?? '').trim();
        const location = String(obj.location ?? '').trim();
        const meetingId = String(obj.meeting_id ?? '').trim();
        if (eventTime || location || meetingId) {
          return {
            eventTime,
            location,
            meetingId,
            timeSource: 'POSTER_VISION',
            sourceLabel: settings.byokVisionModel.trim(),
          };
        }
      }
    } catch {
      // 自动降级到 Windows 离线中文 OCR
    }
  }

  const ocrText = await recognizeImageBufferWithWindowsOcr(
    rawBytes,
    /\.png(?:\?|$)/i.test(lecture.posterUrl) ? '.png' : '.jpg'
  );
  const extracted = extractLectureScheduleFromOcrText(ocrText, lecture.publishDate);
  return {
    ...extracted,
    timeSource: 'POSTER_OCR_OFFLINE',
    sourceLabel: 'Windows 本地离线中文 OCR',
  };
}
