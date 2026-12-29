import React from 'react';
import { Minus, Square, X } from 'lucide-react';

interface TitleBarProps {
  versionName: string;
  lastSyncSource: string;
}

export const TitleBar: React.FC<TitleBarProps> = ({ versionName, lastSyncSource }) => {
  return (
    <header
      className="drag-region"
      style={{
        height: 40,
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        padding: '0 10px 0 18px',
        flexShrink: 0,
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: 9 }}>
        <img
          src="./brand-avatar.png"
          alt="湘大法学助手"
          style={{ width: 22, height: 22, borderRadius: '50%', objectFit: 'cover' }}
        />
        <span style={{ fontSize: 13, fontWeight: 700, letterSpacing: '-0.2px' }}>湘大法学助手</span>
        <span
          className="soft-pill muted"
          style={{ fontSize: 10.5, padding: '2px 8px', fontWeight: 500 }}
        >
          v{versionName} · {lastSyncSource}
        </span>
      </div>

      <div className="no-drag" style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
        <button
          title="最小化"
          onClick={() => window.xtuDesktop.windowMinimize()}
          style={winBtnStyle}
          className="win-ctrl-btn"
        >
          <Minus size={14} />
        </button>
        <button
          title="最大化 / 还原"
          onClick={() => window.xtuDesktop.windowToggleMaximize()}
          style={winBtnStyle}
          className="win-ctrl-btn"
        >
          <Square size={12} />
        </button>
        <button
          title="关闭（可在设置切换最小化到托盘）"
          onClick={() => window.xtuDesktop.windowClose()}
          style={{ ...winBtnStyle }}
          className="win-ctrl-btn win-ctrl-close"
        >
          <X size={15} />
        </button>
      </div>
    </header>
  );
};

const winBtnStyle: React.CSSProperties = {
  width: 34,
  height: 28,
  borderRadius: 8,
  border: 'none',
  background: 'transparent',
  color: 'var(--text-secondary)',
  display: 'inline-flex',
  alignItems: 'center',
  justifyContent: 'center',
  cursor: 'pointer',
};
