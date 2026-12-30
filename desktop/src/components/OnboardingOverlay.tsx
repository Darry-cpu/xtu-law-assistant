import React, { useState } from 'react';
import {
  ArrowRight,
  Calendar,
  Camera,
  CheckCircle2,
  ClipboardPaste,
  Download,
  ExternalLink,
  KeyRound,
  Sparkles,
} from 'lucide-react';

interface OnboardingOverlayProps {
  visible: boolean;
  onFinish: (jumpToApiConfig: boolean) => void;
}

/**
 * 与 Android 端 100% 同步的 4 页沉浸式新手引导（第 4 页强调免配置开箱即用！）
 */
export const OnboardingOverlay: React.FC<OnboardingOverlayProps> = ({ visible, onFinish }) => {
  const [page, setPage] = useState(0);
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
          width: 'min(540px, 100%)',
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
                style={{ width: 82, height: 82, borderRadius: 24, boxShadow: '0 8px 24px rgba(0,122,255,0.2)' }}
              />
              <h2 style={{ margin: 0, fontSize: 22 }}>湘大法学助手 · Windows 桌面端</h2>
              <p style={{ margin: 0, fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
                每次打开自动静默同步湘潭大学法学学部最新讲座与云端法学征文，支持广义学科语义模糊检索（搜「民商法」即可覆盖破产、公司、合同、数据财产权等全部相关讲座）。
              </p>
              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <FeatureRow Icon={Calendar} title="一键导入系统日历" desc="导出标准 .ics 日程并自动设置开讲前 30 分钟桌面提醒" />
                <FeatureRow Icon={Sparkles} title="Windows 原生离线识图" desc="无需配置 API Key，点击「识图提时间」自动提取海报时间地点" />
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
                左侧「院务」频道聚合湘大法学学部通知公告与全量离线规章制度，支持一键自选置顶与 PDF/Word 附件直下；「讲座」页右上角「集章」胶囊直达 8 次听讲拍照打卡。
              </p>
              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <FeatureRow Icon={Download} title="与安卓端 100% 互通的 ZIP 材料包" desc="内含 Excel 汇总表、可打印 PDF 报告、重命名照片与跨设备备份 JSON" />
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
                <ClipboardPaste size={34} />
              </div>
              <h2 style={{ margin: 0, fontSize: 22 }}>微信复制一键录入 · 截稿阶梯提醒</h2>
              <p style={{ margin: 0, fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
                在电脑微信看到法学会议/期刊征文？复制文字切回软件顶部自动弹出 30 秒极简录入栏，也可直接 Ctrl+V 粘贴征文长图离线识字入库！
              </p>
              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 10 }}>
                <FeatureRow Icon={ClipboardPaste} title="零门槛离线正则提取" desc="不填任何 API Key，粘贴文字即可自动识别主办方、截稿日与投稿邮箱" />
                <FeatureRow Icon={Sparkles} title="免 Key 离线长图识字" desc="调用 Windows 内置中文 OCR，直接从截图自动抽取征文信息" />
              </div>
            </div>
          )}

          {page === 3 && (
            <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12 }}>
              <h2 style={{ margin: 0, fontSize: 22 }}>零配置开箱即用 · 进阶可选</h2>
              <p style={{ margin: 0, fontSize: 13, color: 'var(--text-secondary)' }}>
                普通同学完全不用折腾 API，直接点下方按钮即可开始使用全部核心功能。
              </p>

              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', background: 'var(--mint-bg)', borderColor: 'rgba(52,199,89,0.28)' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                  <span className="soft-pill" style={{ background: 'var(--mint)', color: '#fff' }}>默认自带</span>
                  <strong style={{ fontSize: 14 }}>不注册、不实名、免填密钥直接用</strong>
                </div>
                <div style={{ fontSize: 12.5, lineHeight: 1.75 }}>
                  ✓ 自动同步湘大法学官网最新讲座与云端 60+ 法学征文<br />
                  ✓ 内置 Windows 原生离线中文 OCR，免 Key 识别海报与微信截图<br />
                  ✓ 8 次听讲打卡、EXIF 防伪校验与安卓互通备份 ZIP
                </div>
              </div>

              <div className="glass-card" style={{ width: '100%', padding: 14, textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <span className="soft-pill blue">进阶选配</span>
                  <strong style={{ fontSize: 13.5 }}>专属搜索 / 大模型精读 / 与安卓口令互通</strong>
                </div>
                <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', lineHeight: 1.55 }}>
                  如需直连元宝搜最新征文或大模型精读，可随时在「设置」填写密钥，或直接粘贴安卓端导出的 `XTULAW_CFG_V1:` 口令 1 秒同步！
                </div>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                  <button
                    className="soft-pill blue bounce-btn"
                    style={{ border: 'none', cursor: 'pointer', padding: '5px 11px' }}
                    onClick={() => window.xtuDesktop.openExternal('https://console.cloud.tencent.com/wsapi/index')}
                  >
                    <ExternalLink size={12} /> 腾讯云元宝免费额度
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
                <KeyRound size={15} /> 进阶：去配专属密钥 / 导入安卓口令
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
