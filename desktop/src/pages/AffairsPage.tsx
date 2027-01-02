import React, { useMemo, useState } from 'react';
import {
  ArrowLeft,
  CheckCheck,
  Download,
  ExternalLink,
  FileSpreadsheet,
  FileText,
  Paperclip,
  Pin,
  RefreshCw,
  Search,
  Settings,
  Star,
  X,
} from 'lucide-react';
import { matchLawFuzzyScore } from '../../shared/lawFuzzySearch';
import type { DocumentAttachment, NoticeWithState, RuleWithState } from '../../shared/types';
import { BiliPaiRefreshContainer, useMeasuredHeaderHeight } from '../components/BiliPaiRefreshPill';
import { LiquidScrollableFilterBar, LiquidSegmentedTabs } from '../components/LiquidSegmentedTabs';
import { SmoothOverlayDrawer } from '../components/SmoothOverlayDrawer';

type AffairsSegment = 'NOTICES' | 'RULES';

const NOTICE_FILTERS = ['全部', '未读', '已置顶', '招生', '公示', '奖助', '学术征稿', '活动'] as const;
const RULE_FILTERS = ['全部', '已收藏', '已置顶', '本科生', '硕士', '博士', '学位授予', '推免转专业', '毕业论文'] as const;

interface AffairsPageProps {
  notices: NoticeWithState[];
  rules: RuleWithState[];
  isSyncing: boolean;
  lastRefreshSucceeded: boolean;
  onOpenSettings: () => void;
  onRefresh: () => void;
  onMarkNoticeRead: (id: string) => void;
  onToggleNoticeBookmark: (id: string) => void;
  onToggleNoticePin: (id: string) => void;
  onMarkAllNoticesRead: () => void;
  onMarkRuleRead: (id: string) => void;
  onToggleRuleBookmark: (id: string) => void;
  onToggleRulePin: (id: string) => void;
}

interface SafeContentBlock {
  kind: 'heading' | 'paragraph' | 'listItem';
  text: string;
}

/**
 * 安全纯文本结构化解析：使用 DOMParser 拆解 HTML 正文为安全文本块，
 * 杜绝 raw dangerouslySetInnerHTML 带来的 XSS / 外部脚本注入风险，同时完美适配深浅色主题。
 */
function parseHtmlToSafeBlocks(html: string, fallbackSummary: string): SafeContentBlock[] {
  const raw = (html || '').trim();
  if (!raw) {
    return fallbackSummary ? [{ kind: 'paragraph', text: fallbackSummary }] : [];
  }
  try {
    const parser = new DOMParser();
    const doc = parser.parseFromString(raw, 'text/html');
    doc.querySelectorAll('script, style, iframe, object, embed, noscript').forEach((el) => el.remove());

    const blocks: SafeContentBlock[] = [];
    const seen = new Set<string>();
    const pushBlock = (kind: SafeContentBlock['kind'], text: string) => {
      const clean = text.replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
      if (!clean || clean.length < 2) return;
      if (seen.has(clean)) return;
      seen.add(clean);
      blocks.push({ kind, text: clean });
    };

    const nodes = doc.body.querySelectorAll('h1, h2, h3, h4, p, li, tr');
    if (nodes.length > 0) {
      nodes.forEach((node) => {
        const tag = node.tagName.toLowerCase();
        if (tag === 'tr') {
          const cells = Array.from(node.querySelectorAll('th, td'))
            .map((c) => (c.textContent || '').replace(/\s+/g, ' ').trim())
            .filter(Boolean);
          if (cells.length > 0) pushBlock('paragraph', cells.join('  |  '));
          return;
        }
        // 避免把表格单元格或列表项内部的 <p> 重复输出
        if (tag === 'p' && (node.closest('table, li') || node.querySelector('p, table'))) return;
        const kind: SafeContentBlock['kind'] =
          tag.startsWith('h') ? 'heading' : tag === 'li' ? 'listItem' : 'paragraph';
        pushBlock(kind, node.textContent || '');
      });
    }

    if (blocks.length === 0) {
      const plain = (doc.body.textContent || '').replace(/\u00a0/g, ' ').trim();
      for (const line of plain.split(/\n+/)) {
        pushBlock('paragraph', line);
      }
    }
    return blocks.length > 0 ? blocks : fallbackSummary ? [{ kind: 'paragraph', text: fallbackSummary }] : [];
  } catch {
    return fallbackSummary ? [{ kind: 'paragraph', text: fallbackSummary }] : [];
  }
}

export const AffairsPage: React.FC<AffairsPageProps> = ({
  notices,
  rules,
  isSyncing,
  lastRefreshSucceeded,
  onOpenSettings,
  onRefresh,
  onMarkNoticeRead,
  onToggleNoticeBookmark,
  onToggleNoticePin,
  onMarkAllNoticesRead,
  onMarkRuleRead,
  onToggleRuleBookmark,
  onToggleRulePin,
}) => {
  const [segment, setSegment] = useState<AffairsSegment>('NOTICES');
  const [searchQuery, setSearchQuery] = useState('');
  const [noticeFilter, setNoticeFilter] = useState<string>('全部');
  const [ruleFilter, setRuleFilter] = useState<string>('全部');
  const [detailTarget, setDetailTarget] = useState<{ kind: 'notice' | 'rule'; id: string } | null>(null);
  const [headerScrolled, setHeaderScrolled] = useState(false);
  const [headerRef, headerHeight] = useMeasuredHeaderHeight(158);

  const unreadCount = useMemo(() => notices.filter((n) => !n.isRead).length, [notices]);

  const filteredNotices = useMemo(() => {
    const q = searchQuery.trim();
    const list = notices
      .map((item) => {
        const tagList = item.notice.tags.split(',').filter(Boolean);
        const filterOk =
          noticeFilter === '全部'
            ? true
            : noticeFilter === '未读'
              ? !item.isRead
              : noticeFilter === '已置顶'
                ? item.isUserPinned
                : tagList.includes(noticeFilter);
        if (!filterOk) return null;
        const score = q
          ? matchLawFuzzyScore(q, item.notice.title, item.notice.summary, item.notice.tags)
          : 1;
        if (score <= 0) return null;
        return { item, score };
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);

    list.sort((a, b) => {
      if (q && b.score !== a.score) return b.score - a.score;
      return (
        Number(b.item.isUserPinned) - Number(a.item.isUserPinned) ||
        b.item.notice.publishDate.localeCompare(a.item.notice.publishDate)
      );
    });
    return list.map((x) => x.item);
  }, [notices, searchQuery, noticeFilter]);

  const filteredRules = useMemo(() => {
    const q = searchQuery.trim();
    const list = rules
      .map((item) => {
        const tagList = item.rule.tags.split(',').filter(Boolean);
        const filterOk =
          ruleFilter === '全部'
            ? true
            : ruleFilter === '已收藏'
              ? item.isBookmarked
              : ruleFilter === '已置顶'
                ? item.isUserPinned
                : tagList.includes(ruleFilter);
        if (!filterOk) return null;
        const score = q
          ? matchLawFuzzyScore(q, item.rule.title, item.rule.summary, item.rule.tags)
          : 1;
        if (score <= 0) return null;
        return { item, score };
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);

    list.sort((a, b) => {
      if (q && b.score !== a.score) return b.score - a.score;
      return (
        Number(b.item.isUserPinned) - Number(a.item.isUserPinned) ||
        b.item.rule.publishDate.localeCompare(a.item.rule.publishDate)
      );
    });
    return list.map((x) => x.item);
  }, [rules, searchQuery, ruleFilter]);

  const activeNoticeDetail = useMemo(
    () =>
      detailTarget?.kind === 'notice'
        ? notices.find((n) => n.notice.id === detailTarget.id) ?? null
        : null,
    [detailTarget, notices]
  );

  const activeRuleDetail = useMemo(
    () =>
      detailTarget?.kind === 'rule'
        ? rules.find((r) => r.rule.id === detailTarget.id) ?? null
        : null,
    [detailTarget, rules]
  );

  return (
    <div style={{ position: 'relative', display: 'flex', flexDirection: 'column', height: '100%', minHeight: 0 }}>
      {/* 顶部悬浮渐进模糊标签栏 */}
      <div ref={headerRef} className={`floating-blur-header ${headerScrolled ? 'is-scrolled' : ''}`}>
        {/* 顶部栏：齿轮设置 + 统一搜索胶囊 + 刷新 */}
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
            placeholder="搜通知公告、规章制度、奖助、学位或推免细则…"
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
          title="同步最新通知公告与规章制度"
          onClick={onRefresh}
          disabled={isSyncing}
        >
          <RefreshCw size={17} style={{ animation: isSyncing ? 'spinArc 0.8s linear infinite' : 'none' }} />
        </button>
      </div>

      {/* 左右排布液态分段胶囊（与 Android 院务页及征文页 100% 一致） */}
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 10,
          padding: '0 22px 6px',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 12, flexWrap: 'wrap', justifyContent: 'center' }}>
          <LiquidSegmentedTabs<AffairsSegment>
            items={[
              {
                value: 'NOTICES',
                label: unreadCount > 0 ? `通知公告 · ${unreadCount}未读` : `通知公告 · ${notices.length}`,
              },
              { value: 'RULES', label: `规章制度 · ${rules.length}` },
            ]}
            selected={segment}
            onSelect={setSegment}
            tabMinWidth={136}
          />
          {segment === 'NOTICES' && unreadCount > 0 && (
            <button
              className="soft-pill blue bounce-btn"
              style={{ border: 'none', cursor: 'pointer', padding: '6px 12px', fontSize: 12 }}
              onClick={onMarkAllNoticesRead}
            >
              <CheckCheck size={13} /> 全部标为已读
            </button>
          )}
        </div>

        {/* 与「法学征文」同源的液态玻璃凹槽筛选轨道 */}
        <LiquidScrollableFilterBar
          items={(segment === 'NOTICES' ? NOTICE_FILTERS : RULE_FILTERS).map((tag) => ({
            value: tag,
            label: tag === '未读' && unreadCount > 0 ? `未读 (${unreadCount})` : tag,
          }))}
          selected={segment === 'NOTICES' ? noticeFilter : ruleFilter}
          onSelect={(tag) => (segment === 'NOTICES' ? setNoticeFilter(tag) : setRuleFilter(tag))}
        />
      </div>
      </div>

      {/* 主列表区（全出血穿透顶栏模糊 + 底部居中一键回到顶部） */}
      <BiliPaiRefreshContainer
        isRefreshing={isSyncing}
        lastRefreshSucceeded={lastRefreshSucceeded}
        onRefresh={onRefresh}
        pullingText="下拉同步最新院务公告与制度"
        releaseText="松手立即同步"
        refreshingText="正在同步院务信息…"
        completedText="已更新最新院务信息"
        indicatorTopOffset={Math.max(0, headerHeight - 6)}
        topContentPadding={headerHeight + 4}
        scrollResetKey={segment}
        onScrolledChange={setHeaderScrolled}
      >
        {segment === 'NOTICES' ? (
          filteredNotices.length === 0 ? (
            <EmptyAffairsState
              title="没有符合条件的通知公告"
              hint="尝试切换分类标签或清空搜索关键词"
            />
          ) : (
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(auto-fill, minmax(360px, 1fr))',
                gap: 14,
                padding: '6px 22px 28px',
              }}
            >
              {filteredNotices.map((item) => (
                <DocumentCard
                  key={item.notice.id}
                  kind="notice"
                  title={item.notice.title}
                  publishDate={item.notice.publishDate}
                  tags={item.notice.tags}
                  summary={item.notice.summary}
                  attachmentCount={item.notice.attachments.length}
                  isUnread={!item.isRead}
                  isBookmarked={item.isBookmarked}
                  isUserPinned={item.isUserPinned}
                  onOpen={() => {
                    onMarkNoticeRead(item.notice.id);
                    setDetailTarget({ kind: 'notice', id: item.notice.id });
                  }}
                  onTogglePin={() => onToggleNoticePin(item.notice.id)}
                  onToggleBookmark={() => onToggleNoticeBookmark(item.notice.id)}
                />
              ))}
            </div>
          )
        ) : filteredRules.length === 0 ? (
          <EmptyAffairsState
            title="没有符合条件的规章制度"
            hint="规章制度全量离线可查，试试搜「学位」「推免」「毕业论文」"
          />
        ) : (
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(auto-fill, minmax(360px, 1fr))',
              gap: 14,
              padding: '6px 22px 28px',
            }}
          >
            {filteredRules.map((item) => (
              <DocumentCard
                key={item.rule.id}
                kind="rule"
                title={item.rule.title}
                publishDate={item.rule.publishDate}
                tags={item.rule.tags}
                summary={item.rule.summary}
                attachmentCount={item.rule.attachments.length}
                isUnread={false}
                isBookmarked={item.isBookmarked}
                isUserPinned={item.isUserPinned}
                onOpen={() => {
                  onMarkRuleRead(item.rule.id);
                  setDetailTarget({ kind: 'rule', id: item.rule.id });
                }}
                onTogglePin={() => onToggleRulePin(item.rule.id)}
                onToggleBookmark={() => onToggleRuleBookmark(item.rule.id)}
              />
            ))}
          </div>
        )}
      </BiliPaiRefreshContainer>

      {/* 统一文章详情与附件下载抽屉 */}
      <SmoothOverlayDrawer
        open={Boolean(activeNoticeDetail || activeRuleDetail)}
        onClose={() => setDetailTarget(null)}
        maxWidth={680}
      >
        {activeNoticeDetail && (
          <ArticleDetailPanel
            channelLabel="通知公告"
            title={activeNoticeDetail.notice.title}
            publishDate={activeNoticeDetail.notice.publishDate}
            tags={activeNoticeDetail.notice.tags}
            summary={activeNoticeDetail.notice.summary}
            contentHtml={activeNoticeDetail.notice.contentHtml}
            attachments={activeNoticeDetail.notice.attachments}
            sourceUrl={activeNoticeDetail.notice.sourceUrl}
            isBookmarked={activeNoticeDetail.isBookmarked}
            isUserPinned={activeNoticeDetail.isUserPinned}
            onBack={() => setDetailTarget(null)}
            onTogglePin={() => onToggleNoticePin(activeNoticeDetail.notice.id)}
            onToggleBookmark={() => onToggleNoticeBookmark(activeNoticeDetail.notice.id)}
          />
        )}
        {activeRuleDetail && (
          <ArticleDetailPanel
            channelLabel="规章制度"
            title={activeRuleDetail.rule.title}
            publishDate={activeRuleDetail.rule.publishDate}
            tags={activeRuleDetail.rule.tags}
            summary={activeRuleDetail.rule.summary}
            contentHtml={activeRuleDetail.rule.contentHtml}
            attachments={activeRuleDetail.rule.attachments}
            sourceUrl={activeRuleDetail.rule.sourceUrl}
            isBookmarked={activeRuleDetail.isBookmarked}
            isUserPinned={activeRuleDetail.isUserPinned}
            onBack={() => setDetailTarget(null)}
            onTogglePin={() => onToggleRulePin(activeRuleDetail.rule.id)}
            onToggleBookmark={() => onToggleRuleBookmark(activeRuleDetail.rule.id)}
          />
        )}
      </SmoothOverlayDrawer>
    </div>
  );
};

const EmptyAffairsState: React.FC<{ title: string; hint: string }> = ({ title, hint }) => (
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
    <div style={{ fontSize: 16, fontWeight: 600, color: 'var(--text-primary)' }}>{title}</div>
    <div style={{ fontSize: 13 }}>{hint}</div>
  </div>
);

function shortRuleBadgeLabel(tagList: string[], title: string): string {
  if (tagList.includes('本科生') || title.includes('本科')) return '本科';
  if (tagList.includes('硕士') || title.includes('硕士')) return '硕士';
  if (tagList.includes('博士') || title.includes('博士')) return '博士';
  if (tagList.includes('学位授予') || title.includes('学位')) return '学位';
  if (tagList.includes('推免转专业') || title.includes('推免')) return '推免';
  if (tagList.includes('毕业论文') || title.includes('论文')) return '论文';
  return '制度';
}

const DocumentCard: React.FC<{
  kind: 'notice' | 'rule';
  title: string;
  publishDate: string;
  tags: string;
  summary: string;
  attachmentCount: number;
  isUnread: boolean;
  isBookmarked: boolean;
  isUserPinned: boolean;
  onOpen: () => void;
  onTogglePin: () => void;
  onToggleBookmark: () => void;
}> = React.memo(
  ({
    kind,
    title,
    publishDate,
    tags,
    summary,
    attachmentCount,
    isUnread,
    isBookmarked,
    isUserPinned,
    onOpen,
    onTogglePin,
    onToggleBookmark,
  }) => {
    const tagList = tags.split(',').filter(Boolean).slice(0, 2);
    const dateParts = (publishDate || '').trim().split('-');
    const monthDay = dateParts.length >= 3 ? `${dateParts[1]}-${dateParts[2]}` : publishDate.slice(-5) || '最新';
    const yearStr = dateParts[0]?.length === 4 ? `${dateParts[0]}年` : '院务';

    const tilePrimary = kind === 'notice' ? monthDay : shortRuleBadgeLabel(tagList, title);
    const tileSub =
      kind === 'notice'
        ? isUserPinned
          ? '已置顶'
          : isUnread
            ? '未读'
            : yearStr
        : isUserPinned
          ? '已置顶'
          : attachmentCount > 0
            ? `${attachmentCount} 附件`
            : yearStr;

    const tileBg = isUserPinned
      ? 'var(--coral-bg)'
      : kind === 'rule' && isBookmarked
        ? 'var(--amber-bg)'
        : kind === 'rule' && attachmentCount > 0
          ? 'var(--mint-bg)'
          : kind === 'notice' && !isUnread
            ? 'var(--bg-subtle)'
            : 'var(--primary-container)';

    const tileColor = isUserPinned
      ? 'var(--coral-text)'
      : kind === 'rule' && isBookmarked
        ? 'var(--amber-text)'
        : kind === 'rule' && attachmentCount > 0
          ? 'var(--mint-text)'
          : kind === 'notice' && !isUnread
            ? 'var(--text-secondary)'
            : 'var(--on-primary-container)';

    return (
      <article
        onClick={onOpen}
        className="glass-card glass-card-interactive"
        style={{
          padding: 15,
          display: 'flex',
          gap: 14,
          alignItems: 'center',
        }}
      >
        {/* 左侧圆角日期/类别方块（与「法学征文」CfpCard 完全统一） */}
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
          <div style={{ fontSize: tilePrimary.length >= 5 ? 14 : 16, fontWeight: 800, lineHeight: 1.1 }}>
            {tilePrimary}
          </div>
          <div style={{ fontSize: 10.5, fontWeight: 600, opacity: 0.86, marginTop: 3 }}>{tileSub}</div>
        </div>

        {/* 右侧极简信息栈 */}
        <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 6 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap', flex: 1, minWidth: 0 }}>
              {tagList.length > 0 ? (
                tagList.map((t, idx) => (
                  <span
                    key={t}
                    className={`soft-pill ${idx === 0 ? 'muted' : kind === 'notice' ? 'blue' : 'green'}`}
                    style={{ fontSize: 11, padding: '2px 8px' }}
                  >
                    {t}
                  </span>
                ))
              ) : (
                <span className="soft-pill muted" style={{ fontSize: 11, padding: '2px 8px' }}>
                  {kind === 'notice' ? '院务通知' : '规章制度'}
                </span>
              )}
              {attachmentCount > 0 && (
                <span className="soft-pill green" style={{ fontSize: 11, padding: '2px 8px' }}>
                  <Paperclip size={11} /> 附件 {attachmentCount}
                </span>
              )}
              {kind === 'rule' && publishDate && (
                <span style={{ fontSize: 11.5, color: 'var(--text-muted)' }}>{publishDate}</span>
              )}
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: 2, flexShrink: 0 }}>
              <button
                className="btn-ghost bounce-btn"
                title={isUserPinned ? '取消置顶' : '置顶该条'}
                style={{
                  padding: '4px 6px',
                  color: isUserPinned ? 'var(--coral-text)' : 'var(--text-secondary)',
                }}
                onClick={(e) => {
                  e.stopPropagation();
                  onTogglePin();
                }}
              >
                <Pin size={14} />
              </button>
              <button
                className="btn-ghost bounce-btn"
                title={isBookmarked ? '取消收藏' : '星标收藏'}
                style={{
                  padding: '4px 6px',
                  color: isBookmarked ? 'var(--amber)' : 'var(--text-secondary)',
                }}
                onClick={(e) => {
                  e.stopPropagation();
                  onToggleBookmark();
                }}
              >
                <Star size={14} fill={isBookmarked ? 'currentColor' : 'none'} />
              </button>
            </div>
          </div>

          <div
            style={{
              fontSize: 14.5,
              fontWeight: isUnread ? 700 : 600,
              lineHeight: 1.4,
              color: kind === 'notice' && !isUnread ? 'var(--text-secondary)' : 'var(--text-primary)',
              display: '-webkit-box',
              WebkitLineClamp: 2,
              WebkitBoxOrient: 'vertical',
              overflow: 'hidden',
            }}
          >
            {title}
          </div>

          <div
            style={{
              fontSize: 12,
              color: 'var(--text-secondary)',
              lineHeight: 1.45,
              whiteSpace: 'nowrap',
              overflow: 'hidden',
              textOverflow: 'ellipsis',
            }}
          >
            {summary || (kind === 'notice' ? `${publishDate} · 湘潭大学法学学部官网通知` : '全量离线可查 · 点击阅读正文与下载附件')}
          </div>
        </div>
      </article>
    );
  }
);

const ArticleDetailPanel: React.FC<{
  channelLabel: string;
  title: string;
  publishDate: string;
  tags: string;
  summary: string;
  contentHtml: string;
  attachments: DocumentAttachment[];
  sourceUrl: string;
  isBookmarked: boolean;
  isUserPinned: boolean;
  onBack: () => void;
  onTogglePin: () => void;
  onToggleBookmark: () => void;
}> = ({
  channelLabel,
  title,
  publishDate,
  tags,
  summary,
  contentHtml,
  attachments,
  sourceUrl,
  isBookmarked,
  isUserPinned,
  onBack,
  onTogglePin,
  onToggleBookmark,
}) => {
  const blocks = useMemo(() => parseHtmlToSafeBlocks(contentHtml, summary), [contentHtml, summary]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      {/* 顶栏 */}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 10,
          padding: '14px 20px',
          borderBottom: '1px solid var(--divider)',
          flexShrink: 0,
        }}
      >
        <button className="glass-circle-btn" style={{ width: 36, height: 36 }} onClick={onBack}>
          <ArrowLeft size={17} />
        </button>
        <div style={{ fontSize: 15.5, fontWeight: 700, flex: 1 }}>{channelLabel}详情</div>
        <button
          className={isUserPinned ? 'soft-pill blue bounce-btn' : 'soft-pill muted bounce-btn'}
          style={{ border: 'none', cursor: 'pointer', padding: '6px 11px', fontSize: 12 }}
          onClick={onTogglePin}
        >
          <Pin size={13} /> {isUserPinned ? '已置顶' : '置顶'}
        </button>
        <button
          className={isBookmarked ? 'soft-pill amber bounce-btn' : 'soft-pill muted bounce-btn'}
          style={{ border: 'none', cursor: 'pointer', padding: '6px 11px', fontSize: 12 }}
          onClick={onToggleBookmark}
        >
          <Star size={13} fill={isBookmarked ? 'currentColor' : 'none'} /> {isBookmarked ? '已收藏' : '收藏'}
        </button>
        {sourceUrl && (
          <button
            className="btn-outline"
            style={{ height: 32, padding: '0 12px', fontSize: 12 }}
            onClick={() => window.xtuDesktop.openExternal(sourceUrl)}
          >
            <ExternalLink size={13} /> 官网原文
          </button>
        )}
      </div>

      {/* 正文阅读区 */}
      <div style={{ flex: 1, overflowY: 'auto', padding: '20px 24px 24px', display: 'flex', flexDirection: 'column', gap: 14 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
          <span className="soft-pill blue">{channelLabel}</span>
          {tags.split(',').filter(Boolean).map((t) => (
            <span key={t} className="soft-pill muted">{t}</span>
          ))}
          <span style={{ fontSize: 12, color: 'var(--text-secondary)', marginLeft: 'auto' }}>
            发布日期：{publishDate}
          </span>
        </div>

        <h2 style={{ margin: 0, fontSize: 19, lineHeight: 1.42 }} className="selectable">
          {title}
        </h2>

        <div style={{ height: 1, background: 'var(--divider)' }} />

        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }} className="selectable">
          {blocks.length === 0 ? (
            <div style={{ fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.7 }}>
              暂无离线正文快照，请点击右上角「官网原文」直接查阅。
            </div>
          ) : (
            blocks.map((b, idx) =>
              b.kind === 'heading' ? (
                <h3 key={idx} style={{ margin: '8px 0 2px', fontSize: 15.5, fontWeight: 700, lineHeight: 1.5 }}>
                  {b.text}
                </h3>
              ) : b.kind === 'listItem' ? (
                <div key={idx} style={{ fontSize: 14, lineHeight: 1.72, paddingLeft: 12, color: 'var(--text-primary)' }}>
                  • {b.text}
                </div>
              ) : (
                <p key={idx} style={{ margin: 0, fontSize: 14, lineHeight: 1.78, color: 'var(--text-primary)' }}>
                  {b.text}
                </p>
              )
            )
          )}
        </div>
      </div>

      {/* 底部固定附件下载托盘 */}
      {attachments.length > 0 && (
        <div
          style={{
            borderTop: '1px solid var(--divider)',
            background: 'var(--surface-elevated)',
            backdropFilter: 'blur(16px)',
            padding: '12px 20px 16px',
            flexShrink: 0,
            maxHeight: 220,
            overflowY: 'auto',
            display: 'flex',
            flexDirection: 'column',
            gap: 8,
          }}
        >
          <div style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--text-secondary)', display: 'flex', alignItems: 'center', gap: 6 }}>
            <Paperclip size={13} /> 原文附件（共 {attachments.length} 个 · 点击通过浏览器直接下载）
          </div>
          {attachments.map((att, idx) => {
            const ext = (att.ext || 'file').toLowerCase();
            const tone =
              ext === 'pdf'
                ? 'red'
                : ext === 'xls' || ext === 'xlsx'
                  ? 'green'
                  : ext === 'zip' || ext === 'rar'
                    ? 'amber'
                    : 'blue';
            const Icon = ext === 'xls' || ext === 'xlsx' ? FileSpreadsheet : FileText;
            return (
              <button
                key={`${att.url}-${idx}`}
                onClick={() => window.xtuDesktop.openExternal(att.url)}
                className="glass-card glass-card-interactive"
                style={{
                  padding: '9px 12px',
                  borderRadius: 14,
                  display: 'flex',
                  alignItems: 'center',
                  gap: 10,
                  textAlign: 'left',
                  width: '100%',
                }}
              >
                <span className={`soft-pill ${tone}`} style={{ fontSize: 10.5, textTransform: 'uppercase' }}>
                  <Icon size={12} /> {ext}
                </span>
                <span
                  style={{
                    flex: 1,
                    minWidth: 0,
                    fontSize: 13,
                    fontWeight: 600,
                    color: 'var(--text-primary)',
                    whiteSpace: 'nowrap',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                  }}
                >
                  {att.name}
                </span>
                <Download size={15} style={{ color: 'var(--brand-primary)', flexShrink: 0 }} />
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
};
