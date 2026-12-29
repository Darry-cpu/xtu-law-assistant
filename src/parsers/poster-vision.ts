import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';

export interface PosterVisionResult {
  event_time: string;
  location: string;
  meeting_id: string;
  speaker: string;
  parse_confidence: 'high' | 'medium' | 'low';
  parsed_at: string;
}

export type OcrCache = Record<string, PosterVisionResult>;

export interface VisionConfig {
  base_url: string;
  api_key: string;
  model: string;
  max_posters_per_run: number;
  cache_file: string;
}

export function loadOcrCache(cacheFile: string): OcrCache {
  if (!existsSync(cacheFile)) return {};
  try {
    return JSON.parse(readFileSync(cacheFile, 'utf-8')) as OcrCache;
  } catch {
    return {};
  }
}

export function saveOcrCache(cacheFile: string, cache: OcrCache): void {
  mkdirSync(dirname(cacheFile), { recursive: true });
  writeFileSync(cacheFile, JSON.stringify(cache, null, 2) + '\n', 'utf-8');
}

function guessMimeType(url: string, contentType: string | null): string {
  if (contentType && contentType.startsWith('image/')) {
    return contentType.split(';')[0].trim();
  }
  const lower = url.toLowerCase();
  if (lower.endsWith('.png')) return 'image/png';
  if (lower.endsWith('.webp')) return 'image/webp';
  return 'image/jpeg';
}

function extractJsonObject(text: string): Record<string, unknown> | null {
  const fenced = text.match(/```(?:json)?\s*([\s\S]*?)```/i);
  const candidate = fenced ? fenced[1].trim() : text.trim();
  const start = candidate.indexOf('{');
  const end = candidate.lastIndexOf('}');
  if (start === -1 || end <= start) return null;
  try {
    return JSON.parse(candidate.slice(start, end + 1)) as Record<string, unknown>;
  } catch {
    return null;
  }
}

/**
 * 先把高校官网海报下载到本地内存转 Base64 Data URI，再传给 OpenAI 兼容视觉模型，
 * 彻底规避远端模型拉图被校园防盗链或海外线路拦截的问题。
 */
export async function parsePosterWithVision(
  posterUrl: string,
  publishDate: string,
  config: VisionConfig,
  userAgent: string
): Promise<PosterVisionResult | null> {
  if (!config.api_key) return null;

  try {
    const imgRes = await fetch(posterUrl, {
      headers: {
        'User-Agent': userAgent,
        Referer: new URL(posterUrl).origin + '/',
      },
      signal: AbortSignal.timeout(15000),
    });
    if (!imgRes.ok) {
      console.warn(`[poster-vision] 下载海报失败 ${imgRes.status}: ${posterUrl}`);
      return null;
    }
    const buf = Buffer.from(await imgRes.arrayBuffer());
    const mime = guessMimeType(posterUrl, imgRes.headers.get('content-type'));
    const dataUri = `data:${mime};base64,${buf.toString('base64')}`;

    const prompt = [
      '你是高校学术讲座海报信息抽取助手。请从海报图片中精准提取开讲时间、地点、腾讯会议号与主讲人。',
      `该预告发布日期为：${publishDate || '未知'}。`,
      '严格要求：',
      '1. 只输出一个合法 JSON 对象，不要附加任何解释或 Markdown。',
      '2. 字段固定为：{"event_time":"YYYY-MM-DD HH:mm 或空字符串","location":"地点或空字符串","meeting_id":"纯数字会议号或空字符串","speaker":"主讲人姓名或空字符串","parse_confidence":"high|medium|low"}。',
      '3. 海报未写明则填空字符串，绝对禁止猜测或编造日期。',
    ].join('\n');

    const endpoint = `${config.base_url.replace(/\/+$/, '')}/chat/completions`;
    const apiRes = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${config.api_key}`,
      },
      body: JSON.stringify({
        model: config.model,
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
      }),
      signal: AbortSignal.timeout(45000),
    });

    if (!apiRes.ok) {
      console.warn(`[poster-vision] 视觉 API 返回 ${apiRes.status}`);
      return null;
    }

    const json = (await apiRes.json()) as {
      choices?: Array<{ message?: { content?: string } }>;
    };
    const content = json.choices?.[0]?.message?.content || '';
    const parsed = extractJsonObject(content);
    if (!parsed) return null;

    const conf = String(parsed.parse_confidence || 'medium');
    return {
      event_time: String(parsed.event_time || '').trim(),
      location: String(parsed.location || '').trim(),
      meeting_id: String(parsed.meeting_id || '').replace(/[^\d\-]/g, '').trim(),
      speaker: String(parsed.speaker || '').trim(),
      parse_confidence: conf === 'high' || conf === 'low' ? conf : 'medium',
      parsed_at: new Date().toISOString(),
    };
  } catch (err) {
    console.warn(`[poster-vision] 海报解析异常（已降级）: ${(err as Error).message}`);
    return null;
  }
}
