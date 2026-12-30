import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';
import * as cheerio from 'cheerio';
import { beijingNowIso, sleep } from './xtu-law.ts';

export type DocumentChannel = 'notice' | 'rule';

export interface DocumentAttachment {
  name: string;
  url: string;
  ext: string;
}

export interface NoticeOrRuleItem {
  id: string;
  channel: DocumentChannel;
  title: string;
  publish_date: string;
  is_pinned: boolean;
  tags: string[];
  summary: string;
  content_html: string;
  attachments: DocumentAttachment[];
  source_url: string;
  is_external: boolean;
}

export interface DocumentsPayload {
  updated_at: string;
  channel: DocumentChannel;
  source_base: string;
  items: NoticeOrRuleItem[];
}

export interface DocumentChannelConfig {
  base_url: string;
  fallback_base_url?: string;
  list_url: string;
  max_pages: number;
  request_delay_ms: number;
  timeout_ms: number;
  user_agent: string;
}

export interface RawDocumentListEntry {
  id: string;
  title: string;
  publishDate: string;
  sourceUrl: string;
  isPinned: boolean;
  isExternal: boolean;
}

const ATTACHMENT_EXT_RE = /\.(pdf|docx?|xlsx?|pptx?|zip|rar|wps)(?:$|\?|#)/i;
const DOWNLOAD_JSP_RE = /\/system\/_content\/download\.jsp/i;
const PINNED_STYLE_RE = /font-weight\s*:\s*(?:bold|[6-9]00)|color\s*:\s*(?:#(?:f[0-9a-f]|e[0-9a-f]|d[0-9a-f])[0-3][0-9a-f][0-3][0-9a-f]|red\b)/i;

export function makeDocumentId(channel: DocumentChannel, sourceUrl: string): string {
  const prefix = channel === 'notice' ? 'xtu_notice' : 'xtu_rule';
  const infoMatch = sourceUrl.match(/\/info\/\d+\/(\d+)\.htm/i);
  if (infoMatch) return `${prefix}_${infoMatch[1]}`;
  const hash = createHash('sha256').update(sourceUrl.trim()).digest('hex').slice(0, 10);
  return `${prefix}_ext_${hash}`;
}

/**
 * 通知公告按标题自动轻量打标：招生 / 公示 / 奖助 / 学术征稿 / 活动
 */
export function tagNoticeByTitle(title: string): string[] {
  const tags: string[] = [];
  if (/(?:招生|硕博连读|申请-考核|推免|免试攻读|复试|调剂|夏令营|考研|博士生招生|硕士研究生招生)/.test(title)) {
    tags.push('招生');
  }
  if (/(?:公示|获奖名单|成绩|拟录取|拟推荐|评定结果|入围名单|名单公告)/.test(title)) {
    tags.push('公示');
  }
  if (/(?:奖学金|助学金|资助|奖助|评优|国家奖|学业奖|补助|补贴|先进个人)/.test(title)) {
    tags.push('奖助');
  }
  if (/(?:征稿|征文|约稿|刊物|期刊|《[^》]+》.*(?:征稿|征文)|学术年会|研讨会|论坛)/.test(title)) {
    tags.push('学术征稿');
  }
  if (/(?:活动|比赛|竞赛|实践|评比|宣讲|培训|辩论|返家乡|普法|志愿|沙龙|讲坛)/.test(title)) {
    tags.push('活动');
  }
  return tags.length > 0 ? tags : ['通知'];
}

/**
 * 规章制度按标题自动轻量打标：本科生 / 硕士 / 博士 / 学位授予 / 推免转专业 / 毕业论文
 */
export function tagRuleByTitle(title: string): string[] {
  const tags: string[] = [];
  if (/(?:本科|辅修|学士|大类分流)/.test(title)) {
    tags.push('本科生');
  }
  if (/(?:硕士|法律专业学位|专硕|学硕|硕博)/.test(title)) {
    tags.push('硕士');
  }
  if (/(?:博士|直博|硕博)/.test(title)) {
    tags.push('博士');
  }
  if (/(?:学位授予|学位评定|学位标准|答辩|学位申请)/.test(title)) {
    tags.push('学位授予');
  }
  if (/(?:推免|免试攻读|转专业|保研)/.test(title)) {
    tags.push('推免转专业');
  }
  if (/(?:毕业论文|学位论文|论文.*手册|开题|查重|抽检|盲审)/.test(title)) {
    tags.push('毕业论文');
  }
  return tags.length > 0 ? tags : ['规章制度'];
}

export function tagDocumentByTitle(channel: DocumentChannel, title: string): string[] {
  return channel === 'notice' ? tagNoticeByTitle(title) : tagRuleByTitle(title);
}

/**
 * 解析博达站群「通知公告 / 规章制度」列表页：
 * - 兼容站内 info/\d+/\d+.htm 与外部链接（如通知公告大量直链 mp.weixin.qq.com 推文）；
 * - 精准识别置顶文章（is_pinned）：支持样式/文字标记 + 首页日期倒挂双重检测；
 * - 绝不因顶部置顶文章日期较旧而中止翻页。
 */
export function parseBodaDocumentListPage(
  html: string,
  pageUrl: string,
  channel: DocumentChannel,
  pageNumber = 1
): {
  entries: RawDocumentListEntry[];
  nextPageUrl: string | null;
} {
  const $ = cheerio.load(html);
  const rawList: Array<RawDocumentListEntry & { stylePinned: boolean }> = [];
  const seen = new Set<string>();

  $('li').each((_, el) => {
    const $li = $(el);
    // 列表行必须包含发布日期（如 <span class="time">2026-12-28</span>）以及有效正文链接
    const dateText = ($li.find('span.time, .time, .date').first().text() || $li.text()).replace(/\s+/g, ' ');
    const dateMatch = dateText.match(/(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})/);
    if (!dateMatch) return;

    const $a = $li.find('a[href]').first();
    if (!$a.length) return;
    const href = ($a.attr('href') || '').trim();
    if (!href || href.startsWith('#') || /^javascript:/i.test(href)) return;
    // 过滤导航栏误匹配（必须是 info/ 文章链接或外部 http(s) 文章链接）
    const isInfoLink = /info\/\d+\/\d+\.htm/i.test(href);
    const isExternalLink = /^https?:\/\//i.test(href) && !/xtu\.edu\.cn\/(?:tzgg|gzzd|index|s\/)/i.test(href);
    if (!isInfoLink && !isExternalLink) return;

    let fullUrl: string;
    try {
      fullUrl = new URL(href, pageUrl).toString();
    } catch {
      return;
    }
    if (seen.has(fullUrl)) return;

    const title = ($a.attr('title') || $a.text() || '').replace(/\s+/g, ' ').trim();
    if (title.length < 4) return;

    const publishDate = `${dateMatch[1]}-${dateMatch[2].padStart(2, '0')}-${dateMatch[3].padStart(2, '0')}`;
    const style = ($a.attr('style') || '') + ' ' + ($li.attr('style') || '');
    const cls = ($li.attr('class') || '') + ' ' + ($a.attr('class') || '');
    const liText = $li.text();
    const stylePinned =
      pageNumber === 1 &&
      (PINNED_STYLE_RE.test(style) ||
        /\b(?:top|pin|sticky|zd)\b/i.test(cls) ||
        /\[?置顶\]?/.test(liText));

    const isExternal = !/(?:fxxb|law)\.xtu\.edu\.cn/i.test(fullUrl);
    seen.add(fullUrl);
    rawList.push({
      id: makeDocumentId(channel, fullUrl),
      title,
      publishDate,
      sourceUrl: fullUrl,
      isPinned: stylePinned,
      isExternal,
      stylePinned,
    });
  });

  // 首页置顶兜底检测：若第 1 页前部条目发布日期严格早于其后任一条目日期，则必为置顶文章！
  if (pageNumber === 1 && rawList.length >= 2) {
    let maxLaterDate = '';
    for (let i = rawList.length - 1; i >= 0; i--) {
      if (maxLaterDate && rawList[i].publishDate < maxLaterDate) {
        rawList[i].isPinned = true;
      }
      if (!maxLaterDate || rawList[i].publishDate > maxLaterDate) {
        maxLaterDate = rawList[i].publishDate;
      }
    }
  }

  const entries: RawDocumentListEntry[] = rawList.map(({ stylePinned: _s, ...rest }) => rest);

  // 解析博达倒序“下页”链接（如 tzgg.htm -> tzgg/30.htm，gzzd.htm -> gzzd/5.htm）
  let nextPageUrl: string | null = null;
  $('a').each((_, el) => {
    if (nextPageUrl) return;
    const text = $(el).text().replace(/\s+/g, '').trim();
    const cls = ($(el).attr('class') || '').toLowerCase();
    if (text === '下页' || text === '下一页' || cls.includes('p_next')) {
      const href = ($(el).attr('href') || '').trim();
      if (href && !/^javascript:/i.test(href)) {
        try {
          const resolved = new URL(href, pageUrl).toString();
          if (resolved !== pageUrl) {
            nextPageUrl = resolved;
          }
        } catch {
          // ignore
        }
      }
    }
  });

  return { entries, nextPageUrl };
}

function isGenericAttachmentLabel(name: string): boolean {
  const s = name.trim();
  if (!s || s.length < 2) return true;
  return /^(?:附件\s*\d*[：:、.]?|下载|点击下载|download\.jsp|附件下载|正文\s*PDF\s*文件\.pdf|在线预览文档\.pdf)$/i.test(s);
}

function inferAttachmentExt(url: string, name: string, iconHint = ''): string {
  const fromUrl = url.match(ATTACHMENT_EXT_RE);
  if (fromUrl) return fromUrl[1].toLowerCase();
  const fromName = name.match(ATTACHMENT_EXT_RE);
  if (fromName) return fromName[1].toLowerCase();
  const fromIcon = iconHint.match(/icon_(pdf|docx?|xlsx?|pptx?|zip|rar)\b/i);
  if (fromIcon) return fromIcon[1].toLowerCase();
  return 'file';
}

/**
 * 提取详情页所有附件链接（.pdf / .doc / .docx / .xls / .xlsx / .zip 等，以及博达 /system/_content/download.jsp 和 showVsbpdfIframe）
 * 兼容博达/Word 富文本将同一附件拆分为“图标 <a> + 文本 <a>”或“附件：<a> + 文件名 <a>”的常见现象。
 */
export function extractDocumentAttachments(
  html: string,
  detailUrl: string
): DocumentAttachment[] {
  const $ = cheerio.load(html);
  const byUrl = new Map<string, { att: DocumentAttachment; generic: boolean }>();

  const fallbackNameFromUrl = (absUrl: string): string => {
    try {
      const pathname = decodeURIComponent(new URL(absUrl).pathname);
      const base = (pathname.split('/').pop() || '').trim();
      if (base && !/^download\.jsp$/i.test(base)) return base;
    } catch {
      // ignore
    }
    return '附件下载';
  };

  const pushAtt = (rawHref: string, rawName: string, iconHint = '', allowEmptyAnchor = false) => {
    const cleanHref = rawHref.trim();
    if (!cleanHref || /^javascript:/i.test(cleanHref)) return;
    let absUrl: string;
    try {
      absUrl = new URL(cleanHref, detailUrl).toString();
    } catch {
      return;
    }

    const cleanedRaw = rawName.replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
    if (!cleanedRaw && !iconHint && !allowEmptyAnchor) {
      // 跳过 UEditor 残留的不可见空锚点 <a href="...download.jsp"></a>
      return;
    }

    const rawIsGeneric = isGenericAttachmentLabel(cleanedRaw);
    const resolvedName = rawIsGeneric ? fallbackNameFromUrl(absUrl) : cleanedRaw;
    const ext = inferAttachmentExt(absUrl, resolvedName, iconHint);

    const existing = byUrl.get(absUrl);
    if (existing) {
      // 若同一 URL 后续 <a> 给出更具体的文件名（如前一个是图标或“附件：”），升级名称与扩展名
      const shouldUpgradeName =
        (existing.generic && !rawIsGeneric) ||
        (!rawIsGeneric && resolvedName.length > existing.att.name.length && existing.att.name === fallbackNameFromUrl(absUrl));
      if (shouldUpgradeName) {
        existing.att.name = resolvedName;
        existing.generic = false;
        if (ext !== 'file') {
          existing.att.ext = ext;
        }
      } else if (existing.att.ext === 'file' && ext !== 'file') {
        existing.att.ext = ext;
      }
      return;
    }

    byUrl.set(absUrl, {
      att: { name: resolvedName, url: absUrl, ext },
      generic: rawIsGeneric,
    });
  };

  // 1. 所有 <a> 中的直链文档与博达 download.jsp 附件
  $('a[href]').each((_, el) => {
    const $el = $(el);
    const href = ($el.attr('href') || '').trim();
    if (!href) return;
    if (DOWNLOAD_JSP_RE.test(href) || ATTACHMENT_EXT_RE.test(href)) {
      const label = ($el.attr('title') || $el.text() || '').trim();
      const iconHint = $el.find('img').map((__, img) => $(img).attr('src') || $(img).attr('orisrc') || '').get().join(' ');
      pushAtt(href, label, iconHint, false);
    }
  });

  // 2. 博达 PDF 在线预览脚本 showVsbpdfIframe("/__local/...pdf", ...) 或 <iframe src="...pdf">
  const vsbPdfMatches = html.matchAll(/showVsbpdfIframe\(\s*["']([^"']+\.pdf[^"']*)["']/gi);
  for (const m of vsbPdfMatches) {
    pushAtt(m[1], '正文 PDF 文件.pdf', '', true);
  }
  $('iframe[src], embed[src]').each((_, el) => {
    const src = ($(el).attr('src') || '').trim();
    if (/\.pdf(?:$|\?)/i.test(src) || DOWNLOAD_JSP_RE.test(src)) {
      pushAtt(src, '在线预览文档.pdf', '', true);
    }
  });

  return Array.from(byUrl.values()).map((v) => v.att);
}

/**
 * 解析通知公告 / 规章制度详情页：清洗正文摘要、安全 HTML（相对链接补全为绝对 URL）及附件列表
 */
export function parseBodaDocumentDetailPage(
  html: string,
  detailUrl: string,
  fallbackTitle: string
): {
  fullTitle: string;
  summary: string;
  contentHtml: string;
  attachments: DocumentAttachment[];
} {
  const $ = cheerio.load(html);
  const isWechat = /mp\.weixin\.qq\.com/i.test(detailUrl);

  const rawTitle = (
    (isWechat ? $('#activity-name').first().text() : '') ||
    $('h1, .arti_title, .content_title, .news_title, .title').first().text() ||
    $('meta[property="og:title"]').attr('content') ||
    $('title').text() ||
    ''
  )
    .replace(/\s+/g, ' ')
    .replace(/-法学学部$/, '')
    .trim();

  const fullTitle =
    rawTitle && !rawTitle.includes('微信公众平台') && rawTitle.length >= fallbackTitle.length
      ? rawTitle
      : fallbackTitle;

  const attachments = extractDocumentAttachments(html, detailUrl);

  const $content = isWechat
    ? $('#js_content').first()
    : $('.v_news_content, #vsb_content, .wp_articlecontent').first();
  const $scope = $content.length ? $content.clone() : $('body').clone();

  $scope.find('script, style, iframe, nav, footer, header, form').remove();
  // 将正文内的相对链接与图片补全为绝对 URL，方便客户端直接渲染或点击
  $scope.find('a[href]').each((_, el) => {
    const h = ($(el).attr('href') || '').trim();
    if (h && !/^javascript:/i.test(h) && !h.startsWith('#')) {
      try {
        $(el).attr('href', new URL(h, detailUrl).toString());
      } catch {
        // ignore
      }
    }
  });
  $scope.find('img').each((_, el) => {
    const src = ($(el).attr('orisrc') || $(el).attr('data-src') || $(el).attr('src') || '').trim();
    if (src && !src.startsWith('data:')) {
      try {
        $(el).attr('src', new URL(src, detailUrl).toString());
      } catch {
        // ignore
      }
    }
  });

  const plainText = $scope
    .text()
    .replace(/\u00a0/g, ' ')
    .replace(/[ \t]+/g, ' ')
    .replace(/\n{2,}/g, '\n')
    .trim();

  const wechatBlocked =
    isWechat &&
    (plainText.includes('环境异常') || plainText.includes('完成验证') || plainText.length < 30);

  if (wechatBlocked) {
    return {
      fullTitle: fallbackTitle,
      summary: '该通知为微信公众号文章，请点击原文链接在微信或浏览器中查看完整正文。',
      contentHtml: '',
      attachments,
    };
  }

  const summary = plainText.replace(/\s+/g, ' ').trim().slice(0, 220);
  const contentHtml = ($scope.html() || '').replace(/\s{2,}/g, ' ').trim().slice(0, 60_000);

  return { fullTitle, summary, contentHtml, attachments };
}

async function fetchHtmlWithFallback(
  url: string,
  config: DocumentChannelConfig
): Promise<string> {
  const tryOnce = async (target: string): Promise<string> => {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), config.timeout_ms);
    try {
      const res = await fetch(target, {
        headers: {
          'User-Agent': config.user_agent,
          Accept: 'text/html,application/xhtml+xml;q=0.9,*/*;q=0.8',
        },
        signal: controller.signal,
      });
      if (!res.ok) throw new Error(`HTTP ${res.status} for ${target}`);
      return await res.text();
    } finally {
      clearTimeout(timer);
    }
  };

  try {
    return await tryOnce(url);
  } catch (err) {
    if (config.fallback_base_url && url.startsWith(config.base_url)) {
      const alt = url.replace(config.base_url, config.fallback_base_url);
      return await tryOnce(alt);
    }
    throw err;
  }
}

/**
 * 增量合并通知/规章：
 * - 保留历史条目；更新首页置顶状态（取消不再置顶的旧标记）；
 * - 若新抓条目详情失败（summary/content_html 为空），保护已有缓存正文与附件；
 * - 排序：置顶条目优先，其次按发布日期倒序、ID 倒序。
 */
export function mergeDocumentsIncremental(
  existing: NoticeOrRuleItem[],
  incoming: NoticeOrRuleItem[],
  currentPinnedIds?: Set<string>
): NoticeOrRuleItem[] {
  const byId = new Map<string, NoticeOrRuleItem>();
  for (const item of existing) {
    byId.set(item.id, {
      ...item,
      is_pinned: currentPinnedIds ? currentPinnedIds.has(item.id) : item.is_pinned,
    });
  }

  for (const item of incoming) {
    const prev = byId.get(item.id);
    if (!prev) {
      byId.set(item.id, item);
      continue;
    }
    byId.set(item.id, {
      ...prev,
      ...item,
      is_pinned: currentPinnedIds ? currentPinnedIds.has(item.id) : item.is_pinned,
      summary: item.summary || prev.summary,
      content_html: item.content_html || prev.content_html,
      attachments: item.attachments.length > 0 ? item.attachments : prev.attachments,
      tags: item.tags.length > 0 ? item.tags : prev.tags,
    });
  }

  return Array.from(byId.values()).sort((a, b) => {
    if (a.is_pinned !== b.is_pinned) return a.is_pinned ? -1 : 1;
    if (a.publish_date !== b.publish_date) return b.publish_date.localeCompare(a.publish_date);
    return b.id.localeCompare(a.id);
  });
}

export async function syncXtuDocumentChannel(params: {
  channel: DocumentChannel;
  config: DocumentChannelConfig;
  outputPath: string;
  skipExistingDetails?: boolean;
}): Promise<DocumentsPayload> {
  const { channel, config, outputPath, skipExistingDetails = true } = params;
  const existingPayload: DocumentsPayload = existsSync(outputPath)
    ? JSON.parse(readFileSync(outputPath, 'utf-8'))
    : { updated_at: '', channel, source_base: config.base_url, items: [] };

  const existingById = new Map(existingPayload.items.map((x) => [x.id, x]));
  const collected: RawDocumentListEntry[] = [];
  const seenIds = new Set<string>();
  const page1PinnedIds = new Set<string>();
  let currentUrl: string | null = config.list_url;

  for (let page = 1; page <= config.max_pages && currentUrl; page++) {
    const html = await fetchHtmlWithFallback(currentUrl, config);
    const { entries, nextPageUrl } = parseBodaDocumentListPage(html, currentUrl, channel, page);
    for (const entry of entries) {
      if (page === 1 && entry.isPinned) {
        page1PinnedIds.add(entry.id);
      }
      if (!seenIds.has(entry.id)) {
        seenIds.add(entry.id);
        collected.push(entry);
      }
    }
    currentUrl = nextPageUrl;
    if (page < config.max_pages && currentUrl) {
      await sleep(config.request_delay_ms);
    }
  }

  const incoming: NoticeOrRuleItem[] = [];
  const concurrency = 4;
  let cursor = 0;

  async function worker(): Promise<void> {
    while (cursor < collected.length) {
      const entry = collected[cursor++];
      const prev = existingById.get(entry.id);
      const hasCachedContent = Boolean(prev && (prev.content_html || prev.attachments.length > 0 || prev.summary));
      if (skipExistingDetails && hasCachedContent && prev) {
        incoming.push({
          ...prev,
          title: entry.title.length > prev.title.length ? entry.title : prev.title,
          publish_date: entry.publishDate || prev.publish_date,
          is_pinned: page1PinnedIds.has(entry.id),
          tags: tagDocumentByTitle(channel, entry.title.length > prev.title.length ? entry.title : prev.title),
        });
        continue;
      }

      let fullTitle = entry.title;
      let summary = '';
      let contentHtml = '';
      let attachments: DocumentAttachment[] = [];

      try {
        const detailHtml = await fetchHtmlWithFallback(entry.sourceUrl, config);
        const parsed = parseBodaDocumentDetailPage(detailHtml, entry.sourceUrl, entry.title);
        fullTitle = parsed.fullTitle;
        summary = parsed.summary;
        contentHtml = parsed.contentHtml;
        attachments = parsed.attachments;
      } catch (err) {
        console.warn(`[xtu-${channel}] 详情页抓取失败 ${entry.sourceUrl}: ${(err as Error).message}`);
        if (entry.isExternal) {
          summary = '该通知指向外部页面，请点击原文链接查看详情。';
        }
      }

      incoming.push({
        id: entry.id,
        channel,
        title: fullTitle,
        publish_date: entry.publishDate,
        is_pinned: page1PinnedIds.has(entry.id),
        tags: tagDocumentByTitle(channel, fullTitle),
        summary,
        content_html: contentHtml,
        attachments,
        source_url: entry.sourceUrl,
        is_external: entry.isExternal,
      });

      await sleep(Math.max(120, Math.floor(config.request_delay_ms / 2)));
    }
  }

  await Promise.all(Array.from({ length: Math.min(concurrency, collected.length) }, () => worker()));

  const merged = mergeDocumentsIncremental(
    existingPayload.items,
    incoming,
    collected.length > 0 ? page1PinnedIds : undefined
  );

  const payload: DocumentsPayload = {
    updated_at: beijingNowIso(),
    channel,
    source_base: config.base_url,
    items: merged,
  };
  mkdirSync(dirname(outputPath), { recursive: true });
  writeFileSync(outputPath, JSON.stringify(payload, null, 2) + '\n', 'utf-8');
  return payload;
}
