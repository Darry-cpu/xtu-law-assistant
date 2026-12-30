import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  Calendar,
  Camera,
  CheckCircle2,
  ClipboardPaste,
  Download,
  Edit3,
  FolderArchive,
  MapPin,
  Plus,
  Sparkles,
  Trash2,
  Upload,
  User,
  X,
} from 'lucide-react';
import {
  availableYearCodes,
  defaultYearForDate,
  formatIsoDate,
  pacingAdvice,
  yearCodeForEventDate,
} from '../../shared/academicYearRule';
import type {
  AcademicYearGoal,
  LectureCheckin,
  PendingCheckinPrefill,
  ProcessedPhotoResult,
} from '../../shared/types';
import { SmoothOverlayDrawer } from '../components/SmoothOverlayDrawer';

interface CheckinPageProps {
  checkins: LectureCheckin[];
  goals: AcademicYearGoal[];
  defaultTargetCount: number;
  countVerifiedOnly: boolean;
  pendingPrefill: PendingCheckinPrefill | null;
  onConsumePrefill: () => void;
  onBack: () => void;
  onCommitCheckin: (payload: {
    yearCode: string;
    lectureId: string | null;
    title: string;
    speaker: string;
    eventDate: string;
    location: string;
    reflectionNote: string;
    photo: ProcessedPhotoResult;
  }) => Promise<void>;
  onUpdateCheckin: (payload: {
    id: number;
    title: string;
    speaker: string;
    location: string;
    eventDate: string;
    reflectionNote: string;
  }) => Promise<void>;
  onDeleteCheckin: (id: number) => Promise<void>;
  onExportZip: (yearCode: string) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

export const CheckinPage: React.FC<CheckinPageProps> = ({
  checkins,
  goals,
  defaultTargetCount,
  countVerifiedOnly,
  pendingPrefill,
  onConsumePrefill,
  onBack,
  onCommitCheckin,
  onUpdateCheckin,
  onDeleteCheckin,
  onExportZip,
  onToast,
}) => {
  const defaultYear = useMemo(() => defaultYearForDate().yearCode, []);
  const yearOptions = useMemo(
    () =>
      availableYearCodes(
        new Date(),
        [...checkins.map((c) => c.yearCode), ...goals.map((g) => g.yearCode)]
      ),
    [checkins, goals]
  );

  const [selectedYear, setSelectedYear] = useState(defaultYear);
  const [addModalOpen, setAddModalOpen] = useState(false);
  const [modalInitial, setModalInitial] = useState<PendingCheckinPrefill | null>(null);
  const [detailId, setDetailId] = useState<number | null>(null);
  const [photoCache, setPhotoCache] = useState<Record<string, string>>({});
  const triedPhotoPathsRef = useRef<Set<string>>(new Set());
  const [exporting, setExporting] = useState(false);

  // 响应从讲座页 / 小部件 / 托盘跳转的快速打卡请求
  useEffect(() => {
    if (!pendingPrefill) return;
    setModalInitial(pendingPrefill);
    setAddModalOpen(true);
    if (pendingPrefill.eventDate) {
      setSelectedYear(yearCodeForEventDate(pendingPrefill.eventDate));
    }
    onConsumePrefill();
  }, [pendingPrefill, onConsumePrefill]);

  const yearCheckins = useMemo(
    () =>
      checkins
        .filter((c) => c.yearCode === selectedYear)
        .sort((a, b) => b.eventDate.localeCompare(a.eventDate) || b.createdAt - a.createdAt),
    [checkins, selectedYear]
  );

  // 懒加载本地打卡照片缩略图（避免丢失文件反复重试引发循环 IPC）
  useEffect(() => {
    let cancelled = false;
    const missing = yearCheckins
      .map((c) => c.photoPath)
      .filter((p) => p && !triedPhotoPathsRef.current.has(p));
    if (missing.length === 0) return;

    (async () => {
      for (const p of missing) {
        if (cancelled) break;
        try {
          const url = await window.xtuDesktop.readPhotoDataUrl(p);
          if (!cancelled) {
            triedPhotoPathsRef.current.add(p);
            if (url) {
              setPhotoCache((prev) => (prev[p] ? prev : { ...prev, [p]: url }));
            }
          }
        } catch {
          if (!cancelled) triedPhotoPathsRef.current.add(p);
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [yearCheckins]);

  const targetCount = useMemo(() => {
    const goal = goals.find((g) => g.yearCode === selectedYear);
    return Math.max(1, goal?.targetCount ?? defaultTargetCount ?? 8);
  }, [goals, selectedYear, defaultTargetCount]);

  const completedCount = useMemo(() => {
    if (countVerifiedOnly) {
      return yearCheckins.filter((c) => c.verifyStatus === 'VERIFIED').length;
    }
    return yearCheckins.length;
  }, [yearCheckins, countVerifiedOnly]);

  const verifiedCount = useMemo(
    () => yearCheckins.filter((c) => c.verifyStatus === 'VERIFIED').length,
    [yearCheckins]
  );

  const progress = Math.min(1, completedCount / Math.max(1, targetCount));
  const isDone = completedCount >= targetCount;
  const advice = useMemo(
    () => pacingAdvice(completedCount, targetCount, selectedYear),
    [completedCount, targetCount, selectedYear]
  );

  const detailItem = useMemo(
    () => (detailId !== null ? checkins.find((c) => c.id === detailId) ?? null : null),
    [checkins, detailId]
  );

  const totalSlots = Math.max(targetCount, yearCheckins.length);

  const handleExport = async () => {
    setExporting(true);
    try {
      await onExportZip(selectedYear);
    } finally {
      setExporting(false);
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%', minHeight: 0 }}>
      {/* 顶部栏：齿轮设置 + 学年选择胶囊 + 新增打卡 + 导出证明包 */}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 10,
          padding: '10px 22px 10px',
          flexShrink: 0,
          flexWrap: 'wrap',
        }}
      >
        <button
          className="glass-circle-btn"
          title="返回讲座频道"
          onClick={onBack}
        >
          <ArrowLeft size={18} />
        </button>

        <div style={{ display: 'flex', alignItems: 'center', gap: 10, flex: 1, minWidth: 220 }}>
          <h2 style={{ margin: 0, fontSize: 18, fontWeight: 700 }}>听讲打卡归档</h2>
          <select
            value={selectedYear}
            onChange={(e) => setSelectedYear(e.target.value)}
            className="field-input"
            style={{
              width: 'auto',
              height: 36,
              padding: '0 14px',
              borderRadius: 999,
              fontWeight: 600,
              fontSize: 13,
              cursor: 'pointer',
            }}
          >
            {yearOptions.map((yc) => (
              <option key={yc} value={yc}>
                {yc} 学年
              </option>
            ))}
          </select>
          <span className="soft-pill muted" style={{ fontSize: 11.5 }}>
            9月1日 – 次年6月30日
          </span>
        </div>

        <button
          className="btn-outline"
          style={{ height: 38, padding: '0 14px', fontSize: 13 }}
          disabled={exporting || yearCheckins.length === 0}
          onClick={handleExport}
        >
          <FolderArchive size={15} />
          {exporting ? '正在打包…' : '导出证明包 ZIP'}
        </button>

        <button
          className="btn-primary"
          style={{ height: 38, padding: '0 16px', fontSize: 13 }}
          onClick={() => {
            setModalInitial(null);
            setAddModalOpen(true);
          }}
        >
          <Camera size={15} />
          新增打卡
        </button>
      </div>

      {/* 主内容滚动区 */}
      <div style={{ flex: 1, overflowY: 'auto', padding: '4px 22px 28px' }}>
        {/* 顶部液态玻璃进度看板卡片 */}
        <div
          className="glass-card"
          style={{
            padding: 22,
            marginBottom: 18,
            display: 'flex',
            alignItems: 'center',
            gap: 24,
            flexWrap: 'wrap',
            background: isDone
              ? 'linear-gradient(135deg, var(--mint-bg) 0%, var(--surface) 62%)'
              : 'linear-gradient(135deg, var(--primary-container) 0%, var(--surface) 60%)',
          }}
        >
          <AnimatedProgressRing
            completed={completedCount}
            target={targetCount}
            progress={progress}
            isDone={isDone}
          />

          <div style={{ flex: 1, minWidth: 240, display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
              <span className={`soft-pill ${isDone ? 'green' : 'blue'}`}>
                {isDone ? '本学年已达标' : `${selectedYear} 学年进行中`}
              </span>
              <span className="soft-pill muted">
                已核验 {verifiedCount} / 共录入 {yearCheckins.length} 场
              </span>
              {countVerifiedOnly && (
                <span className="soft-pill amber">仅统计已核验场次</span>
              )}
            </div>

            <div style={{ fontSize: 18, fontWeight: 700, lineHeight: 1.4 }}>
              {isDone
                ? `恭喜！已完成 ${completedCount} / ${targetCount} 场法学讲座`
                : `已完成 ${completedCount} 场，距 ${targetCount} 场目标还差 ${Math.max(0, targetCount - completedCount)} 场`}
            </div>

            <div style={{ fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
              {advice}
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 4, flexWrap: 'wrap' }}>
              <button
                className="btn-primary"
                style={{ height: 36, padding: '0 16px', fontSize: 13 }}
                onClick={() => {
                  setModalInitial(null);
                  setAddModalOpen(true);
                }}
              >
                <Plus size={15} />
                拍照 / 拖图打卡
              </button>
              <button
                className="btn-outline"
                style={{ height: 36, padding: '0 14px', fontSize: 13 }}
                disabled={exporting || yearCheckins.length === 0}
                onClick={handleExport}
              >
                <Download size={14} />
                导出 CSV + 证明报告 + 原图包
              </button>
            </div>
          </div>
        </div>

        {/* 8 格听讲印章证明网格 */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            marginBottom: 12,
          }}
        >
          <div style={{ fontSize: 14, fontWeight: 700 }}>
            本学年听讲印章墙（{yearCheckins.length} / {totalSlots}）
          </div>
          <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
            支持 EXIF 时间核验 + 64位视觉指纹防重图 · 导出 ZIP 与安卓端 100% 互通
          </div>
        </div>

        <div
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(auto-fill, minmax(230px, 1fr))',
            gap: 14,
          }}
        >
          {yearCheckins.map((item, idx) => {
            const thumb = photoCache[item.photoPath];
            const verified = item.verifyStatus === 'VERIFIED';
            return (
              <div
                key={item.id}
                className="glass-card glass-card-interactive"
                onClick={() => setDetailId(item.id)}
                style={{
                  overflow: 'hidden',
                  display: 'flex',
                  flexDirection: 'column',
                }}
              >
                <div
                  style={{
                    position: 'relative',
                    height: 138,
                    background: 'var(--bg-subtle)',
                    overflow: 'hidden',
                  }}
                >
                  {thumb ? (
                    <img
                      src={thumb}
                      alt={item.title}
                      style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                    />
                  ) : (
                    <div
                      style={{
                        width: '100%',
                        height: '100%',
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'center',
                        justifyContent: 'center',
                        color: 'var(--text-muted)',
                        gap: 6,
                        fontSize: 12,
                      }}
                    >
                      <Camera size={22} />
                      <span>现场照片归档</span>
                    </div>
                  )}
                  <span
                    className="soft-pill"
                    style={{
                      position: 'absolute',
                      top: 10,
                      left: 10,
                      background: 'rgba(15, 23, 42, 0.72)',
                      color: '#fff',
                      backdropFilter: 'blur(8px)',
                    }}
                  >
                    #{String(idx + 1).padStart(2, '0')}
                  </span>
                  <span
                    className={`soft-pill ${verified ? 'green' : 'amber'}`}
                    style={{ position: 'absolute', top: 10, right: 10 }}
                  >
                    {verified ? <CheckCircle2 size={12} /> : <AlertTriangle size={12} />}
                    {verified ? '已核验' : '待复核'}
                  </span>
                </div>

                <div style={{ padding: '12px 14px 14px', display: 'flex', flexDirection: 'column', gap: 6 }}>
                  <div
                    style={{
                      fontSize: 14,
                      fontWeight: 700,
                      lineHeight: 1.4,
                      display: '-webkit-box',
                      WebkitLineClamp: 2,
                      WebkitBoxOrient: 'vertical',
                      overflow: 'hidden',
                    }}
                  >
                    {item.title}
                  </div>
                  <div
                    style={{
                      fontSize: 12,
                      color: 'var(--text-secondary)',
                      display: 'flex',
                      alignItems: 'center',
                      gap: 8,
                      flexWrap: 'wrap',
                    }}
                  >
                    <span>{item.eventDate}</span>
                    {item.speaker && <span>· {item.speaker}</span>}
                  </div>
                  {item.location && (
                    <div
                      style={{
                        fontSize: 11.5,
                        color: 'var(--text-muted)',
                        whiteSpace: 'nowrap',
                        overflow: 'hidden',
                        textOverflow: 'ellipsis',
                      }}
                    >
                      {item.location}
                    </div>
                  )}
                </div>
              </div>
            );
          })}

          {/* 尚未完成的虚线空印章格 */}
          {Array.from({ length: Math.max(0, totalSlots - yearCheckins.length) }).map((_, i) => {
            const slotNumber = yearCheckins.length + i + 1;
            return (
              <button
                key={`empty-slot-${slotNumber}`}
                onClick={() => {
                  setModalInitial(null);
                  setAddModalOpen(true);
                }}
                className="bounce-btn"
                style={{
                  minHeight: 220,
                  borderRadius: 20,
                  border: '1.5px dashed var(--input-border)',
                  background: 'transparent',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 8,
                  color: 'var(--text-muted)',
                }}
              >
                <div
                  style={{
                    width: 44,
                    height: 44,
                    borderRadius: '50%',
                    background: 'var(--bg-subtle)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    color: 'var(--brand-primary)',
                  }}
                >
                  <Plus size={20} />
                </div>
                <div style={{ fontSize: 13.5, fontWeight: 600, color: 'var(--text-secondary)' }}>
                  第 {slotNumber} 场待打卡
                </div>
                <div style={{ fontSize: 11.5 }}>点击上传现场照片归档</div>
              </button>
            );
          })}
        </div>
      </div>

      {/* 新增打卡弹窗（支持选图、拖图、Ctrl+V 贴图 + L1 EXIF & aHash 防重核验） */}
      {addModalOpen && (
        <AddCheckinModal
          defaultYearCode={selectedYear}
          initial={modalInitial}
          onClose={() => {
            setAddModalOpen(false);
            setModalInitial(null);
          }}
          onSaved={async (payload) => {
            await onCommitCheckin(payload);
            setSelectedYear(payload.yearCode);
            setAddModalOpen(false);
            setModalInitial(null);
          }}
          onToast={onToast}
        />
      )}

      {/* 打卡详情 / 编辑 / 删除侧滑抽屉 */}
      <SmoothOverlayDrawer open={Boolean(detailItem)} onClose={() => setDetailId(null)} maxWidth={560}>
        {detailItem && (
          <CheckinDetailPanel
            item={detailItem}
            photoDataUrl={photoCache[detailItem.photoPath]}
            onClose={() => setDetailId(null)}
            onUpdate={async (patch) => {
              await onUpdateCheckin(patch);
              setSelectedYear(yearCodeForEventDate(patch.eventDate));
            }}
            onDelete={async (id) => {
              await onDeleteCheckin(id);
              setDetailId(null);
            }}
          />
        )}
      </SmoothOverlayDrawer>
    </div>
  );
};

/* ---------- 动画进度环组件 ---------- */
const AnimatedProgressRing: React.FC<{
  completed: number;
  target: number;
  progress: number;
  isDone: boolean;
}> = ({ completed, target, progress, isDone }) => {
  const size = 114;
  const stroke = 10;
  const radius = (size - stroke) / 2;
  const circumference = 2 * Math.PI * radius;
  const offset = circumference * (1 - Math.max(0, Math.min(1, progress)));

  return (
    <div style={{ position: 'relative', width: size, height: size, flexShrink: 0 }}>
      <svg width={size} height={size} style={{ transform: 'rotate(-90deg)' }}>
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="var(--divider)"
          strokeWidth={stroke}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke={isDone ? 'var(--mint)' : 'var(--brand-primary)'}
          strokeWidth={stroke}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={offset}
          style={{ transition: 'stroke-dashoffset 0.7s var(--spring-smooth), stroke 0.3s ease' }}
        />
      </svg>
      <div
        style={{
          position: 'absolute',
          inset: 0,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <div style={{ fontSize: 26, fontWeight: 800, lineHeight: 1.1 }}>
          {completed}
          <span style={{ fontSize: 13.5, fontWeight: 600, color: 'var(--text-secondary)' }}>
            /{target}
          </span>
        </div>
        <div style={{ fontSize: 11, color: 'var(--text-secondary)', marginTop: 2 }}>
          {isDone ? '已达标' : `${Math.round(progress * 100)}%`}
        </div>
      </div>
    </div>
  );
};

/* ---------- 新增听讲打卡弹窗 ---------- */
const AddCheckinModal: React.FC<{
  defaultYearCode: string;
  initial: PendingCheckinPrefill | null;
  onClose: () => void;
  onSaved: (payload: {
    yearCode: string;
    lectureId: string | null;
    title: string;
    speaker: string;
    eventDate: string;
    location: string;
    reflectionNote: string;
    photo: ProcessedPhotoResult;
  }) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}> = ({ defaultYearCode, initial, onClose, onSaved, onToast }) => {
  const [title, setTitle] = useState(initial?.title || '');
  const [speaker, setSpeaker] = useState(initial?.speaker || '');
  const [eventDate, setEventDate] = useState(initial?.eventDate || formatIsoDate(new Date()));
  const [location, setLocation] = useState(initial?.location || '');
  const [reflectionNote, setReflectionNote] = useState('');
  const [photo, setPhoto] = useState<ProcessedPhotoResult | null>(null);
  const [processingPhoto, setProcessingPhoto] = useState(false);
  const [saving, setSaving] = useState(false);
  const [dragOver, setDragOver] = useState(false);

  const committedRef = useRef(false);
  const latestTempPathRef = useRef<string | null>(null);

  useEffect(() => {
    latestTempPathRef.current = photo?.savedPath ?? null;
  }, [photo]);

  // 支持 Esc 快捷关闭
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  // 仅在弹窗真正卸载且未提交时清理孤儿临时照片
  useEffect(() => {
    return () => {
      if (!committedRef.current && latestTempPathRef.current) {
        window.xtuDesktop.deleteTempPhoto(latestTempPathRef.current).catch(() => {});
      }
    };
  }, []);

  const computedYearCode = useMemo(
    () => yearCodeForEventDate(eventDate) || defaultYearCode,
    [eventDate, defaultYearCode]
  );

  const replacePhotoWith = (next: ProcessedPhotoResult) => {
    if (photo?.savedPath && photo.savedPath !== next.savedPath) {
      window.xtuDesktop.deleteTempPhoto(photo.savedPath).catch(() => {});
    }
    setPhoto(next);
  };

  const handlePickFile = async () => {
    setProcessingPhoto(true);
    try {
      const res = await window.xtuDesktop.pickAndPrepareCheckinPhoto(computedYearCode, eventDate);
      if (res) replacePhotoWith(res);
    } catch (e) {
      onToast(`照片处理失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    } finally {
      setProcessingPhoto(false);
    }
  };

  const handleProcessDataUrl = async (dataUrl: string) => {
    setProcessingPhoto(true);
    try {
      const res = await window.xtuDesktop.prepareCheckinPhotoFromDataUrl(
        dataUrl,
        computedYearCode,
        eventDate
      );
      replacePhotoWith(res);
    } catch (e) {
      onToast(`照片处理失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    } finally {
      setProcessingPhoto(false);
    }
  };

  const handlePasteClipboardImage = async () => {
    const img = await window.xtuDesktop.readClipboardImageDataUrl();
    if (!img) {
      onToast('剪贴板中未检测到图片，可截图或复制照片后再试', 'info');
      return;
    }
    await handleProcessDataUrl(img);
  };

  const handleDropFile = (e: React.DragEvent) => {
    e.preventDefault();
    setDragOver(false);
    const file = e.dataTransfer.files?.[0];
    if (!file || !file.type.startsWith('image/')) {
      onToast('请拖入图片格式文件（JPG / PNG / WebP）', 'error');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        handleProcessDataUrl(reader.result);
      }
    };
    reader.readAsDataURL(file);
  };

  const handleSave = async () => {
    if (!title.trim()) {
      onToast('请填写讲座主题', 'error');
      return;
    }
    if (!photo) {
      onToast('请先上传现场听讲照片作为归档证明', 'error');
      return;
    }
    setSaving(true);
    try {
      committedRef.current = true;
      await onSaved({
        yearCode: computedYearCode,
        lectureId: initial?.lectureId ?? null,
        title: title.trim(),
        speaker: speaker.trim(),
        eventDate: eventDate.trim() || formatIsoDate(new Date()),
        location: location.trim(),
        reflectionNote: reflectionNote.trim(),
        photo,
      });
    } catch (e) {
      committedRef.current = false;
      onToast(`保存失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        top: 40,
        zIndex: 80,
        background: 'var(--scrim)',
        backdropFilter: 'blur(5px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 20,
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      onPaste={async (e) => {
        const items = e.clipboardData?.items;
        if (!items) return;
        for (const it of Array.from(items)) {
          if (it.type.startsWith('image/')) {
            const file = it.getAsFile();
            if (file) {
              const reader = new FileReader();
              reader.onload = () => {
                if (typeof reader.result === 'string') handleProcessDataUrl(reader.result);
              };
              reader.readAsDataURL(file);
              e.preventDefault();
              return;
            }
          }
        }
      }}
    >
      <div
        className="glass-card"
        style={{
          width: 'min(580px, 100%)',
          maxHeight: 'calc(100vh - 84px)',
          borderRadius: 24,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          animation: 'popIn 0.25s var(--spring-snappy)',
        }}
      >
        <div
          style={{
            padding: '16px 20px',
            borderBottom: '1px solid var(--divider)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <Camera size={18} style={{ color: 'var(--brand-primary)' }} />
            <span style={{ fontSize: 16, fontWeight: 700 }}>新增听讲打卡证明</span>
            <span className="soft-pill blue">{computedYearCode} 学年</span>
          </div>
          <button className="btn-ghost" onClick={onClose} style={{ padding: 6 }}>
            <X size={18} />
          </button>
        </div>

        <div style={{ flex: 1, overflowY: 'auto', padding: '16px 20px', display: 'flex', flexDirection: 'column', gap: 13 }}>
          {/* 照片上传与 L1 离线核验区 */}
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragOver(true);
            }}
            onDragLeave={() => setDragOver(false)}
            onDrop={handleDropFile}
            style={{
              borderRadius: 18,
              border: `1.5px dashed ${dragOver ? 'var(--brand-primary)' : 'var(--input-border)'}`,
              background: dragOver ? 'var(--primary-container)' : 'var(--input-bg)',
              padding: 14,
              transition: 'border-color 0.2s ease, background-color 0.2s ease',
            }}
          >
            {photo ? (
              <div style={{ display: 'flex', gap: 14, alignItems: 'flex-start' }}>
                <img
                  src={photo.previewDataUrl}
                  alt="现场照片预览"
                  style={{
                    width: 118,
                    height: 88,
                    borderRadius: 12,
                    objectFit: 'cover',
                    flexShrink: 0,
                  }}
                />
                <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 6 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                    <span className={`soft-pill ${photo.verifyStatus === 'VERIFIED' ? 'green' : 'amber'}`}>
                      {photo.verifyStatus === 'VERIFIED' ? (
                        <CheckCircle2 size={12} />
                      ) : (
                        <AlertTriangle size={12} />
                      )}
                      {photo.verifyStatus === 'VERIFIED' ? 'L1 离线核验通过' : '标记为待复核'}
                    </span>
                    {photo.similarCheckinTitle && (
                      <span className="soft-pill red">疑似重复照片</span>
                    )}
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--text-secondary)', lineHeight: 1.5 }}>
                    {photo.verifyNote}
                  </div>
                  <div style={{ display: 'flex', gap: 8 }}>
                    <button
                      className="btn-outline"
                      style={{ height: 30, padding: '0 12px', fontSize: 12 }}
                      onClick={handlePickFile}
                      disabled={processingPhoto}
                    >
                      更换照片
                    </button>
                    <button
                      className="btn-ghost"
                      style={{ height: 30, padding: '0 10px', fontSize: 12 }}
                      onClick={handlePasteClipboardImage}
                      disabled={processingPhoto}
                    >
                      <ClipboardPaste size={13} /> 粘贴截图
                    </button>
                  </div>
                </div>
              </div>
            ) : (
              <div style={{ textAlign: 'center', padding: '12px 8px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                <Upload size={24} style={{ color: 'var(--brand-primary)' }} />
                <div style={{ fontSize: 13.5, fontWeight: 600 }}>
                  {processingPhoto ? '正在进行 EXIF 与视觉指纹核验…' : '拖拽现场照片到此处，或按 Ctrl+V 直接粘贴'}
                </div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                  自动解析拍摄时间 EXIF 并计算 64 位 aHash 防止误传重复场次照片
                </div>
                <div style={{ display: 'flex', gap: 8 }}>
                  <button
                    className="btn-primary"
                    style={{ height: 34, padding: '0 14px', fontSize: 12.5 }}
                    onClick={handlePickFile}
                    disabled={processingPhoto}
                  >
                    选择本地照片
                  </button>
                  <button
                    className="btn-outline"
                    style={{ height: 34, padding: '0 14px', fontSize: 12.5 }}
                    onClick={handlePasteClipboardImage}
                    disabled={processingPhoto}
                  >
                    <ClipboardPaste size={14} /> 从剪贴板粘贴
                  </button>
                </div>
              </div>
            )}
          </div>

          <label style={labelStyle}>
            <span>讲座主题 *</span>
            <input
              className="field-input"
              placeholder="例如：数据的法律性质与数据法的体系"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </label>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <label style={labelStyle}>
              <span>主讲人</span>
              <input
                className="field-input"
                placeholder="例如：齐爱民 教授"
                value={speaker}
                onChange={(e) => setSpeaker(e.target.value)}
              />
            </label>
            <label style={labelStyle}>
              <span>听讲日期 *</span>
              <input
                type="date"
                className="field-input"
                value={eventDate}
                onChange={(e) => setEventDate(e.target.value)}
              />
            </label>
          </div>

          <label style={labelStyle}>
            <span>讲座地点</span>
            <input
              className="field-input"
              placeholder="例如：法学楼东附楼一楼模拟法庭"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
            />
          </label>

          <label style={labelStyle}>
            <span>听讲心得 / 备注（导出报告时一并收录）</span>
            <textarea
              className="field-textarea"
              placeholder="可记录核心学术观点、思考笔记，选填"
              value={reflectionNote}
              onChange={(e) => setReflectionNote(e.target.value)}
            />
          </label>
        </div>

        <div
          style={{
            padding: '14px 20px',
            borderTop: '1px solid var(--divider)',
            display: 'flex',
            justifyContent: 'flex-end',
            gap: 10,
          }}
        >
          <button className="btn-outline" onClick={onClose} style={{ height: 38 }}>
            取消
          </button>
          <button
            className="btn-primary"
            onClick={handleSave}
            disabled={saving || processingPhoto}
            style={{ height: 38 }}
          >
            <Sparkles size={15} />
            {saving ? '保存中…' : '保存本次听讲打卡'}
          </button>
        </div>
      </div>
    </div>
  );
};

/* ---------- 打卡详情与编辑面板 ---------- */
const CheckinDetailPanel: React.FC<{
  item: LectureCheckin;
  photoDataUrl?: string;
  onClose: () => void;
  onUpdate: (patch: {
    id: number;
    title: string;
    speaker: string;
    location: string;
    eventDate: string;
    reflectionNote: string;
  }) => Promise<void>;
  onDelete: (id: number) => Promise<void>;
}> = ({ item, photoDataUrl, onClose, onUpdate, onDelete }) => {
  const [editing, setEditing] = useState(false);
  const [title, setTitle] = useState(item.title);
  const [speaker, setSpeaker] = useState(item.speaker);
  const [eventDate, setEventDate] = useState(item.eventDate);
  const [location, setLocation] = useState(item.location);
  const [reflectionNote, setReflectionNote] = useState(item.reflectionNote);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    setTitle(item.title);
    setSpeaker(item.speaker);
    setEventDate(item.eventDate);
    setLocation(item.location);
    setReflectionNote(item.reflectionNote);
    setEditing(false);
    setConfirmDelete(false);
  }, [item]);

  const handleSaveEdit = async () => {
    if (!title.trim()) return;
    setSaving(true);
    try {
      await onUpdate({
        id: item.id,
        title: title.trim(),
        speaker: speaker.trim(),
        eventDate: eventDate.trim() || item.eventDate,
        location: location.trim(),
        reflectionNote: reflectionNote.trim(),
      });
      setEditing(false);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      <div
        style={{
          padding: '14px 20px',
          borderBottom: '1px solid var(--divider)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 10,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <button className="glass-circle-btn" style={{ width: 34, height: 34 }} onClick={onClose}>
            <ArrowLeft size={16} />
          </button>
          <span style={{ fontSize: 15, fontWeight: 700 }}>听讲打卡详情</span>
          <span className="soft-pill blue">{item.yearCode} 学年</span>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          {!editing && (
            <button className="btn-ghost" onClick={() => setEditing(true)}>
              <Edit3 size={15} /> 编辑
            </button>
          )}
          {!confirmDelete ? (
            <button
              className="btn-ghost"
              style={{ color: 'var(--coral-text)' }}
              onClick={() => setConfirmDelete(true)}
            >
              <Trash2 size={15} /> 删除
            </button>
          ) : (
            <button
              className="btn-primary"
              style={{ height: 32, padding: '0 12px', fontSize: 12, background: 'var(--coral)' }}
              onClick={() => onDelete(item.id)}
            >
              确认删除
            </button>
          )}
        </div>
      </div>

      <div style={{ flex: 1, overflowY: 'auto', padding: 20, display: 'flex', flexDirection: 'column', gap: 16 }}>
        {photoDataUrl && (
          <img
            src={photoDataUrl}
            alt={item.title}
            style={{
              width: '100%',
              maxHeight: 280,
              objectFit: 'contain',
              borderRadius: 16,
              background: '#0d0f14',
            }}
          />
        )}

        <div className="glass-card" style={{ padding: 14, display: 'flex', flexDirection: 'column', gap: 6 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <span className={`soft-pill ${item.verifyStatus === 'VERIFIED' ? 'green' : 'amber'}`}>
              {item.verifyStatus === 'VERIFIED' ? '已核验' : '待复核'}
            </span>
            {item.exifTime && (
              <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                EXIF 拍摄时间：{new Date(item.exifTime).toLocaleString('zh-CN')}
              </span>
            )}
          </div>
          <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', lineHeight: 1.55 }}>
            {item.verifyNote || '已归档至本学年听讲证明目录'}
          </div>
        </div>

        {editing ? (
          <div className="glass-card" style={{ padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <label style={labelStyle}>
              <span>讲座主题</span>
              <input className="field-input" value={title} onChange={(e) => setTitle(e.target.value)} />
            </label>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              <label style={labelStyle}>
                <span>主讲人</span>
                <input className="field-input" value={speaker} onChange={(e) => setSpeaker(e.target.value)} />
              </label>
              <label style={labelStyle}>
                <span>日期（修改将自动归类学年）</span>
                <input
                  type="date"
                  className="field-input"
                  value={eventDate}
                  onChange={(e) => setEventDate(e.target.value)}
                />
              </label>
            </div>
            <label style={labelStyle}>
              <span>地点</span>
              <input className="field-input" value={location} onChange={(e) => setLocation(e.target.value)} />
            </label>
            <label style={labelStyle}>
              <span>听讲心得</span>
              <textarea
                className="field-textarea"
                value={reflectionNote}
                onChange={(e) => setReflectionNote(e.target.value)}
              />
            </label>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
              <button className="btn-outline" style={{ height: 34 }} onClick={() => setEditing(false)}>
                取消
              </button>
              <button className="btn-primary" style={{ height: 34 }} disabled={saving} onClick={handleSaveEdit}>
                {saving ? '保存中…' : '保存修改'}
              </button>
            </div>
          </div>
        ) : (
          <div className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <h3 style={{ margin: 0, fontSize: 17, lineHeight: 1.4 }} className="selectable">
              {item.title}
            </h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: 13.5, color: 'var(--text-secondary)' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <Calendar size={14} /> 听讲日期：{item.eventDate}
              </div>
              {item.speaker && (
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <User size={14} /> 主讲人：{item.speaker}
                </div>
              )}
              {item.location && (
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <MapPin size={14} /> 地点：{item.location}
                </div>
              )}
            </div>
            {item.reflectionNote && (
              <div
                style={{
                  marginTop: 6,
                  padding: 12,
                  borderRadius: 12,
                  background: 'var(--bg-subtle)',
                  fontSize: 13,
                  lineHeight: 1.65,
                  whiteSpace: 'pre-wrap',
                }}
                className="selectable"
              >
                {item.reflectionNote}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};

const labelStyle: React.CSSProperties = {
  display: 'flex',
  flexDirection: 'column',
  gap: 5,
  fontSize: 12.5,
  fontWeight: 600,
  color: 'var(--text-secondary)',
};
