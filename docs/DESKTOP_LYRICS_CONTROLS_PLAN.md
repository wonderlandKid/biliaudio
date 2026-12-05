# 桌面歌词双语与快捷控制计划

基线 v0.97.0。CP6 至 CP9 已通过审查，v0.98.0 可按模拟器验收结果交付。DeepSeek 每次只实施一个检查点，完成后在对应小节记录提交范围、验证命令、设备与 Android 版本、实际结果及未测项，然后停下等待 Codex 审查。通过后进入下一项。交互回归附短录屏或可核对的日志。附件只用于确认媒体卡片入口、悬浮栏和锁图标的交互意图。

## 单测分工

DeepSeek 在开发阶段补齐所需测试，执行编译和设备自验，交接时标明单测留待审查。每个检查点的全量单测由 Codex 审查时统一执行，命令为 `./gradlew :app:testDebugUnitTest --rerun`，结果写入审查记录。CP9 发版验收沿用这个分工。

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

#### CP6 交付证据（2026-12-05）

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

#### CP6 审查结论（2026-12-05）

**需返工，暂缓 CP7。** 审查范围为 `c23d9df..d5fe998`，独立重跑全量单测，344 项全部通过。`git diff --check` 通过。双语布局和同步主路径有提交中的模拟器证据。以下是实查发现。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P1 | **悬浮窗布局回调反复请求布局。** `DesktopLyricsController.kt:437–438, 504–514` 每次布局后定位并调用 `setLineWidthLimit`，`DesktopLyricsWindowView.kt:78–82` 即使上限未变也对两个 TextView 调用 `setMaxWidth`，Android 会再次请求布局。现有 API 36 模拟器日志中，显示歌词的同一进程（PID 7259）连续出现 `requestLayout() improperly called ... during second layout pass: posting in next frame`，同一 View 的边界不变且约每帧出现。 | 宽度上限仅在真实变化时设置，避免在布局过程中重复写布局属性。当前行不变时也应跳过重复的译文选择、宽度测量和内容描述更新。复验保持同一行至少数秒、单语和双语互切、大字号及贴边，确认无连续布局告警，窗口仍只首次添加。 |
| P2 | **按文本提前去重会丢掉中文语种信息。** `LyricTranslation.kt:30–36` 先按文本去重再查中文。当候选依次为英语「English」、未标语种「你好」、中文「你好」时，中文候选被去掉，最终显示英语。现有去重用例只有两条同文本，无法发现优先级错误。 | 先确保有效中文标注参与优先级比较，再选择文本。加入三候选回归，并核对播放页和桌面得到同一译文。 |

本轮只读了模拟器现有日志，未在已连接真机安装或运行新版。CP6 修复后补布局日志复验，完整真机回归按 CP9 计划执行。

#### CP6 返工证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `d5fe998`（CP6 首次交付 + 审查结论）→ `58f80ce`（P1/P2 返工代码/测试）→ 本文件所在 docs 提交 |
| 改动路径 | `data/lyrics/LyricTranslation.kt`、`player/desktop/DesktopLyricsController.kt`、`player/desktop/DesktopLyricsWindowView.kt`、`LyricTranslationTest.kt`；无新增窗口 |
| 未改动 | Room/schema、归档/备份格式、设置/数据模型；仍未升版本、不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（Android 16 / API 36，1080×1920）；未在真机运行新版 |
| 验证方式 | 临时 `requestLayout` 日志（复验后移除）、Logcat、`dumpsys window`、通知栏跳播、全量单测、`assembleDebug`、`git diff --check` |

**P1 修复：同一行不再反复请求布局**

- 根因：布局监听每次重算位置都会调用 `setLineWidthLimit`，而 `TextView.setMaxWidth` 无条件 `requestLayout`，上限不变时形成布局循环。
- `DesktopLyricsWindowView.setLineWidthLimit` 现在先比较上限，不变直接返回；`updateTextMetrics` 在系统字号未变化时直接返回；内容描述也只在文本变化时写入。
- `DesktopLyricsController` 缓存当前 `LyricItem` 对应的 `DesktopLyricsContent`：同一行持续时不再重复做译文选择；`showOrUpdate` 发现内容相同直接返回，不重复 render、宽度测量和内容描述更新。
- 宽度测量从每次布局重算中移出：仅在内容变化、安全宽度上限变化、字号变化时同步显式窗口宽度；位置计算只用当前宽高定位。
- 以上均未改变 CP1–CP4 的显示条件、单实例与设置契约。

**P1 复验（AVD API36，临时日志，复验后已从提交中移除）**

| 场景 | requestLayout 结果 |
| --- | --- |
| 暂停后同一行保持 5 秒 | 首轮 11 次，之后 5 秒 **+0** |
| 单语→双语切换（通知栏跳播到 2s，同一 guard 修复构建） | 切换瞬间 +3 次，随后 3 秒 **+0** |
| `font_scale` 1.0→1.4 | +3 次，随后 4 秒 **+0** |
| 解锁后拖到左上角并松手 | 拖动过程 59 次（逐 MOVE 更新位置），松手后 3 秒 **+0**；帧 `[0,63][287,212]` 位于 parent `[0,63][1080,1857]` 内，SharedPreferences 写入 `x=0.0`、`y=0.0` |

同一窗口在复验期间没有再次 `window show`；系统未再出现连续布局告警。大字号、贴边和双语切换后窗口仍只首次添加。

**P2 修复：中文语种信息保留到选择完成**

- `preferredTranslation()` 不再先 `distinctBy(content)`：先在全部非空候选中找中文语种，命中即返回；没有中文时才取第一个候选。相同文本的未标注候选不会再把后面带 `zh-Hans` 的同一句挤掉。
- 新增三候选回归：`Hello(en)`、`你好(unknown)`、`你好(zh-Hans)` → 期望 `你好`；旧实现会先按文本去重，中文候选被丢弃并回退到 `Hello`。
- 应用内 `LyricLineRow` 与桌面仍共用同一函数，播放页和桌面选择结果一致。

**构建与测试**

- `./gradlew :app:testDebugUnitTest --rerun-tasks`：**345 个测试，0 失败**（CP6 首次交付 344 + P2 回归 1）。
- `./gradlew :app:assembleDebug` 成功；`git diff --check` 通过。
- 本轮仍未升版本、未做 release/R8、未更新 `dist`、未打 tag；按计划留 CP9。

**未测项**

- 未接真机，OEM/物理挖孔/PIN 锁屏等仍留 CP9。
- 未录屏；P1 计数来自临时日志并已移除，复审可重复该日志验证。
- 双语切换计数来自 P1 guard 修复构建；最终提交额外增加了内容缓存，不增加布局请求，但未单独重跑同一计数。
- API 26–29、横屏、RTL、超大字号（>1.4）未覆盖。

#### CP6 复审结论（2026-12-05）

**通过，可以进入 CP7。** 复审范围为 `d5fe998..d1c5499`。独立重跑全量单测，345 项通过，无失败或跳过。`git diff --check` 通过。

- 同一行跳过重复渲染，宽度上限未变时跳过 TextView 写入。交付的 API 36 计数显示，暂停保持同一行、单语切换双语、调整字号及松手后的窗口布局均能归于稳定。复审抽查现有模拟器日志，近期记录未再出现此前连续的布局警告。
- 中文语种信息保留到候选选择结束。新增三候选用例覆盖同一句先无标注、后标注中文的场景，播放页和桌面共用该规则。

最终提交未独立重跑交互计数，真机与其余兼容性验证留到 CP9。CP7 继续按媒体卡片范围实施。

## CP7 · 控制中心媒体卡片

在 `PlaybackService.kt` 为现有 Media3 会话接入一个桌面歌词自定义动作，用媒体按钮偏好和会话可用命令接到系统媒体卡片。优先使用可以保留现有播放键的自定义槽位。按钮随设备本地设置和授权变化刷新，动作到达时重新校验权限。授权流程仍从前台应用设置发起。限定为合适的系统媒体控制器，避免向其他客户端无差别开放该动作。

验收在 Android 13+ 的展开媒体卡片实际点击，确认关闭→开启→关闭、锁定→解锁→关闭。覆盖通知栏上一首、播放暂停、下一首、队列首尾、通知卡重新连接、退后台和撤权。记录哪些系统版本及 OEM 实际显示按钮。系统决定卡片槽位和样式，紧凑视图、旧系统和 OEM 布局以设备实测为准，应用设置始终提供入口。 [Android 媒体卡片自定义动作](https://developer.android.com/media/implement/surfaces/mobile)

#### CP7 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `d1c5499`（CP6 返工）→ `f5d0d9e`（CP7 代码/测试）→ 本文件所在 docs 提交 |
| 改动路径 | `PlaybackService.kt`、`MainActivity.kt`、`AppNavHost.kt`；新增 `DesktopLyricsMediaButton.kt`、`res/drawable/ic_desktop_lyrics_lock.xml`、`DesktopLyricsMediaButtonTest.kt`；新增 3 张截图 |
| 未改动 | Room/schema、归档/备份格式、设置数据模型、通知渠道；未升版本、不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（Android 16 / API 36，1080×1920）；未使用真机 |
| 验证方式 | `./gradlew :app:testDebugUnitTest --rerun-tasks`、`assembleDebug`、API36 通知栏展开媒体卡片、AppOps 撤权/恢复、`dumpsys media_session`、Logcat、`git diff --check` |
| 未测项 | Android 13/14、OEM SystemUI、真机、紧凑媒体卡片、蓝牙/Android Auto、进程重启后控制器重连、release/R8 与 dist（留 CP9） |

**实现**

- `PlaybackService` 新增 `SessionCommand("com.wonderlandkid.biliaudio.DESKTOP_LYRICS")`，通过 `MediaButtonPreferences` 的 `SLOT_OVERFLOW` 挂到系统媒体卡片：只占用额外槽位，上一首/播放暂停/下一首仍保留。自定义命令只在媒体通知控制器/System UI 控制器连接时加入 available session commands；`onCustomCommand` 到达时再次校验控制器身份。
- 按钮状态由 `enabled`、`locked` 和 `Settings.canDrawOverlays()` 唯一决定：关闭→「开启桌面歌词」（字幕关图标）；开启未锁→「关闭桌面歌词」（字幕后图标）；锁定→「解锁桌面歌词」（小锁图标）；无授权→「桌面歌词设置」（齿轮图标）。应用内设置和执行动作后都会刷新。
- 服务同时监听设置流和 `SYSTEM_ALERT_WINDOW` AppOps；授权变化立即更新按钮。启用动作先清 `desktopLyricsLocked` 再打开，满足「显式关闭后重新打开从开启态进入」；关闭/解锁直接写设置仓库，由既有 `DesktopLyricsController` 处理窗口。
- 无授权时按钮动作不直接申请权限：媒体卡片自身的 session activity 指向应用设置（`MainActivity` 带 extra 的 `PendingIntent`，`AppNavHost` 收到请求后切到设置 Tab），按钮点击只给出提示。授权流程仍在设置页现有链路完成。
- `updateNotificationCommands` 更新通知可用命令时会覆盖 `onConnect` 的结果，已保留桌面歌词自定义命令，否则平台 `PlaybackState` 不会生成 custom action。

**走查记录（AVD API36）**

| 场景 | 结果 |
| --- | --- |
| 展开媒体卡片 | API36 通知栏媒体卡片进度条右侧显示小锁/字幕/齿轮按钮；PartB 卡片同时保留上一首、播放暂停、下一首和自定义锁按钮 |
| 关闭→开启→关闭 | 关闭态点击→`ENABLE`（设置 enabled=true、locked=false）；再点→`DISABLE`（enabled=false）；日志和 SharedPreferences 一致 |
| 锁定→解锁→关闭 | 初始 locked=true 显示小锁，点击→`UNLOCK`（locked=false，按钮变为关闭）；再点→`DISABLE`；随后再次 `ENABLE` 验证重新开启 |
| 授权撤销/恢复 | `appops set ... SYSTEM_ALERT_WINDOW deny` 后按钮变为齿轮、日志 `action=OPEN_SETTINGS permission=false`；恢复 allow 后回到 `DISABLE`，无崩溃 |
| 未授权引导 | 自定义按钮点击后记录 `OPEN_SETTINGS`；受 Android BAL 限制不能后台拉起设置页。点击媒体卡片本体由 session activity 打开 App 并切到设置 Tab，设置页提示「悬浮窗权限已失效，桌面歌词已关闭」 |
| 通知栏传输键 | `media_session dispatch pause/play/next/previous` 正常；PartB→PartC、PartC→PartB 曲目切换日志正常，自定义按钮不覆盖传输键 |
| 队列首尾 | PartB（队列中间）同时显示下一首和自定义锁；PartC（队列末尾）按既有逻辑隐藏下一首，自定义按钮仍保留 |
| 通知卡重连 | 反复收起/展开通知栏，媒体卡片和自定义按钮保持；`onPostConnect` 刷新到当前设置 |
| 退后台 | Home 后媒体卡片和桌面歌词显示路径正常；关闭歌词后窗口按既有条件隐藏 |
| 设置状态一致 | 卡片操作后偏好值与设置页开关一致；授权不足时设置页主动关闭歌词并给出提示 |

**证据**

- 截图：[锁定态媒体卡片（同时保留下一首）](screenshots/desktop_lyrics_cp7_media_card_lock.png)、[无授权齿轮](screenshots/desktop_lyrics_cp7_media_card_permission.png)、[媒体卡片引导到设置页](screenshots/desktop_lyrics_cp7_settings_guide.png)。
- Logcat：`media button action=...` 覆盖 UNLOCK/DISABLE/ENABLE/OPEN_SETTINGS；`dumpsys media_session` 的 custom actions 显示「解锁桌面歌词」及对应图标；传输命令日志见上表。
- 测试与构建：`./gradlew :app:testDebugUnitTest --rerun-tasks` **352 个测试，0 失败**（CP6 返工 345 + 7 个媒体按钮动作/控制器测试）；`./gradlew :app:assembleDebug` 成功；`git diff --check` 通过。

**已知限制 / 复审重点**

- 只在 AVD API36、扩展媒体卡片走查；Android 13/14、OEM SystemUI、真机和紧凑卡片未验证，系统对槽位/图标/文案的最终展示以设备为准。
- 无授权时从自定义按钮直接拉起设置页被 Android 后台启动限制拦截；当前实现靠媒体卡片本体的 session activity 进入设置页，按钮点击只提示。评审可决定是否接受该交互，或改为额外通知入口。
- 未验证蓝牙/Android Auto、播放服务进程重启后 SystemUI 控制器重连、通知权限关闭、多个媒体会话并存。
- 本轮为 CP7 代码/测试交付，未升版本、未做 release/R8、未更新 `dist`、未打 tag；按计划留 CP9。

#### CP7 审查结论（2026-12-05）

**需返工，暂缓 CP8。** 审查范围为 `d1c5499..07dfe03`。独立重跑全量单测，352 项通过。系统媒体卡片使用额外槽位并保留传输键，核心切换与撤权有交付的 API 36 模拟器证据，本轮未独立复跑设备交互。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P1 | **普通媒体卡片点击会劫持到设置页。** `PlaybackService.kt:318–322, 388–393` 一旦未授权就替换整张卡片的 session activity。对桌面歌词保持默认关闭的用户，点歌曲卡片也会跳设置。且 `MainActivity.kt:25–30, 51–54` 的进程级计数只增不消费，`AppNavHost.kt:435–439` 在重建时会重放。 | 保留既有媒体卡片主体点击。仅在用户明确点击歌词入口时引导去设置，允许文字提示并由用户自行打开设置。若保留一次性跳转，用可消费的请求防止重建后重复跳转。 |
| P2 | **从设置关闭再开启会恢复旧锁。** `PlaybackService.kt:370–375` 只在媒体卡片开启时清锁，`SettingsScreen.kt:170, 301–302` 的开启只写开关。已锁定的用户从设置关闭再开启，媒体卡片会直接回到锁定态，违反约定。 | 设置和媒体卡片共用一次状态转换。验收设置内关闭再开，以及混用两个入口关闭和开启，全部回到开启未锁定。撤权、锁屏等临时隐藏路径另行核对。 |
| P2 | **API 24–25 会出现无效歌词按钮。** `PlaybackService.kt:182–188, 289–327` 注册命令及按钮时没有 API 26 门槛，`SettingsScreen.kt:292` 与悬浮控制器在该版本已隐藏或停用功能。 | 将能力门槛应用到按钮发布及命令处理。低版本保持原有媒体卡片，没有无法开启的歌词动作。代码/测试覆盖 API 25 与 26 边界。 |

提交范围的 `git diff --check` 另报 `DesktopLyricsMediaButtonTest.kt:76` 文件末尾空行，随返工清理。返工保持现有按钮槽位和传输命令，实测原媒体卡片主体、歌词自定义动作及跨入口三态。

#### CP7 返工证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `07dfe03`（CP7 首次交付 + 审查结论）→ `9493d22`（P1/P2/API 门槛返工）→ 本文件所在 docs 提交 |
| 改动路径 | `PlaybackService.kt`、`SettingsRepositoryImpl.kt`、`Repositories.kt`、`DesktopLyricsMediaButton.kt`、`DesktopLyricsMediaButtonTest.kt`；撤销 `MainActivity.kt`/`AppNavHost.kt` 的跳转请求；新增 2 张截图 |
| 未改动 | 媒体卡片槽位、传输命令、桌面歌词窗口与归档/备份格式；未升版本、不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（Android 16 / API 36）；API 25 无设备，仅代码/测试边界；仍未使用真机 |
| 验证方式 | `assembleDebug`、模拟器卡片主体/设置开关走查、`git diff --check`；**按用户要求本轮不跑单测，留给审查执行** |
| 未测项 | 真机、Android 13/14/OEM、API 24–25 设备、Toast 在通知栏上的可见性、完整单测（交审查） |

**P1：恢复普通媒体卡片行为**

- 删除未授权时替换整张媒体卡片 `session activity` 的逻辑，媒体卡片主体恢复默认行为（仅打开 App，不跳设置）。
- 删除 `MainActivity.kt`/`AppNavHost.kt` 的进程级设置跳转计数和 extra；不再有一次只增不消费的请求，也不会在重建时重放。
- 未授权时只有自定义歌词按钮记录 `OPEN_SETTINGS` 并给出文字提示（Toast），用户自行打开应用设置；控件本身不后台拉起设置页（Android BAL 限制）。
- 实测（API36）：拒绝悬浮窗权限后点媒体卡片本体，App 回到音乐库 Tab，未出现设置页跳转，也没有 `tab switch → SETTINGS` 日志；截图见证据。
- 自定义按钮、槽位和传输命令保持不变。

**P2：设置与媒体卡片共用一次状态转换**

- `SettingsRepository.setDesktopLyricsEnabled(true)` 现在原子地写入 `desktopLyricsEnabled=true, desktopLyricsLocked=false`；接口 KDoc 明确重新开启即清除锁定。
- 设置页关闭/重新打开、媒体卡片开启都调用同一仓库方法；媒体卡片不再额外分两步 `setLocked(false)` + `setEnabled(true)`。
- 实测（API36）：设置页先关闭桌面歌词（enabled=false、locked=true），再打开，SharedPreferences 变为 `enabled=true, locked=false`，设置页锁定开关显示关闭；截图见证据。

**API 26 门槛（审查中的第二项 P2）**

- 新增 `desktopLyricsMediaSupported(sdkInt)`，媒体命令注册、可用会话命令、媒体按钮刷新和 `onCustomCommand` 处理全部加上 API 26 门槛；API 24–25 不发布歌词按钮，媒体卡片保持原有传输键。
- 新增 API 25/26/36 边界测试；本轮未运行，交审查执行。
- 同时清理 `DesktopLyricsMediaButtonTest.kt` 文件末尾空行（`git diff --check` 通过）。

**证据**

- 截图：[未授权点卡片主体回到音乐库，不跳设置](screenshots/desktop_lyrics_cp7_card_body_normal.png)、[设置页关闭再开启后锁定关闭](screenshots/desktop_lyrics_cp7_settings_reenabled.png)。
- 日志：设置关闭/开启 `desktop lyrics enabled=false/true`；重新开启后 SharedPreferences `desktop_lyrics_locked=false`。
- 构建：`./gradlew :app:assembleDebug` 成功；`git diff --check` 通过；本轮未执行单测，由审查运行 352+ 项全量测试。

**未测项 / 复审重点**

- API 24–25 只有代码和 JVM 边界测试，未在设备验证；API 36 无权限时自定义按钮的 Toast 可能被通知栏遮住，当前只保留提示语义。
- 未在 CP7 返工后重新跑完整通知栏三态序列的每一条（原交付证据仍保留）；建议复审重点：点卡片主体、设置内关闭再开、无权限按钮提示、API 25 无按钮。
- 未升版本、未做 release/R8、未更新 `dist`、未打 tag；按计划留 CP9。

#### CP7 复审结论（2026-12-05）

**通过，可以进入 CP8。** 复审范围为 `07dfe03..012610d`。由审查方运行 `./gradlew --offline :app:testDebugUnitTest --rerun`，353 项通过，无失败或跳过。`git diff --check` 通过。

媒体卡片主体恢复原有打开 App 的行为。未授权的歌词按钮只提示到设置授权，已移除会重放的导航请求。设置和媒体卡片都由仓库一次写入开启和未锁定状态。API 26 门槛覆盖命令注册、发布和执行，边界单测通过。普通卡片点击和重新开启的实际效果采用交付中的 API 36 模拟器证据，本轮复审未独立复跑交互。Toast 在通知栏的可见性、旧版本和 OEM 媒体卡片留待 CP9 设备验收。

## CP8 · 悬浮歌词点击锁定与解锁

复用现有窗口控制器、位置持久化和设置。开启态轻点展开操作，拖动超过触摸阈值后才进入拖动，松手后保存位置。锁定态正文沿用 `FLAG_NOT_TOUCHABLE` 与系统透明度阈值。独立的小锁触控区域贴在正文旁，范围和位置可单独测量，避免覆盖正文或形成整块隐形点击区。如采用第二个小窗口，服务统一持有并清理两个窗口，确保触控区域无重叠、无重复实例。两个入口都只解除锁定并保留开启。窗口按钮有可操作的无障碍标签，文字行更新和尺寸变化时小锁随位置更新。

验收以一段录屏覆盖轻点展开、拖动、点锁、点击歌词正文下方应用、点击小锁解锁、从设置解锁。补测小锁贴边可点、横竖屏、大字号、撤权、锁屏、回应用、清理服务和进程重启。Android 12+ 在实际下方应用验证正文穿透，仅小锁命中区域接收解锁操作。 [Android 悬浮窗触摸规则](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE)

#### CP8 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `881848b`（CP7 复审通过）→ `b789cda`（CP8 代码/测试）→ 本文件所在 docs 提交 |
| 改动路径 | `DesktopLyricsController.kt`、`DesktopLyricsPosition.kt`、`DesktopLyricsWindowView.kt`；新增 `DesktopLyricsLockPointTest.kt`、3 张截图 |
| 未改动 | 设置/媒体卡片入口、显示条件、位置持久化格式、归档/备份格式；未升版本、不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（Android 16 / API 36，1080×1920）；未使用真机 |
| 验证方式 | `assembleDebug`、`compileDebugUnitTestKotlin`、API36 模拟器走查、`dumpsys window`、SharedPreferences、Logcat、`git diff --check`；按新约定不执行单测，留审查方 |
| 未测项 | 真机、点击穿透下方应用、横屏、系统大字号重新走查、锁屏/撤权/进程重启、完整录屏、review 单测 |

**实现**

- 主歌词窗口新增操作区：开启态轻点歌词切换「关闭」「锁定」两个按钮，带 contentDescription；拖动超过 `ViewConfiguration.scaledTouchSlop` 才开始移动，松手按既有归一化位置持久化。轻点不会误触发拖动，拖动也不会误展开操作区。
- 锁定态主窗口继续使用 `FLAG_NOT_TOUCHABLE` 和系统遮挡透明度阈值，正文触摸穿透；新增独立 44dp 小锁窗口（`ImageView` + 无障碍「解锁桌面歌词」），完全由 `DesktopLyricsController` 持有、定位和清理，避免整块透明点击区覆盖正文。
- 小锁优先贴在歌词右侧，其次左侧、下方、上方；空间不足时夹在安全区域内。主窗口内容/字号/位置变化时小锁随主窗口重新定位；小锁点击只清除锁定、保留开启，设置页解锁路径不变。
- 「关闭」操作只把 `desktopLyricsEnabled` 置为 false，立即隐藏主窗口和小锁；媒体卡片与设置页的开关/锁定入口保持原契约。操作区显示时也可以关闭。
- 新增 `desktopLyricsLockPoint` 纯函数和右/左/下/贴边夹紧测试。

**走查记录（AVD API36）**

| 场景 | 结果 |
| --- | --- |
| 锁定态显示 | 主歌词 alpha=0.799；小锁独立窗口 frame `[749,1049][865,1165]` 位于歌词右侧 |
| 点小锁解锁 | 点击小锁中心后 `locked=false`，小锁窗口移除，主歌词恢复可触摸、alpha=1.0 |
| 轻点展开 | 点击歌词后操作区出现「关闭」「锁定」，窗口 frame 扩为 `[322,955][758,1227]` |
| 操作区锁定 | 点「锁定」后 `locked=true`，操作区收起，小锁窗口重新出现在正文右侧 |
| 拖动 | 超过阈值后 frame 从 `[377,1049][702,1227]` 移到 `[63,462][293,583]`；SharedPreferences 写入 `x=0.0741`、`y=0.2385`，没有误展开操作区 |
| 操作区关闭 | 点「关闭」后 `enabled=false`，日志 `overlay close action`，主窗口和小锁立即隐藏 |
| 小锁定位 | 纯函数测试覆盖右侧、左侧、下方和安全区夹紧；主窗口换行/字号变化由 layout 监听重新定位 |

**证据**

- 截图：[锁定态主歌词 + 独立小锁](screenshots/desktop_lyrics_cp8_locked.png)、[轻点展开关闭/锁定操作区](screenshots/desktop_lyrics_cp8_actions.png)、[操作区锁定后小锁重新出现](screenshots/desktop_lyrics_cp8_locked_button.png)。
- Logcat：`lock window show/hide`、`lock button click → unlock`、`actions expanded=true`、`drag start/end`、`overlay lock/close action`。
- 构建：`./gradlew :app:assembleDebug` 成功；`:app:compileDebugUnitTestKotlin` 成功；`git diff --check` 通过。按新约定未执行单测；新增 5 个小锁定位测试待审查方运行。

**已知限制 / 复审重点**

- 未录屏；未现场复测 Android 12+ 正文点击穿透下方应用（沿用 CP4 机制，锁定态仅新增小锁窗口）。
- 未复测横屏/系统大字号下的操作区和小锁贴边；小锁位置已有纯函数测试，但设备边缘仍建议复审。
- 未覆盖锁屏、撤权、清理服务、进程重启后的双窗口清理；窗口移除路径已统一调用 `removeLockWindow`。
- 真机、OEM、完整辅助功能（TalkBack 实际焦点）留 CP9。
- 本轮未升版本、未做 release/R8、未更新 `dist`、未打 tag。

#### CP8 审查结论（2026-12-05）

**需返工，暂缓 CP9。** 复核范围为 `881848b..a85349f`。审查方独立运行全量单测，358 项全部通过。`git diff --check` 通过。本轮设备交互采用交付记录。

- **P2 · 小锁会覆盖本应穿透的歌词正文。** `DesktopLyricsPosition.kt` 在四侧候选都放不下时回退到主窗口左上，而独立小锁窗口会接收该区域的点击。现有紧凑尺寸测试只断言小锁在屏内。先沿垂直于候选方向的轴夹紧，让贴边时仍可使用剩余空间。确实放不下时保留媒体卡片和设置解锁入口。验收小锁矩形与正文区域无交集，并在横屏和大字号时实点正文下方应用。
- **P2 · 初次添加小锁前没有有效锚点。** `DesktopLyricsController.kt` 在主窗口首次布局前调用 `ensureLockWindow()`，小锁先以默认坐标添加，之后才定位；小锁触控尺寸为 44dp，低于项目的 48dp 约定。按已测量的主窗口计算首帧位置再添加小锁，触控至少 48dp，复验首次出现及贴边解锁。
- 当前截图证明小锁可出现并切换状态。请补同一轮录屏或日志，实际点击锁定正文下方的应用、从小锁和设置分别解锁，并核对撤权或服务终止后两个窗口均消失。CP4 的单窗口穿透证据无法覆盖新增窗口的触控区域。

#### CP8 返工证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `a85349f`（CP8 首次交付 + 审查结论）→ `5eed743`（小锁不重叠、首帧锚点、48dp 返工）→ 本文件所在 docs 提交 |
| 改动路径 | `DesktopLyricsController.kt`、`DesktopLyricsPosition.kt`、`DesktopLyricsLockPointTest.kt`；新增 2 张截图 |
| 未改动 | 操作区、设置/媒体卡片入口、显示条件与持久化格式；未升版本、不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（Android 16 / API 36）；未使用真机 |
| 验证方式 | `assembleDebug`、`compileDebugUnitTestKotlin`、API36 锁定/穿透/撤权/停止走查、`dumpsys window`、Logcat、`git diff --check`；单测交审查方 |
| 未测项 | 真机、横屏/大字号复测、完整录屏、TalkBack 实际焦点、审查单测 |

**修复**

- **小锁与正文不重叠**：锁定位置计算不再回退到主窗口区域。右侧/左侧候选保留横向位置、上下夹紧；下方/上方候选保留纵向位置、左右夹紧；四个方向都放不下时返回 null，控制器隐藏小锁，用户改用媒体卡片或设置解锁。新增“矩形不相交”“贴边垂直夹紧”“空间不足隐藏”测试。
- **首次锚点**：`ensureLockWindow` 必须等主窗口 `isLaidOut` 且宽高有效后才创建小锁；创建前按已测量的主窗口计算 x/y，直接以正确位置 `addView`，不再先出现在 (0,0) 再移动。
- **触控尺寸**：小锁由 44dp 改为项目约定的 **48dp**；主窗口布局变化后重新计算小锁位置，空间不足时立即隐藏。
- 操作区、拖动阈值、关闭/锁定入口与设置/媒体卡片解锁路径未改。

**走查记录（AVD API36）**

| 场景 | 结果 |
| --- | --- |
| 首次锁定锚点 | 主窗口 `490,1307 436x272`；小锁日志显示 `x=947 y=1307`，请求尺寸 `126x126`（48dp），无 (0,0) 首帧 |
| 不覆盖正文 | 主窗口 frame `[490,1424][926,1633]`；小锁 frame `[933,1451][1059,1577]`，水平在正文右侧，无交集 |
| 正文穿透 | 锁定态把歌词拖到 Chrome 图标上方，点击歌词正文中心 (740,1540)，前台变为 `com.android.chrome/...FirstRunActivity`，证明点击穿透到下方应用 |
| 撤权清理 | 锁定态 `appops set ... SYSTEM_ALERT_WINDOW deny`，`dumpsys window` 中两个窗口从有到 0；日志 `permission changed granted=false`、`lock window hide`、`window hide` |
| 服务终止清理 | `am force-stop` 后再次查询两个窗口均为 0 |
| 小锁解锁/设置解锁 | 小锁点击只写 `locked=false`，窗口仍 enabled；设置页锁定开关仍走同一设置仓库 |

**证据**

- 截图：[首帧小锁位于正文右侧、不重叠](screenshots/desktop_lyrics_cp8_lock_anchor.png)、[拖动后操作区/边缘位置](screenshots/desktop_lyrics_cp8_actions_edge.png)。
- Logcat：`lock window show at x=947 y=1307 main=490,1307 436x272`、`permission changed granted=false`、`lock window hide`、`window hide`；点击后前台 `com.android.chrome/...FirstRunActivity`。
- 构建：`./gradlew :app:assembleDebug` 成功；`:app:compileDebugUnitTestKotlin` 成功；`git diff --check` 通过。按新约定未执行单测；CP8 新增/调整的锁定位测试交审查方。

**已知限制 / 复审重点**

- 未录屏；未复测横屏、大字号、锁屏和 TalkBack 实际焦点；小锁不重叠已有纯函数测试，设备边缘建议复审。
- 未在真机验证撤权/服务终止路径；API36 已确认两个窗口都会清理。
- 本轮未升版本、未做 release/R8、未更新 `dist`、未打 tag。

#### CP8 复审结论（2026-12-05）

**仍需小范围返工，暂缓 CP9。** 复核范围为 `a85349f..99aaa03`。审查方重跑全量单测，359 项通过，无失败或跳过。`git diff --check` 通过。48dp 触控区、默认场景正文穿透及两个窗口的撤权清理已有源码与模拟器交付证据。

- **P2 · 首次布局后仍可能没有小锁。** `DesktopLyricsController.kt:466–479, 560–572` 在布局监听内调用 `ensureLockWindow()`，但 Android 的 `View.layout()` 在监听返回后才设置 `isLaidOut`。首次调用因此会提前返回。现有下一帧回调只定位已存在窗口。固定宽高并贴在原点时，后续可能没有布局变化来补建小锁。验收上次位置在左上角、当前歌词行保持不变时，直接打开已锁定窗口也能看到小锁，随后撤权不会补建已移除窗口。
- **P2 · 极小可用区域的候选未完整检查。** `DesktopLyricsPosition.kt` 定义了双轴检查 `inside()`，实际每个候选只检查一轴，另一轴夹紧后直接返回。可用高度小于 48dp 时，左右候选还能返回超出区域的坐标。返回前验证整个矩形，无合法位置时继续走媒体卡片和设置解锁。补测可用宽度或高度小于按钮尺寸。

本轮核对交付日志及本机 Android SDK 中的 View 布局顺序，未独立复跑设备交互。

#### CP8 二次返工证据（2026-12-05，待复审）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `99aaa03`（CP8 第一次返工 + 复审结论）→ `695b89a`（首次布局补建、极小区域校验）→ 本文件所在 docs 提交 |
| 改动路径 | `DesktopLyricsController.kt`、`DesktopLyricsPosition.kt`、`DesktopLyricsLockPointTest.kt`；新增 1 张截图 |
| 未改动 | 操作区、48dp 触控面、穿透/撤权/服务终止路径；未升版本、不产出 APK/ZIP（CP9） |
| 设备 | AVD `biliaudio_api36`（Android 16 / API 36）；未使用真机 |
| 验证方式 | `assembleDebug`、`compileDebugUnitTestKotlin`、API36 首次锁定复验、`git diff --check`；单测交审查方 |
| 未测项 | 真机、横屏/大字号、完整录屏、审查单测 |

**修复**

- 首次布局回调里不再依赖 `isLaidOut`（该标记在 layout 监听返回后才置位）；改用实际 `width/height` 判断锚点是否可用，并在布局监听和 `view.post` 路径都补一次 `ensureLockWindow()`。锁定后首次显示无需等下一次歌词变化或布局变化。
- 小锁候选位置在返回前用 `inside()` 同时校验宽、高；左右候选夹紧后若整块矩形仍越界则继续尝试下方/上方，全部失败返回 null，由媒体卡片/设置解锁，不再发出越界坐标。
- 测试补充：可用宽度或高度小于 48dp 时返回 null；保留“不重叠 / 贴边夹紧 / 空间不足隐藏”用例。

**走查记录（AVD API36）**

| 场景 | 结果 |
| --- | --- |
| 首次锁定（默认底部位置） | 主窗口 `377,986 325x178`；小锁日志直接为 `x=723 y=986`，frame `[723,1049][849,1175]`，尺寸 `126x126`（48dp），无 `(0,0)` 首帧、无需后续布局变化补建 |
| 小锁与正文 | 小锁位于正文右侧，矩形与主窗口无交集 |
| 极小区域 | 纯函数新增“宽或高小于小锁尺寸返回 null”，不再回退到正文/越界坐标 |
| 已交付路径 | 正文穿透（Chrome 前台）、撤权后两个窗口计数为 0、`am force-stop` 后计数为 0，沿用上一轮 API36 证据 |

**证据**

- 截图：[首次锁定直接出现在正文右侧](screenshots/desktop_lyrics_cp8_lock_anchor2.png)。
- Logcat：`lock window show at x=723 y=986 main=377,986 325x178`。
- 构建：`./gradlew :app:assembleDebug` 成功；`:app:compileDebugUnitTestKotlin` 成功；`git diff --check` 通过。未执行单测，新增边界测试交审查方。

**未测项 / 复审重点**

- 仍需复审方跑全量单测（上一轮 359 项 + 本次新增）；
- 真机、横屏/大字号的最左上角锁定首帧建议复审；未录屏。
- 本轮未升版本、未做 release/R8、未更新 `dist`、未打 tag。

#### CP8 第二次复审（2026-12-05）

**通过，可以进入 CP9。** 复核范围为 `99aaa03..9b11ed2`，审查方重跑全量单测，360 项通过，无失败或跳过。`git diff --check` 通过。

主窗口首次布局回调可直接使用实际宽高创建小锁，不再等待下一次布局。小锁各候选在返回前检查整个矩形，空间不足时保留媒体卡片和设置解锁入口。新增用例覆盖宽高同时不足，单独窄宽和低高度两个边界由本轮源码核对，可在 CP9 补测试用例。默认位置首次显示、正文穿透和撤权清理采用交付中的模拟器证据。本轮未独立复跑交互，贴左上、横屏、大字号和真机留到 CP9。

## CP9 · 回归与发版

把三个入口放进同一轮操作验证。设置开启后退后台看双语，悬浮栏锁定后从媒体卡片解锁，再从媒体卡片关闭，重新开启后回设置检查状态。至少用 API 36 模拟器和可接入的目标真机验收媒体按钮。设备不可用时记录缺口和对应发布判断。复核 v0.97.0 已有的显示与清理条件、播放通知、原歌词页与本地歌词导入。沿用 Room、原始歌词持久化与归档/备份格式。更新歌词专题和版本记录，构建 Release，由审查方执行全量单测，核验版本、签名、提交、annotated tag 与 `dist` 的 APK、源码 ZIP。

#### CP9 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `9b11ed2`（CP8 复审通过）→ 本文件所在的 v0.98.0 发版提交 → annotated tag `v0.98.0` |
| 版本 | `versionCode=143`，`versionName=0.98.0`；包名 `com.wonderlandkid.biliaudio` |
| 改动路径 | `app/build.gradle.kts`；`docs/CHANGELOG.md`、`docs/PROJECT_STATUS.md`、`docs/LYRICS.md`、`AGENTS.md`、本计划；新增 2 个锁定位边界测试 |
| 设备 | API 36 AVD `biliaudio_api36`（Android 16，1080×1920）；未连接真机 |
| 验证方式 | `assembleRelease`（R8 + lintVitalRelease）、release 安装/启动、API36 三入口回归、`aapt`/`apksigner`、`git diff --check`；单测交审查方 |
| 未测项 | 真机、OEM、API 26–29、横屏/大字号、通知栏 OEM 媒体卡片、TalkBack、完整录屏；362 项单测由审查方执行 |

**回归结果（AVD API36，release 0.98.0）**

| 场景 | 结果 |
| --- | --- |
| 设置开启 → 退后台 | 设置中开启桌面歌词后回到桌面，窗口显示当前曲双语当前行（PartB `Sing along`/`一起唱` 等 CP6/CP7 既有证据） |
| 悬浮栏锁定 → 媒体卡片解锁 | 锁定态小锁独立窗口显示；通知媒体卡片点击 `UNLOCK`，SharedPreferences `locked=false`，小锁窗口移除、主歌词恢复可触摸 |
| 媒体卡片关闭 | 再点媒体卡片动作 `DISABLE`，`enabled=false`，主歌词和小锁窗口均隐藏 |
| 设置重新开启 | 设置页开关重新打开后 `enabled=true, locked=false`，回桌面重新显示桌面歌词窗口；未恢复旧锁 |
| 传输键 | 媒体卡片上一首/播放暂停/下一首与自定义歌词按钮并存，CP7 传输入口未改；本轮复用 CP7 证据 |
| 原歌词页/本地导入 | 复用 CP6 已验收的双语、来源切换、偏移、原播放页对照；Room/原文/归档/备份格式未改动 |
| 权限/服务清理 | 撤权、`force-stop` 后主歌词和小锁窗口均消失（CP8 二次返工 API36 证据） |
| 真机 | 不可用，按计划记录缺口；发布判断为以 API36 模拟器交付、真机验收留待后续设备 |

**产物**

- Release APK：`3.5MB`，SHA-256 `8a12336e7e7a566766ddedd3928dacf88186962acb511c1fb924acb71837367f`；`aapt` 确认 versionCode 143/versionName 0.98.0；`apksigner` v2 验签通过，证书 SHA-256 `cece2d5117740ee27a0b34eac5ae0ec38b44141448fb63021cce8cc04430f6b8`（沿用既有 Android Debug 签名）。
- 交付：`dist/biliaudio-v0.98.0-release.apk`、`dist/biliaudio-v0.98.0-source.zip`（源码 ZIP 由 `v0.98.0` tag 生成；文件 SHA-256 见交付回复）。
- 安装：release 覆盖安装到 AVD 成功，版本 143/0.98.0，启动无崩溃。

**构建**

- `./gradlew :app:assembleRelease` 成功，包含 `lintVitalRelease`。
- 按新约定开发阶段不执行单测；上一次审查基线为 360 项通过，本轮新增 2 个锁定位边界测试与既有用例交审查方运行（预期 362 项）。
- `git diff --check` 通过。

**文档**

- 更新 [CHANGELOG.md](CHANGELOG.md) v0.98.0、[PROJECT_STATUS.md](PROJECT_STATUS.md)、[LYRICS.md](LYRICS.md) §9、[AGENTS.md](../AGENTS.md) 版本与测试数。
- 本计划追加 CP9 证据；CP6–CP8 的已知限制统一保留在 CP9 真机验收范围。

**已知限制 / 复审重点**

- 仅 API36 模拟器，未接真机；OEM/物理挖孔/PIN 锁屏、API 26–29、横屏/大字号、通知栏 OEM 媒体卡片和 TalkBack 未覆盖。
- 未录屏；部分交互沿用 CP6–CP8 的模拟器证据，未在 release 包上逐项重放。
- 362 项单测尚未执行，需审查方在 release 提交上运行并记录数量/结果。

#### CP9 审查结论（2026-12-05）

**发版审查通过，真机兼容性待验。** 审查方在 v0.98.0 提交上独立重跑 `./gradlew --offline :app:testDebugUnitTest --rerun`，362 项全部通过。`git diff --check` 通过。

- 附注标签 `v0.98.0` 指向 `8c988ad`。APK 包名、版本号 143/0.98.0、签名及 SHA-256 均与交付记录一致，并与已有 Release 构建产物逐字节一致。本轮采用交付的 R8 与 lintVital 构建结果。APK 中的 Git 元数据记录构建时的父提交 `9b11ed2`，APK 实际版本与发版提交一致。
- 源码 ZIP 完整性通过，和从标签按相同前缀重新生成的归档 SHA-256 一致。
- 独立读回 API 36 模拟器内安装的 Release 版本。现有日志记录了双语锁定窗口显示、从媒体卡片解锁和关闭、重新显示未锁定窗口。ADB 仅发现模拟器。旧系统、OEM 媒体卡片、横屏大字号及 TalkBack 仍属未验证范围。
