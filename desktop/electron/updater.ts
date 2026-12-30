import { createWriteStream, existsSync, mkdirSync, openSync, readSync, closeSync, renameSync, statSync, unlinkSync } from 'node:fs';
import { join } from 'node:path';
import type { AppUpdateInfo, DownloadProgress } from '../shared/types';
import { buildMirrorUrls, bustUrl, httpGetText } from './sync';

const SLOW_SPEED_WARMUP_MS = 4_500;
const SLOW_SPEED_THRESHOLD_BPS = 60 * 1024;
const MIN_VALID_EXE_BYTES = 1024 * 1024;

export function normalizeVersion(raw: string): string {
  return (raw || '').trim().replace(/^[vV]/, '').split(/[-+]/)[0].trim();
}

export function isNewerVersion(remoteRaw: string, currentRaw: string): boolean {
  const rParts = normalizeVersion(remoteRaw).split('.').map((x) => Number.parseInt(x, 10)).filter(Number.isFinite);
  const cParts = normalizeVersion(currentRaw).split('.').map((x) => Number.parseInt(x, 10)).filter(Number.isFinite);
  if (rParts.length === 0) return false;
  const maxLen = Math.max(rParts.length, cParts.length);
  for (let i = 0; i < maxLen; i++) {
    const r = rParts[i] ?? 0;
    const c = cParts[i] ?? 0;
    if (r !== c) return r > c;
  }
  return false;
}

function cleanReleaseNotes(raw: string): string {
  return (raw || '')
    .replace(/\r\n/g, '\n')
    .replace(/^#{1,6}\s*/gm, '')
    .replace(/\*\*([^*]+)\*\*/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
    .slice(0, 800);
}

export function parseWindowsReleaseJson(jsonText: string, currentVersion: string): AppUpdateInfo | null {
  let root: Record<string, unknown>;
  try {
    root = JSON.parse(jsonText) as Record<string, unknown>;
  } catch {
    return null;
  }
  if (root.draft === true) return null;
  const tagName = String(root.tag_name || root.version || '').trim();
  const versionName = normalizeVersion(tagName);
  if (!versionName || !isNewerVersion(versionName, currentVersion)) return null;

  const releasePageUrl = String(root.html_url || '').trim();
  let downloadUrl = String(root.win_download_url || '').trim();
  let assetSize = Number(root.win_size || 0);

  const assets = Array.isArray(root.assets) ? (root.assets as Array<Record<string, unknown>>) : [];
  if (!downloadUrl && assets.length > 0) {
    // 优先匹配 Windows 安装包 (.exe)，优先 setup 其次 portable
    const setupAsset = assets.find((a) => /setup.*\.exe$/i.test(String(a.name || '')));
    const anyExe = assets.find((a) => /\.exe$/i.test(String(a.name || '')));
    const chosen = setupAsset || anyExe;
    if (chosen) {
      downloadUrl = String(chosen.browser_download_url || '').trim();
      assetSize = Number(chosen.size || assetSize);
    }
  }
  if (!downloadUrl) return null;

  return {
    versionName,
    tagName: tagName || `v${versionName}`,
    title: String(root.name || '').trim() || `发现 Windows 新版本 v${versionName}`,
    changelog: cleanReleaseNotes(String(root.body || '')) || '包含功能优化与体验提升，建议更新到最新版本。',
    downloadUrl,
    releasePageUrl,
    assetSizeBytes: assetSize,
    publishedAt: String(root.published_at || '').slice(0, 10),
  };
}

export function buildDownloadCandidates(downloadUrl: string): Array<{ label: string; url: string }> {
  const clean = downloadUrl.trim();
  if (!/^https:\/\//i.test(clean)) return [];
  if (/^https:\/\/github\.com\//i.test(clean)) {
    return [
      { label: '国内高速镜像 1', url: `https://gh-proxy.org/${clean}` },
      { label: '国内高速镜像 2', url: `https://hk.gh-proxy.org/${clean}` },
      { label: '国内高速镜像 3', url: `https://gh-proxy.com/${clean}` },
      { label: '国内高速镜像 4', url: `https://wget.la/${clean}` },
      { label: '国内高速镜像 5', url: `https://ghproxy.net/${clean}` },
      { label: 'GitHub 官方源', url: clean },
    ];
  }
  return [{ label: '高速直连', url: clean }];
}

export function preferredBrowserDownloadUrl(info: AppUpdateInfo): string {
  const raw = info.downloadUrl.trim();
  if (/^https:\/\/github\.com\//i.test(raw)) return `https://gh-proxy.org/${raw}`;
  return raw || info.releasePageUrl;
}

export async function checkForWindowsUpdate(
  repoSlug: string,
  currentVersion: string
): Promise<AppUpdateInfo | null> {
  const cleanSlug = repoSlug.trim().replace(/^https:\/\/github\.com\//i, '').replace(/^\/+|\/+$/g, '');
  if (!cleanSlug.includes('/')) return null;

  try {
    const res = await fetch(`https://api.github.com/repos/${cleanSlug}/releases/latest`, {
      headers: { Accept: 'application/vnd.github+json', 'User-Agent': `XTU-Law-Desktop/${currentVersion}` },
      signal: AbortSignal.timeout(7_000),
    });
    if (res.ok) {
      return parseWindowsReleaseJson(await res.text(), currentVersion);
    }
  } catch {
    // fallback to China mirrors
  }

  for (const url of buildMirrorUrls(cleanSlug, 'data/latest-release.json')) {
    const text = await httpGetText(bustUrl(url), 6_000);
    if (!text) continue;
    const parsed = parseWindowsReleaseJson(text, currentVersion);
    if (parsed) return parsed;
  }
  return null;
}

export function isValidWindowsExeFile(filePath: string, expectedSize = 0): boolean {
  if (!existsSync(filePath)) return false;
  const st = statSync(filePath);
  if (!st.isFile() || st.size < MIN_VALID_EXE_BYTES) return false;
  if (expectedSize > 0 && st.size < expectedSize * 0.9) return false;
  const fd = openSync(filePath, 'r');
  try {
    const header = Buffer.alloc(2);
    const n = readSync(fd, header, 0, 2, 0);
    return n === 2 && header[0] === 0x4d && header[1] === 0x5a; // 'M' 'Z' PE header
  } finally {
    closeSync(fd);
  }
}

export async function downloadWindowsUpdate(params: {
  updatesDir: string;
  info: AppUpdateInfo;
  signal: AbortSignal;
  onProgress: (p: DownloadProgress) => void;
}): Promise<string> {
  mkdirSync(params.updatesDir, { recursive: true });
  const safeVer = params.info.versionName.replace(/[^0-9A-Za-z._-]/g, '_');
  const targetPath = join(params.updatesDir, `xtu-law-win-${safeVer}.exe`);
  if (isValidWindowsExeFile(targetPath, params.info.assetSizeBytes)) {
    const sz = statSync(targetPath).size;
    params.onProgress({ downloadedBytes: sz, totalBytes: sz, sourceLabel: '本地已缓存', speedBytesPerSec: 0, percent: 100 });
    return targetPath;
  }

  const candidates = buildDownloadCandidates(params.info.downloadUrl);
  let lastError = '下载失败，请检查网络或使用浏览器加速下载';

  for (let i = 0; i < candidates.length; i++) {
    if (params.signal.aborted) throw new Error('CANCELLED');
    const { label, url } = candidates[i];
    const hasMore = i < candidates.length - 1;
    const tmpPath = `${targetPath}.${Date.now()}.${i}.part`;
    try {
      if (existsSync(tmpPath)) unlinkSync(tmpPath);
      await streamSingleDownload(url, label, params.info.assetSizeBytes, tmpPath, hasMore, params.signal, params.onProgress);
      if (!isValidWindowsExeFile(tmpPath, params.info.assetSizeBytes)) {
        throw new Error(`${label} 下载的安装包不完整或非有效 Windows 程序`);
      }
      if (existsSync(targetPath)) unlinkSync(targetPath);
      renameSync(tmpPath, targetPath);
      return targetPath;
    } catch (err) {
      if (existsSync(tmpPath)) {
        try { unlinkSync(tmpPath); } catch { /* ignore */ }
      }
      if (params.signal.aborted || (err as Error).message === 'CANCELLED') throw new Error('CANCELLED');
      lastError = `${label}：${(err as Error).message}`;
    }
  }
  throw new Error(lastError);
}

async function streamSingleDownload(
  url: string,
  sourceLabel: string,
  expectedSize: number,
  destPath: string,
  enforceSpeedGuard: boolean,
  externalSignal: AbortSignal,
  onProgress: (p: DownloadProgress) => void
): Promise<void> {
  const controller = new AbortController();
  const onAbort = () => controller.abort();
  externalSignal.addEventListener('abort', onAbort, { once: true });

  const connectTimer = setTimeout(() => controller.abort(), enforceSpeedGuard ? 8_000 : 15_000);
  try {
    const res = await fetch(url, { signal: controller.signal });
    clearTimeout(connectTimer);
    if (!res.ok || !res.body) throw new Error(`HTTP ${res.status}`);
    const headerLen = Number(res.headers.get('content-length') || 0);
    const totalBytes = headerLen > 0 ? headerLen : expectedSize;

    const reader = res.body.getReader();
    const out = createWriteStream(destPath);
    let streamError: Error | null = null;
    out.on('error', (e) => {
      streamError = e;
    });
    let downloaded = 0;
    const startMs = Date.now();
    let lastEmitMs = startMs;
    let windowStartMs = startMs;
    let windowStartBytes = 0;
    let speedBps = 0;

    onProgress({ downloadedBytes: 0, totalBytes, sourceLabel, speedBytesPerSec: 0, percent: totalBytes > 0 ? 0 : -1 });

    try {
      while (true) {
        if (streamError) throw streamError;
        if (externalSignal.aborted) throw new Error('CANCELLED');
        let idleTimer: ReturnType<typeof setTimeout> | null = null;
        const { done, value } = await Promise.race([
          reader.read(),
          new Promise<never>((_resolve, reject) => {
            idleTimer = setTimeout(() => {
              controller.abort();
              reject(new Error('镜像节点响应停滞超时，自动切换下一节点'));
            }, 15_000);
          }),
        ]).finally(() => {
          if (idleTimer) clearTimeout(idleTimer);
        });
        if (done) break;
        if (value) {
          const ok = out.write(Buffer.from(value));
          if (!ok) {
            await new Promise<void>((resolve, reject) => {
              out.once('drain', resolve);
              out.once('error', reject);
            });
          }
          downloaded += value.byteLength;
          const now = Date.now();
          const winMs = now - windowStartMs;
          if (winMs >= 1_000) {
            speedBps = Math.round(((downloaded - windowStartBytes) * 1000) / winMs);
            windowStartMs = now;
            windowStartBytes = downloaded;
            if (enforceSpeedGuard && now - startMs >= SLOW_SPEED_WARMUP_MS) {
              const avg = Math.round((downloaded * 1000) / Math.max(1, now - startMs));
              if (speedBps < SLOW_SPEED_THRESHOLD_BPS && avg < SLOW_SPEED_THRESHOLD_BPS) {
                controller.abort();
                throw new Error('当前镜像节点速率过慢，自动切换下一高速镜像');
              }
            }
          }
          if (now - lastEmitMs >= 120) {
            lastEmitMs = now;
            const percent = totalBytes > 0 ? Math.min(100, Math.round((downloaded / totalBytes) * 100)) : -1;
            onProgress({ downloadedBytes: downloaded, totalBytes, sourceLabel, speedBytesPerSec: speedBps, percent });
          }
        }
      }
      if (streamError) throw streamError;
      await new Promise<void>((resolve, reject) => {
        out.once('error', reject);
        out.end(() => resolve());
      });
    } catch (err) {
      out.destroy();
      throw err;
    }

    if (headerLen > 0 && downloaded < headerLen) {
      throw new Error(`下载中途断开（仅收到 ${downloaded} / ${headerLen} 字节）`);
    }
    const finalTotal = totalBytes > 0 ? totalBytes : downloaded;
    const finalSpeed = Math.round((downloaded * 1000) / Math.max(1, Date.now() - startMs));
    onProgress({ downloadedBytes: downloaded, totalBytes: finalTotal, sourceLabel, speedBytesPerSec: finalSpeed, percent: 100 });
  } finally {
    clearTimeout(connectTimer);
    externalSignal.removeEventListener('abort', onAbort);
  }
}
