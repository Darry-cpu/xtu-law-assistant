import React from 'react';
import { Sparkles, X } from 'lucide-react';

interface ClipboardCfpBannerProps {
  text: string | null;
  onAccept: () => void;
  onDismiss: () => void;
}

/**
 * 与 Android 端完全一致的「30 秒自动消失的液态玻璃一键录入横幅」（打卡页与二级弹窗打开时自动避让）
 */
export const ClipboardCfpBanner: React.FC<ClipboardCfpBannerProps> = ({
  text,
  onAccept,
  onDismiss,
}) => {
  if (!text) return null;
  return (
    <div
      className="liquid-glass"
      style={{
        position: 'fixed',
        top: 52,
        left: '50%',
        transform: 'translateX(-50%)',
        zIndex: 55,
        width: 'min(560px, calc(100vw - 140px))',
        borderRadius: 20,
        padding: '10px 14px',
        display: 'flex',
        alignItems: 'center',
        gap: 10,
        animation: 'toastDrop 0.3s var(--spring-snappy) forwards',
      }}
    >
      <Sparkles size={19} style={{ color: 'var(--brand-primary)', flexShrink: 0 }} />
      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>发现刚复制的征文信息</div>
        <div
          style={{
            fontSize: 12,
            color: 'var(--text-secondary)',
            whiteSpace: 'nowrap',
            overflow: 'hidden',
            textOverflow: 'ellipsis',
          }}
        >
          {text.replace(/\s+/g, ' ')}
        </div>
      </div>
      <button
        className="btn-primary"
        style={{ height: 32, padding: '0 14px', fontSize: 12.5 }}
        onClick={onAccept}
      >
        一键录入
      </button>
      <button
        className="btn-ghost"
        style={{ padding: 6 }}
        title="关闭"
        onClick={onDismiss}
      >
        <X size={16} />
      </button>
    </div>
  );
};
