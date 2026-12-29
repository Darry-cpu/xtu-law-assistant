import { daysBetweenIso, formatIsoDate, parseIsoDate } from './academicYearRule';

export type LectureLiveStatus = 'ONGOING' | 'UPCOMING' | 'UNKNOWN_TIME' | 'ENDED';

export const LECTURE_STATUS_META: Record<LectureLiveStatus, { label: string; sortRank: number }> = {
  ONGOING: { label: '进行中', sortRank: 0 },
  UPCOMING: { label: '即将开始', sortRank: 1 },
  UNKNOWN_TIME: { label: '时间见海报', sortRank: 2 },
  ENDED: { label: '已结束', sortRank: 3 },
};

export function parseEventDateTime(eventTime: string): Date | null {
  const clean = eventTime.trim();
  if (!clean) return null;
  const full = clean.match(/^(\d{4})-(\d{2})-(\d{2})\s+(\d{2}):(\d{2})/);
  if (full) {
    const dt = new Date(
      Number(full[1]),
      Number(full[2]) - 1,
      Number(full[3]),
      Number(full[4]),
      Number(full[5])
    );
    return Number.isNaN(dt.getTime()) ? null : dt;
  }
  const dateOnly = parseIsoDate(clean.slice(0, 10));
  if (dateOnly) {
    dateOnly.setHours(19, 0, 0, 0);
    return dateOnly;
  }
  return null;
}

export function resolveLectureStatus(
  eventTime: string,
  publishDate: string,
  isReview: boolean,
  now: Date = new Date()
): LectureLiveStatus {
  if (isReview) return 'ENDED';
  const start = parseEventDateTime(eventTime);
  if (start) {
    const endMs = start.getTime() + 2 * 3600_000;
    const nowMs = now.getTime();
    if (nowMs < start.getTime()) return 'UPCOMING';
    if (nowMs <= endMs) return 'ONGOING';
    return 'ENDED';
  }
  if (parseIsoDate(publishDate)) {
    const daysSincePub = daysBetweenIso(publishDate.slice(0, 10), formatIsoDate(now));
    if (daysSincePub <= 7) return 'UNKNOWN_TIME';
  }
  return 'ENDED';
}

export function lectureCountdownText(
  eventTime: string,
  status: LectureLiveStatus,
  now: Date = new Date()
): string {
  const start = parseEventDateTime(eventTime);
  if (status === 'ONGOING') return '正在开讲';
  if (status === 'UPCOMING') {
    if (!start) return '即将开始';
    const hours = Math.floor((start.getTime() - now.getTime()) / 3600_000);
    if (hours < 1) return '不足 1 小时开讲';
    if (hours < 24) return `${hours} 小时后开讲`;
    return `${Math.floor(hours / 24)} 天后开讲`;
  }
  if (status === 'UNKNOWN_TIME') return '时间见海报';
  return '可补打卡';
}

export function daysUntilDeadline(deadlineIso: string | null | undefined, today: Date = new Date()): number | null {
  if (!deadlineIso || !deadlineIso.trim()) return null;
  if (!parseIsoDate(deadlineIso)) return null;
  return daysBetweenIso(formatIsoDate(today), deadlineIso.slice(0, 10));
}
