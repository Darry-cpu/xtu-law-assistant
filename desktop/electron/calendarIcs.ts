import { shell } from 'electron';
import { writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { parseIsoDate } from '../shared/academicYearRule';
import { parseEventDateTime } from '../shared/lectureStatus';
import type { CachedCfp, CachedLecture } from '../shared/types';
import { sanitizeFileName } from './photoArchive';

function formatIcsLocal(dt: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return (
    `${dt.getFullYear()}${pad(dt.getMonth() + 1)}${pad(dt.getDate())}T` +
    `${pad(dt.getHours())}${pad(dt.getMinutes())}00`
  );
}

function escapeIcs(text: string): string {
  return (text || '')
    .replace(/\\/g, '\\\\')
    .replace(/\r?\n/g, '\\n')
    .replace(/,/g, '\\,')
    .replace(/;/g, '\\;');
}

export async function exportAndOpenLectureCalendar(lecture: CachedLecture): Promise<string> {
  const start = parseEventDateTime(lecture.eventTime) ?? new Date(Date.now() + 2 * 3600_000);
  const end = new Date(start.getTime() + 2 * 3600_000);
  const desc = [
    lecture.series ? `系列：${lecture.series}` : '',
    lecture.speaker ? `主讲人：${lecture.speaker}` : '',
    lecture.meetingId ? `腾讯会议号：${lecture.meetingId}` : '',
    lecture.sourceUrl ? `官网详情：${lecture.sourceUrl}` : '',
  ]
    .filter(Boolean)
    .join('\n');

  const ics = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//XTU Law Assistant//Desktop//ZH',
    'BEGIN:VEVENT',
    `UID:${lecture.id}@xtulaw.assistant`,
    `DTSTAMP:${formatIcsLocal(new Date())}`,
    `DTSTART:${formatIcsLocal(start)}`,
    `DTEND:${formatIcsLocal(end)}`,
    `SUMMARY:${escapeIcs(`【湘大法学讲座】${lecture.title}`)}`,
    `LOCATION:${escapeIcs(lecture.location || (lecture.meetingId ? `腾讯会议 ${lecture.meetingId}` : '湘潭大学法学学部'))}`,
    `DESCRIPTION:${escapeIcs(desc)}`,
    'BEGIN:VALARM',
    'TRIGGER:-PT30M',
    'ACTION:DISPLAY',
    `DESCRIPTION:${escapeIcs(`30 分钟后开讲：${lecture.title}`)}`,
    'END:VALARM',
    'END:VEVENT',
    'END:VCALENDAR',
  ].join('\r\n');

  const outPath = join(tmpdir(), `XTU_Lecture_${sanitizeFileName(lecture.title, 20)}.ics`);
  writeFileSync(outPath, ics, 'utf8');
  const openErr = await shell.openPath(outPath);
  if (openErr) shell.showItemInFolder(outPath);
  return outPath;
}

export async function exportAndOpenCfpCalendar(cfp: CachedCfp): Promise<string> {
  const parsedDl = cfp.deadline ? parseIsoDate(cfp.deadline) : null;
  const baseDate = parsedDl ?? new Date(Date.now() + 7 * 86_400_000);
  const start = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate(), 9, 0, 0);
  const end = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate(), 18, 0, 0);
  const desc = [
    cfp.organizer ? `主办：${cfp.organizer}` : '',
    cfp.email ? `投稿邮箱：${cfp.email}` : '',
    cfp.requirements ? `要求：${cfp.requirements}` : '',
    cfp.sourceUrl ? `原通知：${cfp.sourceUrl}` : '',
  ]
    .filter(Boolean)
    .join('\n');

  const ics = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//XTU Law Assistant//Desktop//ZH',
    'BEGIN:VEVENT',
    `UID:${cfp.id}@xtulaw.assistant`,
    `DTSTAMP:${formatIcsLocal(new Date())}`,
    `DTSTART:${formatIcsLocal(start)}`,
    `DTEND:${formatIcsLocal(end)}`,
    `SUMMARY:${escapeIcs(`【法学征文截稿】${cfp.title}`)}`,
    `DESCRIPTION:${escapeIcs(desc)}`,
    'BEGIN:VALARM',
    'TRIGGER:-P3D',
    'ACTION:DISPLAY',
    `DESCRIPTION:${escapeIcs(`距截稿仅剩 3 天：${cfp.title}`)}`,
    'END:VALARM',
    'BEGIN:VALARM',
    'TRIGGER:-P1D',
    'ACTION:DISPLAY',
    `DESCRIPTION:${escapeIcs(`明日截稿：${cfp.title}`)}`,
    'END:VALARM',
    'END:VEVENT',
    'END:VCALENDAR',
  ].join('\r\n');

  const outPath = join(tmpdir(), `XTU_CFP_${sanitizeFileName(cfp.title, 20)}.ics`);
  writeFileSync(outPath, ics, 'utf8');
  const openErr = await shell.openPath(outPath);
  if (openErr) shell.showItemInFolder(outPath);
  return outPath;
}
