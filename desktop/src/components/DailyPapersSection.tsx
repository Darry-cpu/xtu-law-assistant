import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  BookOpen,
  Copy,
  FileEdit,
  Quote,
  Star,
  User,
} from 'lucide-react';
import { STANDARD_LAW_DISCIPLINES } from '../../shared/lawDisciplineClassifier';
import { expandedDisciplineLabel, matchLawFuzzyScore } from '../../shared/lawFuzzySearch';
import type { CachedDailyPaper, DailyPaperWithState } from '../../shared/types';
import { BiliPaiRefreshContainer } from './BiliPaiRefreshPill';
import { LiquidScrollableFilterBar } from './LiquidSegmentedTabs';

/**
 * 标准中文法学引注格式：作者：《篇名》，载《期刊》XXXX年第X期
 */
export function formatPaperCitation(paper: CachedDailyPaper): string {
  const authorText = paper.authors.length > 0 ? paper.authors.join('、') : '佚名';
  const cleanTitle = paper.title.trim().replace(/^《|》$/g, '');
  const cleanJournal = (paper.journal.trim().replace(/^《|》$/g, '')) || '法学核心期刊';
  const rawIssue = (paper.issue || '').trim();
  const strippedIssue = rawIssue.replace(/^\d{4}年\s*/, '').trim();
  const issuePart = !strippedIssue
    ? ''
    : strippedIssue.startsWith('第')
      ? strippedIssue
      : /^\d+期?$/.test(strippedIssue)
        ? `第${strippedIssue.replace(/期$/, '')}期`
        : strippedIssue;
  const yearPart = paper.publishYear > 0 ? `${paper.publishYear}年` : '';
  return `${authorText}：《${cleanTitle}》，载《${cleanJournal}》${yearPart}${issuePart}`;
}

export function formatPushDateGroupTitle(pushDate: string, count: number, now: Date = new Date()): string {
  const fmt = (d: Date) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  const todayStr = fmt(now);
  const yesterday = new Date(now.getTime() - 86400_000);
  const yesterdayStr = fmt(yesterday);
  if (pushDate === todayStr) return `今日精选 · ${count} 篇`;
  if (pushDate === yesterdayStr) return `昨日精选 · ${count} 篇`;
  const m = pushDate.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (m) return `${Number(m[2])}月${Number(m[3])}日 · ${count} 篇`;
  return `${pushDate} · ${count} 篇`;
}

interface DailyPapersListViewProps {
  papers: DailyPaperWithState[];
  searchQuery: string;
  bookmarkedOnly: boolean;
  isSyncing: boolean;
  lastRefreshSucceeded: boolean;
  hasPkulawApiKey?: boolean;
  onSelectBookmarkedOnly: (v: boolean) => void;
  onRefresh: () => void;
  onOpenDetail: (id: string) => void;
  onToggleBookmark: (id: string) => void;
}

const FILTER_ALL = '全部';
const FILTER_BOOKMARKED = '已收藏';

export const DailyPapersListView: React.FC<DailyPapersListViewProps> = ({
  papers,
  searchQuery,
  bookmarkedOnly,
  isSyncing,
  lastRefreshSucceeded,
  hasPkulawApiKey = false,
  onSelectBookmarkedOnly,
  onRefresh,
  onOpenDetail,
  onToggleBookmark,
}) => {
  const [selectedDiscipline, setSelectedDiscipline] = useState<string>(FILTER_ALL);
  const activeFilter = bookmarkedOnly ? FILTER_BOOKMARKED : selectedDiscipline;
  const bookmarkedCount = useMemo(() => papers.filter((p) => p.isBookmarked).length, [papers]);
  const expandedLabel = useMemo(() => expandedDisciplineLabel(searchQuery), [searchQuery]);

  const filterOptions = useMemo(
    () => [FILTER_ALL, FILTER_BOOKMARKED, ...STANDARD_LAW_DISCIPLINES],
    []
  );

  const filtered = useMemo(() => {
    const hasQuery = Boolean(searchQuery.trim());
    const list: Array<{ item: DailyPaperWithState; score: number }> = [];
    for (const item of papers) {
      const p = item.paper;
      const catOk =
        activeFilter === FILTER_ALL
          ? true
          : activeFilter === FILTER_BOOKMARKED
            ? item.isBookmarked
            : p.disciplineTags.includes(activeFilter);
      if (!catOk) continue;

      const score = hasQuery
        ? matchLawFuzzyScore(
            searchQuery,
            p.title,
            p.authors.join(' '),
            p.journal,
            p.abstract,
            p.keywords.join(' '),
            p.disciplineTags.join(' ')
          )
        : 1;
      if (score <= 0) continue;
      list.push({ item, score });
    }

    if (hasQuery) {
      list.sort(
        (a, b) =>
          b.score - a.score ||
          b.item.paper.pushDate.localeCompare(a.item.paper.pushDate) ||
          b.item.paper.publishYear - a.item.paper.publishYear
      );
    } else {
      list.sort(
        (a, b) =>
          b.item.paper.pushDate.localeCompare(a.item.paper.pushDate) ||
          b.item.paper.publishYear - a.item.paper.publishYear ||
          a.item.paper.id.localeCompare(b.item.paper.id)
      );
    }
    return list.map((x) => x.item);
  }, [papers, searchQuery, activeFilter]);

  const groupedByDate = useMemo(() => {
    const map = new Map<string, DailyPaperWithState[]>();
    for (const item of filtered) {
      const key = item.paper.pushDate || '未知日期';
      const arr = map.get(key) || [];
      arr.push(item);
      map.set(key, arr);
    }
    return Array.from(map.entries());
  }, [filtered]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0 }}>
      {/* 与「法学征文」同源的液态玻璃凹槽筛选轨道 */}
      <div
        style={{
          display: 'flex',
          justifyContent: 'center',
          padding: '0 22px 10px',
          flexShrink: 0,
        }}
      >
        <LiquidScrollableFilterBar
          items={filterOptions.map((opt) => ({
            value: opt,
            label: opt === FILTER_BOOKMARKED && bookmarkedCount > 0 ? `已收藏 (${bookmarkedCount})` : opt,
          }))}
          selected={activeFilter}
          onSelect={(opt) => {
            if (opt === FILTER_BOOKMARKED) {
              onSelectBookmarkedOnly(true);
            } else {
              onSelectBookmarkedOnly(false);
              setSelectedDiscipline(opt);
            }
          }}
        />
      </div>

      {expandedLabel && searchQuery.trim() && (
        <div style={{ display: 'flex', justifyContent: 'center', paddingBottom: 8, flexShrink: 0 }}>
          <span className="soft-pill blue">
            已按「{expandedLabel}」广义学科语义扩展检索 · 命中 {filtered.length} 篇
          </span>
        </div>
      )}

      <BiliPaiRefreshContainer
        isRefreshing={isSyncing}
        lastRefreshSucceeded={lastRefreshSucceeded}
        onRefresh={onRefresh}
        pullingText={hasPkulawApiKey ? '下拉即时推送新核心论文' : '下拉同步云端定时论文'}
        releaseText={hasPkulawApiKey ? '松手调用北大法宝实时拉取' : '松手同步今日精选'}
        refreshingText={hasPkulawApiKey ? '正在通过北大法宝 API 实时精选 10 篇…' : '正在同步云端核心期刊论文…'}
        completedText={hasPkulawApiKey ? '已实时推送最新核心论文' : '已同步最新精选论文'}
      >
        {filtered.length === 0 ? (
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
              {activeFilter === FILTER_BOOKMARKED
                ? '还没有星标收藏的核心论文'
                : searchQuery.trim()
                  ? '未匹配到相关核心论文'
                  : '该学科暂无精选论文'}
            </div>
            <div style={{ fontSize: 13 }}>
              {hasPkulawApiKey
                ? '已接入北大法宝 API 即时模式，点击刷新即可实时推送 10 篇新核心论文'
                : '普通版每日早 08:00 定时推送 10 篇核心论文；配置北大法宝 API 可随时即时刷新'}
            </div>
          </div>
        ) : (
          <div style={{ padding: '4px 22px 28px', display: 'flex', flexDirection: 'column', gap: 18 }}>
            {groupedByDate.map(([pushDate, dayItems]) => (
              <section key={pushDate} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <BookOpen size={16} style={{ color: 'var(--brand-primary)' }} />
                  <span style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--text-primary)' }}>
                    {formatPushDateGroupTitle(pushDate, dayItems.length)}
                  </span>
                  <span style={{ fontSize: 12, color: 'var(--text-secondary)', marginLeft: 'auto' }}>
                    {pushDate}
                  </span>
                </div>

                <div
                  style={{
                    display: 'grid',
                    gridTemplateColumns: 'repeat(auto-fill, minmax(360px, 1fr))',
                    gap: 14,
                  }}
                >
                  {dayItems.map((item) => (
                    <DailyPaperCard
                      key={item.paper.id}
                      item={item}
                      onClick={() => onOpenDetail(item.paper.id)}
                      onToggleBookmark={() => onToggleBookmark(item.paper.id)}
                    />
                  ))}
                </div>
              </section>
            ))}
          </div>
        )}
      </BiliPaiRefreshContainer>
    </div>
  );
};

const DailyPaperCard: React.FC<{
  item: DailyPaperWithState;
  onClick: () => void;
  onToggleBookmark: () => void;
}> = React.memo(({ item, onClick, onToggleBookmark }) => {
  const p = item.paper;
  const unread = !item.isRead;
  const yearLabel = p.publishYear > 0 ? String(p.publishYear) : '核心';
  const issueLabel = p.issue || '核心刊';
  const tileBg = item.isBookmarked
    ? 'var(--amber-bg)'
    : unread
      ? 'var(--primary-container)'
      : 'var(--bg-subtle)';
  const tileColor = item.isBookmarked
    ? 'var(--amber-text)'
    : unread
      ? 'var(--on-primary-container)'
      : 'var(--text-secondary)';
  const authorText = p.authors.length > 0 ? p.authors.join('、') : '佚名';

  return (
    <article
      onClick={onClick}
      className="glass-card glass-card-interactive"
      style={{ padding: 15, display: 'flex', gap: 14, alignItems: 'center' }}
    >
      {/* 左侧圆角年期方块（与「法学征文」CfpCard 统一设计语言） */}
      <div
        style={{
          width: 68,
          height: 68,
          borderRadius: 16,
          background: tileBg,
          color: tileColor,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          flexShrink: 0,
        }}
      >
        <div style={{ fontSize: 16, fontWeight: 800, lineHeight: 1.1 }}>{yearLabel}</div>
        <div style={{ fontSize: 10.5, fontWeight: 600, opacity: 0.86, marginTop: 3 }}>{issueLabel}</div>
      </div>

      {/* 右侧极简信息栈 */}
      <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 6 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap', flex: 1, minWidth: 0 }}>
            <span
              className="soft-pill muted"
              style={{ maxWidth: 165, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}
            >
              {p.journal || '法学核心期刊'}
            </span>
            {p.disciplineTags[0] && (
              <span className="soft-pill green">{p.disciplineTags[0]}</span>
            )}
            <span style={{ fontSize: 11.5, color: 'var(--text-secondary)', whiteSpace: 'nowrap' }}>
              {authorText}
            </span>
            {item.personalNote && <span className="soft-pill amber">有批注</span>}
          </div>
          <button
            type="button"
            className="btn-ghost"
            title={item.isBookmarked ? '取消收藏' : '星标收藏'}
            onClick={(e) => {
              e.stopPropagation();
              onToggleBookmark();
            }}
            style={{ padding: 4, color: item.isBookmarked ? 'var(--amber)' : 'var(--text-secondary)', flexShrink: 0 }}
          >
            <Star size={16} fill={item.isBookmarked ? 'currentColor' : 'none'} />
          </button>
        </div>

        <div
          style={{
            fontSize: 14.5,
            fontWeight: unread ? 700 : 600,
            lineHeight: 1.4,
            color: 'var(--text-primary)',
            display: '-webkit-box',
            WebkitLineClamp: 2,
            WebkitBoxOrient: 'vertical',
            overflow: 'hidden',
          }}
        >
          {p.title}
        </div>

        <div
          style={{
            fontSize: 12,
            lineHeight: 1.5,
            color: 'var(--text-secondary)',
            display: '-webkit-box',
            WebkitLineClamp: 2,
            WebkitBoxOrient: 'vertical',
            overflow: 'hidden',
          }}
        >
          {p.abstract || '点击进入纯阅读详情页查看完整题录、关键词与个人阅读批注。'}
        </div>
      </div>
    </article>
  );
});

export const DailyPaperDetailView: React.FC<{
  item: DailyPaperWithState;
  onBack: () => void;
  onMarkRead: () => void;
  onToggleBookmark: () => void;
  onSaveNote: (note: string) => void;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}> = ({ item, onBack, onMarkRead, onToggleBookmark, onSaveNote, onToast }) => {
  const p = item.paper;
  const [note, setNote] = useState(item.personalNote);
  const noteRef = useRef(note);
  const savedNoteRef = useRef(item.personalNote);
  const onSaveNoteRef = useRef(onSaveNote);
  noteRef.current = note;
  savedNoteRef.current = item.personalNote;
  onSaveNoteRef.current = onSaveNote;

  useEffect(() => {
    setNote(item.personalNote);
  }, [p.id]);

  useEffect(() => {
    if (!item.isRead) {
      onMarkRead();
    }
  }, [p.id, item.isRead]);

  // 关闭或卸载抽屉时自动保存未提交的阅读批注，防止丢失
  useEffect(() => {
    return () => {
      if (noteRef.current.trim() !== savedNoteRef.current.trim()) {
        onSaveNoteRef.current(noteRef.current);
      }
    };
  }, [p.id]);

  const flushNoteAndBack = () => {
    if (noteRef.current.trim() !== savedNoteRef.current.trim()) {
      onSaveNoteRef.current(noteRef.current);
    }
    onBack();
  };

  const citationText = useMemo(() => formatPaperCitation(p), [p]);
  const hasNoteChanged = note.trim() !== item.personalNote.trim();
  const yearIssue = [p.publishYear > 0 ? `${p.publishYear}年` : '', p.issue].filter(Boolean).join(' ');
  const uniqueTags = useMemo(() => Array.from(new Set(p.disciplineTags)), [p.disciplineTags]);
  const uniqueKeywords = useMemo(() => Array.from(new Set(p.keywords)), [p.keywords]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%', background: 'var(--bg)' }}>
      {/* 顶栏 */}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '14px 20px',
          borderBottom: '1px solid var(--divider)',
          flexShrink: 0,
        }}
      >
        <button className="glass-circle-btn" onClick={flushNoteAndBack} title="返回">
          <ArrowLeft size={18} />
        </button>
        <div style={{ fontSize: 16, fontWeight: 700, flex: 1 }}>每日核心论文</div>
        {p.pushDate && <span className="soft-pill muted">{p.pushDate} 推送</span>}
      </div>

      {/* 纯阅读正文区 */}
      <div style={{ flex: 1, overflowY: 'auto', padding: '18px 22px 24px', display: 'flex', flexDirection: 'column', gap: 14 }}>
        {/* 1. 题录信息卡 */}
        <div className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 10, userSelect: 'text' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
            <span className="soft-pill blue">{p.journal || '法学核心期刊'}</span>
            {yearIssue && <span className="soft-pill muted">{yearIssue}</span>}
            {uniqueTags.map((t) => (
              <span key={t} className="soft-pill green">
                {t}
              </span>
            ))}
          </div>

          <h2 style={{ margin: 0, fontSize: 19, lineHeight: 1.45, fontWeight: 700, color: 'var(--text-primary)' }}>
            {p.title}
          </h2>

          <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13.5, color: 'var(--text-secondary)' }}>
            <User size={14} style={{ color: 'var(--brand-primary)' }} />
            <span>{p.authors.length > 0 ? p.authors.join('、') : '佚名'}</span>
          </div>

          {uniqueKeywords.length > 0 && (
            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', paddingTop: 2 }}>
              {uniqueKeywords.map((kw) => (
                <span key={kw} className="soft-pill muted">
                  # {kw}
                </span>
              ))}
            </div>
          )}
        </div>

        {/* 2. 全文摘要 */}
        <div className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 8, userSelect: 'text' }}>
          <div style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--brand-primary)' }}>内容摘要</div>
          <div style={{ fontSize: 14, lineHeight: 1.85, color: 'var(--text-primary)', whiteSpace: 'pre-wrap' }}>
            {p.abstract || '该篇论文暂无摘要文本，可依据上方关键词与标准引注信息在校园图书馆或数据库查阅全文。'}
          </div>
        </div>

        {/* 3. 标准引注参考 */}
        <div className="glass-card" style={{ padding: 15, display: 'flex', flexDirection: 'column', gap: 6, userSelect: 'text' }}>
          <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>标准引注参考</div>
          <div style={{ fontSize: 13.5, lineHeight: 1.6, color: 'var(--text-primary)' }}>{citationText}</div>
        </div>

        {/* 4. 个人阅读批注 */}
        <div className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <FileEdit size={15} style={{ color: 'var(--brand-primary)' }} />
            <span style={{ fontSize: 13.5, fontWeight: 700, flex: 1 }}>个人阅读批注</span>
            {hasNoteChanged && (
              <button
                type="button"
                className="btn-primary"
                style={{ height: 28, padding: '0 12px', fontSize: 12 }}
                onClick={() => onSaveNote(note)}
              >
                保存批注
              </button>
            )}
          </div>
          <textarea
            className="field-textarea"
            rows={4}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            onBlur={() => {
              if (note.trim() !== item.personalNote.trim()) {
                onSaveNote(note);
              }
            }}
            placeholder="随手记下核心论点、结构亮点或可引用的观点…"
          />
        </div>
      </div>

      {/* 底部纯本地操作栏（仅 3 个纯本地动作，不做任何外链跳转） */}
      <div
        className="liquid-glass"
        style={{
          padding: '12px 20px',
          borderTop: '1px solid var(--divider)',
          display: 'flex',
          gap: 10,
          flexShrink: 0,
        }}
      >
        <button
          type="button"
          className={item.isBookmarked ? 'btn-primary' : 'btn-outline'}
          style={{
            flex: 1,
            height: 42,
            background: item.isBookmarked ? 'var(--amber)' : undefined,
          }}
          onClick={onToggleBookmark}
        >
          <Star size={16} fill={item.isBookmarked ? 'currentColor' : 'none'} />
          {item.isBookmarked ? '已收藏' : '星标收藏'}
        </button>

        <button
          type="button"
          className="btn-outline"
          style={{ flex: 1, height: 42 }}
          onClick={async () => {
            await window.xtuDesktop.copyToClipboard(p.title);
            onToast('已复制论文篇名', 'success');
          }}
        >
          <Copy size={15} /> 一键复制篇名
        </button>

        <button
          type="button"
          className="btn-primary"
          style={{ flex: 1.15, height: 42 }}
          onClick={async () => {
            await window.xtuDesktop.copyToClipboard(citationText);
            onToast(`已复制引注：${citationText}`, 'success');
          }}
        >
          <Quote size={15} /> 一键复制引注
        </button>
      </div>
    </div>
  );
};
