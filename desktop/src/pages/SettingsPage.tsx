import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  BookOpen,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  ClipboardPaste,
  Copy,
  Download,
  ExternalLink,
  Eye,
  EyeOff,
  FolderArchive,
  HelpCircle,
  KeyRound,
  Monitor,
  Moon,
  Palette,
  RefreshCw,
  Share2,
  Sparkles,
  Sun,
} from 'lucide-react';
import {
  decodeShareCode,
  detectClipboardCandidate,
  encodeShareMessage,
} from '../../shared/apiConfigShareCodec';
import {
  DEFAULT_BYOK_BASE_URL,
  DEFAULT_YUANBAO_URL,
  type AppSettings,
  type ClipboardKeyCandidate,
  type SharedApiConfig,
  type ThemeAccent,
  type ThemeMode,
} from '../../shared/types';
import { LiquidSegmentedTabs } from '../components/LiquidSegmentedTabs';

interface SettingsPageProps {
  versionName: string;
  settings: AppSettings;
  focusApiSection: boolean;
  onClose: () => void;
  onUpdateSettings: (patch: Partial<AppSettings>) => Promise<void>;
  onSaveAndTestYuanbao: (apiUrl: string, apiKey: string) => Promise<{ ok: boolean; message: string }>;
  onSaveAndTestByok: (
    baseUrl: string,
    apiKey: string,
    textModel: string,
    visionModel: string
  ) => Promise<{ ok: boolean; message: string }>;
  onSaveAndTestPkulaw: (apiKey: string) => Promise<{ ok: boolean; message: string }>;
  onImportSharedConfig: (config: SharedApiConfig) => Promise<void>;
  onRestoreBackupZip: () => Promise<void>;
  onCreateDesktopShortcut: () => Promise<void>;
  onCheckUpdate: () => Promise<void>;
  onReplayOnboarding: () => void;
  onToast: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

const BYOK_PRESETS = [
  {
    id: 'zhipu',
    label: '智谱免费',
    baseUrl: 'https://open.bigmodel.cn/api/paas/v4',
    textModel: 'glm-4-flash-250414',
    visionModel: 'glm-4v-flash',
    consoleUrl: 'https://open.bigmodel.cn/usercenter/apikeys',
  },
  {
    id: 'siliconflow',
    label: '硅基流动',
    baseUrl: 'https://api.siliconflow.cn/v1',
    textModel: 'Qwen/Qwen2.5-7B-Instruct',
    visionModel: 'Qwen/Qwen2.5-VL-7B-Instruct',
    consoleUrl: 'https://cloud.siliconflow.cn/account/ak',
  },
  {
    id: 'deepseek',
    label: 'DeepSeek',
    baseUrl: 'https://api.deepseek.com/v1',
    textModel: 'deepseek-chat',
    visionModel: '',
    consoleUrl: 'https://platform.deepseek.com/api_keys',
  },
  {
    id: 'qwen',
    label: '通义千问',
    baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    textModel: 'qwen-plus',
    visionModel: 'qwen-vl-plus',
    consoleUrl: 'https://bailian.console.aliyun.com/?apiKey=1',
  },
] as const;

export const SettingsPage: React.FC<SettingsPageProps> = ({
  versionName,
  settings,
  focusApiSection,
  onClose,
  onUpdateSettings,
  onSaveAndTestYuanbao,
  onSaveAndTestByok,
  onSaveAndTestPkulaw,
  onImportSharedConfig,
  onRestoreBackupZip,
  onCreateDesktopShortcut,
  onCheckUpdate,
  onReplayOnboarding,
  onToast,
}) => {
  const apiSectionRef = useRef<HTMLDivElement | null>(null);

  // API 本地表单状态
  const [yuanbaoKey, setYuanbaoKey] = useState(settings.yuanbaoApiKey);
  const [yuanbaoUrl, setYuanbaoUrl] = useState(settings.yuanbaoApiUrl || DEFAULT_YUANBAO_URL);
  const [showYuanbaoKey, setShowYuanbaoKey] = useState(false);
  const [testingYuanbao, setTestingYuanbao] = useState(false);
  const [yuanbaoStatusMsg, setYuanbaoStatusMsg] = useState<string | null>(null);

  const [byokKey, setByokKey] = useState(settings.byokApiKey);
  const [byokBaseUrl, setByokBaseUrl] = useState(settings.byokBaseUrl || DEFAULT_BYOK_BASE_URL);
  const [byokTextModel, setByokTextModel] = useState(settings.byokTextModel);
  const [byokVisionModel, setByokVisionModel] = useState(settings.byokVisionModel);
  const [showByokKey, setShowByokKey] = useState(false);
  const [testingByok, setTestingByok] = useState(false);
  const [byokStatusMsg, setByokStatusMsg] = useState<string | null>(null);

  const [pkulawKey, setPkulawKey] = useState(settings.pkulawApiKey);
  const [showPkulawKey, setShowPkulawKey] = useState(false);
  const [testingPkulaw, setTestingPkulaw] = useState(false);
  const [pkulawStatusMsg, setPkulawStatusMsg] = useState<string | null>(null);

  const [showAdvancedApi, setShowAdvancedApi] = useState(false);
  const [showDataSource, setShowDataSource] = useState(false);
  const [repoSlug, setRepoSlug] = useState(settings.dataRepoSlug);
  const [shareCodeInput, setShareCodeInput] = useState('');
  const [candidate, setCandidate] = useState<ClipboardKeyCandidate | null>(null);
  const [checkingUpdate, setCheckingUpdate] = useState(false);

  // 同步外部配置更新
  useEffect(() => {
    setYuanbaoKey(settings.yuanbaoApiKey);
    setYuanbaoUrl(settings.yuanbaoApiUrl || DEFAULT_YUANBAO_URL);
    setByokKey(settings.byokApiKey);
    setByokBaseUrl(settings.byokBaseUrl || DEFAULT_BYOK_BASE_URL);
    setByokTextModel(settings.byokTextModel);
    setByokVisionModel(settings.byokVisionModel);
    setPkulawKey(settings.pkulawApiKey);
    setRepoSlug(settings.dataRepoSlug);
  }, [settings]);

  // 自动滚动至 API 增强配置区（从新手引导跳入时）
  useEffect(() => {
    if (focusApiSection && apiSectionRef.current) {
      setTimeout(() => {
        apiSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }, 120);
    }
  }, [focusApiSection]);

  // 剪贴板智能嗅探（打开设置页 & 窗口切回前台时自动检测口令/密钥）
  const sniffClipboard = async () => {
    try {
      const text = await window.xtuDesktop.readClipboardText();
      const detected = detectClipboardCandidate(text, {
        yuanbaoApiKey: settings.yuanbaoApiKey,
        byokApiKey: settings.byokApiKey,
        pkulawApiKey: settings.pkulawApiKey,
      });
      setCandidate(detected);
    } catch {
      // ignore
    }
  };

  useEffect(() => {
    sniffClipboard();
    const unsub = window.xtuDesktop.onWindowFocused(() => {
      sniffClipboard();
    });
    return unsub;
  }, [settings.yuanbaoApiKey, settings.byokApiKey, settings.pkulawApiKey]);

  const handleApplyCandidate = async () => {
    if (!candidate) return;
    if (candidate.kind === 'shareCode') {
      await onImportSharedConfig(candidate.config);
      setCandidate(null);
      return;
    }
    if (candidate.kind === 'zhipuKey') {
      setByokKey(candidate.key);
      setByokBaseUrl('https://open.bigmodel.cn/api/paas/v4');
      setByokTextModel('glm-4-flash-250414');
      setByokVisionModel('glm-4v-flash');
      setCandidate(null);
      setTestingByok(true);
      try {
        const res = await onSaveAndTestByok(
          'https://open.bigmodel.cn/api/paas/v4',
          candidate.key,
          'glm-4-flash-250414',
          'glm-4v-flash'
        );
        setByokStatusMsg(res.message);
      } finally {
        setTestingByok(false);
      }
      return;
    }
    if (candidate.kind === 'openAiStyleKey') {
      setByokKey(candidate.key);
      setCandidate(null);
      onToast('已自动填入 OpenAI 兼容密钥，确认平台预设后点击「保存并测试」即可', 'info');
      return;
    }
    if (candidate.kind === 'yuanbaoHexKey') {
      setYuanbaoKey(candidate.key);
      setCandidate(null);
      setTestingYuanbao(true);
      try {
        const res = await onSaveAndTestYuanbao(yuanbaoUrl, candidate.key);
        setYuanbaoStatusMsg(res.message);
      } finally {
        setTestingYuanbao(false);
      }
    }
  };

  const handleCopyShareCode = async () => {
    try {
      const msg = encodeShareMessage({
        yuanbaoApiKey: settings.yuanbaoApiKey,
        yuanbaoApiUrl: settings.yuanbaoApiUrl,
        byokApiKey: settings.byokApiKey,
        byokBaseUrl: settings.byokBaseUrl,
        byokTextModel: settings.byokTextModel,
        byokVisionModel: settings.byokVisionModel,
        pkulawApiKey: settings.pkulawApiKey,
      });
      await window.xtuDesktop.copyToClipboard(msg);
      onToast('跨端配置口令已复制！发给室友或粘贴到安卓端即可 3 秒同步', 'success');
    } catch (e) {
      onToast(e instanceof Error ? e.message : String(e), 'error');
    }
  };

  const handleImportShareText = async (raw?: string) => {
    const source = (raw ?? shareCodeInput).trim() || (await window.xtuDesktop.readClipboardText());
    const decoded = decodeShareCode(source);
    if (!decoded) {
      onToast('未识别到有效的 XTULAW_CFG_V1: 配置口令', 'error');
      return;
    }
    await onImportSharedConfig(decoded);
    setShareCodeInput('');
  };

  const hasAnyKey = Boolean(settings.yuanbaoApiKey || settings.byokApiKey || settings.pkulawApiKey);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      {/* 顶栏 */}
      <div
        style={{
          padding: '14px 22px',
          borderBottom: '1px solid var(--divider)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          flexShrink: 0,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="glass-circle-btn" style={{ width: 36, height: 36 }} onClick={onClose}>
            <ArrowLeft size={17} />
          </button>
          <div>
            <div style={{ fontSize: 16, fontWeight: 700 }}>应用设置与增强能力</div>
            <div style={{ fontSize: 11.5, color: 'var(--text-secondary)' }}>
              所有 API 密钥均通过 Windows DPAPI 系统级加密保存
            </div>
          </div>
        </div>
        <span className="soft-pill blue">Windows v{versionName}</span>
      </div>

      {/* 主体滚动区 */}
      <div style={{ flex: 1, overflowY: 'auto', padding: '18px 22px 36px', display: 'flex', flexDirection: 'column', gap: 18 }}>
        {/* 1. 品牌与版本更新卡 */}
        <div className="glass-card" style={{ padding: 18, display: 'flex', alignItems: 'center', gap: 16, flexWrap: 'wrap' }}>
          <img
            src="./brand-avatar.png"
            alt="湘大法学助手"
            style={{ width: 58, height: 58, borderRadius: 18, objectFit: 'cover', flexShrink: 0 }}
          />
          <div style={{ flex: 1, minWidth: 200 }}>
            <div style={{ fontSize: 16, fontWeight: 700 }}>湘大法学助手 · Windows 桌面端</div>
            <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', marginTop: 3 }}>
              当前版本 v{versionName} · 最近同步：{settings.lastSyncSource}
              {settings.lastSyncTimeMs > 0 && `（${new Date(settings.lastSyncTimeMs).toLocaleString('zh-CN')}）`}
            </div>
          </div>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button
              className="btn-outline"
              style={{ height: 36, padding: '0 14px', fontSize: 12.5 }}
              onClick={onCreateDesktopShortcut}
            >
              <Monitor size={14} /> 创建桌面图标
            </button>
            <button
              className="btn-outline"
              style={{ height: 36, padding: '0 14px', fontSize: 12.5 }}
              onClick={onReplayOnboarding}
            >
              <HelpCircle size={14} /> 新手引导
            </button>
            <button
              className="btn-primary"
              style={{ height: 36, padding: '0 14px', fontSize: 12.5 }}
              disabled={checkingUpdate}
              onClick={async () => {
                setCheckingUpdate(true);
                try {
                  await onCheckUpdate();
                } finally {
                  setCheckingUpdate(false);
                }
              }}
            >
              <Download size={14} /> {checkingUpdate ? '检查中…' : '检查更新'}
            </button>
          </div>
        </div>

        {/* 2. 外观与系统行为 */}
        <section className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
            <div>
              <div style={{ fontSize: 15, fontWeight: 700 }}>外观与桌面交互</div>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>BiliPai 液态玻璃主题与侧边导航风格</div>
            </div>
            <LiquidSegmentedTabs<ThemeMode>
              selected={settings.themeMode}
              onSelect={(mode) => onUpdateSettings({ themeMode: mode })}
              tabMinWidth={80}
              items={[
                { value: 'system', label: '跟随系统' },
                { value: 'light', label: '浅色' },
                { value: 'dark', label: '深色' },
              ]}
            />
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, color: 'var(--text-muted)' }}>
            {settings.themeMode === 'dark' ? <Moon size={13} /> : settings.themeMode === 'light' ? <Sun size={13} /> : <Monitor size={13} />}
            <span>当前主题模式：{settings.themeMode === 'system' ? '自动跟随 Windows 深浅色' : settings.themeMode === 'dark' ? '深色玻璃模式' : '浅色玻璃模式'}</span>
          </div>

          {/* 主题配色：经典蓝 / 湘大红（湘潭大学校徽正红 #A2010F） */}
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 12,
              flexWrap: 'wrap',
              paddingTop: 10,
              borderTop: '1px solid var(--divider)',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <Palette size={17} style={{ color: 'var(--brand-primary)' }} />
              <div>
                <div style={{ fontSize: 13.5, fontWeight: 600 }}>主题配色</div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                  支持湘潭大学校徽红「湘大红」与清透「湘水蓝」随时切换
                </div>
              </div>
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              {(
                [
                  { id: 'CLASSIC_BLUE' as ThemeAccent, label: '湘水蓝', desc: '湘江清波', color: '#007AFF' },
                  { id: 'XTU_RED' as ThemeAccent, label: '湘大红', desc: '校徽正红', color: '#A2010F' },
                ] as const
              ).map((opt) => {
                const selected = (settings.themeAccent || 'CLASSIC_BLUE') === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    className="bounce-btn"
                    onClick={() => {
                      if (!selected) {
                        void onUpdateSettings({ themeAccent: opt.id });
                        onToast(`已切换为「${opt.label}」主题配色`, 'success');
                      }
                    }}
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 8,
                      padding: '7px 13px',
                      borderRadius: 12,
                      border: selected ? `1.5px solid ${opt.color}` : '1px solid var(--input-border)',
                      background: selected ? `${opt.color}18` : 'var(--bg-subtle)',
                      color: selected ? opt.color : 'var(--text-primary)',
                      fontWeight: 600,
                      fontSize: 12.5,
                    }}
                  >
                    <span
                      style={{
                        width: 16,
                        height: 16,
                        borderRadius: '50%',
                        background: opt.color,
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        color: '#fff',
                      }}
                    >
                      {selected ? <Check size={10} strokeWidth={3} /> : null}
                    </span>
                    <span>{opt.label}</span>
                    <span style={{ fontSize: 11, fontWeight: 500, opacity: 0.72 }}>{opt.desc}</span>
                  </button>
                );
              })}
            </div>
          </div>

          <SwitchRow
            title="侧边栏仅图标无字模式"
            desc="隐藏「讲座 / 院务 / 征文」文字标签，呈现更纯净的悬浮玻璃胶囊"
            checked={settings.dockIconOnly}
            onChange={(v) => onUpdateSettings({ dockIconOnly: v })}
          />
          <SwitchRow
            title="自动检测剪贴板中的法学征文"
            desc="复制微信/网页征文链接或正文切回应用时，顶部浮现 30 秒自动消失的一键录入条"
            checked={settings.enableClipboardPrompt}
            onChange={(v) => onUpdateSettings({ enableClipboardPrompt: v })}
          />
          <SwitchRow
            title="点击关闭按钮最小化到系统托盘"
            desc="后台每 4 小时静默刷新讲座/征文并发出原生 Windows 通知提醒，退出可在托盘右键选择"
            checked={settings.minimizeToTray}
            onChange={(v) => onUpdateSettings({ minimizeToTray: v })}
          />
          <SwitchRow
            title="Windows 开机自动启动"
            desc="登录系统后静默驻留托盘，保证讲座与征文截稿提醒持续在线"
            checked={settings.autoLaunchOnStartup}
            onChange={(v) => onUpdateSettings({ autoLaunchOnStartup: v })}
          />
        </section>

        {/* 4. 极简搜索与 AI 增强配置中心（零配置默认就绪 + 剪贴板嗅探 + 跨端口令互通） */}
        <section
          ref={apiSectionRef}
          className="glass-card"
          style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}
        >
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <KeyRound size={17} style={{ color: 'var(--brand-primary)' }} />
              <span style={{ fontSize: 15, fontWeight: 700 }}>搜索与 AI 增强配置</span>
            </div>
            <span className="soft-pill green">
              <CheckCircle2 size={12} /> 零配置已开箱可用
            </span>
          </div>

          {/* 零配置友好提示卡 */}
          <div
            style={{
              padding: '12px 14px',
              borderRadius: 14,
              background: 'var(--mint-bg)',
              color: 'var(--mint-text)',
              fontSize: 12.5,
              lineHeight: 1.6,
            }}
          >
            <strong>普通用户完全不需要填任何密钥！</strong>
            应用默认每日自动拉取云端法学征文快照（60+ 条在征）并内置 <strong>Windows 系统离线中文 OCR</strong> 识别海报和微信截图。仅当你希望实时联网直搜或启用云端大模型润色时，才需选填下方密钥。
          </div>

          {/* 智能剪贴板嗅探条 */}
          {candidate && (
            <div
              style={{
                padding: '12px 14px',
                borderRadius: 14,
                background: 'var(--primary-container)',
                color: 'var(--on-primary-container)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 10,
                flexWrap: 'wrap',
              }}
            >
              <div style={{ fontSize: 12.5, lineHeight: 1.5 }}>
                <Sparkles size={14} style={{ verticalAlign: '-2px', marginRight: 5 }} />
                {candidate.kind === 'shareCode'
                  ? `检测到剪贴板中的一键配置口令（含 ${candidate.summary}）`
                  : candidate.kind === 'zhipuKey'
                    ? '检测到剪贴板中的智谱免费 API Key，可一键自动填好接口并测试'
                    : candidate.kind === 'yuanbaoHexKey'
                      ? '检测到剪贴板中的腾讯云元宝搜索 API Key，可一键填入并测试'
                      : '检测到剪贴板中的 OpenAI 风格 API Key（sk-...）'}
              </div>
              <div style={{ display: 'flex', gap: 6 }}>
                <button
                  className="btn-primary"
                  style={{ height: 30, padding: '0 12px', fontSize: 12 }}
                  onClick={handleApplyCandidate}
                >
                  一键填入并验证
                </button>
                <button
                  className="btn-ghost"
                  style={{ height: 30, fontSize: 12 }}
                  onClick={() => setCandidate(null)}
                >
                  忽略
                </button>
              </div>
            </div>
          )}

          {/* 室友 / 手机电脑跨端口令互通卡片 */}
          <div
            style={{
              padding: 14,
              borderRadius: 16,
              background: 'var(--bg-subtle)',
              display: 'flex',
              flexDirection: 'column',
              gap: 10,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
              <div>
                <div style={{ fontSize: 13.5, fontWeight: 700 }}>
                  <Share2 size={14} style={{ verticalAlign: '-2px', marginRight: 6 }} />
                  安卓 / Windows 一键配置口令互通（XTULAW_CFG_V1）
                </div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>
                  在手机端导出配置口令粘贴到这里，或一键分享给同寝室同学免去反复申请
                </div>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  className="btn-outline"
                  style={{ height: 32, padding: '0 12px', fontSize: 12 }}
                  disabled={!hasAnyKey}
                  onClick={handleCopyShareCode}
                >
                  <Copy size={13} /> 复制我的口令
                </button>
                <button
                  className="btn-primary"
                  style={{ height: 32, padding: '0 12px', fontSize: 12 }}
                  onClick={() => handleImportShareText()}
                >
                  <ClipboardPaste size={13} /> 从剪贴板导入
                </button>
              </div>
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              <input
                className="field-input"
                style={{ height: 34, fontSize: 12.5 }}
                placeholder="也可直接粘贴 XTULAW_CFG_V1:... 口令文本点右侧导入"
                value={shareCodeInput}
                onChange={(e) => setShareCodeInput(e.target.value)}
              />
              <button
                className="btn-outline"
                style={{ height: 34, padding: '0 12px', fontSize: 12, flexShrink: 0 }}
                disabled={!shareCodeInput.trim()}
                onClick={() => handleImportShareText(shareCodeInput)}
              >
                导入
              </button>
            </div>
          </div>

          {/* 增强项 1：腾讯云元宝搜索 */}
          <div style={{ border: '1px solid var(--divider)', borderRadius: 16, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
              <div>
                <div style={{ fontSize: 13.5, fontWeight: 700 }}>腾讯云元宝搜索 API（选填 · 实时全网搜征文）</div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                  个人免费 2000 次/月；未填时自动免费同步云端每日全网征文快照
                </div>
              </div>
              <button
                className="btn-ghost"
                style={{ fontSize: 12, color: 'var(--brand-primary)' }}
                onClick={() => window.xtuDesktop.openExternal('https://cloud.tencent.com/document/product/1806/140541')}
              >
                官方申请指南 <ExternalLink size={12} />
              </button>
            </div>

            <div style={{ display: 'flex', gap: 8 }}>
              <div style={{ position: 'relative', flex: 1 }}>
                <input
                  type={showYuanbaoKey ? 'text' : 'password'}
                  className="field-input"
                  style={{ paddingRight: 38 }}
                  placeholder="粘贴元宝搜索 API Key（可留空使用云端快照）"
                  value={yuanbaoKey}
                  onChange={(e) => setYuanbaoKey(e.target.value)}
                />
                <button
                  type="button"
                  className="btn-ghost"
                  onClick={() => setShowYuanbaoKey((v) => !v)}
                  style={{ position: 'absolute', right: 4, top: '50%', transform: 'translateY(-50%)', padding: 6 }}
                >
                  {showYuanbaoKey ? <EyeOff size={15} /> : <Eye size={15} />}
                </button>
              </div>
              <button
                className="btn-primary"
                style={{ height: 40, padding: '0 14px', fontSize: 12.5, flexShrink: 0 }}
                disabled={testingYuanbao}
                onClick={async () => {
                  setTestingYuanbao(true);
                  setYuanbaoStatusMsg(null);
                  try {
                    const res = await onSaveAndTestYuanbao(yuanbaoUrl, yuanbaoKey);
                    setYuanbaoStatusMsg(res.message);
                  } finally {
                    setTestingYuanbao(false);
                  }
                }}
              >
                {testingYuanbao ? <RefreshCw size={14} style={{ animation: 'spinArc 0.8s linear infinite' }} /> : null}
                保存并测试
              </button>
            </div>
            {yuanbaoStatusMsg && (
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{yuanbaoStatusMsg}</div>
            )}
          </div>

          {/* 增强项 2：云端 AI 识图与征文解析 */}
          <div style={{ border: '1px solid var(--divider)', borderRadius: 16, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
              <div>
                <div style={{ fontSize: 13.5, fontWeight: 700 }}>AI 识图与征文解析（选填 · OpenAI 兼容）</div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                  未填时自动启用 Windows 本地离线中文 OCR；填入免费智谱 Key 可获得更强语义结构化
                </div>
              </div>
            </div>

            {/* 4 大主流平台一键预设 */}
            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
              {BYOK_PRESETS.map((p) => {
                const active = byokBaseUrl.trim() === p.baseUrl;
                return (
                  <button
                    key={p.id}
                    className={active ? 'btn-primary' : 'btn-outline'}
                    style={{ height: 30, padding: '0 12px', fontSize: 12 }}
                    onClick={() => {
                      setByokBaseUrl(p.baseUrl);
                      setByokTextModel(p.textModel);
                      setByokVisionModel(p.visionModel);
                    }}
                  >
                    {p.label}
                  </button>
                );
              })}
              <button
                className="btn-ghost"
                style={{ fontSize: 12, color: 'var(--brand-primary)', marginLeft: 'auto' }}
                onClick={() => {
                  const found = BYOK_PRESETS.find((p) => p.baseUrl === byokBaseUrl.trim());
                  window.xtuDesktop.openExternal(found?.consoleUrl || 'https://open.bigmodel.cn/usercenter/apikeys');
                }}
              >
                去领免费 Key <ExternalLink size={12} />
              </button>
            </div>

            <div style={{ display: 'flex', gap: 8 }}>
              <div style={{ position: 'relative', flex: 1 }}>
                <input
                  type={showByokKey ? 'text' : 'password'}
                  className="field-input"
                  style={{ paddingRight: 38 }}
                  placeholder="粘贴智谱 / 硅基流动 / DeepSeek / 通义 API Key"
                  value={byokKey}
                  onChange={(e) => setByokKey(e.target.value)}
                />
                <button
                  type="button"
                  className="btn-ghost"
                  onClick={() => setShowByokKey((v) => !v)}
                  style={{ position: 'absolute', right: 4, top: '50%', transform: 'translateY(-50%)', padding: 6 }}
                >
                  {showByokKey ? <EyeOff size={15} /> : <Eye size={15} />}
                </button>
              </div>
              <button
                className="btn-primary"
                style={{ height: 40, padding: '0 14px', fontSize: 12.5, flexShrink: 0 }}
                disabled={testingByok}
                onClick={async () => {
                  setTestingByok(true);
                  setByokStatusMsg(null);
                  try {
                    const res = await onSaveAndTestByok(
                      byokBaseUrl,
                      byokKey,
                      byokTextModel,
                      byokVisionModel
                    );
                    setByokStatusMsg(res.message);
                  } finally {
                    setTestingByok(false);
                  }
                }}
              >
                {testingByok ? <RefreshCw size={14} style={{ animation: 'spinArc 0.8s linear infinite' }} /> : null}
                保存并测试
              </button>
            </div>
            {byokStatusMsg && (
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{byokStatusMsg}</div>
            )}

            {/* 极客高级参数折叠区 */}
            <button
              className="btn-ghost"
              style={{ alignSelf: 'flex-start', padding: '4px 8px', fontSize: 12 }}
              onClick={() => setShowAdvancedApi((v) => !v)}
            >
              {showAdvancedApi ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
              高级参数（自定义 Base URL / 文本与识图模型名 / 元宝接口）
            </button>

            {showAdvancedApi && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10, paddingTop: 4 }}>
                <label style={labelStyle}>
                  <span>AI 接口地址（Base URL）</span>
                  <input className="field-input" value={byokBaseUrl} onChange={(e) => setByokBaseUrl(e.target.value)} />
                </label>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                  <label style={labelStyle}>
                    <span>文本解析模型</span>
                    <input className="field-input" value={byokTextModel} onChange={(e) => setByokTextModel(e.target.value)} />
                  </label>
                  <label style={labelStyle}>
                    <span>识图模型（留空自动回退离线 OCR）</span>
                    <input className="field-input" value={byokVisionModel} onChange={(e) => setByokVisionModel(e.target.value)} />
                  </label>
                </div>
                <label style={labelStyle}>
                  <span>元宝搜索接口地址</span>
                  <input className="field-input" value={yuanbaoUrl} onChange={(e) => setYuanbaoUrl(e.target.value)} />
                </label>
              </div>
            )}
          </div>

          {/* 增强项 3：北大法宝 MCP 论文推送接口（API 即时刷新模式） */}
          <div style={{ border: '1px solid var(--divider)', borderRadius: 16, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <BookOpen size={15} style={{ color: 'var(--brand-primary)' }} />
                <div>
                  <div style={{ fontSize: 13.5, fontWeight: 700 }}>北大法宝 MCP 论文接口（选填 · 即时刷新核心论文）</div>
                  <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                    普通版免配置享每日早 08:00 定时推送；填入个人 Token 可在「每日论文」随时点击刷新实时拉取 10 篇新论文
                  </div>
                </div>
              </div>
              <button
                className="btn-ghost"
                style={{ fontSize: 12, color: 'var(--brand-primary)' }}
                onClick={() => window.xtuDesktop.openExternal('https://www.pkulaw.com/')}
              >
                北大法宝平台 <ExternalLink size={12} />
              </button>
            </div>

            <div style={{ display: 'flex', gap: 8 }}>
              <div style={{ position: 'relative', flex: 1 }}>
                <input
                  type={showPkulawKey ? 'text' : 'password'}
                  className="field-input"
                  style={{ paddingRight: 38 }}
                  placeholder="粘贴北大法宝 MCP Access Token（兼容 Bearer 前缀，留空恢复定时推送）"
                  value={pkulawKey}
                  onChange={(e) => setPkulawKey(e.target.value)}
                />
                <button
                  type="button"
                  className="btn-ghost"
                  onClick={() => setShowPkulawKey((v) => !v)}
                  style={{ position: 'absolute', right: 4, top: '50%', transform: 'translateY(-50%)', padding: 6 }}
                >
                  {showPkulawKey ? <EyeOff size={15} /> : <Eye size={15} />}
                </button>
              </div>
              <button
                className="btn-primary"
                style={{ height: 40, padding: '0 14px', fontSize: 12.5, flexShrink: 0 }}
                disabled={testingPkulaw}
                onClick={async () => {
                  setTestingPkulaw(true);
                  setPkulawStatusMsg(null);
                  try {
                    const res = await onSaveAndTestPkulaw(pkulawKey);
                    setPkulawStatusMsg(res.message);
                  } finally {
                    setTestingPkulaw(false);
                  }
                }}
              >
                {testingPkulaw ? <RefreshCw size={14} style={{ animation: 'spinArc 0.8s linear infinite' }} /> : null}
                {pkulawKey.trim() ? '保存并测试' : '清空恢复定时'}
              </button>
            </div>
            {pkulawStatusMsg && (
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{pkulawStatusMsg}</div>
            )}
          </div>
        </section>

        {/* 5. 打卡规则与跨端 ZIP 备份恢复 */}
        <section className="glass-card" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div style={{ fontSize: 15, fontWeight: 700 }}>打卡规则与跨端备份</div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
            <div>
              <div style={{ fontSize: 13.5, fontWeight: 600 }}>每学年默认讲座目标次数</div>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>法学院本科/硕士常见要求为每学年 8 场</div>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <button
                className="btn-outline"
                style={{ width: 32, height: 32, padding: 0 }}
                onClick={() =>
                  onUpdateSettings({ defaultTargetCount: Math.max(1, settings.defaultTargetCount - 1) })
                }
              >
                -
              </button>
              <span style={{ minWidth: 28, textAlign: 'center', fontWeight: 700 }}>
                {settings.defaultTargetCount}
              </span>
              <button
                className="btn-outline"
                style={{ width: 32, height: 32, padding: 0 }}
                onClick={() =>
                  onUpdateSettings({ defaultTargetCount: Math.min(20, settings.defaultTargetCount + 1) })
                }
              >
                +
              </button>
            </div>
          </div>

          <SwitchRow
            title="仅统计「已核验」场次计入学年达标"
            desc="开启后，缺少 EXIF 或疑似重复照片的「待复核」场次不计入达标进度"
            checked={settings.countVerifiedOnly}
            onChange={(v) => onUpdateSettings({ countVerifiedOnly: v })}
          />

          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 12,
              paddingTop: 8,
              borderTop: '1px solid var(--divider)',
              flexWrap: 'wrap',
            }}
          >
            <div>
              <div style={{ fontSize: 13.5, fontWeight: 600 }}>从备份包 ZIP 恢复听讲打卡</div>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                100% 兼容湘大法学助手 Android 端与 Windows 端导出的证明包，支持换机无缝合并
              </div>
            </div>
            <button className="btn-outline" style={{ height: 36, fontSize: 12.5 }} onClick={onRestoreBackupZip}>
              <FolderArchive size={14} /> 选择 ZIP 恢复
            </button>
          </div>
        </section>

        {/* 6. 云端数据源与同步兜底（折叠） */}
        <section className="glass-card" style={{ padding: 16 }}>
          <button
            className="btn-ghost"
            style={{ width: '100%', justifyContent: 'space-between', padding: '4px 6px', fontSize: 13.5, fontWeight: 700, color: 'var(--text-primary)' }}
            onClick={() => setShowDataSource((v) => !v)}
          >
            <span>云端数据镜像与直连爬取设置</span>
            {showDataSource ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
          </button>

          {showDataSource && (
            <div style={{ marginTop: 12, display: 'flex', flexDirection: 'column', gap: 12 }}>
              <SwitchRow
                title="启用法学学部官网直连增量兜底"
                desc="先拉国内云端高速镜像，再直连 law.xtu.edu.cn 查漏补缺，确保最新公告零延迟"
                checked={settings.directCrawlFallback}
                onChange={(v) => onUpdateSettings({ directCrawlFallback: v })}
              />
              <div style={{ display: 'flex', gap: 8, alignItems: 'flex-end' }}>
                <label style={{ ...labelStyle, flex: 1 }}>
                  <span>GitHub 数据仓库（owner/repo）</span>
                  <input className="field-input" value={repoSlug} onChange={(e) => setRepoSlug(e.target.value)} />
                </label>
                <button
                  className="btn-outline"
                  style={{ height: 40, padding: '0 14px', fontSize: 12.5 }}
                  onClick={() => onUpdateSettings({ dataRepoSlug: repoSlug.trim() || 'Darry-cpu/xtu-law-assistant' })}
                >
                  保存仓库
                </button>
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  );
};

const SwitchRow: React.FC<{
  title: string;
  desc: string;
  checked: boolean;
  onChange: (next: boolean) => void;
}> = ({ title, desc, checked, onChange }) => (
  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 14 }}>
    <div style={{ flex: 1, minWidth: 0 }}>
      <div style={{ fontSize: 13.5, fontWeight: 600 }}>{title}</div>
      <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2, lineHeight: 1.45 }}>
        {desc}
      </div>
    </div>
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      className={`ios-switch ${checked ? 'checked' : ''}`}
      onClick={() => onChange(!checked)}
    >
      <div className="ios-switch-thumb" />
    </button>
  </div>
);

const labelStyle: React.CSSProperties = {
  display: 'flex',
  flexDirection: 'column',
  gap: 5,
  fontSize: 12,
  fontWeight: 600,
  color: 'var(--text-secondary)',
};
