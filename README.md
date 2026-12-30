<div align="center">

<img src="docs/screenshots/app-icon.png" width="112" height="112" alt="湘大法学助手图标" style="border-radius: 26px;" />

# 湘大法学助手 · XTU Law Assistant

**专为湘潭大学法学学部同学打造的零服务器、离线优先跨平台（Android + Windows）学习助手**

湘大法学讲座雷达 · 院务通知与规章制度库 · 学年 8 次集章拍照打卡 · 精准法学征文追踪 · 每日核心法学论文精选 · 双端一键互通

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](android/)
[![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-0078D6?style=flat-square&logo=windows&logoColor=white)](desktop/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](android/app/src/main/java/com/xtulaw/assistant/)
[![Electron](https://img.shields.io/badge/Electron-React%20%2B%20TS-47848F?style=flat-square&logo=electron&logoColor=white)](desktop/)
[![Zero Server](https://img.shields.io/badge/Architecture-Zero%20Server%20%2F%20Offline--First-007AFF?style=flat-square)](#架构设计)
[![License: MIT](https://img.shields.io/badge/License-MIT-28B463?style=flat-square)](LICENSE)

</div>

---

## 📥 立即下载安装（中国大陆高速直连）

| 平台 | 版本 | 国内高速镜像 1（免梯子推荐） | 国内高速镜像 2（香港节点备用） |
| :--- | :--- | :--- | :--- |
| **Android 手机 / 平板** | `v2.1` APK | [点击秒下 APK](https://gh-proxy.org/https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v2.1/xtu-law-assistant.apk) | [备用线路下载 APK](https://hk.gh-proxy.org/https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v2.1/xtu-law-assistant.apk) |
| **Windows 安装版（推荐）** | `v2.1` Setup（自动建桌面图标） | [点击秒下 Setup.exe](https://gh-proxy.org/https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v2.1/xtu-law-assistant-win-setup.exe) | [备用线路下载 Setup.exe](https://hk.gh-proxy.org/https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v2.1/xtu-law-assistant-win-setup.exe) |
| **Windows 便携绿色版** | `v2.1` Portable（免安装单文件） | [点击秒下 Portable.exe](https://gh-proxy.org/https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v2.1/xtu-law-assistant-win-portable.exe) | [备用线路下载 Portable.exe](https://hk.gh-proxy.org/https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v2.1/xtu-law-assistant-win-portable.exe) |

- **GitHub Releases 官方发布页**：[查看全部历史版本](https://github.com/Darry-cpu/xtu-law-assistant/releases)

> 双端均内置**免配置开箱即用**能力（云端每日自动同步法学征文 + 端侧/Windows 原生离线中文 OCR），并内置 **5 条国内高速镜像自动测速切线**的应用内更新器，后续升级一键秒下！

---

## ✨ 界面预览（v2.1 全端实机截图：每日核心论文 · 统一液态玻璃二级列表 · 平板与桌面端）

### 📚 全新「每日核心论文」与统一二级列表设计语言（`v2.1` 新增）
<div align="center">
<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-papers-light.png" width="210" alt="手机-每日核心论文列表" /><br/>
      <sub><b>手机 · 每日核心论文</b><br/>74 本核心刊每日 10 篇 · 统一左圆角年期块</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-paper-detail-light.png" width="210" alt="手机-论文纯阅读详情页" /><br/>
      <sub><b>手机 · 纯阅读详情页</b><br/>无外链 · 收藏 / 复制篇名 / 复制引注</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-notices-light.png" width="210" alt="手机-统一UI通知公告" /><br/>
      <sub><b>手机 · 统一 UI 通知公告</b><br/>凹槽滑块筛选轨道 + 日期状态块</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-rules-light.png" width="210" alt="手机-统一UI规章制度" /><br/>
      <sub><b>手机 · 统一 UI 规章制度</b><br/>本硕博分类方块 + 附件数直观展示</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-papers-dark.png" width="210" alt="平板-每日核心论文列表" /><br/>
      <sub><b>平板 · 每日核心论文（深色）</b><br/>分段切换 + 12 学科物理滑块筛选</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-paper-detail-dark.png" width="210" alt="平板-论文居中玻璃浮窗" /><br/>
      <sub><b>平板 · 居中玻璃阅读浮窗</b><br/>完整摘要 + 引注参考 + 个人批注</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-affairs-dark.png" width="210" alt="平板-2列通知公告" /><br/>
      <sub><b>平板 · 2 列通知公告</b><br/>统一法学征文卡片范式</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-rules-dark.png" width="210" alt="平板-2列规章制度" /><br/>
      <sub><b>平板 · 2 列规章制度</b><br/>本硕博/学位色块一目了然</sub>
    </td>
  </tr>
</table>
</div>

### 💻 Windows 桌面端 `v2.1`
<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/win-lectures-light.png" width="440" alt="Windows浅色模式-讲座雷达" /><br/>
      <sub><b>Windows · 讲座雷达（浅色）</b><br/>三栏液态玻璃侧边栏 + 顶栏「0/8 集章」入口 + 学科语义模糊检索</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/win-affairs-light.png" width="440" alt="Windows浅色模式-院务频道" /><br/>
      <sub><b>Windows · 全新「院务」频道（浅色）</b><br/>通知公告 / 规章制度左右切换 + 置顶收藏 + 附件一键下载</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/win-cfps-dark.png" width="440" alt="Windows深色模式-法学征文" /><br/>
      <sub><b>Windows · 精准法学征文（深色）</b><br/>受众徽章 + 12 学科纠偏与手动修改 + Ctrl+V 截图离线 OCR</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/win-checkin-light.png" width="440" alt="Windows浅色模式-学年打卡墙" /><br/>
      <sub><b>Windows · 学年 8 次听讲印章墙</b><br/>EXIF/aHash 防伪核验 + 与安卓互通 ZIP 证明包</sub>
    </td>
  </tr>
</table>
</div>

### 📲 Android 平板端 `v2.0`（横屏 3 列 · 竖屏 2 列 · iPadOS 级居中玻璃浮窗）
<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/tablet-landscape-lectures-dark.png" width="440" alt="平板横屏-3列讲座画廊" /><br/>
      <sub><b>平板横屏 · 3 列讲座画廊（深色）</b><br/>品牌悬浮玻璃侧边栏 + 频道快捷动作键 + 等高杂志卡片</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/tablet-landscape-cfps-dark.png" width="440" alt="平板横屏-3列法学征文" /><br/>
      <sub><b>平板横屏 · 3 列法学征文看板（深色）</b><br/>精准受众与学科分类 + 顶部等高「录入征文」胶囊</sub>
    </td>
  </tr>
</table>
<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-lectures-dark.png" width="210" alt="平板竖屏-2列讲座" /><br/>
      <sub><b>平板竖屏 · 2 列讲座</b><br/>双列对齐海报与灰阶滤镜</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-affairs-dark.png" width="210" alt="平板竖屏-2列院务" /><br/>
      <sub><b>平板竖屏 · 2 列院务</b><br/>公告与规章网格左对齐</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-cfps-dark.png" width="210" alt="平板竖屏-2列等高征文" /><br/>
      <sub><b>平板竖屏 · 2 列等高征文</b><br/>精准学科归类 · 基线严密</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/tablet-detail-sheet-dark.png" width="210" alt="平板-居中悬浮液态玻璃详情浮窗" /><br/>
      <sub><b>平板 · 居中玻璃详情浮窗</b><br/>28dp 圆角高光 · 最佳阅读宽</sub>
    </td>
  </tr>
</table>
</div>

### 📱 Android 手机端 `v2.0`
<div align="center">
<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-lectures-light.png" width="210" alt="手机浅色模式-讲座雷达" /><br/>
      <sub><b>手机 · 讲座与集章入口</b><br/>三栏液态胶囊底栏 + 下拉同步</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-cfps-light.png" width="210" alt="手机浅色模式-法学征文" /><br/>
      <sub><b>手机 · 精准法学征文</b><br/>受众徽章 + 12 学科清晰换行</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-cfp-detail-light.png" width="210" alt="手机浅色模式-征文详情与改学科" /><br/>
      <sub><b>手机 · 详情页「改学科」</b><br/>行政法准确归类 + 一键修改</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/phone-discipline-edit-light.png" width="210" alt="手机浅色模式-12学科选择面板" /><br/>
      <sub><b>手机 · 12 学科自定义面板</b><br/>多选/自定义 · 同步永不覆盖</sub>
    </td>
  </tr>
</table>
</div>

---

## 🚀 核心功能一览

### 1. 🎓 湘大法学讲座雷达
- **官网直连 + 云端多级镜像双通道**：直连湘潭大学法学学部学术预告（`law.xtu.edu.cn/s/xsyg.htm` 与备用域名 `fxxb.xtu.edu.cn`），完美适配博达站群倒序分页；也支持 GitHub Actions 每 2 小时自动同步生成静态 JSON，经国内多级 CDN 镜像秒拉。
- **高清海报画廊 & AI 读海报**：16:9 高清海报卡片，支持手势捏合缩放；针对纯海报讲座，支持按需调用 BYOK 视觉模型（推荐智谱免费 `glm-4v-flash`）自动提取开讲时间、地点与腾讯会议号。
- **动态状态与过期灰阶滤镜**：按本机时间实时区分 `正在开讲` / `即将开始` / `时间见海报` / `已结束`；已过期讲座自动叠加低饱和度高级灰滤镜，一眼区分新旧，同时保留「补打卡」入口。
- **免权限写入系统日历**：一键拉起手机原生系统日历新建日程，系统级闹钟提醒绝不畏惧国产 ROM 杀后台。

### 2. 🏛️ 院务通知公告与规章制度全量库（v2.0 新增）
- **双栏目统一收录**：自动同步湘潭大学法学学部「通知公告」（高频增量）与「规章制度」（全量离线可查），内置置顶旧文防误判机制。
- **左右分段与个性化管理**：左右液态滑块一键切换「通知公告 | 规章制度」，支持分类筛选（未读 / 招生 / 公示 / 学术征稿 / 奖助 / 本硕博 / 学位培养）、用户自定义置顶、星标收藏与一键全部标为已读。
- **清晰阅读与附件直下**：自动清洗官网富文本脏样式，深浅色模式同样舒适易读，底部固定托盘列出全部 `.pdf / .doc / .docx / .xls / .xlsx` 与博达下载附件，一键调用系统打开或下载。

### 3. 🔍 13 大法学学科模糊与语义检索
- 内置中国法学学科知识图谱（`LawFuzzySearch`），支持 **上下位概念自动扩展**：
  - 例如在顶部搜索框输入 **`民商法`**，会自动匹配包含 *民法典、破产法、公司、合同、侵权、担保、商事仲裁、数据财产权、营商环境* 等广义民商事讲座与征文。
  - 完整覆盖：民商法、民法、商法、刑法、诉讼法、宪法行政法、经济法、知识产权、数字法、国际法、法理法史、环境资源法、劳动法。
- 支持 **中英文简称互通**（`AI` / `知产` / `IP` / `民诉` / `刑诉` / `涉外`）、**跳字子序列模糊匹配**（如搜 `破产路径` 命中《破产法修法的逻辑与路径》）及 **1 字错别字容错**（如搜 `数据发` 命中《数据法》）。

### 4. 📸 学年 8 次听讲集章打卡与材料包导出（并入「讲座」右上角）
- **自动学年归属规则**：严格遵循湘大法学学部周期（当年 `9 月 1 日` 至次年 `6 月 30 日`）；7–8 月暑假默认停留在刚结束的学年，方便整理和导出期末听讲证明。
- **L1 离线照片校验（永不阻塞提交）**：
  - 压缩前先无损读取原始 EXIF 拍摄时间与方向（兜底 `MediaStore.DATE_TAKEN`），自动旋转校正并压为 `1600px WebP` 存至应用私有目录，极省空间。
  - 自动计算 **64-bit 感知哈希（aHash）** 与本学年已有记录比对汉明距离，疑似误传重复照片时温和提醒；任何异常仅降级标注 `待复核`，绝不卡死提交。
- **期末一键导出 ZIP 证明材料包 + 换机恢复**：
  - `summary.csv`（带 UTF-8 BOM，Excel 双击零乱码）
  - `report.html`（单文件内嵌 Base64 图文排版，浏览器 `Ctrl+P` 直接打印 PDF）
  - `photos/01_讲座名.jpg`（自动转通用 JPG 兼容教务系统与 WPS/Word）
  - `backup.json`（换机/重装后在设置页一键导入完整恢复全部记录与照片）

### 5. 📝 精准法学征文追踪、12 学科纠偏与微信三通道秒录
- **四重精准过滤 + 跨源语义去重**：仅保留面向 **中国大陆及港澳**、适合 **在读硕博研究生 / 在校学生 / 不限对象** 的纯法学公开征文，自动剔除仅限本校、仅限实务界与泛人文社科噪声，并合并重复转载。
- **12 学科精准归类 + 支持用户随时修改**：三端统一 12 学科加权分类与 AI 幻觉纠偏器（彻底解决误判「民商法」问题）；详情页提供「改学科」入口，支持多选最多 3 个标准学科或填写自定义细分学科，修改保存在独立用户状态表，云端同步刷新永不覆盖。
- **腾讯云元宝搜索直连**：严格对齐腾讯云官方 `SearchPro`（与 `/Mcp` Streamable HTTP）协议，支持云端定时免 Key 同步，也可按需填入个人免费额度（2000 次/月）在端侧实时检索。
- **微信征文三通道录入**：
  1. **剪贴板自动识别**：在微信复制征文文字/链接切回 App，顶部自动滑出灵动玻璃条（30 秒后自动带平滑动画退场），一键自动抽取标题、截稿日期、投稿邮箱与学科标签；
  2. **系统分享直通**：在微信/浏览器/相册点「分享 → 解析法学征文入库」直接核对入库；
  3. **长图截图 AI 识图**：遇公众号长图或网页防盗链验证时，直接选截图调用视觉模型自动填表。
- **全流程追踪与阶梯提醒**：支持 `已关注 → 拟写中 → 已投稿 → 已录用` 一键切换，截稿前 7/3/1 天离线本地通知 + 系统日历全天事件，已截止征文自动施加灰阶弱化滤镜。

### 6. 📚 每日核心法学论文精选（v2.1 新增 · 纯阅读零外链）
- **74 本法学核心期刊白名单**：基于北大法宝官方 MCP CLI 每日早 08:00 自动轮询抓取近三年（如 2024–2026）发刊于 74 本 C刊/C扩/C集/北核/CLSCI 法学核心期刊（兼容标准名与别名）的学术论文，历史去重后每日精选 10 篇，保留最近 30 天归档。
- **不增底栏，丝滑切换**：保持「讲座 / 院务 / 征文」三栏底栏与三款小部件不变，在「征文」频道顶部新增左右液态滑块「**法学征文 | 每日论文**」，支持 13 大法学学科模糊检索、学科筛选与「已收藏」过滤。
- **纯本地学术阅读体验**：每篇仅保留纯题录与完整作者摘要（零外部 URL），详情页内置个人阅读批注（离开自动保存）及三个纯本地动作：**星标收藏**、**一键复制篇名**、**一键复制标准中文法学引注（`作者：《篇名》，载《期刊》XXXX年第X期`）**；Android Room 无损迁移至 **v6**，Windows 桌面端同步支持。

### 7. 🧩 三款自适应桌面小部件（速览 + 防杀后台）
- **`1×4` 极简横条**：单行展示最新讲座或临近征文、`X/8` 打卡徽章、一键拍照与手动刷新。
- **`2×2` 打卡方卡**：学年 `X/8` 打卡进度条 + 最近讲座/征文倒计时聚焦卡片。
- **`2×4` 全景看板**：双栏同屏掌握 **左栏近期讲座 + 右栏征文倒计时 + 底部学年进度条**。
- **防杀后台保活联动**：三款小部件按系统 30 分钟周期唤醒并续活 `ReminderWorker` 提醒队列，大幅降低 ColorOS / 澎湃 OS 杀后台概率；在 App **「设置 → 桌面小组件」** 内支持一键固定到桌面。

### 8. 🎨 极简液态玻璃美学、统一二级列表语言与安全加固
- 借鉴 [BiliPai](https://github.com/jay3-yy/BiliPai) 极简液态玻璃视觉体系，手机悬浮三栏玻璃胶囊底栏 + 平板端品牌悬浮玻璃侧边栏（竖屏 2 列 / 横屏 3 列等高杂志网格 + iPadOS 风格 28dp 圆角居中悬浮详情浮窗），支持「导航栏仅显示图标」无字纯净模式。
- 物理弹簧点击回弹、分段胶囊真实物理滑块、二级详情页视差微缩推入、灵动岛风格顶部悬浮胶囊提示，以及 4 页动画式新手引导（随时可在设置重看）。
- **应用内强提醒更新弹窗（支持跳过 & 一键自动下载安装）**：启动时自动对比 GitHub Releases 最新版本，发现新版弹出液态玻璃更新卡（可选择「暂不更新（跳过）」或「忽略此版本」）；点击「立即自动下载更新」后在弹窗内直接显示实时进度条下载（内置国内镜像加速与 APK 魔数校验），下载完成自动拉起系统安装器。

---

## 🏗 架构设计

本项目采用 **零自建服务器、离线优先、本地加密（BYOK）** 架构，运行成本为 **￥0**：

```mermaid
flowchart LR
    subgraph Cloud["云端免费自动化（可选 GitHub Actions）"]
        A["湘大法学官网<br/>law.xtu.edu.cn"] -->|每2小时抓取| C["Node/TS 同步管道<br/>src/xtu-cli.ts"]
        B["腾讯云元宝搜索<br/>SearchPro API"] -->|早8/晚8检索| C
        C --> D["静态 JSON<br/>lectures / notices / rules / cfps / daily-papers"]
    end

    subgraph App["跨平台客户端（Android Compose + Windows Electron）"]
        D -.->|多级 CDN 镜像 / 离线预置| E["Repository / DesktopStore"]
        A -->|直连兜底刷新| E
        B -->|端侧直连实时搜| E
        E --> F["12表解耦存储（Room v6 无损迁移）<br/>远端缓存表 ⊥ 用户状态表"]
        F --> G["主界面 3 大频道<br/>讲座（含打卡）/ 院务 / 征文（含每日论文）"]
        F --> H["1×4 / 2×2 / 2×4<br/>桌面小部件 & 后台提醒"]
        I["Keystore AES-GCM / Win DPAPI<br/>本地加密存储 + 备份排除"] --> E
    end
```

- **数据表严格解耦**：远端缓存表（`cached_lectures` / `cached_notices` / `cached_rules` / `cached_cfps` / `cached_daily_papers`）与用户交互状态表（`lecture_user_state` / `notice_user_state` / `rule_user_state` / `cfp_user_state` / `paper_user_state`）物理分离，Room 数据库提供显式无损迁移至 **v6**，同步刷新与覆盖升级绝不覆盖你的收藏、自定义置顶、自定义学科、论文批注、投稿进度与打卡记录。
- **隐私与安全**：Android API 密钥经 `DataStore + Android Keystore (AES-256-GCM)` 加密并配置系统云备份排除规则；Windows 桌面端经 `DPAPI` 加密并启用 Electron `sandbox: true`、严格 CSP 及防路径穿越/ZIP 炸弹/CSV 公式注入防护。

---

## 🔑 30 秒免费配置 API（选配，不配也能正常用）

> 不填写任何 API Key 也可以正常查看湘大讲座、拍照打卡、导出材料包，以及离线粘贴微信征文文字提取截稿日期与邮箱。填入免费 Key 后可解锁「手机实时搜全网征文」与「AI 识图读海报/截图」：

| 能力 | 推荐服务 | 官方免费额度 | 获取地址 |
| :--- | :--- | :--- | :--- |
| **全网实时搜法学征文** | 腾讯云元宝搜索 (`SearchPro`) | **2,000 次 / 月免费** | [腾讯云元宝搜索控制台](https://console.cloud.tencent.com/wsapi/index) |
| **AI 读讲座海报 & 征文截图识字** | 智谱 BigModel（`glm-4v-flash` / `glm-4-flash-250414`） | **Flash 系列官方免费** | [智谱开放平台 API Keys](https://bigmodel.cn/usercenter/proj-mgmt/apikeys) |

打开 App → 点左上角图标进入 **「设置 → 元宝搜索 & AI 识图接口」** → 粘贴 Key 并点击「测试搜索 / 测试连通」即可（也兼容硅基流动、DeepSeek、通义千问及任意 OpenAI 兼容中转接口）。

---

## 🛠️ 本地开发与构建

### 环境要求
- **Node.js** `>= 22.18`（原生运行 TypeScript 数据抓取与测试）
- **JDK 17** + **Android SDK**（`compileSdk 35`，`minSdk 26`）

### 1. 运行数据抓取管道与单元测试
```bash
npm install

# 运行 Node/TS 单元测试（标题拆分、跨年日期、倒序分页、增量合并与征文去重）
npm run xtu:test

# 抓取最新湘大法学学部讲座并预置到 Android assets
npm run xtu:lectures
npm run xtu:prepare-assets
```

### 2. 编译与测试 Android App
```bash
cd android

# 运行全量 JVM 单元测试 + Android Lint 静态检查 + 编译 Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug
```
编译产物位于：`android/app/build/outputs/apk/debug/app-debug.apk`。

### 3. 编译与打包 Windows 桌面端
```bash
cd desktop
npm install

# 运行桌面端单元测试、编译并打包安装版与便携版
npm test
npm run pack:win
```
打包产物位于：`desktop/release/xtu-law-assistant-win-setup.exe`（自动创建桌面快捷方式）与 `desktop/release/xtu-law-assistant-win-portable.exe`。

### 4. Fork / 自托管 GitHub Actions 自动同步
仓库已内置两条开箱即用的 GitHub Actions 工作流：
- [`.github/workflows/sync-data.yml`](.github/workflows/sync-data.yml)：北京时间 `08:00–22:00` 每 2 小时增量同步湘大法学讲座；早 `08:00` / 晚 `20:00` 检索全网法学征文并自动提交 `data/*.json`。
- [`.github/workflows/xtu-android.yml`](.github/workflows/xtu-android.yml)：代码或数据更新时自动运行单测、Lint 检查并打包 Release APK（可在 Actions Artifacts 下载）。

按需在仓库 `Settings → Secrets and variables → Actions` 配置以下可选 Secret：
- `YUANBAO_API_KEY`：腾讯云元宝搜索 API Key
- `VISION_API_KEY` / `LLM_API_KEY`：智谱等 OpenAI 兼容大模型 API Key
- `ANDROID_KEYSTORE_BASE64` / `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` / `ANDROID_KEY_PASSWORD`：正式签名证书（未配置时仍会产出未签名 Release APK）

---

## 📁 项目目录结构

```text
xtu-law-assistant/
├── android/                          # 原生 Android 应用（Kotlin + Jetpack Compose）
├── desktop/                          # Windows 桌面端（Electron + React + TypeScript + WinRT OCR）
│   ├── electron/                     # 主进程、DPAPI加密存储、WinRT离线OCR、镜像更新、托盘与快捷方式
│   ├── shared/                       # 13学科模糊检索、学年规则、状态引擎与安卓互通口令编解码
│   ├── src/                          # BiliPai 液态玻璃 React 界面（讲座 / 院务 / 征文 / 打卡 / 设置 / 引导）
│   └── tests/                        # Node 单元测试
│   └── app/src/main/
│       ├── assets/data/              # 预置离线快照（讲座 / 通知 / 规章 / 征文，冷启动秒开）
│       ├── java/com/xtulaw/assistant/
│       │   ├── data/                 # Room 10表（v5无损迁移）、Keystore加密、网络抓取、元宝搜索、ZIP归档
│       │   ├── domain/               # 学年规则、状态引擎、EXIF+aHash校验、12学科分类器、13学科模糊检索
│       │   ├── share/                # 系统分享直通 ShareReceiverActivity
│       │   ├── ui/                   # 讲座 / 院务 / 征文 / 打卡 / 设置 / 4页引导 / 平板悬浮浮窗与玻璃组件
│       │   ├── widget/               # 1×4 / 2×2 / 2×4 桌面小部件引擎与 Provider
│       │   └── worker/               # WorkManager 后台同步与本地截稿/开讲提醒
│       └── res/                      # 浅色/深色主题、备份排除规则、小部件 XML 布局与自绘三拱门图标
├── config/                           # 湘大法学官网、院务栏目与法学征文检索词矩阵配置
├── data/                             # 增量同步生成的 lectures / notices / rules / cfps / latest-release.json
├── docs/                             # 设计规范 SPEC.md 与真机展示截图
├── src/                              # Node/TS 抓取适配器、视觉解析与元宝搜索管道
├── tests/                            # Node/TS 单元测试
└── .github/workflows/                # 自动同步数据 & 自动编译 APK 工作流
```

---

## 🙏 致谢与灵感来源

本项目在设计与实现过程中参考和吸收了以下优秀开源项目的架构思想与视觉美学，特此致谢：
- [notice-radar](https://github.com/Yang-Yin734/notice-radar) — 零服务器静态 JSON + 多级国内镜像同步范式
- [zuel-lecture-radar](https://github.com/jayden-woo/zuel-lecture-radar) — 高校讲座跨年日期修正与状态识别思路
- [multi-checkin-app](https://github.com/xiao130/multi-checkin-app) — 轻量打卡与离线数据导出理念
- [BiliPai](https://github.com/jay3-yy/BiliPai) — 极简液态玻璃视觉体系与丝滑交互动效灵感

---

## ⚠️ 免责声明

本软件为湘潭大学法学学子个人开发维护的**非官方开源学习辅助工具**，与湘潭大学及湘潭大学法学学部无任何官方隶属关系。讲座信息以湘潭大学法学学部官网原始公告为准，学术听讲认定规则以学院最新培养方案为准。
