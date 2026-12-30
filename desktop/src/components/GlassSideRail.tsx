import React from 'react';
import { FileText, GraduationCap, Landmark, Settings } from 'lucide-react';
import type { MainTab } from '../../shared/types';

interface GlassSideRailProps {
  currentTab: MainTab;
  iconOnly: boolean;
  unreadNoticeCount?: number;
  onSelectTab: (tab: MainTab) => void;
  onOpenSettings: () => void;
}

const ITEMS: Array<{ tab: MainTab; label: string; Icon: React.FC<{ size?: number }> }> = [
  { tab: 'LECTURES', label: '讲座', Icon: GraduationCap },
  { tab: 'AFFAIRS', label: '院务', Icon: Landmark },
  { tab: 'CFPS', label: '征文', Icon: FileText },
];

/**
 * 与 Android 平板端 100% 同步的「悬浮液态玻璃侧边导航栏」：
 * 真实物理弹簧滑块 + 3 个一级频道（讲座 / 院务 / 征文）+ 院务未读红点 + 仅图标无字模式
 */
export const GlassSideRail: React.FC<GlassSideRailProps> = ({
  currentTab,
  iconOnly,
  unreadNoticeCount = 0,
  onSelectTab,
  onOpenSettings,
}) => {
  const activeIdx = Math.max(0, ITEMS.findIndex((i) => i.tab === currentTab));
  const itemHeight = iconOnly ? 50 : 60;
  const gap = 8;

  return (
    <aside
      style={{
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '12px 0 18px 16px',
        flexShrink: 0,
      }}
    >
      <div
        className="liquid-glass"
        style={{
          width: iconOnly ? 64 : 76,
          borderRadius: 34,
          padding: 8,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 10,
          transition: 'width 0.28s var(--spring-smooth)',
        }}
      >
        <div
          style={{
            position: 'relative',
            width: '100%',
            display: 'flex',
            flexDirection: 'column',
            gap,
          }}
        >
          {/* 真实纵向弹簧滑块 */}
          <div
            style={{
              position: 'absolute',
              left: 0,
              right: 0,
              top: 0,
              height: itemHeight,
              borderRadius: 24,
              background: 'var(--primary-container)',
              transform: `translateY(${activeIdx * (itemHeight + gap)}px)`,
              transition: 'transform 0.34s var(--spring-snappy), height 0.24s ease',
              pointerEvents: 'none',
            }}
          />

          {ITEMS.map(({ tab, label, Icon }) => {
            const active = currentTab === tab;
            return (
              <button
                key={tab}
                title={label}
                onClick={() => onSelectTab(tab)}
                className="bounce-btn"
                style={{
                  position: 'relative',
                  zIndex: 1,
                  width: '100%',
                  height: itemHeight,
                  borderRadius: 24,
                  border: 'none',
                  background: 'transparent',
                  color: active ? 'var(--brand-primary)' : 'var(--text-secondary)',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 3,
                }}
              >
                <div style={{ position: 'relative', display: 'inline-flex' }}>
                  <Icon size={21} />
                  {tab === 'AFFAIRS' && unreadNoticeCount > 0 && (
                    <span
                      style={{
                        position: 'absolute',
                        top: -2,
                        right: -4,
                        width: 8,
                        height: 8,
                        borderRadius: '50%',
                        background: 'var(--coral)',
                        boxShadow: '0 0 0 2px var(--surface)',
                      }}
                    />
                  )}
                </div>
                {!iconOnly && (
                  <span style={{ fontSize: 11.5, fontWeight: active ? 700 : 500 }}>{label}</span>
                )}
              </button>
            );
          })}
        </div>

        <div style={{ width: 28, height: 1, background: 'var(--divider)' }} />

        <button
          title="设置"
          onClick={onOpenSettings}
          className="bounce-btn"
          style={{
            width: 46,
            height: 46,
            borderRadius: 999,
            border: 'none',
            background: 'transparent',
            color: 'var(--text-secondary)',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 2,
          }}
        >
          <Settings size={20} />
        </button>
      </div>
    </aside>
  );
};
