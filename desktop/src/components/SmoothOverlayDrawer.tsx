import React, { useEffect } from 'react';

interface SmoothOverlayDrawerProps {
  open: boolean;
  onClose: () => void;
  maxWidth?: number;
  children: React.ReactNode;
}

/**
 * 澎湃 OS / iOS 风格平滑侧滑详情页容器（支持 Esc 键关闭 + 柔暗压底遮罩）
 */
export const SmoothOverlayDrawer: React.FC<SmoothOverlayDrawerProps> = ({
  open,
  onClose,
  maxWidth = 680,
  children,
}) => {
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  if (!open) return null;

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        top: 40,
        zIndex: 60,
        display: 'flex',
        justifyContent: 'flex-end',
        background: 'var(--scrim)',
        backdropFilter: 'blur(3px)',
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div
        style={{
          width: `min(${maxWidth}px, 100%)`,
          height: '100%',
          background: 'var(--bg)',
          borderLeft: '1px solid var(--card-border)',
          boxShadow: '-16px 0 42px rgba(0, 0, 0, 0.22)',
          display: 'flex',
          flexDirection: 'column',
          animation: 'slideInRight 0.28s var(--spring-smooth)',
          overflow: 'hidden',
        }}
      >
        {children}
      </div>
    </div>
  );
};
