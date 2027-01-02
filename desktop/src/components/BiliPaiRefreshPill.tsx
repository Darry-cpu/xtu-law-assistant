import React, { useCallback, useEffect, useRef, useState } from 'react';
import { ArrowUp } from 'lucide-react';

/**
 * 监听悬浮顶栏实际高度，驱动列表顶部留白与下拉刷新胶囊偏移，避免硬编码像素误差。
 */
export function useMeasuredHeaderHeight(fallback = 112): [React.RefObject<HTMLDivElement | null>, number] {
  const ref = useRef<HTMLDivElement | null>(null);
  const [height, setHeight] = useState(fallback);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const update = () => {
      const next = Math.ceil(el.getBoundingClientRect().height);
      if (next > 0) setHeight((prev) => (prev === next ? prev : next));
    };
    update();
    if (typeof ResizeObserver !== 'undefined') {
      const ro = new ResizeObserver(update);
      ro.observe(el);
      return () => ro.disconnect();
    }
    window.addEventListener('resize', update);
    return () => window.removeEventListener('resize', update);
  }, []);

  return [ref, height];
}

interface BiliPaiRefreshContainerProps {
  isRefreshing: boolean;
  lastRefreshSucceeded: boolean;
  onRefresh: () => void;
  pullingText?: string;
  releaseText?: string;
  refreshingText?: string;
  completedText?: string;
  /** 悬浮渐进模糊顶栏高度：刷新胶囊自动在顶栏下方出现 */
  indicatorTopOffset?: number;
  /** 列表顶部留白（让首张卡片起始于悬浮顶栏下方，同时上滑能穿透顶栏产生柔焦） */
  topContentPadding?: number;
  /** 是否在下滑后展示底部居中一键上滑回到顶部按钮 */
  showScrollToTop?: boolean;
  /** 切换分段/频道时可传入变化 key，自动回到顶部并复位模糊态 */
  scrollResetKey?: string;
  /** 滚动状态回调（scrollTop > 10 时为 true，用于强化顶栏毛玻璃层次） */
  onScrolledChange?: (scrolled: boolean) => void;
  children: React.ReactNode;
}

function rubberBand(raw: number, maxOffset: number, coeff = 0.65): number {
  if (raw <= 0 || maxOffset <= 0) return 0;
  const scaled = raw * coeff;
  return (scaled * maxOffset) / (scaled + maxOffset);
}

/**
 * 借鉴 BiliPai 动效的桌面端弹性下拉 / 顶部滚轮过拉刷新容器：
 * - 支持鼠标按住向下拖拽、触控板/滚轮在顶部继续上滚蓄力刷新，以及程序自动刷新（冷启动）；
 * - 内容区顺滑下移 56px 展开液态玻璃刷新胶囊，单一 SVG 连续弧线无缝过渡旋转，完成后原地手绘薄荷绿勾选并弹簧归位！
 */
export const BiliPaiRefreshContainer: React.FC<BiliPaiRefreshContainerProps> = ({
  isRefreshing,
  lastRefreshSucceeded,
  onRefresh,
  pullingText = '继续下拉或点此刷新',
  releaseText = '松手立即刷新',
  refreshingText = '正在同步…',
  completedText = '刷新完成',
  indicatorTopOffset = 0,
  topContentPadding = 0,
  showScrollToTop = true,
  scrollResetKey,
  onScrolledChange,
  children,
}) => {
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const [pullPx, setPullPx] = useState(0);
  const [showingCompleted, setShowingCompleted] = useState(false);
  const [showTopFab, setShowTopFab] = useState(false);
  const wasRefreshingRef = useRef(false);
  const dragStartYRef = useRef<number | null>(null);
  const wheelAccumRef = useRef(0);
  const wheelDecayTimerRef = useRef<number | null>(null);
  const lastScrolledRef = useRef(false);

  const THRESHOLD = 74;

  const syncScrollFlags = useCallback(
    (top: number) => {
      const scrolled = top > 10;
      if (scrolled !== lastScrolledRef.current) {
        lastScrolledRef.current = scrolled;
        onScrolledChange?.(scrolled);
      }
      setShowTopFab(top > 260);
    },
    [onScrolledChange]
  );

  useEffect(() => {
    if (scrollResetKey === undefined) return;
    if (scrollRef.current) {
      scrollRef.current.scrollTop = 0;
    }
    syncScrollFlags(0);
  }, [scrollResetKey, syncScrollFlags]);

  const handleScrollToTop = useCallback(() => {
    scrollRef.current?.scrollTo({ top: 0, behavior: 'smooth' });
  }, []);

  useEffect(() => {
    return () => {
      if (wheelDecayTimerRef.current) window.clearTimeout(wheelDecayTimerRef.current);
    };
  }, []);

  useEffect(() => {
    if (isRefreshing) {
      wasRefreshingRef.current = true;
      setShowingCompleted(false);
      setPullPx(0);
    } else if (wasRefreshingRef.current) {
      wasRefreshingRef.current = false;
      if (lastRefreshSucceeded) {
        setShowingCompleted(true);
        const t = window.setTimeout(() => setShowingCompleted(false), 580);
        return () => window.clearTimeout(t);
      }
    }
  }, [isRefreshing, lastRefreshSucceeded]);

  const fraction = Math.min(2, pullPx / THRESHOLD);
  const contentOffset = isRefreshing
    ? 56
    : showingCompleted
      ? 52
      : rubberBand(pullPx, 112, 0.72);
  const visible = isRefreshing || showingCompleted || contentOffset > 1;
  const isReady = !isRefreshing && !showingCompleted && fraction >= 1;

  const arcSweep = isRefreshing ? 265 : Math.min(300, fraction <= 1 ? 275 * fraction : 275 + rubberBand((fraction - 1) * 45, 25));
  const radius = 7.2;
  const circum = 2 * Math.PI * radius;
  const dashLen = (arcSweep / 360) * circum;

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (isRefreshing || e.button !== 0) return;
    const target = e.target as HTMLElement;
    if (target.closest('button, input, textarea, a, .no-pull')) return;
    if (scrollRef.current && scrollRef.current.scrollTop <= 1) {
      dragStartYRef.current = e.clientY;
    }
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (dragStartYRef.current === null || isRefreshing) return;
    if (scrollRef.current && scrollRef.current.scrollTop > 1) {
      dragStartYRef.current = null;
      setPullPx(0);
      return;
    }
    const dy = e.clientY - dragStartYRef.current;
    if (dy > 6) {
      setPullPx(dy - 6);
    } else {
      setPullPx(0);
    }
  };

  const handlePointerUp = () => {
    if (dragStartYRef.current === null) return;
    dragStartYRef.current = null;
    if (pullPx >= THRESHOLD && !isRefreshing) {
      setPullPx(0);
      onRefresh();
    } else {
      setPullPx(0);
    }
  };

  const handleWheel = (e: React.WheelEvent<HTMLDivElement>) => {
    if (isRefreshing) return;
    if (scrollRef.current && scrollRef.current.scrollTop <= 1 && e.deltaY < 0) {
      wheelAccumRef.current = Math.min(140, wheelAccumRef.current + Math.abs(e.deltaY) * 0.42);
      setPullPx(wheelAccumRef.current);
      if (wheelDecayTimerRef.current) window.clearTimeout(wheelDecayTimerRef.current);
      if (wheelAccumRef.current >= THRESHOLD + 10) {
        wheelAccumRef.current = 0;
        setPullPx(0);
        onRefresh();
      } else {
        wheelDecayTimerRef.current = window.setTimeout(() => {
          wheelAccumRef.current = 0;
          setPullPx(0);
        }, 280);
      }
    } else if (wheelAccumRef.current > 0) {
      wheelAccumRef.current = 0;
      setPullPx(0);
    }
  };

  const label = isRefreshing
    ? refreshingText
    : showingCompleted
      ? completedText
      : isReady
        ? releaseText
        : pullingText;

  return (
    <div
      style={{ position: 'relative', flex: 1, minHeight: 0, overflow: 'hidden' }}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerUp}
      onWheel={handleWheel}
    >
      {/* 居中液态玻璃刷新胶囊（紧贴悬浮渐进模糊顶栏下方出现） */}
      <div
        style={{
          position: 'absolute',
          top: indicatorTopOffset,
          left: '50%',
          zIndex: 6,
          pointerEvents: 'none',
          opacity: visible ? Math.min(1, contentOffset / 36) : 0,
          transform: `translate(-50%, ${Math.max(-36, (contentOffset - 36) / 2)}px) scale(${
            showingCompleted ? 1.03 : isReady ? 1.03 : 0.85 + Math.min(1, fraction) * 0.15
          })`,
          transition:
            dragStartYRef.current !== null
              ? 'opacity 0.12s ease'
              : 'transform 0.36s var(--spring-smooth), opacity 0.22s ease',
        }}
      >
        <div
          className="liquid-glass"
          style={{
            height: 36,
            borderRadius: 999,
            padding: '0 14px',
            display: 'inline-flex',
            alignItems: 'center',
            gap: 8,
          }}
        >
          <svg
            width={18}
            height={18}
            viewBox="0 0 18 18"
            style={{
              flexShrink: 0,
              animation: isRefreshing ? 'spinArc 0.78s linear infinite' : 'none',
            }}
          >
            {showingCompleted ? (
              <>
                <circle
                  cx={9}
                  cy={9}
                  r={radius}
                  fill="none"
                  stroke="rgba(52,199,89,0.24)"
                  strokeWidth={2.2}
                />
                <path
                  d="M4.6 9.3 L7.8 12.4 L13.8 5.8"
                  fill="none"
                  stroke="var(--mint)"
                  strokeWidth={2.3}
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  strokeDasharray={36}
                  style={{ animation: 'checkStroke 0.24s ease forwards' }}
                />
              </>
            ) : (
              <>
                <circle
                  cx={9}
                  cy={9}
                  r={radius}
                  fill="none"
                  stroke="rgba(0,122,255,0.18)"
                  strokeWidth={2.2}
                />
                <circle
                  cx={9}
                  cy={9}
                  r={radius}
                  fill="none"
                  stroke="var(--brand-primary)"
                  strokeWidth={2.2}
                  strokeLinecap="round"
                  strokeDasharray={`${dashLen} ${circum}`}
                  transform={`rotate(${isRefreshing ? -90 : -90 + fraction * 120} 9 9)`}
                />
              </>
            )}
          </svg>
          <span
            style={{
              fontSize: 12.5,
              fontWeight: isReady || showingCompleted ? 700 : 500,
              color: showingCompleted
                ? 'var(--mint)'
                : isReady
                  ? 'var(--brand-primary)'
                  : isRefreshing
                    ? 'var(--text-primary)'
                    : 'var(--text-secondary)',
              whiteSpace: 'nowrap',
            }}
          >
            {label}
          </span>
        </div>
      </div>

      {/* 可滚动内容区（随下拉平滑下移并弹簧归位） */}
      <div
        ref={scrollRef}
        onScroll={(e) => syncScrollFlags(e.currentTarget.scrollTop)}
        style={{
          height: '100%',
          overflowY: 'auto',
          transform: `translateY(${contentOffset}px)`,
          transition: dragStartYRef.current !== null ? 'none' : 'transform 0.38s var(--spring-smooth)',
        }}
      >
        <div style={{ paddingTop: topContentPadding > 0 ? topContentPadding : undefined, minHeight: '100%' }}>
          {children}
        </div>
      </div>

      {/* 底部居中液态玻璃一键回到顶部按钮（下滑超过 260px 后弹簧浮现） */}
      {showScrollToTop && (
        <button
          type="button"
          className={`liquid-glass scroll-top-fab ${showTopFab ? 'visible' : ''}`}
          title="回到顶部"
          aria-label="回到顶部"
          onClick={handleScrollToTop}
        >
          <ArrowUp size={18} strokeWidth={2.3} />
        </button>
      )}
    </div>
  );
};
