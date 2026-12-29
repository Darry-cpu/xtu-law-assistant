import React, { useEffect, useRef, useState } from 'react';

interface BiliPaiRefreshContainerProps {
  isRefreshing: boolean;
  lastRefreshSucceeded: boolean;
  onRefresh: () => void;
  pullingText?: string;
  releaseText?: string;
  refreshingText?: string;
  completedText?: string;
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
  children,
}) => {
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const [pullPx, setPullPx] = useState(0);
  const [showingCompleted, setShowingCompleted] = useState(false);
  const wasRefreshingRef = useRef(false);
  const dragStartYRef = useRef<number | null>(null);
  const wheelAccumRef = useRef(0);
  const wheelDecayTimerRef = useRef<number | null>(null);

  const THRESHOLD = 74;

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
      {/* 居中液态玻璃刷新胶囊 */}
      <div
        style={{
          position: 'absolute',
          top: 0,
          left: '50%',
          zIndex: 4,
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
        style={{
          height: '100%',
          overflowY: 'auto',
          transform: `translateY(${contentOffset}px)`,
          transition: dragStartYRef.current !== null ? 'none' : 'transform 0.38s var(--spring-smooth)',
        }}
      >
        {children}
      </div>
    </div>
  );
};
