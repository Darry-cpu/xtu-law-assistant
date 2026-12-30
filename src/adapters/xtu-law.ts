import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync, existsSync, mkdirSync } from 'node:fs';
import { dirname } from 'node:path';
import * as cheerio from 'cheerio';
import { parsePosterWithVision, loadOcrCache, saveOcrCache, type VisionConfig } from '../parsers/poster-vision.ts';

export interface LectureItem {
  id: string;
  title: string;
  raw_title: string;
  series: string;
  speaker: string;
  publish_date: string;
  event_time: string;
  location: string;
  meeting_id: string;
  poster_url: string;
  poster_urls: string[];
  source_url: string;
  is_review: boolean;
  time_source: 'BODY_TEXT' | 'POSTER_VISION' | 'MANUAL' | 'UNKNOWN';
  parse_confidence: 'high' | 'medium' | 'low';
}

export interface LecturesPayload {
  updated_at: string;
  source_base: string;
  items: LectureItem[];
}

export interface XtuLawConfig {
  base_url: string;
  fallback_base_url?: string;
  list_url: string;
  max_pages: number;
  request_delay_ms: number;
  timeout_ms: number;
  user_agent: string;
}

export interface RawListEntry {
  id: string;
  rawTitle: string;
  publishDate: string;
  sourceUrl: string;
}

const BAD_IMG_RE = /(?:\/tpl\/|\/template\/|logo|icon|banner|nav|head|footer|bg|btn|arrow|close|share|weixin|weibo|qrcode|ewm)/i;
const REVIEW_WORDS = ['成功举办', '顺利召开', '顺利举行', '圆满结束', '圆满举办', '落下帷幕', '回顾', '纪要', '侧记', '通讯员', '进行了题为', '作了题为'];
const PREVIEW_WORDS = ['预告', '即将', '将举办', '将举行', '将开讲', '将于', '诚邀', '欢迎参加', '讲坛', '巡讲', '论坛'];

export function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

export function beijingNowIso(date: Date = new Date()): string {
  const offsetMs = 8 * 60 * 60 * 1000;
  const local = new Date(date.getTime() + offsetMs);
  return local.toISOString().replace('Z', '+08:00').replace(/\.\d{3}/, '');
}

/**
 * 拆分湘大法学学部常见讲座标题，提取 series / speaker / title
 * 示例：
 *   "【韶风法学名家讲坛】2026年第93期 舒洪水：总体国家安全观与智库文章写作"
 *   "2026年上海法官进高校系列巡讲 邹杰：执行工作如何做好..."
 *   "【韶风法学名家讲坛】2026年第90期 Maud Piers：Ai与仲裁：仲裁参与者的责任界定"
 */
export function parseLectureTitle(rawTitle: string): {
  series: string;
  speaker: string;
  title: string;
} {
  const clean = rawTitle.replace(/\s+/g, ' ').replace(/-法学学部$/, '').trim();
  let series = '';
  let rest = clean;

  // 1) 【系列名】+ 可选期数（如 2026年第93期）
  const bracketMatch = rest.match(/^【([^】]+)】\s*((?:20\d{2}\s*年)?第?\s*\d+\s*期)?\s*(.*)$/);
  if (bracketMatch) {
    series = [bracketMatch[1].trim(), (bracketMatch[2] || '').trim()].filter(Boolean).join(' ');
    rest = bracketMatch[3].trim();
  } else {
    // 2) 非括号前缀系列（如 "2026年上海法官进高校系列巡讲 ..."）
    const seriesPrefix = rest.match(/^((?:20\d{2}年)?[^\s：:]{3,24}(?:讲坛|论坛|巡讲|沙龙|讲座|大讲堂)(?:\s*第?\d+期)?)\s+(.*)$/);
    if (seriesPrefix) {
      series = seriesPrefix[1].trim();
      rest = seriesPrefix[2].trim();
    }
  }

  let speaker = '';
  let title = rest;

  // 3) 拆分 主讲人：主题（注意区分主题中自带冒号，主讲人段一般不超过 24 字）
  const colonIdx = rest.search(/[：:]/);
  if (colonIdx > 0 && colonIdx <= 26) {
    const candidateSpeaker = rest.slice(0, colonIdx).trim();
    const candidateTitle = rest.slice(colonIdx + 1).trim();
    if (
      candidateTitle.length >= 3 &&
      !/^(?:关于|通知|预告|邀请|讲座|学术)/.test(candidateSpeaker)
    ) {
      speaker = candidateSpeaker.replace(/^(?:主讲人|主讲嘉宾|报告人)\s*/, '').trim();
      title = candidateTitle;
    }
  }

  return {
    series,
    speaker,
    title: title || clean,
  };
}

/**
 * 跨年日期修正（吸收 zuel-lecture-radar 逻辑）：
 * 当正文/海报仅写 "1月5日" 时按发布年份补全，若补全日期早于发布日 180 天以上，自动年份 +1。
 */
export function fixCrossYearDate(
  rawDateStr: string,
  publishDate: string
): string {
  const clean = rawDateStr.trim();
  if (!clean) return '';

  // 已含完整 4 位年份：YYYY-MM-DD [HH:mm] 或 YYYY年M月D日 [HH:mm]
  const fullMatch = clean.match(
    /(20\d{2})\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})\s*日?(?:[^0-9]{0,12}?(\d{1,2})\s*[:：]\s*(\d{2}))?/
  );
  if (fullMatch) {
    const y = Number(fullMatch[1]);
    const mo = Number(fullMatch[2]);
    const d = Number(fullMatch[3]);
    const hh = fullMatch[4] ? String(Number(fullMatch[4])).padStart(2, '0') : '';
    const mm = fullMatch[5] ? fullMatch[5] : '';
    const datePart = `${String(y).padStart(4, '0')}-${String(mo).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    return hh ? `${datePart} ${hh}:${mm}` : datePart;
  }

  // 仅有月日：M月D日 [HH:mm]
  const mdMatch = clean.match(
    /(?<!\d)(\d{1,2})\s*月\s*(\d{1,2})\s*日?(?:[^0-9]{0,12}?(\d{1,2})\s*[:：]\s*(\d{2}))?/
  );
  if (mdMatch && /^\d{4}-\d{2}-\d{2}$/.test(publishDate)) {
    const pubYear = Number(publishDate.slice(0, 4));
    const mo = Number(mdMatch[1]);
    const d = Number(mdMatch[2]);
    if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
      let targetYear = pubYear;
      const candidate = Date.UTC(pubYear, mo - 1, d);
      const pubTs = Date.UTC(
        pubYear,
        Number(publishDate.slice(5, 7)) - 1,
        Number(publishDate.slice(8, 10))
      );
      const gapDays = (pubTs - candidate) / (24 * 60 * 60 * 1000);
      if (gapDays > 180) {
        targetYear = pubYear + 1;
      }
      const datePart = `${targetYear}-${String(mo).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
      const hh = mdMatch[3] ? String(Number(mdMatch[3])).padStart(2, '0') : '';
      const mm = mdMatch[4] ? mdMatch[4] : '';
      return hh ? `${datePart} ${hh}:${mm}` : datePart;
    }
  }

  return '';
}

export function classifyIsReview(title: string, bodyText: string): boolean {
  const head = title.slice(0, 80);
  const body = bodyText.slice(0, 1000);
  if (PREVIEW_WORDS.some((w) => head.includes(w)) && !REVIEW_WORDS.some((w) => head.includes(w))) {
    return false;
  }
  if (REVIEW_WORDS.some((w) => head.includes(w))) {
    return true;
  }
  if (REVIEW_WORDS.some((w) => body.includes(w)) && !PREVIEW_WORDS.some((w) => body.includes(w))) {
    return true;
  }
  return false;
}

/**
 * 解析博达站群列表页（含倒序分页链接识别：xsyg.htm -> xsyg/24.htm）
 */
export function parseXtuListPage(html: string, pageUrl: string): {
  entries: RawListEntry[];
  nextPageUrl: string | null;
} {
  const $ = cheerio.load(html);
  const entries: RawListEntry[] = [];
  const seen = new Set<string>();

  $('li').each((_, el) => {
    const $li = $(el);
    const $a = $li.find('a[href*="info/"]').first();
    if (!$a.length) return;
    const href = ($a.attr('href') || '').trim();
    if (!href) return;

    let fullUrl: string;
    try {
      fullUrl = new URL(href, pageUrl).toString();
    } catch {
      return;
    }
    if (seen.has(fullUrl)) return;

    const rawTitle = ($a.attr('title') || $a.text() || '').replace(/\s+/g, ' ').trim();
    if (rawTitle.length < 4) return;

    const liText = $li.text().replace(/\s+/g, ' ');
    const dateMatch = liText.match(/(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})/);
    const publishDate = dateMatch
      ? `${dateMatch[1]}-${dateMatch[2].padStart(2, '0')}-${dateMatch[3].padStart(2, '0')}`
      : '';

    const idMatch = fullUrl.match(/\/info\/\d+\/(\d+)\.htm/i);
    const id = idMatch
      ? `xtu_law_${idMatch[1]}`
      : `xtu_law_ext_${createHash('sha256').update(fullUrl).digest('hex').slice(0, 10)}`;

    seen.add(fullUrl);
    entries.push({ id, rawTitle, publishDate, sourceUrl: fullUrl });
  });

  // 解析“下页”链接（博达站群分页是倒序：xsyg.htm -> xsyg/24.htm -> xsyg/23.htm）
  let nextPageUrl: string | null = null;
  $('a').each((_, el) => {
    if (nextPageUrl) return;
    const text = $(el).text().replace(/\s+/g, '').trim();
    const cls = ($(el).attr('class') || '').toLowerCase();
    if (text === '下页' || text === '下一页' || cls.includes('p_next')) {
      const href = ($(el).attr('href') || '').trim();
      if (href && !href.startsWith('javascript')) {
        try {
          const resolved = new URL(href, pageUrl).toString();
          if (resolved !== pageUrl) {
            nextPageUrl = resolved;
          }
        } catch {
          // 忽略格式异常的分页链接
        }
      }
    }
  });

  return { entries, nextPageUrl };
}

/**
 * 解析湘大法学学部详情页正文与海报图
 */
export function parseXtuDetailPage(html: string, detailUrl: string, publishDate: string): {
  fullTitle: string;
  bodyText: string;
  posterUrls: string[];
  eventTime: string;
  location: string;
  meetingId: string;
  isReview: boolean;
} {
  const $ = cheerio.load(html);
  const fullTitle = (
    $('h1').first().text() ||
    $('.title, .arti_title, .content_title').first().text() ||
    $('title').text() ||
    ''
  )
    .replace(/\s+/g, ' ')
    .replace(/-法学学部$/, '')
    .trim();

  const $content = $('.v_news_content, #vsb_content, .wp_articlecontent').first();
  const $scope = $content.length ? $content : $('body');

  const posterUrls: string[] = [];
  $scope.find('img').each((_, img) => {
    const src = ($(img).attr('orisrc') || $(img).attr('src') || $(img).attr('data-src') || '').trim();
    if (!src || src.startsWith('data:') || src.toLowerCase().endsWith('.svg')) return;
    let abs: string;
    try {
      abs = new URL(src, detailUrl).toString();
    } catch {
      return;
    }
    if (BAD_IMG_RE.test(abs)) return;
    if (!posterUrls.includes(abs)) {
      posterUrls.push(abs);
    }
  });

  const bodyText = $scope
    .text()
    .replace(/\u00a0/g, ' ')
    .replace(/[ \t]+/g, ' ')
    .replace(/\n{2,}/g, '\n')
    .trim();

  // 从正文提取时间、地点、腾讯会议号
  let eventTime = '';
  let location = '';
  let meetingId = '';

  const timeLabel = bodyText.match(/(?:讲座时间|报告时间|活动时间|开讲时间|时间)\s*[:：]\s*([^\n]{4,60})/);
  if (timeLabel) {
    eventTime = fixCrossYearDate(timeLabel[1], publishDate);
  }
  if (!eventTime && bodyText.length > 0) {
    eventTime = fixCrossYearDate(bodyText.slice(0, 800), publishDate);
  }

  const locLabel = bodyText.match(/(?:讲座地点|报告地点|活动地点|会议地点|地点)\s*[:：]\s*([^\n]{2,60})/);
  if (locLabel) {
    location = locLabel[1].split(/(?:主讲|主持|时间|腾讯会议|主办)/)[0].trim();
  }

  const meetingMatch = bodyText.match(/(?:腾讯会议|会议号|会议\s*ID)\s*[:：#]?\s*([\d\-\s]{8,15})/);
  if (meetingMatch) {
    meetingId = meetingMatch[1].replace(/\s+/g, '');
  }

  return {
    fullTitle,
    bodyText,
    posterUrls,
    eventTime,
    location,
    meetingId,
    isReview: classifyIsReview(fullTitle, bodyText),
  };
}

async function fetchHtml(url: string, config: XtuLawConfig): Promise<string> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), config.timeout_ms);
  try {
    const res = await fetch(url, {
      headers: {
        'User-Agent': config.user_agent,
        Accept: 'text/html,application/xhtml+xml;q=0.9,*/*;q=0.8',
      },
      signal: controller.signal,
    });
    if (!res.ok) {
      throw new Error(`HTTP ${res.status} for ${url}`);
    }
    return await res.text();
  } finally {
    clearTimeout(timer);
  }
}

export function mergeLecturesIncremental(
  existing: LectureItem[],
  incoming: LectureItem[]
): LectureItem[] {
  const byId = new Map<string, LectureItem>();
  for (const item of existing) {
    byId.set(item.id, item);
  }
  for (const item of incoming) {
    const prev = byId.get(item.id);
    if (!prev) {
      byId.set(item.id, item);
      continue;
    }
    // 保护已有的高精度时间/地点（如人工或视觉模型解析过），新抓为空时不覆盖
    byId.set(item.id, {
      ...prev,
      ...item,
      event_time: item.event_time || prev.event_time,
      location: item.location || prev.location,
      meeting_id: item.meeting_id || prev.meeting_id,
      speaker: item.speaker || prev.speaker,
      time_source: item.event_time ? item.time_source : prev.time_source,
      parse_confidence: item.event_time ? item.parse_confidence : prev.parse_confidence,
      poster_url: item.poster_url || prev.poster_url,
      poster_urls: item.poster_urls.length > 0 ? item.poster_urls : prev.poster_urls,
    });
  }

  return Array.from(byId.values()).sort((a, b) => {
    const dateA = a.publish_date || a.event_time.slice(0, 10);
    const dateB = b.publish_date || b.event_time.slice(0, 10);
    if (dateA !== dateB) return dateB.localeCompare(dateA);
    return b.id.localeCompare(a.id);
  });
}

export async function syncXtuLawLectures(
  config: XtuLawConfig,
  visionConfig: VisionConfig,
  outputPath: string
): Promise<LecturesPayload> {
  const existingPayload: LecturesPayload = existsSync(outputPath)
    ? JSON.parse(readFileSync(outputPath, 'utf-8'))
    : { updated_at: '', source_base: config.base_url, items: [] };

  const ocrCache = loadOcrCache(visionConfig.cache_file);
  const collectedEntries: RawListEntry[] = [];
  let currentUrl: string | null = config.list_url;

  for (let page = 1; page <= config.max_pages && currentUrl; page++) {
    let html: string;
    try {
      html = await fetchHtml(currentUrl, config);
    } catch (err) {
      if (page === 1 && config.fallback_base_url) {
        const fallbackUrl = currentUrl.replace(config.base_url, config.fallback_base_url);
        console.warn(`[xtu-law] 主站抓取失败，尝试备用域名: ${fallbackUrl}`);
        html = await fetchHtml(fallbackUrl, config);
      } else {
        throw err;
      }
    }
    const { entries, nextPageUrl } = parseXtuListPage(html, currentUrl);
    collectedEntries.push(...entries);
    currentUrl = nextPageUrl;
    if (page < config.max_pages && currentUrl) {
      await sleep(config.request_delay_ms);
    }
  }

  const incoming: LectureItem[] = [];
  let visionCalls = 0;

  for (const entry of collectedEntries) {
    await sleep(config.request_delay_ms);
    let detailHtml = '';
    try {
      detailHtml = await fetchHtml(entry.sourceUrl, config);
    } catch (err) {
      console.warn(`[xtu-law] 详情页抓取失败 ${entry.sourceUrl}: ${(err as Error).message}`);
      continue;
    }

    const detail = parseXtuDetailPage(detailHtml, entry.sourceUrl, entry.publishDate);
    const bestRawTitle = detail.fullTitle.length >= entry.rawTitle.length ? detail.fullTitle : entry.rawTitle;
    const split = parseLectureTitle(bestRawTitle);

    let eventTime = detail.eventTime;
    let location = detail.location;
    let meetingId = detail.meetingId;
    let speaker = split.speaker;
    let timeSource: LectureItem['time_source'] = eventTime ? 'BODY_TEXT' : 'UNKNOWN';
    let confidence: LectureItem['parse_confidence'] = eventTime ? 'high' : 'low';

    const primaryPoster = detail.posterUrls[0] || '';
    if ((!eventTime || !location) && primaryPoster) {
      const cached = ocrCache[primaryPoster];
      if (cached) {
        eventTime = eventTime || fixCrossYearDate(cached.event_time || '', entry.publishDate) || cached.event_time || '';
        location = location || cached.location || '';
        meetingId = meetingId || cached.meeting_id || '';
        speaker = speaker || cached.speaker || '';
        if (eventTime) {
          timeSource = 'POSTER_VISION';
          confidence = cached.parse_confidence || 'high';
        }
      } else if (visionCalls < visionConfig.max_posters_per_run && visionConfig.api_key) {
        visionCalls++;
        const parsed = await parsePosterWithVision(primaryPoster, entry.publishDate, visionConfig, config.user_agent);
        if (parsed) {
          ocrCache[primaryPoster] = parsed;
          eventTime = eventTime || fixCrossYearDate(parsed.event_time || '', entry.publishDate) || parsed.event_time || '';
          location = location || parsed.location || '';
          meetingId = meetingId || parsed.meeting_id || '';
          speaker = speaker || parsed.speaker || '';
          if (eventTime) {
            timeSource = 'POSTER_VISION';
            confidence = parsed.parse_confidence || 'medium';
          }
        }
      }
    }

    incoming.push({
      id: entry.id,
      title: split.title,
      raw_title: bestRawTitle,
      series: split.series,
      speaker,
      publish_date: entry.publishDate,
      event_time: eventTime,
      location,
      meeting_id: meetingId,
      poster_url: primaryPoster,
      poster_urls: detail.posterUrls,
      source_url: entry.sourceUrl,
      is_review: detail.isReview,
      time_source: timeSource,
      parse_confidence: confidence,
    });
  }

  saveOcrCache(visionConfig.cache_file, ocrCache);

  const merged = mergeLecturesIncremental(existingPayload.items, incoming);
  const payload: LecturesPayload = {
    updated_at: beijingNowIso(),
    source_base: config.base_url,
    items: merged,
  };

  mkdirSync(dirname(outputPath), { recursive: true });
  writeFileSync(outputPath, JSON.stringify(payload, null, 2) + '\n', 'utf-8');
  return payload;
}
