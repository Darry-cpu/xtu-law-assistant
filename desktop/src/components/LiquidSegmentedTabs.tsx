import React, { useLayoutEffect, useRef, useState } from 'react';

interface LiquidSegmentedTabsProps<T extends string> {
  items: Array<{ value: T; label: string }>;
  selected: T;
  onSelect: (val: T) => void;
  tabMinWidth?: number;
}

/**
 * BiliPai 同款「物理弹簧滑行液态分段胶囊」
 */
export function LiquidSegmentedTabs<T extends string>({
  items,
  selected,
  onSelect,
  tabMinWidth = 72,
}: LiquidSegmentedTabsProps<T>) {
  const idx = Math.max(0, items.findIndex((i) => i.value === selected));
  return (
    <div
      style={{
        display: 'inline-grid',
        gridTemplateColumns: `repeat(${Math.max(1, items.length)}, minmax(${tabMinWidth}px, 1fr))`,
        position: 'relative',
        height: 40,
        padding: 4,
        borderRadius: 999,
        background: 'var(--seg-track)',
        border: '1px solid var(--card-border)',
      }}
    >
      <div
        style={{
          position: 'absolute',
          top: 4,
          bottom: 4,
          left: 4,
          width: `calc((100% - 8px) / ${items.length})`,
          borderRadius: 999,
          background: 'var(--seg-thumb)',
          boxShadow: '0 2px 8px rgba(0, 0, 0, 0.12)',
          transform: `translateX(${idx * 100}%)`,
          transition: 'transform 0.34s var(--spring-snappy)',
          pointerEvents: 'none',
        }}
      />
      {items.map((item) => {
        const active = item.value === selected;
        return (
          <button
            key={item.value}
            onClick={() => onSelect(item.value)}
            className="bounce-btn"
            style={{
              position: 'relative',
              zIndex: 1,
              minWidth: tabMinWidth,
              flex: 1,
              height: '100%',
              borderRadius: 999,
              border: 'none',
              background: 'transparent',
              color: active ? 'var(--brand-primary)' : 'var(--text-secondary)',
              fontSize: 13,
              fontWeight: active ? 700 : 500,
              padding: '0 12px',
              whiteSpace: 'nowrap',
            }}
          >
            {item.label}
          </button>
        );
      })}
    </div>
  );
}

/**
 * 与「法学征文」二级分段胶囊同源的可横向滚动液态玻璃筛选轨道：
 * 单一常驻弹簧滑块（平滑位移与宽幅过渡）+ 固定字重，杜绝切换闪动与邻近按钮宽度跳变。
 */
export function LiquidScrollableFilterBar<T extends string>({
  items,
  selected,
  onSelect,
}: {
  items: Array<{ value: T; label: string }>;
  selected: T;
  onSelect: (val: T) => void;
}) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const btnRefs = useRef<Array<HTMLButtonElement | null>>([]);
  const [thumb, setThumb] = useState<{ left: number; width: number; ready: boolean }>({
    left: 0,
    width: 0,
    ready: false,
  });
  const selectedIndex = Math.max(0, items.findIndex((i) => i.value === selected));

  useLayoutEffect(() => {
    const btn = btnRefs.current[selectedIndex];
    if (!btn) return;
    setThumb({ left: btn.offsetLeft, width: btn.offsetWidth, ready: true });
    const container = containerRef.current;
    if (container && container.scrollWidth > container.clientWidth) {
      const targetScroll = btn.offsetLeft + btn.offsetWidth / 2 - container.clientWidth / 2;
      container.scrollTo({ left: Math.max(0, targetScroll), behavior: 'smooth' });
    }
  }, [selectedIndex, items]);

  return (
    <div
      ref={containerRef}
      style={{
        display: 'inline-flex',
        position: 'relative',
        alignItems: 'center',
        gap: 2,
        maxWidth: '100%',
        height: 40,
        padding: 4,
        borderRadius: 999,
        background: 'var(--seg-track)',
        border: '1px solid var(--card-border)',
        overflowX: 'auto',
      }}
    >
      {thumb.ready && thumb.width > 0 && (
        <div
          style={{
            position: 'absolute',
            top: 4,
            bottom: 4,
            left: 0,
            width: thumb.width,
            borderRadius: 999,
            background: 'var(--seg-thumb)',
            boxShadow: '0 2px 8px rgba(0, 0, 0, 0.12)',
            transform: `translateX(${thumb.left}px)`,
            transition: 'transform 0.32s var(--spring-snappy), width 0.32s var(--spring-snappy)',
            pointerEvents: 'none',
          }}
        />
      )}
      {items.map((item, idx) => {
        const active = item.value === selected;
        return (
          <button
            key={item.value}
            ref={(el) => {
              btnRefs.current[idx] = el;
            }}
            type="button"
            onClick={() => onSelect(item.value)}
            className="bounce-btn"
            style={{
              position: 'relative',
              zIndex: 1,
              height: '100%',
              borderRadius: 999,
              border: 'none',
              background: 'transparent',
              color: active ? 'var(--brand-primary)' : 'var(--text-secondary)',
              fontSize: 12.5,
              fontWeight: 600,
              padding: '0 14px',
              whiteSpace: 'nowrap',
              flexShrink: 0,
              transition: 'color 0.2s ease',
            }}
          >
            {item.label}
          </button>
        );
      })}
    </div>
  );
}
