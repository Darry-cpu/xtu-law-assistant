export interface AcademicYearInfo {
  yearCode: string; // e.g. "2026-2027"
  startIso: string; // "2026-09-01"
  endIso: string; // "2027-06-30"
  isSummerBreak: boolean;
}

function pad2(n: number): string {
  return String(n).padStart(2, '0');
}

export function formatIsoDate(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

export function parseIsoDate(iso: string): Date | null {
  const m = iso.trim().match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (!m) return null;
  const y = Number(m[1]);
  const mo = Number(m[2]);
  const d = Number(m[3]);
  const dt = new Date(y, mo - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) return null;
  return dt;
}

export function daysBetweenIso(fromIso: string, toIso: string): number {
  const a = parseIsoDate(fromIso);
  const b = parseIsoDate(toIso);
  if (!a || !b) return 0;
  const utcA = Date.UTC(a.getFullYear(), a.getMonth(), a.getDate());
  const utcB = Date.UTC(b.getFullYear(), b.getMonth(), b.getDate());
  return Math.round((utcB - utcA) / 86_400_000);
}

export function buildYearInfo(startYear: number, isSummerBreak = false): AcademicYearInfo {
  return {
    yearCode: `${startYear}-${startYear + 1}`,
    startIso: `${startYear}-09-01`,
    endIso: `${startYear + 1}-06-30`,
    isSummerBreak,
  };
}

export function defaultYearForDate(date: Date = new Date()): AcademicYearInfo {
  const y = date.getFullYear();
  const m = date.getMonth() + 1;
  if (m >= 9) return buildYearInfo(y, false);
  if (m >= 1 && m <= 6) return buildYearInfo(y - 1, false);
  return buildYearInfo(y - 1, true);
}

export function yearCodeForEventDate(eventDateIso: string, fallback: Date = new Date()): string {
  const parsed = parseIsoDate(eventDateIso) ?? fallback;
  return defaultYearForDate(parsed).yearCode;
}

export function parseYearCode(yearCode: string): AcademicYearInfo {
  const startYear = Number.parseInt(yearCode.split('-')[0], 10);
  if (!Number.isFinite(startYear)) {
    return buildYearInfo(defaultYearForDate().startIso.slice(0, 4) as unknown as number);
  }
  return buildYearInfo(startYear, false);
}

export function availableYearCodes(today: Date = new Date(), existingCodes: string[] = []): string[] {
  const curStart = Number.parseInt(defaultYearForDate(today).yearCode.split('-')[0], 10);
  const set = new Set<string>([
    `${curStart + 1}-${curStart + 2}`,
    `${curStart}-${curStart + 1}`,
    `${curStart - 1}-${curStart}`,
    `${curStart - 2}-${curStart - 1}`,
  ]);
  for (const c of existingCodes) {
    if (/^\d{4}-\d{4}$/.test(c)) set.add(c);
  }
  return [...set].sort().reverse();
}

export function daysRemainingInYear(yearCode: string, today: Date = new Date()): number {
  const info = parseYearCode(yearCode);
  return Math.max(0, daysBetweenIso(formatIsoDate(today), info.endIso));
}

export function pacingAdvice(
  completed: number,
  target: number,
  yearCode: string,
  today: Date = new Date()
): string {
  if (completed >= target) {
    return `本学年 ${target} 次讲座任务已达标，可随时一键导出听讲证明材料包。`;
  }
  const info = parseYearCode(yearCode);
  const remaining = Math.max(0, target - completed);
  const todayIso = formatIsoDate(today);
  const daysLeft = daysBetweenIso(todayIso, info.endIso);
  if (todayIso > info.endIso) {
    return `本学年周期已于 ${info.endIso} 结束，尚差 ${remaining} 次，可检查是否有遗漏讲座需补录。`;
  }
  if (todayIso < info.startIso) {
    return `新学年将于 ${info.startIso} 开始，目标 ${target} 次。`;
  }
  if (daysLeft <= 30) {
    return `距 6 月 30 日仅剩 ${daysLeft} 天，还差 ${remaining} 次，建议优先关注近期韶风讲坛。`;
  }
  const monthsLeft = Math.max(1, Math.floor((daysLeft + 29) / 30));
  const perMonth = Math.max(1, Math.floor((remaining + monthsLeft - 1) / monthsLeft));
  return `距本学年截止还有 ${daysLeft} 天，还差 ${remaining} 次，建议每月听 ${perMonth}–${perMonth + 1} 场。`;
}
