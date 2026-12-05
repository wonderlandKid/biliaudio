# 桌面歌词双语与快捷控制计划

基线 v0.97.0。CP6 已交付（待审查），审查通过后进入 CP7。DeepSeek 每次只实施一个检查点，完成后在对应小节记录提交范围、验证命令、设备与 Android 版本、实际结果及未测项，然后停下等待 Codex 审查。通过后进入下一项。交互回归附短录屏或可核对的日志。附件只用于确认媒体卡片入口、悬浮栏和锁图标的交互意图。

## 交互约定

| 状态 | 系统媒体卡片的歌词按钮 | 悬浮区操作 |
| --- | --- | --- |
| 关闭 | 显示「开启桌面歌词」。有授权时点一下进入开启；未授权时由应用设置引导。 | 无歌词窗口。 |
| 开启 | 显示「关闭桌面歌词」。点一下关闭。 | 点歌词展开操作，点小锁锁定。拖动继续调整位置。操作区显示时也可关闭。 |
| 锁定 | 显示小锁，提示「解锁桌面歌词」。点一下回到开启，歌词继续显示。 | 歌词正文保持触摸穿透。旁边只保留一个可点的小锁，点一下解锁。应用设置也可解锁。 |

开关与锁定共用现有设备本地设置。显式关闭后重新打开时从开启态进入。前台、锁屏、暂停、无当前歌词、撤权及播放服务销毁仍由现有显示条件判断。窗口暂时隐藏时保留用户的开启和锁定选择。媒体卡片图标表达用户设置，即使当前无同步歌词也可关闭或解锁。所有操作按当前状态执行，先检查授权，避免多个入口造成互相覆盖。

## CP6 · 双语歌词

在 `DesktopLyricsController.kt` 的当前行渲染使用解析后的原文和对应翻译。`LyricItem.NormalLyric`、`WordsLyric`、LRC 同时间戳译文和 AMLL-TTML 的读取逻辑已有实现，先与 `LyricLineRow.kt` 的应用内表现核对。有多种译文且带语种标注时优先中文，其余情况采用已有可用译文。主行在上，译文在下、字号略小。用同一当前行时间定位，两层一起切换。缺译文时只显示主行并收起译文空间。长行分别省略，字号、背景对比度和安全区域按现有风格处理。现有在线或本地来源未提供译文时保留单语显示。

验收覆盖英文原文加中文、无翻译、部分行无翻译、LRC 同时间戳译文、逐字原文带译文。补测切歌、暂停跳播、歌词偏移、切换来源、长句和系统大字号。父窗口保持同一实例，双语高度变化后仍在可用区域。对照播放页确认同一来源和时间位置对应同一对歌词。

#### CP6 交付证据（2026-12-05，待审查）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `c23d9df`（v0.97.0）→ `ce92a3c`（CP6 代码/测试）→ 本文件所在 docs 提交 |
| 改动路径 | 新增 `data/lyrics/LyricTranslation.kt`、`player/desktop/DesktopLyricsText.kt`、`player/desktop/DesktopLyricsWindowView.kt`；修改 `player/desktop/DesktopLyricsController.kt`、`ui/player/lyrics/LyricLineRow.kt`；新增 `LyricTranslationTest.kt`、`DesktopLyricsTextTest.kt`；新增 7 张走查截图 |
| 未改动 | Room/schema、归档/备份格式、设置/数据模型；未改版本号，不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（`sdk_gphone64_x86_64`，Android 16 / API 36，1080×1920；走查时 `font_scale` 1.0，大字号项切 1.4）；未使用真机 |
| 验证方式 | `./gradlew :app:testDebugUnitTest --rerun-tasks`、`:app:assembleDebug`、模拟器走查、Logcat、`dumpsys window`、SharedPreferences、`git diff --check` |
| 未测项 | 真机 OEM、API 26–29、RTL 歌词、横屏/多显示器、完整录屏、release/R8 与 dist（留 CP9） |

**实现**

- 译文选择抽成共用 `preferredTranslation()`：优先取 `translationVariants`（无变体时取 `translation`），去空白/重复内容；多语种时优先中文（`zh`/`cmn`/`yue`/`chi`/`zho` 等），否则取第一个可用译文。应用内 `LyricLineRow` 同步改用该函数，保证桌面和播放页同一来源、同一时间显示同一对歌词。
- `desktopLyricsContent()` 返回主行与可选译文；主行为空时仍按原逻辑隐藏窗口。桌面窗口改为服务持有的 `DesktopLyricsWindowView`（`LinearLayout`，始终同一实例）：主行 18sp 白色，译文 15sp 90% 白，间隔 2dp，均为单行末尾省略；缺译文时译文 View 置 `GONE`，窗口高度随之收缩。
- 悬浮窗宽度改为显式计算：按 `Paint.measureText` 取两行较宽者加左右留白，上限仍为安全区域宽度减 48dp；窗口高度保持 `WRAP_CONTENT`。这样避开首次 `addView` 时系统给出很小 `AT_MOST`、长句首帧被永久省略的问题。行内容变化时同步宽度；译文出现/消失导致高度变化后，layout 监听重新定位并夹回安全区域。
- 拖动、锁定触摸和 inset 监听在视图重构后重新挂到窗口根 View；CP4 的拖动/锁定路径未改设置契约。显示条件、单实例、暂停保留、切歌重建等仍由 CP3/CP4 逻辑负责。

**走查记录（AVD API36）**

| 场景 | 结果 |
| --- | --- |
| LRC 英文原文 + 中文译文 | PartA 10s/14s 的多对歌词均主行在上、译文在下；14s 长句截图见证据 |
| LRC 同时间戳译文 | 同上行由 `[00:02.00]` 两行合并解析；同一 `LyricItem` 同时驱动两层，不出现主行先切、译文后切 |
| 无译文/部分行无译文 | PartA 6s、18s 只显示主行；窗口高度收缩，第二行空间消失 |
| 长句 | PartA 14s 主行与中文译文各自末尾省略；窗口未超出安全区域，两行没有被主行挤出 |
| 逐字原文 + 译文 | PartB 7s 显示 `Sing along` + `一起唱`；逐字行取整句文本，译文仍来自同一行 |
| AMLL-TTML 多语种 | PartC 2s 的 inline 变体顺序为 en、fr、zh-Hans，桌面显示 `你好世界`；播放页同一时间也显示该对歌词 |
| 暂停后跳播 | PartC 暂停后从通知媒体卡拖动进度到 2s，MediaSession 保持暂停，窗口不重建，行从 `No translation TTML line` 更新为 `Hello world`/`你好世界`；Logcat 只有 `window bilingual=true`，无新增 `window show` |
| 歌词偏移 | PartC 设 +1.0s 后，播放位置约 7.5s 时窗口已切到 8s 的 `No translation TTML line`（未偏移时应仍在 2s 行）；随后重置 0 |
| 切歌 | 通知栏 `media_session dispatch next` 从 PartB 切到 PartC：窗口先按条件隐藏，新曲播放后重新显示 PartC 的译文行；此前 CP5 未触发的 next 命令本轮可用 |
| 系统大字号 | `font_scale=1.4` 时主行/译文同步放大，窗口重排；帧 `[330,1002][750,1227]` 位于 parent `[0,63][1080,1857]` 内；走查后恢复 1.0 |
| 切换来源 | 应用内歌词来源从本地 AMLL 切到在线 `PartCc - Woye`，歌词页立即更新并提示；在线候选没有译文，桌面单语路径由上面的无译文本地行覆盖 |
| 应用内对照 | PartC 同一时间位置下，播放页与桌面都显示 `Hello world` + `你好世界` |
| 拖动回归 | 解锁后拖动窗口，SharedPreferences 写入 `desktop_lyrics_x=0.2188`、`y=0.2253`，帧移动到 `[186,440][416,561]`；随后恢复锁定与默认位置 |

**证据**

- 截图：[双语长句/分别省略](screenshots/desktop_lyrics_cp6_bilingual_long.png)、[逐字双语](screenshots/desktop_lyrics_cp6_bilingual_words.png)、[AMLL 多语种优先中文](screenshots/desktop_lyrics_cp6_bilingual_amll_zh.png)、[无译文单行](screenshots/desktop_lyrics_cp6_single_line.png)、[系统大字号](screenshots/desktop_lyrics_cp6_bigfont.png)、[应用内对照](screenshots/desktop_lyrics_cp6_inapp_parity.png)、[歌词偏移 +1.0s](screenshots/desktop_lyrics_cp6_offset.png)。
- Logcat：`window show ... bilingual=true`、`window bilingual=false`、暂停/跳播后 `window bilingual=true` 且无第二次 `window show`；`dumpsys window` 帧与 parent 边界一致。
- SharedPreferences：锁定/拖动/默认位置见走查记录；位置值用于核对拖动回归。
- 测试与构建：`./gradlew :app:testDebugUnitTest --rerun-tasks` **344 个测试，0 失败**（CP5 325 + 19 个新增译文/桌面内容测试）；`./gradlew :app:assembleDebug` 成功；`git diff --check` 通过。

**已知限制 / 复审重点**

- 仅在 AVD API36 走查，未接真机；CP5 的 OEM、物理挖孔、带 PIN 锁屏等缺口继续留到 CP9 真机验收。
- 没有录屏；暂停/跳播、锁定拖动以 Logcat、`dumpsys`、SharedPreferences 和截图核对。跳播用通知媒体卡完成，未覆盖应用内进度条。
- 在线来源切换后未单独取得桌面单语截图；在线候选本身无译文，桌面无译文路径用本地无译文行验证。
- 未覆盖 API 26–29、横屏、RTL、语言标注为 `zh` 以外的中文变体、系统超大字号（1.4 以上）和超长双行同时出现。
- 显式窗口宽度依赖 `Paint` 测量与实际 `TextView` 排版一致；若某字体/语言测量偏差，可能多留或少留几像素，复审时重点看首帧和换行后的窗口宽度。
- 本轮为 CP6 代码/测试交付，未升版本、未做 release/R8、未更新 `dist`；按计划留 CP9 统一发版。

## CP7 · 控制中心媒体卡片

在 `PlaybackService.kt` 为现有 Media3 会话接入一个桌面歌词自定义动作，用媒体按钮偏好和会话可用命令接到系统媒体卡片。优先使用可以保留现有播放键的自定义槽位。按钮随设备本地设置和授权变化刷新，动作到达时重新校验权限。授权流程仍从前台应用设置发起。限定为合适的系统媒体控制器，避免向其他客户端无差别开放该动作。

验收在 Android 13+ 的展开媒体卡片实际点击，确认关闭→开启→关闭、锁定→解锁→关闭。覆盖通知栏上一首、播放暂停、下一首、队列首尾、通知卡重新连接、退后台和撤权。记录哪些系统版本及 OEM 实际显示按钮。系统决定卡片槽位和样式，紧凑视图、旧系统和 OEM 布局以设备实测为准，应用设置始终提供入口。 [Android 媒体卡片自定义动作](https://developer.android.com/media/implement/surfaces/mobile)

## CP8 · 悬浮歌词点击锁定与解锁

复用现有窗口控制器、位置持久化和设置。开启态轻点展开操作，拖动超过触摸阈值后才进入拖动，松手后保存位置。锁定态正文沿用 `FLAG_NOT_TOUCHABLE` 与系统透明度阈值。独立的小锁触控区域贴在正文旁，范围和位置可单独测量，避免覆盖正文或形成整块隐形点击区。如采用第二个小窗口，服务统一持有并清理两个窗口，确保触控区域无重叠、无重复实例。两个入口都只解除锁定并保留开启。窗口按钮有可操作的无障碍标签，文字行更新和尺寸变化时小锁随位置更新。

验收以一段录屏覆盖轻点展开、拖动、点锁、点击歌词正文下方应用、点击小锁解锁、从设置解锁。补测小锁贴边可点、横竖屏、大字号、撤权、锁屏、回应用、清理服务和进程重启。Android 12+ 在实际下方应用验证正文穿透，仅小锁命中区域接收解锁操作。 [Android 悬浮窗触摸规则](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE)

## CP9 · 回归与发版

把三个入口放进同一轮操作验证。设置开启后退后台看双语，悬浮栏锁定后从媒体卡片解锁，再从媒体卡片关闭，重新开启后回设置检查状态。至少用 API 36 模拟器和可接入的目标真机验收媒体按钮。设备不可用时记录缺口和对应发布判断。复核 v0.97.0 已有的显示与清理条件、播放通知、原歌词页与本地歌词导入。沿用 Room、原始歌词持久化与归档/备份格式。更新歌词专题和版本记录，执行全量单测及 Release 构建，核验版本、签名、提交、annotated tag 与 `dist` 的 APK、源码 ZIP。
