import type { AppSettings, ClipboardKeyCandidate, SharedApiConfig } from './types';

export const SHARE_CODE_PREFIX = 'XTULAW_CFG_V1:';

const CODE_REGEX = /XTULAW_CFG_V1:([A-Za-z0-9_-]{8,})/;
const ZHIPU_KEY_REGEX = /^[0-9a-fA-F]{24,48}\.[A-Za-z0-9]{10,32}$/;
const OPENAI_KEY_REGEX = /^sk-[A-Za-z0-9._-]{16,160}$/i;
const HEX_KEY_REGEX = /^[0-9a-fA-F]{28,64}$/;

export function sanitizeApiKey(raw: string): string {
  let s = (raw || '').trim();
  s = s.replace(/^(?:(?:API[_\s-]?KEY|TENCENTCLOUD_WSA_APIKEY|PKULAW_MCP_AUTHORIZATION)\s*[:=：]\s*)/i, '');
  s = s.replace(/^["'`“”‘’\s]+|["'`“”‘’\s]+$/g, '');
  s = s.replace(/^(?:Authorization\s*[:：]\s*)/i, '');
  s = s.replace(/^(?:Bearer\s+)/i, '');
  s = s.replace(/^["'`“”‘’\s]+|["'`“”‘’\s]+$/g, '');
  s = s.replace(/\s+/g, '');
  return s;
}

function toBase64Url(utf8: string): string {
  if (typeof Buffer !== 'undefined') {
    return Buffer.from(utf8, 'utf8')
      .toString('base64')
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/g, '');
  }
  const bytes = new TextEncoder().encode(utf8);
  let bin = '';
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

function fromBase64Url(b64url: string): string {
  const padded = b64url.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (b64url.length % 4)) % 4);
  if (typeof Buffer !== 'undefined') {
    return Buffer.from(padded, 'base64').toString('utf8');
  }
  const bin = atob(padded);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

export function summarizeSharedConfig(cfg: SharedApiConfig): string {
  const parts: string[] = [];
  if (cfg.yuanbaoApiKey) parts.push('元宝搜索');
  if (cfg.byokApiKey) parts.push('AI 识图与解析');
  if (cfg.pkulawApiKey) parts.push('北大法宝论文');
  return parts.join(' + ');
}

/**
 * 与 Android 端 ApiConfigShareCodec.kt 100% 互通的口令编码格式 `XTULAW_CFG_V1:<base64url>`
 */
export function encodeShareCode(
  settings: Pick<
    AppSettings,
    'yuanbaoApiKey' | 'yuanbaoApiUrl' | 'byokApiKey' | 'byokBaseUrl' | 'byokTextModel' | 'byokVisionModel'
  > & { pkulawApiKey?: string }
): string {
  const yk = sanitizeApiKey(settings.yuanbaoApiKey);
  const ak = sanitizeApiKey(settings.byokApiKey);
  const pk = sanitizeApiKey(settings.pkulawApiKey || '');
  if (!yk && !ak && !pk) {
    throw new Error('请至少先配置一个密钥后再导出分享口令');
  }
  const obj: Record<string, string> = {};
  if (yk) {
    obj.yk = yk;
    if (settings.yuanbaoApiUrl.trim()) obj.yu = settings.yuanbaoApiUrl.trim();
  }
  if (ak) {
    obj.ak = ak;
    if (settings.byokBaseUrl.trim()) obj.au = settings.byokBaseUrl.trim();
    if (settings.byokTextModel.trim()) obj.tm = settings.byokTextModel.trim();
    obj.vm = settings.byokVisionModel.trim();
  }
  if (pk) {
    obj.pk = pk;
  }
  return `${SHARE_CODE_PREFIX}${toBase64Url(JSON.stringify(obj))}`;
}

export function encodeShareMessage(
  settings: Pick<
    AppSettings,
    'yuanbaoApiKey' | 'yuanbaoApiUrl' | 'byokApiKey' | 'byokBaseUrl' | 'byokTextModel' | 'byokVisionModel'
  > & { pkulawApiKey?: string }
): string {
  const code = encodeShareCode(settings);
  return [
    '【湘大法学助手·一键配置口令】',
    '复制本条消息后，打开「湘大法学助手（安卓 / Windows）→ 设置 → 搜索与 AI 增强配置」即可一键导入：',
    code,
  ].join('\n');
}

export function decodeShareCode(raw: string): SharedApiConfig | null {
  const m = raw.match(CODE_REGEX);
  if (!m) return null;
  try {
    const parsed = JSON.parse(fromBase64Url(m[1])) as Record<string, unknown>;
    const yk = sanitizeApiKey(String(parsed.yk ?? ''));
    const ak = sanitizeApiKey(String(parsed.ak ?? ''));
    const pk = sanitizeApiKey(String(parsed.pk ?? ''));
    if (!yk && !ak && !pk) return null;
    return {
      yuanbaoApiKey: yk,
      yuanbaoApiUrl: String(parsed.yu ?? '').trim(),
      byokApiKey: ak,
      byokBaseUrl: String(parsed.au ?? '').trim(),
      byokTextModel: String(parsed.tm ?? '').trim(),
      byokVisionModel: String(parsed.vm ?? '').trim(),
      pkulawApiKey: pk,
    };
  } catch {
    return null;
  }
}

export function detectClipboardCandidate(
  rawClipboard: string,
  currentSettings: Pick<AppSettings, 'yuanbaoApiKey' | 'byokApiKey'> & { pkulawApiKey?: string }
): ClipboardKeyCandidate | null {
  const trimmed = (rawClipboard || '').trim();
  if (trimmed.length < 16) return null;

  const shared = decodeShareCode(trimmed);
  if (shared) {
    const yuanbaoNew = Boolean(shared.yuanbaoApiKey) && shared.yuanbaoApiKey !== currentSettings.yuanbaoApiKey;
    const byokNew = Boolean(shared.byokApiKey) && shared.byokApiKey !== currentSettings.byokApiKey;
    const pkulawNew = Boolean(shared.pkulawApiKey) && shared.pkulawApiKey !== (currentSettings.pkulawApiKey || '');
    if (yuanbaoNew || byokNew || pkulawNew) {
      return { kind: 'shareCode', config: shared, summary: summarizeSharedConfig(shared) };
    }
    return null;
  }

  if (trimmed.length > 220 || trimmed.includes('\n') || /^https?:\/\//i.test(trimmed)) {
    return null;
  }
  const clean = sanitizeApiKey(trimmed);
  if (clean.length < 20) return null;

  if (ZHIPU_KEY_REGEX.test(clean)) {
    return clean === currentSettings.byokApiKey ? null : { kind: 'zhipuKey', key: clean };
  }
  if (OPENAI_KEY_REGEX.test(clean)) {
    if (clean === currentSettings.byokApiKey || clean === currentSettings.yuanbaoApiKey) return null;
    return { kind: 'openAiStyleKey', key: clean };
  }
  if (HEX_KEY_REGEX.test(clean)) {
    return clean === currentSettings.yuanbaoApiKey ? null : { kind: 'yuanbaoHexKey', key: clean };
  }
  return null;
}
