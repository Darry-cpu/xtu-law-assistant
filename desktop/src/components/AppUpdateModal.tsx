import React from 'react';
import { CheckCircle2, Download, ExternalLink, RefreshCw, Sparkles } from 'lucide-react';
import type { AppUpdateInfo, DownloadProgress } from '../../shared/types';

export type UpdateDialogState =
  | { kind: 'hidden' }
  | { kind: 'available'; info: AppUpdateInfo }
  | { kind: 'downloading'; info: AppUpdateInfo; progress: DownloadProgress }
  | { kind: 'ready'; info: AppUpdateInfo; installerPath: string }
  | { kind: 'error'; info: AppUpdateInfo; message: string };

interface AppUpdateModalProps {
  state: UpdateDialogState;
  currentVersion: string;
  onStartDownload: (info: AppUpdateInfo) => void;
  onCancelDownload: () => void;
  onInstall: (installerPath: string) => void;
  onDismiss: (skipThisVersion: boolean) => void;
}

function formatBytes(bytes: number): string {
  if (!bytes || bytes <= 0) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function formatSpeed(bps: number): string {
  if (!bps || bps <= 0) return '';
  if (bps < 1024 * 1024) return `${Math.round(bps / 1024)} KB/s`;
  return `${(bps / (1024 * 1024)).toFixed(1)} MB/s`;
}

export const AppUpdateModal: React.FC<AppUpdateModalProps> = ({
  state,
  currentVersion,
  onStartDownload,
  onCancelDownload,
  onInstall,
  onDismiss,
}) => {
  if (state.kind === 'hidden') return null;
  const info = state.info;
  const mirrorBrowserUrl = /^https:\/\/github\.com\//i.test(info.downloadUrl)
    ? `https://gh-proxy.org/${info.downloadUrl}`
    : info.downloadUrl || info.releasePageUrl;

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 110,
        background: 'var(--scrim)',
        backdropFilter: 'blur(6px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 24,
      }}
    >
      <div
        className="liquid-glass"
        style={{
          width: 'min(440px, 100%)',
          borderRadius: 28,
          overflow: 'hidden',
          animation: 'popIn 0.28s var(--spring-snappy)',
        }}
      >
        {/* 顶部渐变横幅 */}
        <div
          style={{
            background: 'linear-gradient(135deg, #007AFF 0%, #3FA2FF 100%)',
            padding: '20px 22px',
            display: 'flex',
            alignItems: 'center',
            gap: 14,
            color: '#fff',
          }}
        >
          <img
            src="./brand-avatar.png"
            alt="湘大法学助手"
            style={{ width: 52, height: 52, borderRadius: 16, objectFit: 'cover' }}
          />
          <div style={{ flex: 1, minWidth: 0 }}>
            <span
              className="soft-pill"
              style={{ background: 'rgba(255,255,255,0.22)', color: '#fff', marginBottom: 4 }}
            >
              <Sparkles size={12} /> 发现新版本 · {info.tagName}
            </span>
            <div style={{ fontSize: 16, fontWeight: 700, lineHeight: 1.3 }}>{info.title}</div>
            <div style={{ fontSize: 11.5, opacity: 0.88, marginTop: 3 }}>
              当前 v{currentVersion} → v{info.versionName}
              {info.assetSizeBytes > 0 ? ` · ${formatBytes(info.assetSizeBytes)}` : ''}
            </div>
          </div>
        </div>

        {/* 内容区 */}
        <div style={{ padding: '18px 20px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div
            style={{
              background: 'var(--bg-subtle)',
              borderRadius: 16,
              padding: 14,
              maxHeight: 180,
              overflowY: 'auto',
            }}
          >
            <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--brand-primary)', marginBottom: 6 }}>
              本次更新内容
            </div>
            <div style={{ fontSize: 12.5, lineHeight: 1.65, whiteSpace: 'pre-wrap' }}>{info.changelog}</div>
          </div>

          {state.kind === 'available' && (
            <>
              <button className="btn-primary" style={{ width: '100%', height: 46 }} onClick={() => onStartDownload(info)}>
                <Download size={17} /> 立即高速镜像下载更新
              </button>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <button className="btn-ghost" onClick={() => onDismiss(false)}>
                  暂不更新（跳过）
                </button>
                <button className="btn-ghost" onClick={() => onDismiss(true)}>
                  忽略此版本
                </button>
              </div>
            </>
          )}

          {state.kind === 'downloading' && (
            <>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12.5 }}>
                  <span>正在下载（{state.progress.sourceLabel || '连接中'}）</span>
                  <strong style={{ color: 'var(--brand-primary)' }}>
                    {state.progress.percent >= 0 ? `${state.progress.percent}%` : formatBytes(state.progress.downloadedBytes)}
                  </strong>
                </div>
                <div style={{ height: 8, borderRadius: 99, background: 'var(--bg-subtle)', overflow: 'hidden' }}>
                  <div
                    style={{
                      width: `${Math.max(4, state.progress.percent >= 0 ? state.progress.percent : 25)}%`,
                      height: '100%',
                      borderRadius: 99,
                      background: 'var(--brand-primary)',
                      transition: 'width 0.18s ease',
                    }}
                  />
                </div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                  {formatBytes(state.progress.downloadedBytes)}
                  {state.progress.totalBytes > 0 ? ` / ${formatBytes(state.progress.totalBytes)}` : ''}
                  {formatSpeed(state.progress.speedBytesPerSec) ? ` · ${formatSpeed(state.progress.speedBytesPerSec)}` : ''}
                </div>
              </div>
              <button className="btn-outline" style={{ width: '100%' }} onClick={onCancelDownload}>
                取消下载
              </button>
            </>
          )}

          {state.kind === 'ready' && (
            <>
              <div
                style={{
                  background: 'var(--mint-bg)',
                  color: 'var(--mint-text)',
                  borderRadius: 14,
                  padding: '10px 12px',
                  fontSize: 12.5,
                  display: 'flex',
                  alignItems: 'center',
                  gap: 8,
                }}
              >
                <CheckCircle2 size={18} /> 安装包已校验就绪，点击下方按钮立即安装更新。
              </div>
              <button
                className="btn-primary"
                style={{ width: '100%', height: 46, background: 'var(--mint)' }}
                onClick={() => onInstall(state.installerPath)}
              >
                立即启动安装程序
              </button>
              <button className="btn-ghost" onClick={() => onDismiss(false)}>
                稍后再装
              </button>
            </>
          )}

          {state.kind === 'error' && (
            <>
              <div
                style={{
                  background: 'var(--coral-bg)',
                  color: 'var(--coral-text)',
                  borderRadius: 14,
                  padding: '10px 12px',
                  fontSize: 12.5,
                }}
              >
                {state.message}
              </div>
              <div style={{ display: 'flex', gap: 10 }}>
                <button className="btn-primary" style={{ flex: 1 }} onClick={() => onStartDownload(info)}>
                  <RefreshCw size={15} /> 重试下载
                </button>
                <button
                  className="btn-outline"
                  style={{ flex: 1 }}
                  onClick={() => window.xtuDesktop.openExternal(mirrorBrowserUrl)}
                >
                  <ExternalLink size={15} /> 浏览器加速下载
                </button>
              </div>
              <button className="btn-ghost" onClick={() => onDismiss(false)}>
                暂不更新
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
};
