import React, { useEffect, useState } from 'react';
import {
  ArrowRight,
  BookOpen,
  Calendar,
  Camera,
  CheckCircle2,
  ClipboardPaste,
  Download,
  ExternalLink,
  KeyRound,
  Palette,
  Sparkles,
} from 'lucide-react';

interface OnboardingOverlayProps {
  visible: boolean;
  onFinish: (jumpToApiConfig: boolean) => void;
}

/**
 * 与 Android 端 100% 同步的 4 页沉浸式新手引导（同步湘水蓝/湘大红双主题与北大法宝 MCP 实时论文接入引导）
 */
export const OnboardingOverlay: React.FC<OnboardingOverlayProps> = ({ visible, onFinish }) => {
  const [page, setPage] = useState(0);
  const [apiTab, setApiTab] = useState<0 | 1 | 2>(0);

  useEffect(() => {
    if (!visible || page !== 3) return;
    const timer = window.setInterval(() => {
      setApiTab((prev) => ((prev + 1) % 3) as 0 | 1 | 2);
    }, 3200);
    return () => window.clearInterval(timer);
  }, [visible, page]);

  if (!visible) return null;

  const isLast = page === 3;

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        top: 40,
        zIndex: 100,
        background: 'var(--bg)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 24,
      }}
    >
      <div
        className="glass-card"
        style={{
          width: 'min(560px, 100%)',
          maxHeight: 'calc(100vh - 88px)',
          borderRadius: 28,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          animation: 'popIn 0.3s var(--spring-snappy)',
        }}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '16px 22px 6px',
          }}
        >
          <span className="soft-pill blue">新手指南 {page + 1} / 4</span>
          <button className="btn-ghost" onClick={() => onFinish(false)}>
            跳过
          </button>
        </div>

        <div style={{ flex: 1, overflowY: 'auto', padding: '12px 26px 8px' }}>
          {page === 0 && (
            <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 14 }}>
              <img
                src="./brand-avatar.png"
                alt="湘大法学助手"
                style={{ width: 82, height: 82, borderRadius: 24, boxShadow: '0 8px 24px var(--brand-glow)' }}
              />
              <h2 style={{ margin: 0, fontSize: 22 }}>湘大法学助手 · Windows 桌面端</h2>
              <p style={{ margin: 0, fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
                每次打开自动静默同步湘潭大学法学学部最新讲座、院务公告与核心法学论文，支持广义学科语义模糊检索与 Alt+←/→ 丝滑切栏。
              </p>
              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <FeatureRow Icon={Calendar} title="一键导入系统日历" desc="导出标准 .ics 日程并自动设置开讲前 30 分钟桌面提醒" />
                <FeatureRow Icon={Sparkles} title="Windows 原生离线识图" desc="无需配置 API Key，点击「识图提时间」自动提取海报时间地点" />
                <FeatureRow Icon={Palette} title="湘水蓝 · 湘大红双主题配色" desc="可在「设置」一键切换湘江清波「湘水蓝」或校徽正红「湘大红」配色" />
              </div>
            </div>
          )}

          {page === 1 && (
            <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 14 }}>
              <div
                style={{
                  width: 72,
                  height: 72,
                  borderRadius: 22,
                  background: 'var(--mint-bg)',
                  color: 'var(--mint)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <Camera size={34} />
              </div>
              <h2 style={{ margin: 0, fontSize: 22 }}>院务工具书 + 讲座集章打卡</h2>
              <p style={{ margin: 0, fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
                左侧「院务」频道聚合湘大法学学部通知公告与全量离线规章制度，支持自选置顶与附件直下；「讲座」页右上角「集章」胶囊直达 8 次听讲打卡。
              </p>
              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <FeatureRow Icon={Download} title="与安卓端 100% 互通的 ZIP 材料包" desc="内含 Excel 汇总表、可打印报告、重命名照片与跨设备备份 JSON" />
                <FeatureRow Icon={CheckCircle2} title="系统托盘与原生桌面提醒" desc="后台每 4 小时静默刷新，开讲前与截稿前自动弹出 Windows 系统通知" />
              </div>
            </div>
          )}

          {page === 2 && (
            <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 14 }}>
              <div
                style={{
                  width: 72,
                  height: 72,
                  borderRadius: 22,
                  background: 'var(--primary-container)',
                  color: 'var(--brand-primary)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <BookOpen size={34} />
              </div>
              <h2 style={{ margin: 0, fontSize: 22 }}>法学征文秒录 · 每日核心论文</h2>
              <p style={{ margin: 0, fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
                在「征文」频道顶部一键切换「法学征文 | 每日论文」：微信复制或 Ctrl+V 贴图即可秒录征文；每日早 08:00 自动精选 10 篇近三年 74 本核心法学期刊论文，支持个人批注与一键复制标准引注。
              </p>
              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <FeatureRow Icon={ClipboardPaste} title="免 Key 离线征文与长图识字" desc="粘贴文字或截图自动提取主办方、截稿日与投稿邮箱，开启 7/3/1 天提醒" />
                <FeatureRow Icon={BookOpen} title="核心论文定时 + API 即时双模式" desc="普通版享云端每日定时推送；配置北大法宝 MCP Token 后可随时点击实时拉取新论文" />
              </div>
            </div>
          )}

          {page === 3 && (
            <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12 }}>
              <h2 style={{ margin: 0, fontSize: 22 }}>免配置直接用 · 进阶 API 实时刷新</h2>
              <p style={{ margin: 0, fontSize: 13, color: 'var(--text-secondary)' }}>
                普通同学无需折腾任何 API；进阶用户可按需配置北大法宝、元宝搜索或智谱 AI 密钥。
              </p>

              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', background: 'var(--mint-bg)', borderColor: 'rgba(52,199,89,0.28)' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                  <span className="soft-pill" style={{ background: 'var(--mint)', color: '#fff' }}>普通版 · 免配置</span>
                  <strong style={{ fontSize: 13.5 }}>不注册、不填 Key 直接开箱用</strong>
                </div>
                <div style={{ fontSize: 12.5, lineHeight: 1.75 }}>
                  ✓ 自动同步湘大法学讲座、通知公告与全量离线规章制度<br />
                  ✓ 云端每日早 08:00 定时推送 10 篇 74 本核心法学期刊论文与精选征文<br />
                  ✓ 内置 Windows 原生离线中文 OCR 识图 + 8 次集章打卡与跨端 ZIP 备份
                </div>
              </div>

              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                  {(['北大法宝论文 API', '元宝搜征文', '智谱 AI 识图'] as const).map((label, idx) => {
                    const active = apiTab === idx;
                    return (
                      <button
                        key={label}
                        type="button"
                        className="bounce-btn"
                        onClick={() => setApiTab(idx as 0 | 1 | 2)}
                        style={{
                          border: 'none',
                          borderRadius: 999,
                          padding: '5px 12px',
                          fontSize: 12,
                          fontWeight: 600,
                          background: active ? 'var(--brand-primary)' : 'var(--bg-subtle)',
                          color: active ? '#fff' : 'var(--text-secondary)',
                        }}
                      >
                        {label}
                      </button>
                    );
                  })}
                </div>

                {apiTab === 0 && (
                  <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', lineHeight: 1.65 }}>
                    <strong style={{ color: 'var(--brand-primary)', display: 'block', marginBottom: 4 }}>
                      北大法宝 MCP 论文接口 · 随时点击实时推送 10 篇
                    </strong>
                    ① 登录北大法宝 MCP 开放平台获取个人 Access Token<br />
                    ② 进入「设置 → 北大法宝 MCP 论文接口」粘贴并点「保存并测试」（0 积分连通校验）<br />
                    ③ 在「征文 → 每日论文」点击刷新即可按 74 本白名单即时拉取新论文（清空即恢复定时版）
                  </div>
                )}

                {apiTab === 1 && (
                  <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', lineHeight: 1.65 }}>
                    <strong style={{ color: 'var(--brand-primary)', display: 'block', marginBottom: 4 }}>
                      腾讯云元宝搜索 API · 每月 2000 次免费直搜
                    </strong>
                    ① 打开腾讯云元宝搜索控制台微信扫码免费开通并创建 API Key<br />
                    ② 粘贴至「设置 → 腾讯云元宝搜索 API」保存并测试通过<br />
                    ③ 在「法学征文」点击刷新即可直连实时检索最新研博征稿
                  </div>
                )}

                {apiTab === 2 && (
                  <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', lineHeight: 1.65 }}>
                    <strong style={{ color: 'var(--brand-primary)', display: 'block', marginBottom: 4 }}>
                      智谱 Flash 免费大模型 + 安卓/Windows 口令互通
                    </strong>
                    ① 智谱 glm-4-flash / glm-4v-flash 免费可用，对复杂排版海报长图做 AI 精读<br />
                    ② 北大法宝 / 元宝 / AI 三项密钥均支持一键生成 `XTULAW_CFG_V1:` 口令，与安卓端或室友 1 秒同步！
                  </div>
                )}

                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                  <button
                    className="soft-pill blue bounce-btn"
                    style={{ border: 'none', cursor: 'pointer', padding: '5px 11px' }}
                    onClick={() => window.xtuDesktop.openExternal('https://www.pkulaw.com/')}
                  >
                    <ExternalLink size={12} /> 北大法宝 MCP
                  </button>
                  <button
                    className="soft-pill blue bounce-btn"
                    style={{ border: 'none', cursor: 'pointer', padding: '5px 11px' }}
                    onClick={() => window.xtuDesktop.openExternal('https://console.cloud.tencent.com/wsapi/index')}
                  >
                    <ExternalLink size={12} /> 元宝搜索免费额度
                  </button>
                  <button
                    className="soft-pill green bounce-btn"
                    style={{ border: 'none', cursor: 'pointer', padding: '5px 11px' }}
                    onClick={() => window.xtuDesktop.openExternal('https://bigmodel.cn/usercenter/proj-mgmt/apikeys')}
                  >
                    <ExternalLink size={12} /> 智谱 Flash 免费 Key
                  </button>
                </div>
              </div>
            </div>
          )}
        </div>

        {/* 底部弹性指示点与主按钮 */}
        <div style={{ padding: '14px 26px 22px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 14 }}>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            {[0, 1, 2, 3].map((idx) => (
              <div
                key={idx}
                onClick={() => setPage(idx)}
                style={{
                  height: 8,
                  width: page === idx ? 26 : 8,
                  borderRadius: 99,
                  background: page === idx ? 'var(--brand-primary)' : 'var(--input-border)',
                  cursor: 'pointer',
                  transition: 'width 0.28s var(--spring-snappy), background-color 0.2s ease',
                }}
              />
            ))}
          </div>

          {isLast ? (
            <div style={{ width: '100%', display: 'flex', flexDirection: 'column', gap: 8 }}>
              <button className="btn-primary" style={{ width: '100%', height: 46 }} onClick={() => onFinish(false)}>
                <CheckCircle2 size={17} /> 免配置直接开始使用（推荐）
              </button>
              <button className="btn-outline" style={{ width: '100%', height: 42 }} onClick={() => onFinish(true)}>
                <KeyRound size={15} /> 进阶：配置北大法宝 / 元宝 / AI 密钥
              </button>
            </div>
          ) : (
            <button className="btn-primary" style={{ width: '100%', height: 46 }} onClick={() => setPage((p) => Math.min(3, p + 1))}>
              下一步 <ArrowRight size={17} />
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

const FeatureRow: React.FC<{ Icon: React.FC<{ size?: number }>; title: string; desc: string }> = ({
  Icon,
  title,
  desc,
}) => (
  <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
    <div
      style={{
        width: 34,
        height: 34,
        borderRadius: '50%',
        background: 'var(--primary-container)',
        color: 'var(--brand-primary)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
      }}
    >
      <Icon size={17} />
    </div>
    <div>
      <div style={{ fontSize: 13.5, fontWeight: 700 }}>{title}</div>
      <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{desc}</div>
    </div>
  </div>
);
