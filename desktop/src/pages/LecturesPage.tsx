import React, { useMemo, useState } from 'react';
import {
  ArrowLeft,
  Bookmark,
  Calendar,
  Camera,
  CheckCircle2,
  Copy,
  ExternalLink,
  MapPin,
  RefreshCw,
  Search,
  Settings,
  Sparkles,
  User,
  Video,
  X,
  ZoomIn,
} from 'lucide-react';
import { expandedDisciplineLabel, matchLawFuzzyScore, QUICK_DISCIPLINE_QUERIES } from '../../shared/lawFuzzySearch';
import { LECTURE_STATUS_META, lectureCountdownText, resolveLectureStatus } from '../../shared/lectureStatus';
import type { LectureWithState } from '../../shared/types';
import { BiliPaiRefreshContainer, useMeasuredHeaderHeight } from '../components/BiliPaiRefreshPill';
import { LiquidSegmentedTabs } from '../components/LiquidSegmentedTabs';
import { SmoothOverlayDrawer } from '../components/SmoothOverlayDrawer';

type LectureSegment = 'ALL' | 'UPCOMING' | 'SAVED';

interface LecturesPageProps {
  lectures: LectureWithState[];
  isSyncing: boolean;
  lastRefreshSucceeded: boolean;
  hasByokKey: boolean;
  isBusy: boolean;
  checkinCompletedCount: number;
  checkinTargetCount: number;
  checkedInLectureIds: Set<string>;
  checkedInTitles: Set<string>;
  onOpenSettings: () => void;
  onOpenCheckinPage: () => void;
  onRefresh: () => void;
  onToggleInterested: (id: string) => void;
  onParsePoster: (id: string) => void;
  onAddCalendar: (id: string) => void;
  onQuickCheckin: (item: LectureWithState) => void;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

export const LecturesPage: React.FC<LecturesPageProps> = ({
  lectures,
  isSyncing,
  lastRefreshSucceeded,
  hasByokKey,
  isBusy,
  checkinCompletedCount,
  checkinTargetCount,
  checkedInLectureIds,
  checkedInTitles,
  onOpenSettings,
  onOpenCheckinPage,
  onRefresh,
  onToggleInterested,
  onParsePoster,
  onAddCalendar,
  onQuickCheckin,
  onToast,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [segment, setSegment] = useState<LectureSegment>('ALL');
  const [detailId, setDetailId] = useState<string | null>(null);
  const [zoomPosterUrl, setZoomPosterUrl] = useState<string | null>(null);
  const [headerScrolled, setHeaderScrolled] = useState(false);
  const [headerRef, headerHeight] = useMeasuredHeaderHeight(144);

  const expandedLabel = useMemo(() => expandedDisciplineLabel(searchQuery), [searchQuery]);

  const items = useMemo(() => {
    const hasQuery = Boolean(searchQuery.trim());
    const now = new Date();
    const mapped = lectures
      .map((item) => {
        const status = resolveLectureStatus(
          item.lecture.eventTime,
          item.lecture.publishDate,
          item.lecture.isReview,
          now
        );
        const segOk =
          segment === 'ALL'
            ? true
            : segment === 'UPCOMING'
              ? status !== 'ENDED'
              : item.isInterested;
        if (!segOk) return null;
        const score = hasQuery
          ? matchLawFuzzyScore(
              searchQuery,
              item.lecture.title,
              item.lecture.rawTitle,
              item.lecture.speaker,
              item.lecture.series,
              item.lecture.location
            )
          : 1;
        if (score <= 0) return null;
        return { item, status, score };
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);

    mapped.sort((a, b) => {
      if (hasQuery && b.score !== a.score) return b.score - a.score;
      const rDiff = LECTURE_STATUS_META[a.status].sortRank - LECTURE_STATUS_META[b.status].sortRank;
      if (rDiff !== 0) return rDiff;
      return b.item.lecture.publishDate.localeCompare(a.item.lecture.publishDate);
    });
    return mapped;
  }, [lectures, searchQuery, segment]);

  const activeDetail = useMemo(
    () => (detailId ? lectures.find((l) => l.lecture.id === detailId) ?? null : null),
    [lectures, detailId]
  );

  return (
    <div style={{ position: 'relative', display: 'flex', flexDirection: 'column', height: '100%', minHeight: 0 }}>
      {/* 顶部悬浮渐进模糊标签栏：卡片上滑穿透毛玻璃，无硬截断线 */}
      <div ref={headerRef} className={`floating-blur-header ${headerScrolled ? 'is-scrolled' : ''}`}>
        {/* 顶部极简 BiliPai 栏：左上角液态玻璃设置键 + 宽裕液态搜索胶囊 */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 12,
            padding: '6px 22px 10px',
          }}
        >
        <button className="glass-circle-btn" title="设置" onClick={onOpenSettings}>
          <Settings size={19} />
        </button>

        <div
          className="liquid-glass"
          style={{
            flex: 1,
            height: 42,
            borderRadius: 999,
            padding: '0 14px',
            display: 'flex',
            alignItems: 'center',
            gap: 8,
          }}
        >
          <Search size={17} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
          <input
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="搜讲座、主讲人或学科（如民商法、刑法、数字法）…"
            style={{
              flex: 1,
              border: 'none',
              outline: 'none',
              background: 'transparent',
              color: 'var(--text-primary)',
              fontSize: 13.5,
            }}
          />
          {searchQuery && (
            <button className="btn-ghost" style={{ padding: 4 }} onClick={() => setSearchQuery('')}>
              <X size={15} />
            </button>
          )}
        </div>

        <button
          className="liquid-glass bounce-btn"
          title="打开本学年听讲集章打卡与材料包归档"
          onClick={onOpenCheckinPage}
          style={{
            height: 40,
            padding: '0 14px',
            borderRadius: 999,
            display: 'inline-flex',
            alignItems: 'center',
            gap: 6,
            fontSize: 12.5,
            fontWeight: 700,
            color:
              checkinCompletedCount >= checkinTargetCount ? 'var(--mint-text)' : 'var(--brand-primary)',
            flexShrink: 0,
          }}
        >
          <Camera size={15} />
          <span>
            {checkinCompletedCount}/{checkinTargetCount} 集章
          </span>
        </button>

        <button
          className="glass-circle-btn"
          title="同步湘大官网最新讲座（也可在列表顶部下拉/滚轮上拉刷新）"
          onClick={onRefresh}
          disabled={isSyncing}
        >
          <RefreshCw size={17} style={{ animation: isSyncing ? 'spinArc 0.8s linear infinite' : 'none' }} />
        </button>
      </div>

      {/* 居中液态分段胶囊 + 学科快捷芯片 */}
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 8,
          padding: '0 22px 6px',
        }}
      >
        <LiquidSegmentedTabs
          items={[
            { value: 'ALL', label: '全部' },
            { value: 'UPCOMING', label: '近期' },
            { value: 'SAVED', label: '想听' },
          ]}
          selected={segment}
          onSelect={setSegment}
        />

        {expandedLabel && searchQuery.trim() ? (
          <span className="soft-pill blue">
            已按「{expandedLabel}」广义学科语义扩展检索 · 命中 {items.length} 场
          </span>
        ) : (
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', justifyContent: 'center' }}>
            {QUICK_DISCIPLINE_QUERIES.map((tag) => (
              <button
                key={tag}
                onClick={() => setSearchQuery((q) => (q === tag ? '' : tag))}
                className="soft-pill muted bounce-btn"
                style={{
                  border: 'none',
                  cursor: 'pointer',
                  fontSize: 11,
                  padding: '3px 9px',
                  background: searchQuery === tag ? 'var(--primary-container)' : undefined,
                  color: searchQuery === tag ? 'var(--brand-primary)' : undefined,
                }}
              >
                {tag}
              </button>
            ))}
          </div>
        )}
      </div>
      </div>

      {/* BiliPai 弹性下拉 / 顶部滚轮刷新列表（全出血滚动 + 底部居中一键回到顶部） */}
      <BiliPaiRefreshContainer
        isRefreshing={isSyncing}
        lastRefreshSucceeded={lastRefreshSucceeded}
        onRefresh={onRefresh}
        pullingText="下拉同步官网讲座"
        releaseText="松手立即同步"
        refreshingText="正在同步官网讲座…"
        completedText="已同步最新讲座"
        indicatorTopOffset={Math.max(0, headerHeight - 6)}
        topContentPadding={headerHeight + 4}
        onScrolledChange={setHeaderScrolled}
      >
        {items.length === 0 ? (
          <div
            style={{
              height: '100%',
              minHeight: 320,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
              gap: 8,
              color: 'var(--text-secondary)',
            }}
          >
            <div style={{ fontSize: 16, fontWeight: 600, color: 'var(--text-primary)' }}>
              {segment === 'SAVED' ? '还没有收藏想听的讲座' : '暂时没有符合条件的讲座'}
            </div>
            <div style={{ fontSize: 13 }}>
              {segment === 'SAVED'
                ? '点击卡片右上角的书签图标即可收藏'
                : '向下拖拽列表或点右上角刷新即可同步湘大法学官网'}
            </div>
          </div>
        ) : (
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(auto-fill, minmax(320px, 1fr))',
              gap: 16,
              padding: '6px 22px 28px',
            }}
          >
            {items.map(({ item, status }) => {
              const l = item.lecture;
              const isEnded = status === 'ENDED';
              const isCheckedIn =
                checkedInLectureIds.has(l.id) || checkedInTitles.has(l.title.trim().toLowerCase());
              const pillTone =
                status === 'ONGOING'
                  ? 'green'
                  : status === 'UPCOMING'
                    ? 'blue'
                    : status === 'UNKNOWN_TIME'
                      ? 'amber'
                      : 'muted';

              return (
                <article
                  key={l.id}
                  className={`glass-card glass-card-interactive ${isEnded ? 'expired-card' : ''}`}
                  style={{ overflow: 'hidden', display: 'flex', flexDirection: 'column' }}
                  onClick={() => setDetailId(l.id)}
                >
                  {/* 海报视觉区 */}
                  <div
                    style={{
                      position: 'relative',
                      height: 186,
                      background: 'var(--bg-subtle)',
                      overflow: 'hidden',
                    }}
                  >
                    {l.posterUrl ? (
                      <img
                        src={l.posterUrl}
                        alt={l.title}
                        loading="lazy"
                        className="poster-img"
                        style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
                      />
                    ) : (
                      <div
                        style={{
                          width: '100%',
                          height: '100%',
                          background: 'linear-gradient(135deg, rgba(0,122,255,0.16), rgba(52,199,89,0.12))',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          padding: 20,
                          textAlign: 'center',
                          fontWeight: 700,
                          color: 'var(--on-primary-container)',
                        }}
                      >
                        {l.series || '湘潭大学法学学部学术讲座'}
                      </div>
                    )}

                    {/* 底部渐变条 + 状态徽章 */}
                    <div
                      style={{
                        position: 'absolute',
                        inset: 'auto 0 0 0',
                        padding: '24px 12px 10px',
                        background: 'linear-gradient(180deg, transparent, rgba(0,0,0,0.68))',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                      }}
                    >
                      <span
                        className={`soft-pill ${pillTone}`}
                        style={{
                          background: isEnded ? 'rgba(30,33,43,0.82)' : undefined,
                          color: isEnded ? '#e5e7eb' : undefined,
                        }}
                      >
                        {LECTURE_STATUS_META[status].label} · {l.eventTime || l.publishDate}
                      </span>
                    </div>

                    {/* 右上角收藏书签 */}
                    <button
                      className="bounce-btn"
                      title={item.isInterested ? '取消想听' : '收藏想听'}
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleInterested(l.id);
                      }}
                      style={{
                        position: 'absolute',
                        top: 10,
                        right: 10,
                        width: 34,
                        height: 34,
                        borderRadius: '50%',
                        border: 'none',
                        background: 'rgba(15, 18, 25, 0.56)',
                        backdropFilter: 'blur(8px)',
                        color: item.isInterested ? 'var(--amber)' : '#fff',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      <Bookmark size={16} fill={item.isInterested ? 'currentColor' : 'none'} />
                    </button>
                  </div>

                  {/* 标题与元信息 */}
                  <div style={{ padding: '14px 15px 15px', display: 'flex', flexDirection: 'column', gap: 8, flex: 1 }}>
                    <div
                      style={{
                        fontSize: 15,
                        fontWeight: 700,
                        lineHeight: 1.4,
                        display: '-webkit-box',
                        WebkitLineClamp: 2,
                        WebkitBoxOrient: 'vertical',
                        overflow: 'hidden',
                      }}
                    >
                      {l.title}
                    </div>

                    <div
                      style={{
                        marginTop: 'auto',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: 8,
                        paddingTop: 4,
                      }}
                    >
                      <span
                        style={{
                          fontSize: 12.5,
                          color: 'var(--text-secondary)',
                          whiteSpace: 'nowrap',
                          overflow: 'hidden',
                          textOverflow: 'ellipsis',
                        }}
                      >
                        {[l.speaker, l.location || lectureCountdownText(l.eventTime, status)].filter(Boolean).join(' · ')}
                      </span>
                      <button
                        className={`soft-pill bounce-btn ${isCheckedIn ? 'green' : 'muted'}`}
                        style={{ border: 'none', cursor: 'pointer', padding: '5px 11px' }}
                        onClick={(e) => {
                          e.stopPropagation();
                          onQuickCheckin(item);
                        }}
                      >
                        {isCheckedIn ? <CheckCircle2 size={13} /> : <Camera size={13} />}{' '}
                        {isCheckedIn ? '已参加' : isEnded ? '补打卡' : '去打卡'}
                      </button>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </BiliPaiRefreshContainer>

      {/* 二级侧滑详情抽屉 */}
      <SmoothOverlayDrawer open={Boolean(activeDetail)} onClose={() => setDetailId(null)}>
        {activeDetail && (
          <LectureDetailView
            item={activeDetail}
            hasByokKey={hasByokKey}
            isBusy={isBusy}
            onBack={() => setDetailId(null)}
            onZoomPoster={(url) => setZoomPosterUrl(url)}
            onToggleInterested={() => onToggleInterested(activeDetail.lecture.id)}
            onAddCalendar={() => onAddCalendar(activeDetail.lecture.id)}
            onParsePoster={() => onParsePoster(activeDetail.lecture.id)}
            onQuickCheckin={() => {
              setDetailId(null);
              onQuickCheckin(activeDetail);
            }}
            onToast={onToast}
          />
        )}
      </SmoothOverlayDrawer>

      {/* 海报全屏高清灯箱 */}
      {zoomPosterUrl && (
        <div
          onClick={() => setZoomPosterUrl(null)}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 130,
            background: 'rgba(0,0,0,0.88)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: 28,
            cursor: 'zoom-out',
          }}
        >
          <img
            src={zoomPosterUrl}
            alt="高清海报"
            style={{ maxWidth: '94%', maxHeight: '94%', borderRadius: 16, objectFit: 'contain' }}
          />
        </div>
      )}
    </div>
  );
};

const LectureDetailView: React.FC<{
  item: LectureWithState;
  hasByokKey: boolean;
  isBusy: boolean;
  onBack: () => void;
  onZoomPoster: (url: string) => void;
  onToggleInterested: () => void;
  onAddCalendar: () => void;
  onParsePoster: () => void;
  onQuickCheckin: () => void;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}> = ({
  item,
  hasByokKey,
  isBusy,
  onBack,
  onZoomPoster,
  onToggleInterested,
  onAddCalendar,
  onParsePoster,
  onQuickCheckin,
  onToast,
}) => {
  const l = item.lecture;
  const hasSchedule = Boolean(l.eventTime && l.location);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '14px 20px',
          borderBottom: '1px solid var(--divider)',
        }}
      >
        <button className="glass-circle-btn" onClick={onBack}>
          <ArrowLeft size={18} />
        </button>
        <div style={{ fontSize: 16, fontWeight: 700, flex: 1, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
          讲座详情
        </div>
        <button className="btn-primary" style={{ height: 36, padding: '0 16px' }} onClick={onQuickCheckin}>
          <Camera size={15} /> 记录本次听讲打卡
        </button>
      </div>

      <div style={{ flex: 1, overflowY: 'auto', padding: 20, display: 'flex', flexDirection: 'column', gap: 16 }}>
        {l.posterUrl && (
          <div
            onClick={() => onZoomPoster(l.posterUrl)}
            style={{
              position: 'relative',
              borderRadius: 18,
              overflow: 'hidden',
              cursor: 'zoom-in',
              background: 'var(--bg-subtle)',
            }}
          >
            <img src={l.posterUrl} alt={l.title} style={{ width: '100%', maxHeight: 360, objectFit: 'contain', display: 'block' }} />
            <span
              className="soft-pill"
              style={{
                position: 'absolute',
                right: 12,
                bottom: 12,
                background: 'rgba(0,0,0,0.55)',
                color: '#fff',
              }}
            >
              <ZoomIn size={13} /> 点击放大海报
            </span>
          </div>
        )}

        <div>
          {l.series && <span className="soft-pill blue" style={{ marginBottom: 8 }}>{l.series}</span>}
          <h2 style={{ margin: '4px 0 0', fontSize: 20, lineHeight: 1.38 }} className="selectable">
            {l.title}
          </h2>
        </div>

        {/* BiliPai 一排圆润快捷操作按钮 */}
        <div style={{ display: 'flex', justifyContent: 'space-around', padding: '4px 0' }}>
          <QuickAction
            Icon={Bookmark}
            label={item.isInterested ? '已想听' : '想听'}
            active={item.isInterested}
            accent="var(--amber)"
            onClick={onToggleInterested}
          />
          <QuickAction
            Icon={Calendar}
            label={item.calendarAdded ? '已导出日历' : '加日历'}
            active={item.calendarAdded}
            accent="var(--mint)"
            onClick={onAddCalendar}
          />
          {l.posterUrl && (
            <QuickAction
              Icon={Sparkles}
              label={
                isBusy
                  ? '识图中…'
                  : hasByokKey
                    ? hasSchedule
                      ? 'AI 重读'
                      : 'AI 精读'
                    : hasSchedule
                      ? '重新识图'
                      : '识图提时间'
              }
              active={true}
              accent="var(--brand-primary)"
              onClick={() => {
                if (!isBusy) onParsePoster();
              }}
            />
          )}
          <QuickAction
            Icon={ExternalLink}
            label="看官网"
            onClick={() => window.xtuDesktop.openExternal(l.sourceUrl)}
          />
        </div>

        {/* 讲座信息卡片 */}
        <div className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
          <DetailRow Icon={User} label="主讲人" value={l.speaker || '见上方海报'} />
          <div style={{ height: 1, background: 'var(--divider)' }} />
          <DetailRow Icon={Calendar} label="开讲时间" value={l.eventTime || '点击上方「识图提时间」自动提取'} />
          <div style={{ height: 1, background: 'var(--divider)' }} />
          <DetailRow Icon={MapPin} label="讲座地点" value={l.location || '见上方海报'} />
          {l.meetingId && (
            <>
              <div style={{ height: 1, background: 'var(--divider)' }} />
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                <DetailRow Icon={Video} label="腾讯会议号" value={l.meetingId} />
                <button
                  className="soft-pill blue bounce-btn"
                  style={{ border: 'none', cursor: 'pointer' }}
                  onClick={() => {
                    void window.xtuDesktop.copyToClipboard(l.meetingId);
                    onToast(`已复制会议号 ${l.meetingId}`, 'success');
                  }}
                >
                  <Copy size={12} /> 复制
                </button>
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
};

const QuickAction: React.FC<{
  Icon: React.FC<{ size?: number }>;
  label: string;
  active?: boolean;
  accent?: string;
  onClick: () => void;
}> = ({ Icon, label, active, accent = 'var(--brand-primary)', onClick }) => (
  <button
    onClick={onClick}
    className="bounce-btn"
    style={{
      border: 'none',
      background: 'transparent',
      display: 'flex',
      flexDirection: 'column',
      alignItems: 'center',
      gap: 6,
      color: active ? accent : 'var(--text-secondary)',
    }}
  >
    <div
      style={{
        width: 46,
        height: 46,
        borderRadius: '50%',
        background: active ? `color-mix(in srgb, ${accent} 16%, transparent)` : 'var(--bg-subtle)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
      }}
    >
      <Icon size={20} />
    </div>
    <span style={{ fontSize: 12, fontWeight: active ? 600 : 500 }}>{label}</span>
  </button>
);

const DetailRow: React.FC<{ Icon: React.FC<{ size?: number }>; label: string; value: string }> = ({
  Icon,
  label,
  value,
}) => (
  <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
    <div style={{ color: 'var(--text-secondary)', flexShrink: 0 }}>
      <Icon size={17} />
    </div>
    <div>
      <div style={{ fontSize: 11.5, color: 'var(--text-secondary)' }}>{label}</div>
      <div style={{ fontSize: 14, fontWeight: 600, marginTop: 2 }} className="selectable">
        {value}
      </div>
    </div>
  </div>
);
