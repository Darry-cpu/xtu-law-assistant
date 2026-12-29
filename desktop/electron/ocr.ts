import { execFile } from 'node:child_process';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { parseIsoDate } from '../shared/academicYearRule';
import type { PosterAiExtract } from '../shared/types';

const execFileAsync = promisify(execFile);

/**
 * Windows 10/11 原生离线中文 OCR 引擎（基于系统内置 WinRT `Windows.Media.Ocr.OcrEngine`）：
 * - 零额外模型下载、零联网、零 API Key、本地 0.2~0.5 秒出字；
 * - 针对超长微信征文截图支持分片识别（由调用方或传入 buffer 自动切块），避免超高图缩放压糊文字；
 * - 同步提供与 Android 端 `OnDeviceOcrEngine.kt` 完全一致的湘大法学海报时间/地点/腾讯会议号抽取器。
 */
const WINRT_OCR_PS_SCRIPT = `
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$ImgPath = $env:XTU_OCR_IMG_PATH
if ([string]::IsNullOrWhiteSpace($ImgPath) -or -not (Test-Path -LiteralPath $ImgPath)) {
  throw "OCR image path missing: $ImgPath"
}
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation\`1' })[0]
function Await($WinRtTask, $ResultType) {
  $asTask = $asTaskGeneric.MakeGenericMethod($ResultType)
  $netTask = $asTask.Invoke($null, @($WinRtTask))
  $netTask.Wait(-1) | Out-Null
  $netTask.Result
}
[Windows.Storage.StorageFile, Windows.Storage, ContentType=WindowsRuntime] | Out-Null
[Windows.Graphics.Imaging.BitmapDecoder, Windows.Graphics.Imaging, ContentType=WindowsRuntime] | Out-Null
[Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType=WindowsRuntime] | Out-Null
[Windows.Globalization.Language, Windows.Globalization, ContentType=WindowsRuntime] | Out-Null

$file = Await ([Windows.Storage.StorageFile]::GetFileFromPathAsync($ImgPath)) ([Windows.Storage.StorageFile])
$stream = Await ($file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
$decoder = Await ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
$bitmap = Await ($decoder.GetSoftwareBitmapAsync()) ([Windows.Graphics.Imaging.SoftwareBitmap])
try {
  $engine = $null
  $zhLang = New-Object Windows.Globalization.Language('zh-Hans-CN')
  if ([Windows.Media.Ocr.OcrEngine]::IsLanguageSupported($zhLang)) {
    $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage($zhLang)
  }
  if ($null -eq $engine) {
    $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages()
  }
  if ($null -eq $engine) {
    throw 'Windows 未安装中文 OCR 语言包，请在系统设置添加简体中文语言包或在 App 内配置免费智谱 AI 识图'
  }

  $ocrResult = Await ($engine.RecognizeAsync($bitmap)) ([Windows.Media.Ocr.OcrResult])
  $lines = foreach ($line in $ocrResult.Lines) { $line.Text }
  $lines -join "\`n"
} finally {
  if ($bitmap) { $bitmap.Dispose() }
  if ($stream) { $stream.Dispose() }
}
`;

const WINRT_OCR_ENCODED_CMD = Buffer.from(WINRT_OCR_PS_SCRIPT, 'utf16le').toString('base64');

/**
 * WinRT 中文 OCR 默认会在每个汉字、数字、中文标点间插入半角空格（如 "2 0 2 6 年 1 2 月 2 7 日"）。
 * 该函数在保留英文单词间空格的前提下，收敛所有 CJK 与数字/标点间的伪空格。
 */
export function normalizeWinRtChineseOcrText(raw: string): string {
  const cjkOrPunct = '[\u4e00-\u9fa5\u3000-\u303f\uff00-\uffef]';
  const reCjkCjk = new RegExp(`(${cjkOrPunct})[ \\t]+(${cjkOrPunct})`, 'g');
  const reCjkDigit = new RegExp(`(${cjkOrPunct})[ \\t]+(\\d)`, 'g');
  const reDigitCjk = new RegExp(`(\\d)[ \\t]+(${cjkOrPunct})`, 'g');
  const reDigitDigit = /(\d)[ \t]+(\d)/g;
  const reTimeColon = /(\d)[ \t]*([:：\-/.])[ \t]*(\d)/g;

  return raw
    .replace(/\r\n/g, '\n')
    .split('\n')
    .map((line) => {
      let s = line.trim();
      if (!s) return '';
      // 连续迭代 3 次以彻底合并连续单字空格（如 "法 学 楼 主 楼 2 0 2"）
      for (let i = 0; i < 3; i++) {
        s = s
          .replace(reCjkCjk, '$1$2')
          .replace(reCjkDigit, '$1$2')
          .replace(reDigitCjk, '$1$2')
          .replace(reDigitDigit, '$1$2')
          .replace(reTimeColon, '$1$2$3');
      }
      s = s.replace(/\s*([:：，。；、（）【】《》])\s*/g, '$1');
      return s.trim();
    })
    .filter(Boolean)
    .join('\n');
}

export async function recognizeImageFileWithWindowsOcr(imageFilePath: string): Promise<string> {
  const { stdout } = await execFileAsync(
    'powershell.exe',
    ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', WINRT_OCR_ENCODED_CMD],
    {
      timeout: 30_000,
      maxBuffer: 4 * 1024 * 1024,
      windowsHide: true,
      env: { ...process.env, XTU_OCR_IMG_PATH: imageFilePath },
    }
  );
  return normalizeWinRtChineseOcrText(stdout);
}

export async function recognizeImageBufferWithWindowsOcr(
  imageBuffer: Buffer,
  ext: '.png' | '.jpg' = '.png'
): Promise<string> {
  const dir = mkdtempSync(join(tmpdir(), 'xtu-ocr-'));
  try {
    // 尝试用 Electron nativeImage 对超高微信长图做重叠分片，避免 WinRT OCR 单图尺寸超限或模糊
    let tilePaths: string[] = [];
    try {
      // eslint-disable-next-line @typescript-eslint/no-require-imports
      const { nativeImage } = require('electron') as typeof import('electron');
      const img = nativeImage.createFromBuffer(imageBuffer);
      const { width, height } = img.getSize();
      if (width > 0 && height > 2600) {
        const tileH = 2100;
        const overlap = 160;
        const step = tileH - overlap;
        let y = 0;
        let idx = 0;
        while (y < height && idx < 6) {
          const sliceH = Math.min(tileH, height - y);
          if (sliceH < 40) break;
          const cropped = img.crop({ x: 0, y, width, height: sliceH });
          const p = join(dir, `tile_${idx}.png`);
          writeFileSync(p, cropped.toPNG());
          tilePaths.push(p);
          if (y + sliceH >= height) break;
          y += step;
          idx++;
        }
      }
    } catch {
      tilePaths = [];
    }

    if (tilePaths.length === 0) {
      const singlePath = join(dir, `input${ext}`);
      writeFileSync(singlePath, imageBuffer);
      tilePaths = [singlePath];
    }

    const dedupLines = new Set<string>();
    for (const p of tilePaths) {
      const text = await recognizeImageFileWithWindowsOcr(p);
      for (const rawLine of text.split('\n')) {
        // WinRT 中文 OCR 有时会在中文字符之间插入单个空格，智能收敛中文间多余空格
        const cleaned = rawLine
          .replace(/([\u4e00-\u9fa5])\s+([\u4e00-\u9fa5])/g, '$1$2')
          .replace(/([\u4e00-\u9fa5])\s+([\u4e00-\u9fa5])/g, '$1$2')
          .trim();
        if (cleaned) dedupLines.add(cleaned);
      }
    }
    return [...dedupLines].join('\n');
  } finally {
    try {
      rmSync(dir, { recursive: true, force: true });
    } catch {
      // ignore
    }
  }
}

function pad2(n: number): string {
  return String(n).padStart(2, '0');
}

function formatHourMinute(period: string, hourRaw: string, minRaw: string): string {
  let hour = Number.parseInt(hourRaw, 10);
  if (!Number.isFinite(hour)) return '';
  const min = minRaw === '半' ? 30 : !minRaw ? 0 : Number.parseInt(minRaw, 10);
  if (!Number.isFinite(min) || min < 0 || min > 59) return '';
  if ((period === '下午' || period === '晚上' || period === '晚间' || period === '晚') && hour >= 1 && hour <= 11) {
    hour += 12;
  }
  if (hour < 0 || hour > 23) return '';
  return `${pad2(hour)}:${pad2(min)}`;
}

function extractClockFromTail(tail: string): string {
  const period = tail.match(/(上午|中午|下午|晚上|晚间|晚)/)?.[1] ?? '';
  const hm = tail.match(/(\d{1,2})\s*[:点时]\s*(\d{2}|半)?/);
  if (!hm) return '';
  return formatHourMinute(period, hm[1], hm[2] ?? '');
}

function extractPosterEventTime(text: string, publishDate: string): string {
  const fullMatch = text.match(/(20\d{2})\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})\s*日?/);
  if (fullMatch && fullMatch.index !== undefined) {
    const iso = `${fullMatch[1]}-${pad2(Number(fullMatch[2]))}-${pad2(Number(fullMatch[3]))}`;
    if (parseIsoDate(iso)) {
      const tail = text.slice(fullMatch.index + fullMatch[0].length).split('\n')[0].slice(0, 28);
      const timePart = extractClockFromTail(tail);
      return timePart ? `${iso} ${timePart}` : iso;
    }
  }

  const mdMatch = text.match(/(?<!\d)(\d{1,2})\s*月\s*(\d{1,2})\s*日?/);
  if (mdMatch && mdMatch.index !== undefined) {
    const pub = parseIsoDate(publishDate) ?? new Date();
    const mo = Number(mdMatch[1]);
    const d = Number(mdMatch[2]);
    if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
      let year = pub.getFullYear();
      let candidate = new Date(year, mo - 1, d);
      if (candidate.getMonth() === mo - 1 && candidate.getDate() === d) {
        if ((pub.getTime() - candidate.getTime()) / 86_400_000 > 180) {
          year += 1;
          candidate = new Date(year, mo - 1, d);
        }
        const iso = `${year}-${pad2(mo)}-${pad2(d)}`;
        const tail = text.slice(mdMatch.index + mdMatch[0].length).split('\n')[0].slice(0, 28);
        const timePart = extractClockFromTail(tail);
        return timePart ? `${iso} ${timePart}` : iso;
      }
    }
  }
  return '';
}

function extractPosterLocation(text: string): string {
  const locMatch = text.match(/(?:讲\s*座\s*地\s*点|活\s*动\s*地\s*点|会\s*议\s*地\s*点|地\s*点)\s*:\s*([^\n]{2,42})/);
  const raw = locMatch?.[1]?.trim() ?? '';
  if (raw) {
    const cut = raw
      .split(/\s*(?:主\s*办|主\s*讲|主\s*持|承\s*办|腾\s*讯\s*会\s*议\s*(?:号|ID)?)\s*[:#]/)[0]
      .trim()
      .replace(/[。；;,]+$/, '');
    return cut;
  }
  const xtuRoom = text.match(/(法学楼[^\n，。,；;]{2,20}(?:会议室|报告厅|模拟法庭|教室|\d{3}))/);
  return xtuRoom?.[1]?.trim() ?? '';
}

function extractPosterMeetingId(text: string): string {
  const m = text.match(/(?:腾\s*讯\s*会\s*议|会\s*议\s*号|会\s*议\s*ID)\s*[:#]?\s*([\d\-\s]{8,15})/);
  const digits = (m?.[1] ?? '').replace(/[^\d]/g, '');
  return digits.length >= 8 && digits.length <= 12 ? digits : '';
}

/**
 * 与 Android OnDeviceOcrEngine.kt 完全对齐的海报 OCR 结构化抽取
 */
export function extractLectureScheduleFromOcrText(ocrText: string, publishDate = ''): PosterAiExtract {
  if (!ocrText.trim()) return { eventTime: '', location: '', meetingId: '' };
  const normalized = ocrText
    .replace(/\u00a0/g, ' ')
    .replace(/：/g, ':')
    .replace(/\r+/g, '\n')
    .trim();
  return {
    eventTime: extractPosterEventTime(normalized, publishDate),
    location: extractPosterLocation(normalized),
    meetingId: extractPosterMeetingId(normalized),
  };
}
