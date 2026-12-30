import exifr from 'exifr';
import JSZip from 'jszip';
import { existsSync, readFileSync, unlinkSync, writeFileSync } from 'node:fs';
import { isAbsolute, join, relative, resolve } from 'node:path';
import { parseIsoDate } from '../shared/academicYearRule';
import type {
  AcademicYearGoal,
  LectureCheckin,
  ProcessedPhotoResult,
  VerifyStatus,
} from '../shared/types';
import { DesktopStore } from './store';

export const AHASH_DUPLICATE_THRESHOLD = 6;
export const FRESHNESS_WINDOW_HOURS = 24;

export interface ExistingPhotoFingerprint {
  indexInYear: number;
  title: string;
  ahashHex: string;
}

export function computeAhashFromLuma64(luma64: number[]): string {
  if (luma64.length !== 64) throw new Error('Expected 64 grayscale samples');
  const avg = luma64.reduce((a, b) => a + b, 0) / 64;
  let bits = 0n;
  for (let i = 0; i < 64; i++) {
    if (luma64[i] >= avg) {
      bits |= 1n << BigInt(63 - i);
    }
  }
  return bits.toString(16).padStart(16, '0');
}

export function hammingDistance(hexA: string, hexB: string): number {
  if (hexA.length !== 16 || hexB.length !== 16) return 64;
  try {
    let x = BigInt(`0x${hexA}`) ^ BigInt(`0x${hexB}`);
    let count = 0;
    while (x > 0n) {
      count += Number(x & 1n);
      x >>= 1n;
    }
    return count;
  } catch {
    return 64;
  }
}

export function evaluateL1Verification(params: {
  exifTimeMs: number | null;
  eventDateIso: string;
  nowMs: number;
  newAhash: string;
  existingFingerprints: ExistingPhotoFingerprint[];
}): { status: VerifyStatus; note: string; duplicate: ExistingPhotoFingerprint | null } {
  const reasons: string[] = [];
  let duplicate: ExistingPhotoFingerprint | null = null;

  for (const fp of params.existingFingerprints) {
    if (fp.ahashHex.length === 16) {
      const dist = hammingDistance(params.newAhash, fp.ahashHex);
      if (dist <= AHASH_DUPLICATE_THRESHOLD) {
        duplicate = fp;
        reasons.push(`与本学年已有打卡《${fp.title}》照片高度相似（汉明距离 ${dist}）`);
        break;
      }
    }
  }

  if (!params.exifTimeMs || params.exifTimeMs <= 0) {
    reasons.push('未读取到照片拍摄时间（可能经微信或截屏剥离 EXIF）');
  } else {
    const evDate = parseIsoDate(params.eventDateIso);
    const eventNoonMs = evDate
      ? new Date(evDate.getFullYear(), evDate.getMonth(), evDate.getDate(), 12, 0, 0).getTime()
      : null;
    const diffNowHours = Math.abs(params.nowMs - params.exifTimeMs) / 3_600_000;
    const diffEventHours =
      eventNoonMs !== null ? Math.abs(eventNoonMs - params.exifTimeMs) / 3_600_000 : Number.POSITIVE_INFINITY;
    if (diffNowHours > FRESHNESS_WINDOW_HOURS && diffEventHours > FRESHNESS_WINDOW_HOURS + 12) {
      reasons.push('照片拍摄时间与讲座日期偏差超过 24 小时');
    }
  }

  if (reasons.length === 0) {
    return { status: 'VERIFIED', note: '已通过 L1 离线时间与去重核验', duplicate: null };
  }
  return { status: 'PENDING_REVIEW', note: reasons.join('；'), duplicate };
}

export function sanitizeFileName(raw: string, maxLen = 28): string {
  const cleaned = (raw || '')
    .replace(/[\\/:*?"<>|\r\n\t]/g, '_')
    .replace(/\s+/g, '_')
    .replace(/^[_.\s]+|[_.\s]+$/g, '');
  return cleaned.slice(0, maxLen) || '学术讲座';
}

export async function processAndSaveCheckinPhoto(params: {
  store: DesktopStore;
  sourceBuffer: Buffer;
  eventDateIso: string;
  existingFingerprints: ExistingPhotoFingerprint[];
}): Promise<ProcessedPhotoResult> {
  // 1. 压缩前读取原始 EXIF 拍摄时间
  let exifTimeMs: number | null = null;
  try {
    const exif = (await exifr.parse(params.sourceBuffer, ['DateTimeOriginal', 'CreateDate', 'ModifyDate'])) as
      | Record<string, unknown>
      | undefined;
    const dt = exif?.DateTimeOriginal ?? exif?.CreateDate ?? exif?.ModifyDate;
    if (dt instanceof Date && !Number.isNaN(dt.getTime())) {
      exifTimeMs = dt.getTime();
    }
  } catch {
    exifTimeMs = null;
  }

  // 2. 用 Electron nativeImage 缩放保存 + 计算 8x8 aHash（零原生编译依赖）
  // eslint-disable-next-line @typescript-eslint/no-require-imports
  const { nativeImage } = require('electron') as typeof import('electron');
  let img = nativeImage.createFromBuffer(params.sourceBuffer);
  if (img.isEmpty()) throw new Error('无法解码所选图片，请换一张 JPG/PNG/WebP 照片');

  const { width, height } = img.getSize();
  const maxSide = 1600;
  if (width > maxSide || height > maxSide) {
    img =
      width >= height
        ? img.resize({ width: maxSide, quality: 'good' })
        : img.resize({ height: maxSide, quality: 'good' });
  }

  // 8x8 BGRA bitmap -> luma64 -> aHash
  const small = img.resize({ width: 8, height: 8, quality: 'good' });
  const bgra = small.toBitmap();
  const luma64: number[] = [];
  for (let i = 0; i < 64; i++) {
    const off = i * 4;
    const b = bgra[off] ?? 0;
    const g = bgra[off + 1] ?? 0;
    const r = bgra[off + 2] ?? 0;
    luma64.push(Math.round(0.299 * r + 0.587 * g + 0.114 * b));
  }
  const ahashHex = computeAhashFromLuma64(luma64);

  const jpgBytes = img.toJPEG(82);
  const outFile = join(params.store.photosDir, `checkin_${Date.now()}_${Math.floor(Math.random() * 1000)}.jpg`);
  writeFileSync(outFile, jpgBytes);

  const thumb = width > 720 ? img.resize({ width: 720, quality: 'good' }) : img;
  const previewDataUrl = `data:image/jpeg;base64,${thumb.toJPEG(76).toString('base64')}`;

  const { status, note, duplicate } = evaluateL1Verification({
    exifTimeMs,
    eventDateIso: params.eventDateIso,
    nowMs: Date.now(),
    newAhash: ahashHex,
    existingFingerprints: params.existingFingerprints,
  });

  return {
    savedPath: outFile,
    previewDataUrl,
    ahashHex,
    exifTimeMs,
    verifyStatus: status,
    verifyNote: note,
    similarCheckinIndex: duplicate?.indexInYear ?? null,
    similarCheckinTitle: duplicate?.title ?? null,
  };
}

function csvEscape(v: string): string {
  const safe = /^[=+\-@\t\r]/.test(v) ? `'${v}` : v;
  if (/[",\r\n]/.test(safe)) return `"${safe.replace(/"/g, '""')}"`;
  return safe;
}

function htmlEscape(v: string): string {
  return v
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/**
 * 导出与 Android 端 100% 互通的学年听讲证明材料包 ZIP：
 * - summary.csv (UTF-8 BOM)
 * - report.html (自包含可打印 PDF)
 * - photos/01_<标题>.jpg
 * - backup.json (schemaVersion 1，可直接导入安卓端或 Windows 端恢复！)
 */
export async function exportAcademicYearZip(params: {
  store: DesktopStore;
  yearCode: string;
  goal: AcademicYearGoal;
  checkins: LectureCheckin[];
  destPath?: string;
}): Promise<{ zipPath: string; checkinCount: number; photoCount: number }> {
  const zip = new JSZip();
  const csvLines = ['\uFEFF序号,学年,讲座日期,讲座题目,主讲人,地点,核验状态,核验说明,听讲心得,对应照片文件'];
  const htmlCards: string[] = [];
  const backupRecords: Array<Record<string, unknown>> = [];
  let photoCount = 0;

  params.checkins.forEach((item, idx) => {
    const seq = String(idx + 1).padStart(2, '0');
    const safeTitle = sanitizeFileName(item.title);
    const jpgEntryName = `photos/${seq}_${safeTitle}.jpg`;
    let hasPhoto = false;
    let photoBase64 = '';

    const isSafePhoto = (() => {
      if (!item.photoPath || !existsSync(item.photoPath)) return false;
      const rel = relative(resolve(params.store.photosDir), resolve(item.photoPath));
      return Boolean(rel) && !rel.startsWith('..') && !isAbsolute(rel);
    })();
    if (isSafePhoto) {
      try {
        const bytes = readFileSync(item.photoPath);
        zip.file(jpgEntryName, bytes);
        photoBase64 = bytes.toString('base64');
        hasPhoto = true;
        photoCount++;
      } catch {
        // skip unreadable photo
      }
    }

    const statusLabel = item.verifyStatus === 'VERIFIED' ? '已核验' : '待复核';
    csvLines.push(
      [
        seq,
        item.yearCode,
        item.eventDate,
        item.title,
        item.speaker,
        item.location,
        statusLabel,
        item.verifyNote,
        item.reflectionNote,
        hasPhoto ? jpgEntryName : '',
      ]
        .map(csvEscape)
        .join(',')
    );

    const badgeClass = item.verifyStatus === 'VERIFIED' ? 'badge-ok' : 'badge-warn';
    htmlCards.push(`
      <section class="card">
        <div class="card-head">
          <span class="seq">第 ${seq} 次</span>
          <span class="badge ${badgeClass}">${statusLabel}</span>
          <span class="date">${htmlEscape(item.eventDate)}</span>
        </div>
        <h3>${htmlEscape(item.title)}</h3>
        <p class="meta">主讲人：${htmlEscape(item.speaker || '见现场记录')} &nbsp;|&nbsp; 地点：${htmlEscape(item.location || '湘潭大学法学学部')}</p>
        ${item.reflectionNote ? `<p class="note"><strong>听讲心得：</strong>${htmlEscape(item.reflectionNote)}</p>` : ''}
        ${photoBase64 ? `<div class="photo-wrap"><img src="data:image/jpeg;base64,${photoBase64}" alt="现场留影" /></div>` : '<p class="missing">（无现场照片）</p>'}
      </section>`);

    backupRecords.push({
      yearCode: item.yearCode,
      lectureId: item.lectureId,
      title: item.title,
      speaker: item.speaker,
      eventDate: item.eventDate,
      location: item.location,
      zipPhotoEntry: hasPhoto ? jpgEntryName : '',
      photoAhash: item.photoAhash,
      exifTime: item.exifTime,
      verifyStatus: item.verifyStatus,
      verifyNote: item.verifyNote,
      reflectionNote: item.reflectionNote,
      createdAt: item.createdAt,
    });
  });

  const exportTime = new Date().toLocaleString('zh-CN', { hour12: false });
  zip.file('summary.csv', csvLines.join('\r\n'));
  zip.file(
    'report.html',
    `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"/><title>湘潭大学法学学部 ${htmlEscape(params.yearCode)} 学年学术讲座听讲证明</title>
    <style>
      body{font-family:"Microsoft YaHei",system-ui,sans-serif;max-width:860px;margin:24px auto;padding:0 18px;color:#111318;background:#f4f5f8}
      header{background:#fff;border-radius:18px;padding:22px 26px;margin-bottom:18px;box-shadow:0 4px 18px rgba(0,0,0,.05)}
      h1{margin:0 0 8px;font-size:22px} .sub{color:#6b7280;font-size:13px;margin:0}
      .card{background:#fff;border-radius:16px;padding:18px 22px;margin-bottom:14px;page-break-inside:avoid;box-shadow:0 2px 10px rgba(0,0,0,.04)}
      .card-head{display:flex;align-items:center;gap:10px;margin-bottom:8px;font-size:12px}
      .seq{font-weight:700;color:#007aff} .date{margin-left:auto;color:#6b7280}
      .badge{padding:2px 9px;border-radius:99px;font-weight:600}
      .badge-ok{background:#e9f8ef;color:#126b31} .badge-warn{background:#fff4e3;color:#b45309}
      h3{margin:0 0 6px;font-size:16px} .meta,.note{font-size:13px;color:#4b5563;margin:4px 0}
      .photo-wrap{margin-top:10px} .photo-wrap img{max-width:100%;max-height:360px;border-radius:12px;object-fit:contain}
      @media print{body{background:#fff} .card,header{box-shadow:none;border:1px solid #e5e7eb}}
    </style></head><body>
    <header><h1>湘潭大学法学学部 · ${htmlEscape(params.yearCode)} 学年听讲证明</h1>
    <p class="sub">统计周期：${htmlEscape(params.goal.startDate)} 至 ${htmlEscape(params.goal.endDate)} · 完成 ${params.checkins.length} / ${params.goal.targetCount} 场 · 导出时间：${htmlEscape(exportTime)}</p></header>
    ${htmlCards.join('\n')}</body></html>`
  );
  zip.file(
    'backup.json',
    JSON.stringify(
      {
        schemaVersion: 1,
        app: 'xtu-law-assistant',
        exportedAt: exportTime,
        goal: params.goal,
        checkins: backupRecords,
      },
      null,
      2
    )
  );

  const zipPath = params.destPath || join(params.store.exportsDir, `XTU_Law_Lectures_${params.yearCode}.zip`);
  const zipBuf = await zip.generateAsync({ type: 'nodebuffer', compression: 'DEFLATE' });
  writeFileSync(zipPath, zipBuf);
  return { zipPath, checkinCount: params.checkins.length, photoCount };
}

/**
 * 从 Android 或 Windows 导出的 ZIP 材料包一键恢复打卡记录与照片（含路径穿越防护与单文件 20MB 防 OOM 上限）
 */
export async function restoreFromBackupZip(
  store: DesktopStore,
  zipFilePath: string
): Promise<{ importedGoals: number; importedCheckins: number; restoredPhotos: number }> {
  const buf = readFileSync(zipFilePath);
  const zip = await JSZip.loadAsync(buf);
  const backupEntry = zip.file('backup.json');
  if (!backupEntry) throw new Error('所选 ZIP 中未找到 backup.json，无法恢复');

  const root = JSON.parse(await backupEntry.async('string')) as {
    goal?: AcademicYearGoal;
    checkins?: Array<Record<string, unknown>>;
  };

  let importedGoals = 0;
  if (root.goal?.yearCode) {
    store.updateYearGoalTarget(root.goal.yearCode, Number(root.goal.targetCount || 8));
    importedGoals = 1;
  }

  const existingKeys = new Set(store.getCheckins().map((c) => `${c.yearCode}|${c.eventDate}|${c.title}`));
  const arr = Array.isArray(root.checkins) ? root.checkins : [];
  let importedCheckins = 0;
  let restoredPhotos = 0;
  const MAX_ENTRY_BYTES = 20 * 1024 * 1024;
  const MAX_TOTAL_BYTES = 80 * 1024 * 1024;
  const MAX_PHOTOS = 100;
  let totalPhotoBytes = 0;

  for (let i = 0; i < arr.length; i++) {
    const o = arr[i];
    const yearCode = String(o.yearCode ?? '').trim();
    const eventDate = String(o.eventDate ?? '').trim();
    const title = String(o.title ?? '').trim();
    if (!yearCode || !title) continue;

    const dedupKey = `${yearCode}|${eventDate}|${title}`;
    if (existingKeys.has(dedupKey)) continue;
    existingKeys.add(dedupKey);

    let savedPath = '';
    const entryName = String(o.zipPhotoEntry ?? '').trim();
    if (
      entryName &&
      entryName.startsWith('photos/') &&
      !entryName.includes('..') &&
      !entryName.includes('\\') &&
      !entryName.startsWith('photos//') &&
      restoredPhotos < MAX_PHOTOS
    ) {
      const f = zip.file(entryName);
      if (f && !f.dir) {
        const photoBuf = await f.async('nodebuffer');
        if (
          photoBuf.length > 0 &&
          photoBuf.length <= MAX_ENTRY_BYTES &&
          totalPhotoBytes + photoBuf.length <= MAX_TOTAL_BYTES
        ) {
          totalPhotoBytes += photoBuf.length;
          savedPath = join(store.photosDir, `restored_${Date.now()}_${i}.jpg`);
          writeFileSync(savedPath, photoBuf);
          restoredPhotos++;
        }
      }
    }

    store.insertCheckin({
      yearCode,
      lectureId: o.lectureId ? String(o.lectureId) : null,
      title,
      speaker: String(o.speaker ?? ''),
      eventDate,
      location: String(o.location ?? ''),
      photoPath: savedPath,
      photoAhash: String(o.photoAhash ?? ''),
      exifTime: typeof o.exifTime === 'number' ? o.exifTime : null,
      verifyStatus: o.verifyStatus === 'VERIFIED' ? 'VERIFIED' : 'PENDING_REVIEW',
      verifyNote: String(o.verifyNote ?? ''),
      reflectionNote: String(o.reflectionNote ?? ''),
      createdAt: typeof o.createdAt === 'number' ? o.createdAt : Date.now(),
    });
    importedCheckins++;
  }

  return { importedGoals, importedCheckins, restoredPhotos };
}

export function safeDeleteFile(filePath: string): void {
  if (!filePath) return;
  try {
    if (existsSync(filePath)) unlinkSync(filePath);
  } catch {
    // ignore
  }
}
