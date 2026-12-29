import React from 'react';

export type ToastTone = 'info' | 'success' | 'error';

export interface ToastData {
  id: number;
  message: string;
  tone: ToastTone;
}

export const FloatingGlassToast: React.FC<{ toast: ToastData | null }> = ({ toast }) => {
  if (!toast) return null;
  const dotColor =
    toast.tone === 'success'
      ? 'var(--mint)'
      : toast.tone === 'error'
        ? 'var(--coral)'
        : 'var(--brand-primary)';

  return (
    <div
      key={toast.id}
      className="liquid-glass"
      style={{
        position: 'fixed',
        top: 52,
        left: '50%',
        zIndex: 120,
        borderRadius: 999,
        padding: '10px 18px',
        display: 'flex',
        alignItems: 'center',
        gap: 10,
        maxWidth: 'min(520px, 86vw)',
        animation: 'toastDrop 0.3s var(--spring-snappy) forwards',
        pointerEvents: 'none',
      }}
    >
      <span
        style={{
          width: 9,
          height: 9,
          borderRadius: '50%',
          background: dotColor,
          flexShrink: 0,
        }}
      />
      <span style={{ fontSize: 13.5, fontWeight: 500, color: 'var(--text-primary)' }}>
        {toast.message}
      </span>
    </div>
  );
};
