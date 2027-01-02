import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  Calendar,
  Check,
  ChevronDown,
  ChevronUp,
  ClipboardPaste,
  Copy,
  Edit3,
  ExternalLink,
  Image as ImageIcon,
  Mail,
  Plus,
  RefreshCw,
  Search,
  Settings,
  Sparkles,
  Star,
  Trash2,
  X,
} from 'lucide-react';
import {
  parseDisciplineTagList,
  STANDARD_LAW_DISCIPLINES,
} from '../../shared/lawDisciplineClassifier';
import { expandedDisciplineLabel, matchLawFuzzyScore } from '../../shared/lawFuzzySearch';
import { daysUntilDeadline } from '../../shared/lectureStatus';
import {
  TRACK_STATUS_LABELS,
  type CfpWithState,
  type DailyPaperWithState,
  type ParsedCfpDraft,
  type TrackStatus,
} from '../../shared/types';
import { BiliPaiRefreshContainer, useMeasuredHeaderHeight } from '../components/BiliPaiRefreshPill';
import {
  DailyPaperDetailView,
  DailyPapersListView,
  filterDailyPapers,
  PAPER_FILTER_ALL,
  PAPER_FILTER_BOOKMARKED,
} from '../components/DailyPapersSection';
import { LiquidScrollableFilterBar, LiquidSegmentedTabs } from '../components/LiquidSegmentedTabs';
import { SmoothOverlayDrawer } from '../components/SmoothOverlayDrawer';

type CfpChannelMode = 'CFPS' | 'PAPERS';
type CfpSegment = 'ALL' | '会议' | '期刊' | '比赛' | 'MINE';

interface CfpsPageProps {
  cfps: CfpWithState[];
  dailyPapers: DailyPaperWithState[];
  isSyncing: boolean;
  lastRefreshSucceeded: boolean;
  isSyncingPapers: boolean;
  lastPapersRefreshSucceeded: boolean;
  hasPkulawApiKey?: boolean;
  isBusy: boolean;
  manualModalSeed: string | null;
  onOpenSettings: () => void;
  onRefreshCfps: () => void;
  onRefreshPapers: () => void;
  onOpenManualModal: (seed: string) => void;
  onCloseManualModal: () => void;
  onUpdateTrack: (id: string, status: TrackStatus, note: string) => void;
  onUpdateDisciplineTags: (id: string, tags: string[]) => void;
  onAddCalendar: (id: string) => void;
  onSaveManualCfp: (draft: ParsedCfpDraft) => Promise<void>;
  onDeleteManualCfp: (id: string) => void;
  onMarkPaperRead: (id: string) => void;
  onTogglePaperBookmark: (id: string) => void;
  onUpdatePaperNote: (id: string, note: string) => void;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

export const CfpsPage: React.FC<CfpsPageProps> = ({
  cfps,
  dailyPapers,
  isSyncing,
  lastRefreshSucceeded,
  isSyncingPapers,
  lastPapersRefreshSucceeded,
  hasPkulawApiKey = false,
  manualModalSeed,
  onOpenSettings,
  onRefreshCfps,
  onRefreshPapers,
  onOpenManualModal,
  onCloseManualModal,
  onUpdateTrack,
  onUpdateDisciplineTags,
  onAddCalendar,
  onSaveManualCfp,
  onDeleteManualCfp,
  onMarkPaperRead,
  onTogglePaperBookmark,
  onUpdatePaperNote,
  onToast,
}) => {
  const [channelMode, setChannelMode] = useState<CfpChannelMode>('CFPS');
  const [searchQuery, setSearchQuery] = useState('');
  const [segment, setSegment] = useState<CfpSegment>('ALL');
  const [showExpired, setShowExpired] = useState(false);
  const [detailId, setDetailId] = useState<string | null>(null);
  const [paperDetailId, setPaperDetailId] = useState<string | null>(null);
  const [papersBookmarkedOnly, setPapersBookmarkedOnly] = useState(false);
  const [selectedPaperDiscipline, setSelectedPaperDiscipline] = useState<string>(PAPER_FILTER_ALL);
  const [headerScrolled, setHeaderScrolled] = useState(false);
  const [headerRef, headerHeight] = useMeasuredHeaderHeight(164);

  const bookmarkedPapersCount = useMemo(
    () => dailyPapers.filter((p) => p.isBookmarked).length,
    [dailyPapers]
  );

  const paperFilterOptions = useMemo(
    () => [PAPER_FILTER_ALL, PAPER_FILTER_BOOKMARKED, ...STANDARD_LAW_DISCIPLINES],
    []
  );
  const activePaperFilter = papersBookmarkedOnly ? PAPER_FILTER_BOOKMARKED : selectedPaperDiscipline;
  const filteredPapers = useMemo(
    () => filterDailyPapers(dailyPapers, searchQuery, activePaperFilter),
    [dailyPapers, searchQuery, activePaperFilter]
  );

  useEffect(() => {
    setHeaderScrolled(false);
  }, [channelMode]);

  const expandedLabel = useMemo(() => expandedDisciplineLabel(searchQuery), [searchQuery]);

  const { activeList, expiredList } = useMemo(() => {
    const hasQuery = Boolean(searchQuery.trim());
    const now = new Date();
    const active: Array<{ item: CfpWithState; days: number | null; score: number }> = [];
    const expired: Array<{ item: CfpWithState; days: number | null; score: number }> = [];

    for (const item of cfps) {
      const segOk =
        segment === 'ALL'
          ? true
          : segment === 'MINE'
            ? item.trackStatus !== 'NONE'
            : item.cfp.category === segment;
      if (!segOk) continue;

      const score = hasQuery
        ? matchLawFuzzyScore(
            searchQuery,
            item.cfp.title,
            item.cfp.organizer,
            item.effectiveDisciplineTags,
            item.cfp.category,
            item.cfp.requirements,
            item.cfp.targetAudience || ''
          )
        : 1;
      if (score <= 0) continue;

      const days = daysUntilDeadline(item.cfp.deadline, now);
      if (days !== null && days < 0) expired.push({ item, days, score });
      else active.push({ item, days, score });
    }

    if (hasQuery) {
      active.sort((a, b) => b.score - a.score || (a.days ?? 99999) - (b.days ?? 99999));
      expired.sort((a, b) => b.score - a.score || (b.days ?? -99999) - (a.days ?? -99999));
    } else {
      active.sort((a, b) => (a.days === null ? 1 : 0) - (b.days === null ? 1 : 0) || (a.days ?? 99999) - (b.days ?? 99999));
      expired.sort((a, b) => (b.days ?? -99999) - (a.days ?? -99999));
    }
    return { activeList: active, expiredList: expired };
  }, [cfps, searchQuery, segment]);

  const activeDetail = useMemo(
    () => (detailId ? cfps.find((c) => c.cfp.id === detailId) ?? null : null),
    [cfps, detailId]
  );

  const activePaperDetail = useMemo(
    () => (paperDetailId ? dailyPapers.find((p) => p.paper.id === paperDetailId) ?? null : null),
    [dailyPapers, paperDetailId]
  );

  return (
    <div style={{ position: 'relative', display: 'flex', flexDirection: 'column', height: '100%', minHeight: 0 }}>
      {/* 顶部悬浮渐进模糊标签栏（搜索胶囊 + 法学征文/每日论文切换 + 二级筛选轨） */}
      <div ref={headerRef} className={`floating-blur-header ${headerScrolled ? 'is-scrolled' : ''}`}>
        {/* 顶部栏：齿轮设置 + 搜索胶囊 + 刷新 + 上下文动作键 */}
        <div style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '6px 22px 10px' }}>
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
            placeholder={
              channelMode === 'CFPS'
                ? '搜征文、期刊或学科（如民商法、数字法）…'
                : '搜核心论文篇名、作者、期刊或学科（如刑法、数字法）…'
            }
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
          className="glass-circle-btn"
          title={
            channelMode === 'CFPS'
              ? '刷新最新征文'
              : hasPkulawApiKey
                ? '调用北大法宝 API 即时推送新核心论文'
                : '同步云端定时核心论文'
          }
          onClick={channelMode === 'CFPS' ? onRefreshCfps : onRefreshPapers}
          disabled={channelMode === 'CFPS' ? isSyncing : isSyncingPapers}
        >
          <RefreshCw
            size={17}
            style={{
              animation: (channelMode === 'CFPS' ? isSyncing : isSyncingPapers)
                ? 'spinArc 0.8s linear infinite'
                : 'none',
            }}
          />
        </button>

        {channelMode === 'CFPS' ? (
          <button
            className="btn-primary"
            style={{ height: 40, padding: '0 16px' }}
            onClick={() => onOpenManualModal('')}
          >
            <Plus size={17} /> 录入征文
          </button>
        ) : (
          <button
            className="btn-outline"
            style={{
              height: 40,
              padding: '0 14px',
              color: papersBookmarkedOnly ? 'var(--amber)' : undefined,
            }}
            onClick={() => setPapersBookmarkedOnly((v) => !v)}
          >
            <Star size={15} fill={papersBookmarkedOnly ? 'currentColor' : 'none'} />
            {bookmarkedPapersCount > 0 ? `已收藏 ${bookmarkedPapersCount}` : '已收藏'}
          </button>
        )}
      </div>

      {/* 顶部左右液态滑块分段切换（参照「院务」频道）：法学征文 | 每日论文 */}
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
            { value: 'CFPS' as const, label: `法学征文 · ${activeList.length}` },
            { value: 'PAPERS' as const, label: `每日论文 · ${dailyPapers.length}` },
          ]}
          selected={channelMode}
          onSelect={setChannelMode}
          tabMinWidth={128}
        />

        {channelMode === 'CFPS' ? (
          <LiquidSegmentedTabs
            items={[
              { value: 'ALL', label: '全部' },
              { value: '会议', label: '会议' },
              { value: '期刊', label: '期刊' },
              { value: '比赛', label: '比赛' },
              { value: 'MINE', label: '我的' },
            ]}
            selected={segment}
            onSelect={setSegment}
            tabMinWidth={64}
          />
        ) : (
          <LiquidScrollableFilterBar
            items={paperFilterOptions.map((opt) => ({
              value: opt,
              label:
                opt === PAPER_FILTER_BOOKMARKED && bookmarkedPapersCount > 0
                  ? `已收藏 (${bookmarkedPapersCount})`
                  : opt,
            }))}
            selected={activePaperFilter}
            onSelect={(opt) => {
              if (opt === PAPER_FILTER_BOOKMARKED) {
                setPapersBookmarkedOnly(true);
              } else {
                setPapersBookmarkedOnly(false);
                setSelectedPaperDiscipline(opt);
              }
            }}
          />
        )}

        {expandedLabel && searchQuery.trim() && (
          <span className="soft-pill blue">
            已按「{expandedLabel}」广义学科语义扩展检索 · 命中{' '}
            {channelMode === 'CFPS' ? `${activeList.length + expiredList.length} 条` : `${filteredPapers.length} 篇`}
          </span>
        )}
      </div>
      </div>

      {channelMode === 'PAPERS' ? (
        <DailyPapersListView
          filtered={filteredPapers}
          searchQuery={searchQuery}
          activeFilter={activePaperFilter}
          isSyncing={isSyncingPapers}
          lastRefreshSucceeded={lastPapersRefreshSucceeded}
          hasPkulawApiKey={hasPkulawApiKey}
          indicatorTopOffset={Math.max(0, headerHeight - 6)}
          topContentPadding={headerHeight + 4}
          onScrolledChange={setHeaderScrolled}
          onRefresh={onRefreshPapers}
          onOpenDetail={(id) => setPaperDetailId(id)}
          onToggleBookmark={onTogglePaperBookmark}
        />
      ) : (
        <BiliPaiRefreshContainer
          isRefreshing={isSyncing}
          lastRefreshSucceeded={lastRefreshSucceeded}
          onRefresh={onRefreshCfps}
          pullingText="下拉检索最新征文"
          releaseText="松手立即检索"
          refreshingText="正在检索最新征文…"
          completedText="已更新最新征文"
          indicatorTopOffset={Math.max(0, headerHeight - 6)}
          topContentPadding={headerHeight + 4}
          onScrolledChange={setHeaderScrolled}
        >
        {activeList.length === 0 && expiredList.length === 0 ? (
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
              {segment === 'MINE' ? '还没有追踪任何征文' : '暂时没有匹配的征文'}
            </div>
            <div style={{ fontSize: 13 }}>下拉刷新可检索最新征文，或点右上角「录入征文」粘贴文字/传截图</div>
          </div>
        ) : (
          <div style={{ padding: '6px 22px 28px', display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(auto-fill, minmax(360px, 1fr))',
                gap: 14,
              }}
            >
              {activeList.map(({ item, days }) => (
                <CfpCard key={item.cfp.id} item={item} daysLeft={days} onClick={() => setDetailId(item.cfp.id)} />
              ))}
            </div>

            {expiredList.length > 0 && (
              <div>
                <button
                  className="btn-ghost"
                  style={{ margin: '6px auto 12px', display: 'flex' }}
                  onClick={() => setShowExpired((v) => !v)}
                >
                  {showExpired || searchQuery.trim() ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
                  已过截稿日期（{expiredList.length} 条）
                </button>
                {(showExpired || Boolean(searchQuery.trim())) && (
                  <div
                    style={{
                      display: 'grid',
                      gridTemplateColumns: 'repeat(auto-fill, minmax(360px, 1fr))',
                      gap: 14,
                    }}
                  >
                    {expiredList.map(({ item, days }) => (
                      <CfpCard key={item.cfp.id} item={item} daysLeft={days} expired onClick={() => setDetailId(item.cfp.id)} />
                    ))}
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </BiliPaiRefreshContainer>
      )}

      {/* 征文详情抽屉 */}
      <SmoothOverlayDrawer open={Boolean(activeDetail)} onClose={() => setDetailId(null)}>
        {activeDetail && (
          <CfpDetailView
            item={activeDetail}
            onBack={() => setDetailId(null)}
            onUpdateTrack={(status, note) => onUpdateTrack(activeDetail.cfp.id, status, note)}
            onUpdateDisciplineTags={(tags) => onUpdateDisciplineTags(activeDetail.cfp.id, tags)}
            onAddCalendar={() => onAddCalendar(activeDetail.cfp.id)}
            onDelete={() => {
              setDetailId(null);
              onDeleteManualCfp(activeDetail.cfp.id);
            }}
            onToast={onToast}
          />
        )}
      </SmoothOverlayDrawer>

      {/* 每日核心论文纯阅读抽屉（无外链跳转） */}
      <SmoothOverlayDrawer open={Boolean(activePaperDetail)} onClose={() => setPaperDetailId(null)}>
        {activePaperDetail && (
          <DailyPaperDetailView
            item={activePaperDetail}
            onBack={() => setPaperDetailId(null)}
            onMarkRead={() => onMarkPaperRead(activePaperDetail.paper.id)}
            onToggleBookmark={() => onTogglePaperBookmark(activePaperDetail.paper.id)}
            onSaveNote={(note) => onUpdatePaperNote(activePaperDetail.paper.id, note)}
            onToast={onToast}
          />
        )}
      </SmoothOverlayDrawer>

      {/* 手动录入 / 截图离线 OCR 弹窗 */}
      {manualModalSeed !== null && (
        <AddCfpModal
          initialSeed={manualModalSeed}
          onClose={onCloseManualModal}
          onSave={onSaveManualCfp}
        />
      )}
    </div>
  );
};

const CfpCard: React.FC<{
  item: CfpWithState;
  daysLeft: number | null;
  expired?: boolean;
  onClick: () => void;
}> = React.memo(({ item, daysLeft, expired, onClick }) => {
  const c = item.cfp;
  const audienceLabel = c.targetAudience || '待确认';
  const audienceTone = expired
    ? 'muted'
    : audienceLabel === '研究生可投' || audienceLabel === '在校学生'
      ? 'green'
      : audienceLabel === '不限对象'
        ? 'blue'
        : 'muted';
  const urgencyBg = expired
    ? 'var(--bg-subtle)'
    : daysLeft !== null && daysLeft <= 3
      ? 'var(--coral-bg)'
      : daysLeft !== null && daysLeft <= 14
        ? 'var(--amber-bg)'
        : 'var(--primary-container)';
  const urgencyColor = expired
    ? 'var(--text-secondary)'
    : daysLeft !== null && daysLeft <= 3
      ? 'var(--coral-text)'
      : daysLeft !== null && daysLeft <= 14
        ? 'var(--amber-text)'
        : 'var(--on-primary-container)';

  return (
    <article
      onClick={onClick}
      className={`glass-card glass-card-interactive ${expired ? 'expired-card' : ''}`}
      style={{ padding: 15, display: 'flex', gap: 14, alignItems: 'center' }}
    >
      <div
        style={{
          width: 68,
          height: 68,
          borderRadius: 16,
          background: urgencyBg,
          color: urgencyColor,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          flexShrink: 0,
        }}
      >
        <div style={{ fontSize: daysLeft !== null && Math.abs(daysLeft) > 99 ? 14 : 17, fontWeight: 800 }}>
          {daysLeft === null ? '长期' : daysLeft < 0 ? '已截稿' : daysLeft === 0 ? '今日' : `${daysLeft}天`}
        </div>
        <div style={{ fontSize: 11, opacity: 0.85, marginTop: 2 }}>
          {daysLeft === null ? '征稿中' : daysLeft < 0 ? c.deadline?.slice(5) : '剩余'}
        </div>
      </div>

      <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 6 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
          <span className="soft-pill muted">{c.category}</span>
          <span className={`soft-pill ${audienceTone}`}>{audienceLabel}</span>
          {parseDisciplineTagList(item.effectiveDisciplineTags).slice(0, 2).map((t) => (
            <span key={t} style={{ fontSize: 11.5, color: 'var(--text-secondary)' }}>
              {t}
            </span>
          ))}
          {item.trackStatus !== 'NONE' && (
            <span className="soft-pill green" style={{ marginLeft: 'auto' }}>
              {TRACK_STATUS_LABELS[item.trackStatus]}
            </span>
          )}
        </div>
        <div
          style={{
            fontSize: 14.5,
            fontWeight: 700,
            lineHeight: 1.38,
            display: '-webkit-box',
            WebkitLineClamp: 2,
            WebkitBoxOrient: 'vertical',
            overflow: 'hidden',
          }}
        >
          {c.title}
        </div>
        <div
          style={{
            fontSize: 12,
            color: 'var(--text-secondary)',
            whiteSpace: 'nowrap',
            overflow: 'hidden',
            textOverflow: 'ellipsis',
          }}
        >
          {[c.organizer, c.deadline ? `截稿 ${c.deadline}` : ''].filter(Boolean).join(' · ') || '查看投稿详情'}
        </div>
      </div>
    </article>
  );
});

function toggleDisciplineTag(current: string[], clicked: string): string[] {
  if (clicked === '法学综合') return ['法学综合'];
  const list = current.filter((t) => t !== '法学综合');
  if (list.includes(clicked)) {
    const next = list.filter((t) => t !== clicked);
    return next.length > 0 ? next : ['法学综合'];
  }
  const next = list.length >= 3 ? [...list.slice(1), clicked] : [...list, clicked];
  return next;
}

const CfpDetailView: React.FC<{
  item: CfpWithState;
  onBack: () => void;
  onUpdateTrack: (status: TrackStatus, note: string) => void;
  onUpdateDisciplineTags: (tags: string[]) => void;
  onAddCalendar: () => void;
  onDelete: () => void;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}> = ({ item, onBack, onUpdateTrack, onUpdateDisciplineTags, onAddCalendar, onDelete, onToast }) => {
  const c = item.cfp;
  const currentTags = useMemo(() => {
    const list = parseDisciplineTagList(item.effectiveDisciplineTags);
    return list.length > 0 ? list : ['法学综合'];
  }, [item.effectiveDisciplineTags]);
  const [status, setStatus] = useState<TrackStatus>(item.trackStatus);
  const [note, setNote] = useState(item.personalNote);
  const [editingTags, setEditingTags] = useState(false);
  const [draftTags, setDraftTags] = useState<string[]>(currentTags);
  const [customTagInput, setCustomTagInput] = useState('');

  useEffect(() => {
    setStatus(item.trackStatus);
    setNote(item.personalNote);
    setEditingTags(false);
    setDraftTags(currentTags);
    setCustomTagInput('');
  }, [item.cfp.id, item.trackStatus, item.personalNote, currentTags]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '14px 20px', borderBottom: '1px solid var(--divider)' }}>
        <button className="glass-circle-btn" onClick={onBack}>
          <ArrowLeft size={18} />
        </button>
        <div style={{ fontSize: 16, fontWeight: 700, flex: 1 }}>征文详情</div>
        {c.isManualWechat && (
          <button className="btn-ghost" style={{ color: 'var(--coral)' }} onClick={onDelete}>
            <Trash2 size={16} /> 删除
          </button>
        )}
      </div>

      <div style={{ flex: 1, overflowY: 'auto', padding: 20, display: 'flex', flexDirection: 'column', gap: 16 }}>
        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
          <span className="soft-pill blue">{c.category}</span>
          <span
            className={`soft-pill ${
              c.targetAudience === '研究生可投' || c.targetAudience === '在校学生'
                ? 'green'
                : c.targetAudience === '不限对象'
                  ? 'blue'
                  : 'muted'
            }`}
          >
            {c.targetAudience || '待确认'}
          </span>
          {currentTags.map((t) => (
            <span key={t} className="soft-pill muted">{t}</span>
          ))}
          <button
            className="soft-pill blue bounce-btn"
            style={{ border: 'none', cursor: 'pointer', padding: '4px 10px' }}
            onClick={() => {
              setDraftTags(currentTags);
              setEditingTags((v) => !v);
            }}
          >
            <Edit3 size={12} /> {editingTags ? '收起' : '修改学科'}
          </button>
        </div>

        {editingTags && (
          <div className="glass-card" style={{ padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ fontSize: 12.5, color: 'var(--text-secondary)' }}>
              点击选择学科方向（最多 3 个，保存后永久生效、同步不覆盖）：
            </div>
            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
              {STANDARD_LAW_DISCIPLINES.map((tag) => {
                const active = draftTags.includes(tag);
                return (
                  <button
                    key={tag}
                    onClick={() => setDraftTags((prev) => toggleDisciplineTag(prev, tag))}
                    className={`soft-pill bounce-btn ${active ? 'blue' : 'muted'}`}
                    style={{
                      border: 'none',
                      cursor: 'pointer',
                      padding: '5px 11px',
                      background: active ? 'var(--brand-primary)' : undefined,
                      color: active ? '#fff' : undefined,
                    }}
                  >
                    {tag}
                  </button>
                );
              })}
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              <input
                className="field-input"
                style={{ height: 34, fontSize: 12.5 }}
                value={customTagInput}
                onChange={(e) => setCustomTagInput(e.target.value)}
                placeholder="补充自定义细分学科（选填，如 财税法）"
              />
              <button
                className="btn-primary"
                style={{ height: 34, padding: '0 14px', fontSize: 12.5, flexShrink: 0 }}
                onClick={() => {
                  const extra = parseDisciplineTagList(customTagInput);
                  const merged =
                    extra.length > 0
                      ? Array.from(new Set([...draftTags.filter((t) => t !== '法学综合'), ...extra])).slice(0, 3)
                      : draftTags;
                  onUpdateDisciplineTags(merged.length > 0 ? merged : ['法学综合']);
                  setEditingTags(false);
                }}
              >
                <Check size={13} /> 保存
              </button>
            </div>
          </div>
        )}
        <h2 style={{ margin: 0, fontSize: 20, lineHeight: 1.38 }} className="selectable">
          {c.title}
        </h2>

        <div className="glass-card" style={{ padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div style={{ fontSize: 13 }}>
            <span style={{ color: 'var(--text-secondary)' }}>参与对象：</span>
            <strong>{c.targetAudience || '待确认'}</strong>
          </div>
          <div style={{ fontSize: 13 }}>
            <span style={{ color: 'var(--text-secondary)' }}>主办单位：</span>
            <strong className="selectable">{c.organizer || '见原通知'}</strong>
          </div>
          <div style={{ fontSize: 13 }}>
            <span style={{ color: 'var(--text-secondary)' }}>截稿日期：</span>
            <strong style={{ color: 'var(--brand-primary)' }}>{c.deadline || '未明确注明 / 常年征稿'}</strong>
          </div>
          {c.email && (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 13 }}>
              <span>
                <span style={{ color: 'var(--text-secondary)' }}>投稿邮箱：</span>
                <strong className="selectable">{c.email}</strong>
              </span>
              <button
                className="soft-pill blue bounce-btn"
                style={{ border: 'none', cursor: 'pointer' }}
                onClick={() => {
                  void window.xtuDesktop.copyToClipboard(c.email);
                  onToast(`已复制邮箱 ${c.email}`, 'success');
                }}
              >
                <Copy size={12} /> 复制邮箱
              </button>
            </div>
          )}
          {c.requirements && (
            <div style={{ fontSize: 13, lineHeight: 1.6, color: 'var(--text-secondary)' }} className="selectable">
              <strong style={{ color: 'var(--text-primary)' }}>投稿要求：</strong>
              {c.requirements}
            </div>
          )}
          <div style={{ display: 'flex', gap: 10, paddingTop: 4 }}>
            <button className="btn-outline" style={{ flex: 1, height: 38 }} onClick={onAddCalendar}>
              <Calendar size={15} /> {item.calendarAdded ? '已导出截稿日历' : '加截稿日历提醒'}
            </button>
            {c.sourceUrl && (
              <button
                className="btn-outline"
                style={{ flex: 1, height: 38 }}
                onClick={() => window.xtuDesktop.openExternal(c.sourceUrl)}
              >
                <ExternalLink size={15} /> 查看原通知
              </button>
            )}
          </div>
        </div>

        {/* 个人投稿进度与笔记 */}
        <div className="glass-card" style={{ padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div style={{ fontSize: 14, fontWeight: 700 }}>我的投稿进度与选题笔记</div>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            {(['NONE', 'WATCHING', 'DRAFTING', 'SUBMITTED', 'ACCEPTED'] as TrackStatus[]).map((st) => (
              <button
                key={st}
                onClick={() => setStatus(st)}
                className={`soft-pill bounce-btn ${status === st ? 'blue' : 'muted'}`}
                style={{ border: 'none', cursor: 'pointer', padding: '6px 12px' }}
              >
                {TRACK_STATUS_LABELS[st]}
              </button>
            ))}
          </div>
          <textarea
            className="field-textarea"
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="记录拟定题目、写作进展或导师意见…"
          />
          <button
            className="btn-primary"
            onClick={() => onUpdateTrack(status, note)}
          >
            <Mail size={15} /> 保存追踪进度
          </button>
        </div>
      </div>
    </div>
  );
};

const AddCfpModal: React.FC<{
  initialSeed: string;
  onClose: () => void;
  onSave: (draft: ParsedCfpDraft) => Promise<void>;
}> = ({ initialSeed, onClose, onSave }) => {
  const [rawInput, setRawInput] = useState(initialSeed);
  const [draft, setDraft] = useState<ParsedCfpDraft>({
    title: '',
    category: '会议',
    organizer: '',
    disciplineTags: '法学综合',
    deadline: '',
    email: '',
    requirements: '',
    sourceUrl: '',
    parseMethodNote: '',
  });
  const [tip, setTip] = useState('粘贴微信征文文字/链接，或直接拖入 / Ctrl+V 粘贴征文截图（免配置自带 Windows 离线中文 OCR）。');
  const [tipIsError, setTipIsError] = useState(false);
  const [parsing, setParsing] = useState(false);
  const [saving, setSaving] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const runParseText = async (text: string) => {
    if (!text.trim()) return;
    setParsing(true);
    setTipIsError(false);
    setTip('正在智能提取征文标题、截稿日期与投稿邮箱…');
    try {
      const parsed = await window.xtuDesktop.parseCfpText(text);
      setDraft(parsed);
      setTip(parsed.parseMethodNote || '✓ 提取完成，确认后点保存即可');
    } catch (err) {
      setTipIsError(true);
      setTip(`✗ ${(err as Error).message}`);
    } finally {
      setParsing(false);
    }
  };

  const runParseImageDataUrl = async (dataUrl: string, mime: string) => {
    setParsing(true);
    setTipIsError(false);
    setTip('正在识别截图文字并抽取征文信息，请稍候…');
    try {
      const parsed = await window.xtuDesktop.parseCfpImage(dataUrl, mime);
      setDraft(parsed);
      setTip(parsed.parseMethodNote || '✓ 截图识别完成，请核对标题与截稿日期');
    } catch (err) {
      setTipIsError(true);
      setTip(`✗ ${(err as Error).message}`);
    } finally {
      setParsing(false);
    }
  };

  useEffect(() => {
    if (initialSeed.trim()) {
      void runParseText(initialSeed);
    }
  }, [initialSeed]);

  // 支持 Esc 关闭与 Ctrl+V 直接粘贴微信征文截图！
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    const onPaste = (e: ClipboardEvent) => {
      const items = e.clipboardData?.items;
      if (!items) return;
      for (const item of items) {
        if (item.type.startsWith('image/')) {
          const file = item.getAsFile();
          if (file) {
            const reader = new FileReader();
            reader.onload = () => {
              if (typeof reader.result === 'string') {
                void runParseImageDataUrl(reader.result, file.type);
              }
            };
            reader.readAsDataURL(file);
            return;
          }
        }
      }
    };
    window.addEventListener('keydown', onKey);
    window.addEventListener('paste', onPaste);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener('paste', onPaste);
    };
  }, [onClose]);

  const handleFilePicked = (file: File | undefined) => {
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      setTipIsError(true);
      setTip('请拖入或选择图片文件（JPG / PNG / WebP）以进行离线识图');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        void runParseImageDataUrl(reader.result, file.type || 'image/png');
      }
    };
    reader.readAsDataURL(file);
  };

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        top: 40,
        zIndex: 80,
        background: 'var(--scrim)',
        backdropFilter: 'blur(4px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 20,
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div
        className="glass-card"
        style={{
          width: 'min(580px, 100%)',
          maxHeight: 'calc(100vh - 96px)',
          borderRadius: 26,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          animation: 'popIn 0.25s var(--spring-snappy)',
        }}
        onDragOver={(e) => e.preventDefault()}
        onDrop={(e) => {
          e.preventDefault();
          handleFilePicked(e.dataTransfer.files[0]);
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '16px 20px', borderBottom: '1px solid var(--divider)' }}>
          <strong style={{ fontSize: 16 }}>添加一条法学征文</strong>
          <button className="btn-ghost" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div style={{ flex: 1, overflowY: 'auto', padding: 20, display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div
            style={{
              background: tipIsError ? 'var(--coral-bg)' : 'var(--bg-subtle)',
              color: tipIsError ? 'var(--coral-text)' : 'var(--text-secondary)',
              borderRadius: 12,
              padding: '9px 12px',
              fontSize: 12.5,
            }}
          >
            {tip}
          </div>

          <div style={{ display: 'flex', gap: 8 }}>
            <button
              className="btn-outline"
              style={{ flex: 1, height: 38 }}
              disabled={parsing}
              onClick={async () => {
                const imgUrl = await window.xtuDesktop.readClipboardImageDataUrl();
                if (imgUrl) {
                  void runParseImageDataUrl(imgUrl, 'image/png');
                  return;
                }
                const clip = await window.xtuDesktop.readClipboardText();
                if (clip) {
                  setRawInput(clip);
                  void runParseText(clip);
                } else {
                  setTipIsError(true);
                  setTip('剪贴板暂无文字或截图，请先到微信复制征文正文或截图');
                }
              }}
            >
              <ClipboardPaste size={15} /> 贴剪贴板
            </button>
            <button
              className="btn-outline"
              style={{ flex: 1, height: 38 }}
              disabled={parsing}
              onClick={() => fileInputRef.current?.click()}
            >
              <ImageIcon size={15} /> 传截图（免 Key OCR）
            </button>
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={(e) => handleFilePicked(e.target.files?.[0])}
            />
            <button
              className="btn-primary"
              style={{ flex: 1, height: 38 }}
              disabled={parsing || !rawInput.trim()}
              onClick={() => void runParseText(rawInput)}
            >
              <Sparkles size={15} /> {parsing ? '识别中…' : '智能提取'}
            </button>
          </div>

          <textarea
            className="field-textarea"
            value={rawInput}
            onChange={(e) => setRawInput(e.target.value)}
            placeholder="粘贴微信征文链接或正文，也可以直接拖拽图片到此窗口或按 Ctrl+V 粘贴截图…"
          />

          <div style={{ height: 1, background: 'var(--divider)' }} />

          <input
            className="field-input"
            value={draft.title}
            onChange={(e) => setDraft({ ...draft, title: e.target.value })}
            placeholder="征文名称（必填）"
          />

          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <LiquidSegmentedTabs
              items={[
                { value: '会议', label: '会议' },
                { value: '期刊', label: '期刊' },
                { value: '比赛', label: '比赛' },
              ]}
              selected={draft.category}
              onSelect={(category) => setDraft({ ...draft, category })}
              tabMinWidth={60}
            />
            <input
              className="field-input"
              style={{ flex: 1 }}
              value={draft.deadline}
              onChange={(e) => setDraft({ ...draft, deadline: e.target.value })}
              placeholder="截稿日期 YYYY-MM-DD（选填）"
            />
          </div>

          <div style={{ display: 'flex', gap: 10 }}>
            <input
              className="field-input"
              value={draft.organizer}
              onChange={(e) => setDraft({ ...draft, organizer: e.target.value })}
              placeholder="主办单位（选填）"
            />
            <input
              className="field-input"
              value={draft.email}
              onChange={(e) => setDraft({ ...draft, email: e.target.value })}
              placeholder="投稿邮箱（选填）"
            />
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
              学科方向（可多选，最多 3 个 · 当前：{parseDisciplineTagList(draft.disciplineTags).join(' / ') || '法学综合'}）
            </div>
            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
              {STANDARD_LAW_DISCIPLINES.map((tag) => {
                const current = parseDisciplineTagList(draft.disciplineTags);
                const active = current.includes(tag);
                return (
                  <button
                    key={tag}
                    type="button"
                    onClick={() => {
                      const next = toggleDisciplineTag(current, tag);
                      setDraft({ ...draft, disciplineTags: next.join(',') });
                    }}
                    className={`soft-pill bounce-btn ${active ? 'blue' : 'muted'}`}
                    style={{
                      border: 'none',
                      cursor: 'pointer',
                      padding: '4px 10px',
                      background: active ? 'var(--brand-primary)' : undefined,
                      color: active ? '#fff' : undefined,
                    }}
                  >
                    {tag}
                  </button>
                );
              })}
            </div>
          </div>

          <input
            className="field-input"
            value={draft.requirements}
            onChange={(e) => setDraft({ ...draft, requirements: e.target.value })}
            placeholder="字数/体例/命名要求（选填）"
          />

          <button
            className="btn-primary"
            style={{ width: '100%', height: 44 }}
            disabled={saving || parsing || !draft.title.trim()}
            onClick={async () => {
              setSaving(true);
              try {
                await onSave(draft);
                onClose();
              } catch (err) {
                setTipIsError(true);
                setTip(`保存失败：${err instanceof Error ? err.message : String(err)}`);
              } finally {
                setSaving(false);
              }
            }}
          >
            {saving ? '保存中…' : '保存到我的征文并开启倒计时'}
          </button>
        </div>
      </div>
    </div>
  );
};
