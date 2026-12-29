import React from 'react';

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
        display: 'inline-flex',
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
