import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { defaultYearForDate, formatIsoDate } from '../shared/academicYearRule';
import {
  DEFAULT_SETTINGS,
  type AppStateBundle,
  type AppUpdateInfo,
  type MainTab,
  type ParsedCfpDraft,
  type PendingCheckinPrefill,
  type ProcessedPhotoResult,
  type SharedApiConfig,
  type TrackStatus,
} from '../shared/types';
import { AppUpdateModal, type UpdateDialogState } from './components/AppUpdateModal';
import { ClipboardCfpBanner } from './components/ClipboardCfpBanner';
import { FloatingGlassToast, type ToastData, type ToastTone } from './components/FloatingGlassToast';
import { GlassSideRail } from './components/GlassSideRail';
import { OnboardingOverlay } from './components/OnboardingOverlay';
import { SmoothOverlayDrawer } from './components/SmoothOverlayDrawer';
import { TitleBar } from './components/TitleBar';
import { AffairsPage } from './pages/AffairsPage';
import { CfpsPage } from './pages/CfpsPage';
import { CheckinPage } from './pages/CheckinPage';
import { LecturesPage } from './pages/LecturesPage';
import { SettingsPage } from './pages/SettingsPage';

export const App: React.FC = () => {
  const [bundle, setBundle] = useState<AppStateBundle>({
    versionName: '2.0.0',
    lectures: [],
    cfps: [],
    notices: [],
    rules: [],
    dailyPapers: [],
    goals: [],
    checkins: [],
    settings: DEFAULT_SETTINGS,
  });
  const [loaded, setLoaded] = useState(false);
  const [currentTab, setCurrentTab] = useState<MainTab>('LECTURES');
  const [tabDirection, setTabDirection] = useState<'none' | 'right' | 'left'>('none');
  const [checkinPageOpen, setCheckinPageOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [focusApiSection, setFocusApiSection] = useState(false);

  const [isSyncingLectures, setIsSyncingLectures] = useState(false);
  const [lastLectureRefreshOk, setLastLectureRefreshOk] = useState(false);
  const [isSyncingCfps, setIsSyncingCfps] = useState(false);
  const [lastCfpRefreshOk, setLastCfpRefreshOk] = useState(false);
  const [isSyncingPapers, setIsSyncingPapers] = useState(false);
  const [lastPapersRefreshOk, setLastPapersRefreshOk] = useState(false);
  const [isBusy, setIsBusy] = useState(false);

  const [manualCfpSeed, setManualCfpSeed] = useState<string | null>(null);
  const [pendingCheckin, setPendingCheckin] = useState<PendingCheckinPrefill | null>(null);
  const [clipboardBannerText, setClipboardBannerText] = useState<string | null>(null);
  const [updateState, setUpdateState] = useState<UpdateDialogState>({ kind: 'hidden' });
  const [toast, setToast] = useState<ToastData | null>(null);

  const toastTimerRef = useRef<number | null>(null);
  const bannerTimerRef = useRef<number | null>(null);
  const launchSyncedRef = useRef(false);

  const TAB_ORDER: MainTab[] = ['LECTURES', 'AFFAIRS', 'CFPS'];
  const switchTabWithAnim = useCallback((nextTab: MainTab) => {
    setCheckinPageOpen(false);
    setCurrentTab((prev) => {
      if (prev === nextTab) return prev;
      const prevIdx = TAB_ORDER.indexOf(prev);
      const nextIdx = TAB_ORDER.indexOf(nextTab);
      setTabDirection(nextIdx > prevIdx ? 'right' : 'left');
      return nextTab;
    });
  }, []);

  // 支持 Alt+← / Alt+→ 快捷键左右滑动切栏（与移动端手势左右横滑呼应）
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (!e.altKey || settingsOpen || checkinPageOpen) return;
      if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
        const curIdx = TAB_ORDER.indexOf(currentTab);
        const nextIdx = e.key === 'ArrowRight' ? curIdx + 1 : curIdx - 1;
        if (nextIdx >= 0 && nextIdx < TAB_ORDER.length) {
          e.preventDefault();
          switchTabWithAnim(TAB_ORDER[nextIdx]);
        }
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [currentTab, settingsOpen, checkinPageOpen, switchTabWithAnim]);

  const showToast = useCallback((message: string, tone: ToastTone = 'info') => {
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    setToast({ id: Date.now(), message, tone });
    toastTimerRef.current = window.setTimeout(() => {
      setToast(null);
    }, 3200);
  }, []);

  // 应用深浅色主题与主题配色（经典蓝 / 湘大红），支持跟随 Windows 系统实时切换
  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const apply = () => {
      const mode = bundle.settings.themeMode;
      const resolved = mode === 'system' ? (mq.matches ? 'dark' : 'light') : mode;
      document.documentElement.setAttribute('data-theme', resolved);
      document.documentElement.setAttribute('data-accent', bundle.settings.themeAccent || 'CLASSIC_BLUE');
    };
    apply();
    mq.addEventListener('change', apply);
    return () => mq.removeEventListener('change', apply);
  }, [bundle.settings.themeMode, bundle.settings.themeAccent]);

  // 初始状态加载 + 主进程广播监听
  useEffect(() => {
    let mounted = true;
    window.xtuDesktop
      .getState()
      .then((initial) => {
        if (!mounted) return;
        setBundle(initial);
        setLoaded(true);
      })
      .catch((e) => {
        console.error(e);
        setLoaded(true);
      });

    const unsubState = window.xtuDesktop.onStateUpdated((next) => {
      setBundle(next);
    });
    const unsubNav = window.xtuDesktop.onNavigateRequest((req) => {
      setSettingsOpen(false);
      setCurrentTab(req.tab);
      if (req.openCheckin || req.quickCheckin) {
        setCheckinPageOpen(true);
      } else {
        setCheckinPageOpen(false);
      }
      if (req.quickCheckin) {
        setPendingCheckin({
          title: '',
          speaker: '',
          eventDate: formatIsoDate(new Date()),
          location: '',
        });
      }
    });
    const unsubClip = window.xtuDesktop.onClipboardCfpDetected((text) => {
      setClipboardBannerText(text);
    });
    const unsubProg = window.xtuDesktop.onUpdateProgress((prog) => {
      setUpdateState((prev) =>
        prev.kind === 'downloading' ? { kind: 'downloading', info: prev.info, progress: prog } : prev
      );
    });

    return () => {
      mounted = false;
      unsubState();
      unsubNav();
      unsubClip();
      unsubProg();
    };
  }, []);

  // 30 秒自动消失的剪贴板征文顶部横幅（与 Android 端 100% 一致）
  useEffect(() => {
    if (bannerTimerRef.current) window.clearTimeout(bannerTimerRef.current);
    if (!clipboardBannerText) return;
    bannerTimerRef.current = window.setTimeout(() => {
      setClipboardBannerText(null);
    }, 30_000);
    return () => {
      if (bannerTimerRef.current) window.clearTimeout(bannerTimerRef.current);
    };
  }, [clipboardBannerText]);

  const skippedUpdateVersionRef = useRef(bundle.settings.skippedUpdateVersion);
  const yuanbaoKeyRef = useRef(bundle.settings.yuanbaoApiKey);
  useEffect(() => {
    skippedUpdateVersionRef.current = bundle.settings.skippedUpdateVersion;
    yuanbaoKeyRef.current = bundle.settings.yuanbaoApiKey;
  }, [bundle.settings.skippedUpdateVersion, bundle.settings.yuanbaoApiKey]);

  // 打开应用自动静默刷新一次 + 静默检查 Windows 更新（与 Android 100% 对齐，避免 StrictMode 死锁 isSyncingLectures）
  useEffect(() => {
    if (!loaded || launchSyncedRef.current) return;
    launchSyncedRef.current = true;

    let updateTimer: number | null = null;
    (async () => {
      setIsSyncingLectures(true);
      try {
        const res = await window.xtuDesktop.syncLectures(false);
        setLastLectureRefreshOk(res.ok);
      } catch {
        setLastLectureRefreshOk(false);
      } finally {
        setIsSyncingLectures(false);
      }

      // 仅在配置了个人元宝 Key 时额外直连检索，否则 syncLectures 已从镜像拉取 cfps.json
      if (yuanbaoKeyRef.current.trim()) {
        try {
          await window.xtuDesktop.syncCfps();
        } catch {
          // silent on launch
        }
      }

      // 延迟 2 秒静默查更新（若用户未跳过该版本则弹窗提示）
      updateTimer = window.setTimeout(async () => {
        try {
          const info = await window.xtuDesktop.checkForUpdate();
          if (info && info.versionName !== skippedUpdateVersionRef.current) {
            setUpdateState({ kind: 'available', info });
          }
        } catch {
          // silent
        }
      }, 2000);
    })();

    return () => {
      if (updateTimer) window.clearTimeout(updateTimer);
    };
  }, [loaded]);

  /* ---------- 业务动作 ---------- */
  const handleRefreshLectures = async () => {
    if (isSyncingLectures) return;
    setIsSyncingLectures(true);
    try {
      const res = await window.xtuDesktop.syncLectures(true);
      setLastLectureRefreshOk(res.ok);
      showToast(res.message, res.ok ? 'success' : 'error');
    } catch (e) {
      setLastLectureRefreshOk(false);
      showToast(`讲座刷新失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    } finally {
      setIsSyncingLectures(false);
    }
  };

  const handleRefreshCfps = async () => {
    if (isSyncingCfps) return;
    setIsSyncingCfps(true);
    try {
      const res = await window.xtuDesktop.syncCfps();
      setLastCfpRefreshOk(res.ok);
      showToast(res.message, res.ok ? 'success' : 'info');
    } catch (e) {
      setLastCfpRefreshOk(false);
      showToast(`征文刷新失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    } finally {
      setIsSyncingCfps(false);
    }
  };

  const handleParseLecturePoster = async (id: string) => {
    if (isBusy) return;
    setIsBusy(true);
    showToast('正在识别海报中的时间与地点…', 'info');
    try {
      const res = await window.xtuDesktop.parseLecturePoster(id);
      setBundle(res.state);
      const foundParts = [res.extract.eventTime, res.extract.location, res.extract.meetingId].filter(Boolean);
      if (foundParts.length > 0) {
        showToast(`${res.extract.sourceLabel || '识图完成'}：${foundParts.join(' · ')}`, 'success');
      } else {
        showToast('海报中未识别到明确的日期时间，请点开大图核对', 'info');
      }
    } catch (e) {
      showToast(`识图失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    } finally {
      setIsBusy(false);
    }
  };

  const handleAddLectureCalendar = async (id: string) => {
    try {
      const res = await window.xtuDesktop.addLectureToCalendar(id);
      setBundle(res.state);
      showToast('已生成 .ics 日程并唤起系统日历（含提前 30 分钟提醒）', 'success');
    } catch (e) {
      showToast(`日历导出失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    }
  };

  const handleAddCfpCalendar = async (id: string) => {
    try {
      const res = await window.xtuDesktop.addCfpToCalendar(id);
      setBundle(res.state);
      showToast('已生成征文截稿提醒 .ics 日程（提前 3 天与 1 天提醒）', 'success');
    } catch (e) {
      showToast(`日历导出失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    }
  };

  const handleSaveManualCfp = async (draft: ParsedCfpDraft) => {
    const next = await window.xtuDesktop.saveManualCfp(draft);
    setBundle(next);
    showToast(`已收录征文：${draft.title}`, 'success');
  };

  const handleCommitCheckin = async (payload: {
    yearCode: string;
    lectureId: string | null;
    title: string;
    speaker: string;
    eventDate: string;
    location: string;
    reflectionNote: string;
    photo: ProcessedPhotoResult;
  }) => {
    const next = await window.xtuDesktop.commitCheckin(payload);
    setBundle(next);
    showToast('听讲打卡已归档！', 'success');
  };

  const handleUpdateCheckin = async (payload: {
    id: number;
    title: string;
    speaker: string;
    location: string;
    eventDate: string;
    reflectionNote: string;
  }) => {
    const next = await window.xtuDesktop.updateCheckin(payload);
    setBundle(next);
    showToast('听讲记录已更新', 'success');
  };

  const handleDeleteCheckin = async (id: number) => {
    const next = await window.xtuDesktop.deleteCheckin(id);
    setBundle(next);
    showToast('已删除该条听讲记录并清理归档照片', 'info');
  };

  const handleExportYearZip = async (yearCode: string) => {
    try {
      const res = await window.xtuDesktop.exportYearZip(yearCode);
      if (res.cancelled) return;
      showToast(`已导出 ${yearCode} 学年证明包（含 ${res.count} 场记录与打印报告）`, 'success');
    } catch (e) {
      showToast(`导出失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    }
  };

  const handleRestoreZip = async () => {
    try {
      const res = await window.xtuDesktop.restoreBackupZip();
      if (res.cancelled) return;
      if (res.state) setBundle(res.state);
      showToast(
        `备份恢复成功：合并 ${res.importedCheckins ?? 0} 条记录与 ${res.restoredPhotos ?? 0} 张证明照片`,
        'success'
      );
    } catch (e) {
      showToast(`恢复失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    }
  };

  const handleCheckUpdateManual = async () => {
    try {
      const info = await window.xtuDesktop.checkForUpdate();
      if (!info) {
        showToast(`当前已是最新版本 v${bundle.versionName}`, 'success');
      } else {
        setUpdateState({ kind: 'available', info });
      }
    } catch (e) {
      showToast(`检查更新失败：${e instanceof Error ? e.message : String(e)}`, 'error');
    }
  };

  const handleStartUpdateDownload = async (info: AppUpdateInfo) => {
    setUpdateState({
      kind: 'downloading',
      info,
      progress: {
        downloadedBytes: 0,
        totalBytes: info.assetSizeBytes,
        sourceLabel: '正在优选国内高速镜像…',
        speedBytesPerSec: 0,
        percent: 0,
      },
    });
    try {
      const res = await window.xtuDesktop.startUpdateDownload(info);
      setUpdateState({ kind: 'ready', info, installerPath: res.installerPath });
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e);
      if (msg === 'CANCELLED' || msg.includes('取消')) {
        setUpdateState({ kind: 'available', info });
      } else {
        setUpdateState({ kind: 'error', info, message: msg });
      }
    }
  };

  const onboardingVisible = loaded && !bundle.settings.onboardingCompleted;

  const unreadNoticeCount = useMemo(
    () => bundle.notices.filter((n) => !n.isRead).length,
    [bundle.notices]
  );

  const currentYearInfo = useMemo(() => defaultYearForDate(), []);
  const { checkinCompletedCount, checkinTargetCount, checkedInLectureIds, checkedInTitles } = useMemo(() => {
    const curYearCheckins = bundle.checkins.filter((c) => c.yearCode === currentYearInfo.yearCode);
    const completed = bundle.settings.countVerifiedOnly
      ? curYearCheckins.filter((c) => c.verifyStatus === 'VERIFIED').length
      : curYearCheckins.length;
    const goal = bundle.goals.find((g) => g.yearCode === currentYearInfo.yearCode);
    const target = Math.max(1, goal?.targetCount ?? bundle.settings.defaultTargetCount ?? 8);
    const ids = new Set<string>();
    const titles = new Set<string>();
    for (const c of bundle.checkins) {
      if (c.lectureId) ids.add(c.lectureId);
      if (c.title) titles.add(c.title.trim().toLowerCase());
    }
    return {
      checkinCompletedCount: completed,
      checkinTargetCount: target,
      checkedInLectureIds: ids,
      checkedInTitles: titles,
    };
  }, [bundle.checkins, bundle.goals, bundle.settings.countVerifiedOnly, bundle.settings.defaultTargetCount, currentYearInfo.yearCode]);

  // 严格避让规则：在二级「打卡」页或任意二级弹窗打开时不显示顶部剪贴板征文横幅
  const shouldShowClipboardBanner =
    Boolean(clipboardBannerText) &&
    !checkinPageOpen &&
    !settingsOpen &&
    manualCfpSeed === null &&
    pendingCheckin === null &&
    !onboardingVisible &&
    updateState.kind === 'hidden';

  return (
    <div style={{ width: '100%', height: '100%', position: 'relative', overflow: 'hidden', background: 'var(--bg)' }}>
      {/* 主界面壳层（打开设置抽屉时触发澎湃 OS / iOS 视差微缩） */}
      <div className={`app-shell-layer ${settingsOpen ? 'has-overlay' : ''}`}>
        <TitleBar
          versionName={bundle.versionName}
          lastSyncSource={bundle.settings.lastSyncSource}
        />

        <div style={{ flex: 1, display: 'flex', minHeight: 0, overflow: 'hidden' }}>
          <GlassSideRail
            currentTab={currentTab}
            iconOnly={bundle.settings.dockIconOnly}
            unreadNoticeCount={unreadNoticeCount}
            onSelectTab={switchTabWithAnim}
            onOpenSettings={() => {
              setFocusApiSection(false);
              setSettingsOpen(true);
            }}
          />

          <main
            key={checkinPageOpen ? 'CHECKIN_SUBPAGE' : currentTab}
            className={
              checkinPageOpen || tabDirection === 'none'
                ? 'tab-stage-enter'
                : tabDirection === 'right'
                  ? 'tab-stage-enter-right'
                  : 'tab-stage-enter-left'
            }
            style={{ flex: 1, minWidth: 0, minHeight: 0, display: 'flex', flexDirection: 'column' }}
          >
            {checkinPageOpen ? (
              <CheckinPage
                checkins={bundle.checkins}
                goals={bundle.goals}
                defaultTargetCount={bundle.settings.defaultTargetCount}
                countVerifiedOnly={bundle.settings.countVerifiedOnly}
                pendingPrefill={pendingCheckin}
                onConsumePrefill={() => setPendingCheckin(null)}
                onBack={() => setCheckinPageOpen(false)}
                onCommitCheckin={handleCommitCheckin}
                onUpdateCheckin={handleUpdateCheckin}
                onDeleteCheckin={handleDeleteCheckin}
                onExportZip={handleExportYearZip}
                onToast={showToast}
              />
            ) : currentTab === 'LECTURES' ? (
              <LecturesPage
                lectures={bundle.lectures}
                isSyncing={isSyncingLectures}
                lastRefreshSucceeded={lastLectureRefreshOk}
                hasByokKey={Boolean(bundle.settings.byokApiKey)}
                isBusy={isBusy}
                checkinCompletedCount={checkinCompletedCount}
                checkinTargetCount={checkinTargetCount}
                checkedInLectureIds={checkedInLectureIds}
                checkedInTitles={checkedInTitles}
                onOpenSettings={() => {
                  setFocusApiSection(false);
                  setSettingsOpen(true);
                }}
                onOpenCheckinPage={() => setCheckinPageOpen(true)}
                onRefresh={handleRefreshLectures}
                onToggleInterested={async (id) => {
                  const next = await window.xtuDesktop.toggleLectureInterested(id);
                  setBundle(next);
                }}
                onParsePoster={handleParseLecturePoster}
                onAddCalendar={handleAddLectureCalendar}
                onQuickCheckin={(item) => {
                  setPendingCheckin({
                    lectureId: item.lecture.id,
                    title: item.lecture.title,
                    speaker: item.lecture.speaker,
                    eventDate: item.lecture.eventTime.slice(0, 10) || formatIsoDate(new Date()),
                    location: item.lecture.location,
                  });
                  setCheckinPageOpen(true);
                }}
                onToast={showToast}
              />
            ) : currentTab === 'AFFAIRS' ? (
              <AffairsPage
                notices={bundle.notices}
                rules={bundle.rules}
                isSyncing={isSyncingLectures}
                lastRefreshSucceeded={lastLectureRefreshOk}
                onOpenSettings={() => {
                  setFocusApiSection(false);
                  setSettingsOpen(true);
                }}
                onRefresh={handleRefreshLectures}
                onMarkNoticeRead={async (id) => {
                  const next = await window.xtuDesktop.markNoticeRead(id);
                  setBundle(next);
                }}
                onToggleNoticeBookmark={async (id) => {
                  const next = await window.xtuDesktop.toggleNoticeBookmark(id);
                  setBundle(next);
                }}
                onToggleNoticePin={async (id) => {
                  const res = await window.xtuDesktop.toggleNoticePin(id);
                  setBundle(res.state);
                  showToast(res.pinned ? '已置顶该条通知公告' : '已取消置顶', 'info');
                }}
                onMarkAllNoticesRead={async () => {
                  const res = await window.xtuDesktop.markAllNoticesRead();
                  setBundle(res.state);
                  if (res.count > 0) showToast(`已将 ${res.count} 条通知标为已读`, 'success');
                }}
                onMarkRuleRead={async (id) => {
                  const next = await window.xtuDesktop.markRuleRead(id);
                  setBundle(next);
                }}
                onToggleRuleBookmark={async (id) => {
                  const next = await window.xtuDesktop.toggleRuleBookmark(id);
                  setBundle(next);
                }}
                onToggleRulePin={async (id) => {
                  const res = await window.xtuDesktop.toggleRulePin(id);
                  setBundle(res.state);
                  showToast(res.pinned ? '已置顶该条规章制度' : '已取消置顶', 'info');
                }}
              />
            ) : (
              <CfpsPage
                cfps={bundle.cfps}
                dailyPapers={bundle.dailyPapers}
                isSyncing={isSyncingCfps}
                lastRefreshSucceeded={lastCfpRefreshOk}
                isSyncingPapers={isSyncingPapers}
                lastPapersRefreshSucceeded={lastPapersRefreshOk}
                hasPkulawApiKey={Boolean(bundle.settings.pkulawApiKey.trim())}
                isBusy={isBusy}
                manualModalSeed={manualCfpSeed}
                onOpenSettings={() => {
                  setFocusApiSection(false);
                  setSettingsOpen(true);
                }}
                onRefreshCfps={handleRefreshCfps}
                onRefreshPapers={async () => {
                  if (isSyncingPapers) return;
                  setIsSyncingPapers(true);
                  try {
                    const res = await window.xtuDesktop.syncPapers();
                    setLastPapersRefreshOk(res.ok);
                    showToast(res.message, res.ok ? 'success' : 'info');
                  } catch (e) {
                    setLastPapersRefreshOk(false);
                    showToast(`论文同步失败：${e instanceof Error ? e.message : String(e)}`, 'error');
                  } finally {
                    setIsSyncingPapers(false);
                  }
                }}
                onOpenManualModal={(seed) => setManualCfpSeed(seed)}
                onCloseManualModal={() => setManualCfpSeed(null)}
                onUpdateTrack={async (id, status: TrackStatus, note: string) => {
                  const next = await window.xtuDesktop.updateCfpTrack(id, status, note);
                  setBundle(next);
                }}
                onUpdateDisciplineTags={async (id, tags: string[]) => {
                  const next = await window.xtuDesktop.updateCfpDisciplineTags(id, tags);
                  setBundle(next);
                  showToast(`已更新学科方向：${tags.join('、')}`, 'success');
                }}
                onAddCalendar={handleAddCfpCalendar}
                onSaveManualCfp={handleSaveManualCfp}
                onDeleteManualCfp={async (id) => {
                  const next = await window.xtuDesktop.deleteManualCfp(id);
                  setBundle(next);
                  showToast('已删除手工收录的征文', 'info');
                }}
                onMarkPaperRead={async (id) => {
                  const next = await window.xtuDesktop.markPaperRead(id);
                  setBundle(next);
                }}
                onTogglePaperBookmark={async (id) => {
                  const next = await window.xtuDesktop.togglePaperBookmark(id);
                  setBundle(next);
                }}
                onUpdatePaperNote={async (id, note) => {
                  const next = await window.xtuDesktop.updatePaperNote(id, note);
                  setBundle(next);
                  showToast('阅读批注已保存', 'success');
                }}
                onToast={showToast}
              />
            )}
          </main>
        </div>
      </div>

      {/* 30 秒自动消失的顶部剪贴板征文提醒横幅 */}
      <ClipboardCfpBanner
        text={shouldShowClipboardBanner ? clipboardBannerText : null}
        onAccept={() => {
          const seed = clipboardBannerText || '';
          setClipboardBannerText(null);
          setCurrentTab('CFPS');
          setManualCfpSeed(seed);
        }}
        onDismiss={() => setClipboardBannerText(null)}
      />

      {/* 右侧平滑滑入设置抽屉 */}
      <SmoothOverlayDrawer open={settingsOpen} onClose={() => setSettingsOpen(false)} maxWidth={700}>
        <SettingsPage
          versionName={bundle.versionName}
          settings={bundle.settings}
          focusApiSection={focusApiSection}
          onClose={() => setSettingsOpen(false)}
          onUpdateSettings={async (patch) => {
            const next = await window.xtuDesktop.updateSettings(patch);
            setBundle(next);
          }}
          onSaveAndTestYuanbao={async (apiUrl, apiKey) => {
            const res = await window.xtuDesktop.saveAndTestYuanbao(apiUrl, apiKey);
            setBundle(res.state);
            showToast(res.message, res.ok ? 'success' : 'error');
            return { ok: res.ok, message: res.message };
          }}
          onSaveAndTestByok={async (baseUrl, apiKey, textModel, visionModel) => {
            const res = await window.xtuDesktop.saveAndTestByok(baseUrl, apiKey, textModel, visionModel);
            setBundle(res.state);
            showToast(res.message, res.ok ? 'success' : 'error');
            return { ok: res.ok, message: res.message };
          }}
          onSaveAndTestPkulaw={async (apiKey) => {
            const res = await window.xtuDesktop.saveAndTestPkulaw(apiKey);
            setBundle(res.state);
            showToast(res.message, res.ok ? 'success' : 'error');
            return { ok: res.ok, message: res.message };
          }}
          onImportSharedConfig={async (config: SharedApiConfig) => {
            showToast('正在加密保存并实测连通性…', 'info');
            const res = await window.xtuDesktop.importSharedConfig(config);
            setBundle(res.state);
            const msgs = [
              res.yuanbaoResult?.message,
              res.byokResult?.message,
              res.pkulawResult?.message,
            ].filter(Boolean);
            showToast(msgs.join('；') || '配置口令导入完成', 'success');
          }}
          onRestoreBackupZip={handleRestoreZip}
          onCreateDesktopShortcut={async () => {
            const res = await window.xtuDesktop.createDesktopShortcut();
            showToast(res.message, res.ok ? 'success' : 'error');
          }}
          onCheckUpdate={handleCheckUpdateManual}
          onReplayOnboarding={async () => {
            setSettingsOpen(false);
            const next = await window.xtuDesktop.updateSettings({ onboardingCompleted: false });
            setBundle(next);
          }}
          onToast={showToast}
        />
      </SmoothOverlayDrawer>

      {/* 4 页沉浸式新手引导 */}
      <OnboardingOverlay
        visible={onboardingVisible}
        onFinish={async (jumpToApi) => {
          const next = await window.xtuDesktop.updateSettings({ onboardingCompleted: true });
          setBundle(next);
          if (jumpToApi) {
            setFocusApiSection(true);
            setSettingsOpen(true);
          }
        }}
      />

      {/* 可跳过应用内国内镜像极速更新弹窗 */}
      <AppUpdateModal
        state={updateState}
        currentVersion={bundle.versionName}
        onStartDownload={handleStartUpdateDownload}
        onCancelDownload={async () => {
          await window.xtuDesktop.cancelUpdateDownload();
        }}
        onInstall={async (installerPath) => {
          await window.xtuDesktop.launchInstaller(installerPath);
        }}
        onDismiss={async (skipThisVersion) => {
          if (skipThisVersion && updateState.kind !== 'hidden') {
            const next = await window.xtuDesktop.updateSettings({
              skippedUpdateVersion: updateState.info.versionName,
            });
            setBundle(next);
          }
          setUpdateState({ kind: 'hidden' });
        }}
      />

      {/* 顶部液态玻璃轻量提示胶囊 */}
      <FloatingGlassToast toast={toast} />
    </div>
  );
};
