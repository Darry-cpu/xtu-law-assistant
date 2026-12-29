# 湘潭大学法学学部学术讲座与征文打卡助手（Android）开发方案（修订实施版）

> 适用工具：**Google Antigravity**（Agent 协同开发）  
> 目标形态：**零服务器、静态 JSON 驱动、离线优先的 Kotlin + Jetpack Compose 原生 Android App**（兼顾手机与安卓平板自适应大屏体验）  
> 核心闭环：湘大法学学部讲座自动汇总 + 学年（9 月–次年 6 月）8 次任务式拍照打卡 + 法学会议/期刊/比赛征文收集与截稿追踪

## 1. 项目定位与核心功能全景

本项目面向湘潭大学法学学部学生（尤其是需完成学年学术讲座次数要求与论文投稿追踪的硕博生及本科生），将“不漏讲座”“凑齐学年 8 次打卡留证”“追踪法学征文截稿”三件事整合进一个轻量级原生安卓应用：

1. **湘大法学学部学术讲座汇总**：定时抓取官网学术预告（`https://law.xtu.edu.cn/s/xsyg.htm`，兼容 `fxxb.xtu.edu.cn`），解析博达站群倒序分页与详情页海报，支持多模态视觉模型（Base64 传图 + URL 缓存）识别开讲时间、地点与腾讯会议号；客户端基于本机当前时间动态计算“即将开始 / 进行中 / 已结束”状态，支持高清看海报、一键写入系统日历与 App 内直连官网手动刷新兜底。
2. **学年 8 次任务式拍照打卡**：以**当年 9 月 1 日至次年 6 月 30 日**为一个学年周期（7–8 月暑假默认停留刚结束学年方便导出材料），内置 `N/8` 任务进度环与 8 格集章墙；支持关联官网讲座打卡与场外讲座手动补录，采用 **压缩前读 EXIF / MediaStore 时间 + WebP 本地压缩存储 + 64-bit aHash 感知哈希去重（永不阻塞降级为“待复核”）**；支持一键导出期末听讲证明 ZIP 包（含 UTF-8 BOM `summary.csv`、内嵌 Base64 缩略图的单文件可打印 `report.html`、兼容性最佳的 `.jpg` 顺序命名照片以及 `backup.json` 完整换机恢复数据）。
3. **法学学术会议、期刊与比赛征文追踪**：基于腾讯云**元宝搜索 HTTP API**（`Freshness: "d3"`）定时检索全网公开征文，增量合并历史库并补抓候选详情页正文交大模型抽取截稿日期、学科标签与投稿邮箱；针对官方 API 不含微信公众号内容的限制，安卓端提供**剪贴板自动识别弹窗 + 文本/链接粘贴 + 征文截图多模态识图 + 系统分享 (`ACTION_SEND`)** 多通道补录闭环。

## 2. 开源项目复用策略（1 个主底座 + 3 个核心借鉴）

| 开源仓库 | 真实技术栈与协议 | 本项目使用方式 | 关键注意事项 |
| :--- | :--- | :--- | :--- |
| [Yang-Yin734/notice-radar](https://github.com/Yang-Yin734/notice-radar) | TypeScript（Node ≥ 22.18）+ GitHub Actions + Kotlin/Jetpack Compose 原生 APK（MIT 协议） | **作为主底座改造**：复用其 TS 抓取脚手架、国内多级 CDN 镜像回退与缓存穿透（`bust`）、离线预置 JSON 与 `android.yml` 签名构建流程 | 客户端包名独立重构为 `com.xtulaw.assistant`，移除不相关多校冗余 |
| [asread987/zuel-lecture-radar](https://github.com/asread987/zuel-lecture-radar) | Python（MIT 协议） | **只借业务逻辑**：博达站群解析、跨年日期修正、预告/回顾区分、噪声清洗 | 海报识别改用 OpenAI 兼容多模态视觉 API（脚本先下载图转 Base64，规避防盗链） |
| [ZeroNote-Lab/multi-checkin-app](https://github.com/ZeroNote-Lab/multi-checkin-app) | Kotlin + Room 纯本地离线打卡 | **参考模块设计**：Room 本地存储、压缩存私有目录、ZIP 打包导出与恢复闭环 | 独立封装 `checkin` 与 `export` 模块，增加 EXIF 旋转校正与 JPG 导出转码 |
| [Thelittlewinter233/check_todo](https://github.com/Thelittlewinter233/check_todo) | 纯 Java（仅供学习与个人使用） | **只借算法与容错思路**：L1 离线 EXIF 新鲜度 + aHash 感知哈希去重、永不阻塞降级“待复核”、BYOK 失败降级链 | 用 Kotlin 全新独立实现 |

## 3. 系统架构与核心改进要点（吸收实战评审意见）

- **零服务器静态分发 + 客户端兜底直连**：
  - GitHub Actions 每天 `08:00` / `20:00`（北京时间）增量更新 `data/lectures.json` 与 `data/cfps.json`，由 GitHub Pages / RawGithack / Statically / jsDelivr 按新鲜度回退分发（带 `bust` 穿透参数）。
  - 若海外 CI 遇到高校防火墙临时拦截，App 端同步支持**本地直连 `law.xtu.edu.cn` 手动刷新**，且不触发高频访问。
- **增量状态库（杜绝历史数据被覆盖）**：
  - `data/lectures.json` 与 `data/cfps.json` 均为增量合并产物：每次抓取先读旧文件，按 `id` 更新/新增，保留已结束讲座供补打卡，仅按窗口清理超期 7 天以上的过期征文。
- **远端缓存与用户本地状态严格分表**：
  - Room 中将远端数据表（`cached_lectures`、`cached_cfps`）与用户状态表（`lecture_user_state`、`cfp_user_state`）完全分离，同步刷新 JSON 绝不覆写用户的“想听”标记、征文“拟写/已投/录用”状态与个人笔记。
- **密钥安全与现代依赖**：
  - 抓取端 API Key 存 GitHub Secrets，模型与 BaseURL 全环境配置，不写死单一免费模型。
  - 安卓端 BYOK 密钥采用 **Android Keystore (AES-GCM) + Preferences DataStore** 加密存储（摒弃已废弃的 `security-crypto`），对国产 ROM Keystore 异常做容错降级。
- **强提醒与国产机型兼容**：
  - 强准点开讲提醒优先通过系统日历写入（系统进程永不被杀），App 内辅以 WorkManager 静默刷新与每日征文截稿提醒，设置页提供通知权限与忽略电池优化引导。

## 4. 核心数据契约

### 4.1 静态数据：`data/lectures.json`

```json
{
  "updated_at": "2026-12-29T12:00:00+08:00",
  "source_base": "https://law.xtu.edu.cn",
  "items": [
    {
      "id": "xtu_law_8315",
      "title": "总体国家安全观与智库文章写作",
      "raw_title": "【韶风法学名家讲坛】2026年第93期 舒洪水：总体国家安全观与智库文章写作",
      "series": "韶风法学名家讲坛 2026年第93期",
      "speaker": "舒洪水",
      "publish_date": "2026-12-23",
      "event_time": "2026-12-25 19:00",
      "location": "法学院东附一楼模拟法庭",
      "meeting_id": "",
      "poster_url": "https://law.xtu.edu.cn/__local/...",
      "poster_urls": ["https://law.xtu.edu.cn/__local/..."],
      "source_url": "https://law.xtu.edu.cn/info/1094/8315.htm",
      "is_review": false,
      "time_source": "POSTER_VISION",
      "parse_confidence": "high"
    }
  ]
}
```
> 客户端依据 `event_time` 与本机当前时间实时计算 `UPCOMING` / `ONGOING` / `ENDED` / `UNKNOWN_TIME`，不盲信服务端静态状态。

### 4.2 静态数据：`data/cfps.json`

```json
{
  "updated_at": "2026-12-29T12:00:00+08:00",
  "items": [
    {
      "id": "cfp_8a9f21c3",
      "title": "2027年中国法学会民法学研究会年会征文启事",
      "category": "会议",
      "organizer": "中国法学会民法学研究会",
      "discipline_tags": ["民商法"],
      "deadline": "2027-04-30",
      "email": "example@law.org.cn",
      "requirements": "字数8000-15000字，按《法学引注手册》规范排版",
      "source_url": "https://...",
      "publish_date": "2026-12-26"
    }
  ]
}
```

### 4.3 Android 本地 Room 表结构（远端与本地状态解耦）

1. `cached_lectures`：缓存远端/直连抓取的湘大讲座数据。
2. `lecture_user_state`：独立存用户对讲座的 `isInterested`（想听）、`calendarAdded`（已加日历）、`personalNote`、提醒标记。
3. `cached_cfps`：缓存远端同步 + 微信/手动补录的征文基础信息（`isManualWechat` 标记来源）。
4. `cfp_user_state`：独立存用户对征文的追踪进度（`WATCHING` / `DRAFTING` / `SUBMITTED` / `ACCEPTED`）与个人笔记，同步永不覆盖。
5. `academic_year_goals`：学年周期配置（如 `2026-2027`，默认 `09-01` 至次年 `06-30`，目标 8 次）。
6. `lecture_checkins`：拍照打卡记录（含私有目录 WebP 路径、64-bit aHash、原始 EXIF/MediaStore 时间戳、`VERIFIED` / `PENDING_REVIEW` 核验状态、降级原因与听讲心得）。

## 5. 分阶段执行与实机验证计划

- **Phase 0（前置探针）**：验证本机 Android SDK、ADB 连接的小米平板、湘大官网实测 HTML/分页结构（已验证：倒序分页 `xsyg/24.htm` 且正文以纯海报为主）。
- **Phase 1（数据管道）**：完成 `src/adapters/xtu-law.ts`、`src/parsers/poster-vision.ts`、`src/parsers/cfp-yuanbao.ts`（含增量合并与详情页正文抽取）、预置真实数据打包进 APK `assets/data/`，并配置 GitHub Actions `sync-data.yml` 与 `android.yml`。
- **Phase 2（Android 底座与双频道）**：基于 `com.xtulaw.assistant` 重构 Compose + Material 3 + Room + Coil + DataStore + 多级镜像拉取与本地直连兜底；实现手机/平板自适应导航及「讲座」「征文」频道。
- **Phase 3（打卡、导出恢复、微信补录与提醒）**：实现 `AcademicYearRule`、`PhotoVerifier`（压缩前读 EXIF + 旋转校正 + aHash 去重）、ZIP 导出（BOM CSV + Base64 单文件 HTML + JPG 照片 + `backup.json`）与导入恢复、剪贴板/截图/分享三通道微信征文补录、WorkManager 同步与提醒。
- **Phase 4（单测与小米平板真机验收）**：跑通 Node 与 JVM 单元测试、编译签名 APK 安装至 USB 连接的小米平板，通过实机交互与截图验证各核心闭环。
