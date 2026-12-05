# Android 桌面歌词实施与审查计划

基线 v0.96.1。目标是播放时回到桌面或切到其他应用，也能看到与播放页同步的当前歌词。首版默认关闭，仅做逐行显示。暂停时保留当前行，停止播放、锁屏或回到应用时隐藏。无时间轴或找不到歌词时隐藏窗口。位置可拖动，锁定后触摸穿透，可从设置解锁。以上为首版产品取舍，CP1 审查时确认。

## 交接方式

CP1 至 CP4 已通过审查。CP5 产物核验通过，真机验收待补。DeepSeek 每轮只完成一个检查点，然后停下。交接时在本文件对应小节追加起止提交、改动路径、验证命令和结果、未测项；涉及窗口的步骤附设备型号、Android 版本及录屏。唤醒审查时可直接说“按 docs/DESKTOP_LYRICS_PLAN.md 审查 CP2”。审查者对照上次通过的提交检查差异，记录通过或需返工、具体位置和复验结果；通过后再进入下一轮。所有步骤均保留现有数据层结构、归档与备份契约。

### CP1 · 确认状态和所有权

只做设计核对。沿 LyricsViewModel.kt、LyricsParser.kt、PlaybackContracts.kt、PlaybackService.kt 和 AppContainer.kt 标出歌词来源、偏移、曲内时钟、服务销毁及订阅入口。交付一张显示条件表，覆盖开关、悬浮窗授权、前后台、锁屏、播放状态和歌词可用性。核对最低支持系统和目标 SDK。验收看每种退出路径是否都有明确的窗口清理者。

#### CP1 交付证据（2026-12-05）

> 结论先行：歌词来源、偏移、曲内时钟这三样现有链路都能提供，但还有三个直接决定 CP2/CP3 写法的缺口：①歌词状态只活在 Activity 作用域的 `LyricsViewModel` 里；②没有应用级前后台状态；③`PlaybackState` 没有「停止/播完」标志，只有 `isPlaying=false`。首版显示条件表见 §2（6 个维度），退出路径的窗口清理者见 §3，SDK 核对见 §4，需审查者拍板的点见 §5。

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | 08f7625（基线）→ 本文件所在的 `docs(lyrics)` 提交；CP1 只有本文件改动，无源码/版本/发版变化 |
| 改动路径 | `docs/DESKTOP_LYRICS_PLAN.md`（本小节）；无源码、资源、Manifest、构建改动 |
| 基线版本 | v0.96.1 / versionCode 141（`app/build.gradle.kts:20-21`） |
| 验证方式 | 只读核对源码与文档（grep/read，关键行号见 §1）；未运行 `assembleDebug`/`compileDebugKotlin`，因为 CP1 无代码改动 |
| 未测项 | 悬浮窗授权、锁屏、前后台、拖动/穿透等全部窗口行为（CP3/CP4）；真机回归与发版（CP5） |

本轮只读核对命令（结果即下文行号）：

```bash
git rev-parse --short HEAD                     # 08f7625
grep -n "minSdk\|targetSdk\|compileSdk" app/build.gradle.kts        # 24 / 37 / 37
grep -rn "SYSTEM_ALERT_WINDOW" app/src/main                          # 无命中：尚未立项窗口
grep -rn "KeyguardManager\|ACTION_SCREEN_OFF\|ProcessLifecycle" app/src/main  # 无命中
grep -n "onDestroy\|onTaskRemoved" app/src/main/java/com/wonderlandkid/biliaudio/player/PlaybackService.kt
git status --short                             # 仅 docs/DESKTOP_LYRICS_PLAN.md
```

未运行的命令：`./gradlew :app:compileDebugKotlin` / `:app:assembleRelease`（CP1 无代码改动，按计划在 CP5 统一执行）。

**1. 代码事实标定**（行号基于 08f7625 工作区）

**1.1 歌词来源**

- 读取顺序：先读本机快照（Room `lyrics` 表，按 `Track.uid`；空 uid 回退 `album:<id>`），有快照且非「优先在线」时直接展示；否则在线搜索并自动匹配；用户手动选择/本地导入会覆盖，自动匹配不会覆盖手动结果（`LyricsViewModel.kt:185-260`、`661-662`）。
- 在线来源：`searchOnline`（多来源候选择优）+ `searchLrclib`（按专辑/现场版补查），按标题、时长、专辑置信度筛选；候选只在本进程会话 `LruCache(8)` 里，不落库（`LyricsViewModel.kt:339-388`、`435-496`）。
- 本机导入：`OpenDocument` 选择 `content://`，读原文后按 `LOCAL_FILE` 保存（`LyricsViewModel.kt:546-562`）。
- 每曲「优先在线」偏好存在设备本地 `SharedPreferences("lyrics_source")`，按 uid 存布尔值（`LyricsViewModel.kt:101`、`588-599`）。
- 关闭/恢复：`suppressed` 标记保留快照与偏移；恢复时保留本地原文（`LyricsViewModel.kt:564-586`、`602-616`；契约见 `data/repository/LyricsRepository.kt:21-71`）。
- 解析：`LyricsParser.parse` 统一识别 AMLL-TTML / YRC / LRC / 纯文本；纯文本 `isSynced=false`，逐行 `time=0`（`data/lyrics/LyricsParser.kt:41-78`、`100-132`）。
- 结论：数据层已满足桌面歌词，不需要改 Room、归档或备份；需要的是把「读哪份、偏移多少、能否显示」这门逻辑从页面 VM 里提到进程级（CP2）。

**1.2 偏移**

- 存储：`StoredLyrics.delayMs`（Room），正数 = 歌词提前显示（`data/model/Lyrics.kt:44-53`）。
- 调整：`adjustOffset`/`resetOffset` 夹在 ±30s，先更新 UI 再异步 `updateDelay` 持久化（`LyricsViewModel.kt:499-522`、`655-656`）。
- 应用：显示时钟是 `effectiveTime = positionMs + delayMs`，再夹到 `[0, trackDurationMs]`（`NowPlayingLyricsPane.kt:566-576`）。
- 点行跳转：`seekToTrackPosition((lineTimeMs - delayMs).coerceIn(0, duration))`（`LyricsViewModel.kt:525-533`）。
- 结论：桌面歌词必须复用「位置 + 偏移」的同一公式，不能只读 `positionMs`；切歌、切来源、调偏移、跳播后都要重新定位（CP2 验收项）。

**1.3 曲内时钟**

- 引擎每 `PROGRESS_TICK_MS = 250ms` 在播放中调用 `publishProgress`，把 `player.currentPosition` 夹到当前曲时长后写入 `PlaybackState.positionMs`（`PlaybackEngine.kt:75`、`964-981`、`1021-1033`）。
- `PlaybackState` 同时提供 `trackDurationMs` 和专辑绝对进度 `albumPositionMs = track.startMs + positionMs`；桌面歌词用曲内进度，不用专辑进度（`player/PlaybackContracts.kt:57-83`）。
- 页面为了逐字高亮，在两次 250ms tick 之间用 `elapsedRealtime()` 线性插值，并且只在 `isPlaying` 时插值；暂停时直接返回状态里的 `positionMs`（`NowPlayingLyricsPane.kt:551-577`）。
- 当前行：歌词按 `time` 排序后用二分查找取「最后一个 time ≤ 目标时间」的行；首行之前返回 `Int.MAX_VALUE`（`data/model/LyricItem.kt:113-150`；调用点 `NowPlayingLyricsPane.kt:399`、`413-415`）。
- 结论：桌面歌词的共享时钟最低要求是 `PlaybackState.positionMs + delayMs`；插值属于显示平滑，可在 CP2 由共享读取层提供，也可在窗口侧复用同一公式，但两端必须用同一组输入验收。

**1.4 服务销毁**

- 服务只在开始播放/需要后台播放时由引擎拉起（`PlaybackEngine.kt:1074-1086`、`PlaybackService.kt:48-52`）。
- 从最近任务划掉：正在播放则保留服务，否则 `stopSelf()`（`PlaybackService.kt:171-183`）。
- `onDestroy` 依次移除播放器监听、`pauseImmediately()`、移除并释放 MediaSession、清空引用（`PlaybackService.kt:185-197`；`pauseImmediately` 见 `PlaybackEngine.kt:465-468`）。
- 现状没有任何「歌词/窗口」回调；服务销毁后 `PlaybackState.currentTrack` 仍在，只是 `isPlaying=false`。
- 结论：`PlaybackService.onDestroy` 是当前唯一可靠的「播放会话结束」兜底点，CP3 的窗口清理必须挂在这里；Activity 是否存活不能作为停止依据。

**1.5 订阅入口与生命周期**

- 播放页歌词 VM 由 `NowPlayingLyricsPane` 里的 `appViewModel { LyricsViewModel(...) }` 创建（`NowPlayingLyricsPane.kt:99-107`）。`appViewModel` 用的是 `viewModel()`，owner 是默认 `LocalViewModelStoreOwner`（`ui/AppCompositionLocals.kt:48-57`）。
- `PlayerSurfaceLayer` 位于 NavHost 之外（`ui/navigation/AppNavHost.kt:765`），因此歌词 VM 的实际作用域是 **Activity**：歌词页第一次组合后，VM 一直活到 Activity 销毁；Activity 退出（根 Tab 两次返回退出应用）后服务仍可继续播放，但 VM 已被清掉。
- 歌词页是懒组合的：只有播放页展开到歌词页且展开进度 ≥45% 时才组合 `NowPlayingLyricsPane`（`ui/player/NowPlayingScreen.kt:370-414`）。**从未滑到过歌词页就后台播放时，歌词根本不会开始加载。**
- VM 内部订阅两个入口：播放状态映射成 `TrackKey` 后切歌加载（`LyricsViewModel.kt:126-143`）；`lyricsRepository.localLyricsUpdates` 用于本地歌词导入/删除后重载（`LyricsViewModel.kt:120-125`、`data/repository/LyricsRepository.kt:22-23`）。
- 对外状态两路：`uiState`（歌词/来源/偏移/错误，不随进度 tick）和 `playback`（`LyricsPlaybackState`：`isPlaying/positionMs/trackDurationMs`，见 `LyricsViewModel.kt:88-99`、`642-649`）。
- 进程级依赖都已在 `AppContainer`：`lyricsRepository`（`di/AppContainer.kt:94-98`）与 `playbackController`（`di/AppContainer.kt:131-145`）。
- 结论：桌面歌词不能复用页面 VM，也不能依赖「用户打开过歌词页」；CP2 需要在 `AppContainer`/服务侧建立独立于页面生命周期的读取与定位逻辑。

**2. 显示条件表（首版）**

窗口单实例；下表六个维度全部为「允许」才显示，任一维度变为「不允许」立即移除。暂停是唯一例外：保留当前行但不刷新。

| # | 维度 | 取值 | 窗口动作 | 判据 / 备注 |
| --- | --- | --- | --- | --- |
| 1 | 总开关（CP3 新增，默认关闭，设备本地） | 关 | 不添加；已显示则移除 | `settingsRepository.settings`；不进 `settings.json` 白名单（§5 R5） |
| 2 | 悬浮窗授权 | 未授权 | 不添加；已显示则移除；设置行显示「去授权」 | `Settings.canDrawOverlays()`；每次显示前和回前台各复核一次 |
| 3 | 前后台 | App 在前台（含播放页） | 隐藏/移除（「回到应用时隐藏」） | 需新增应用级前台状态（§5 R2） |
| 4 | 前后台 | App 在后台 | 允许显示（仍须满足其余项） | 同上 |
| 5 | 锁屏 | 锁屏/息屏 | 移除 | 动态 `ACTION_SCREEN_OFF` / `ACTION_USER_PRESENT` + `KeyguardManager`（§5 R3） |
| 6 | 锁屏 | 已解锁 | 按当前前后台 + 播放状态重新计算 | 同上 |
| 7 | 播放状态 | 无当前曲目或队列为空 | 移除 | `PlaybackState.currentTrack` / `currentIndex` |
| 8 | 播放状态 | `isPlaying = true` | 显示并更新当前行 | `PlaybackState.isPlaying`；250ms tick + 偏移 |
| 9 | 播放状态 | `isPlaying = false`（暂停/缓冲/焦点丢失） | 保留当前行，停止刷新 | 播完/出错见 §5 R1 |
| 10 | 歌词可用性 | 加载中 / `parsed == null` / 纯文本（`isSynced=false`）/ `suppressed` / 空行 | 移除 | 共享读取层（CP2） |
| 11 | 歌词可用性 | 有时间轴且非空 | 显示当前行；行由 `positionMs + delayMs` 定位 | `LyricsParser` + `findPlayingIndex` |

补充规则：

- 切歌立即移除旧行，等新曲确认「有时间轴歌词」后再显示；迟到的旧结果按现有 `generation` 思路丢弃（CP2 落实）。
- 切换本地/在线来源、调整偏移、跳播：先按新输入重定位，仍有可用歌词则更新行，不重建窗口。
- 关闭开关、撤销授权、锁屏、回到前台、服务销毁：都走 remove，且 remove 可重复调用。
- 暂停时保留当前行只是「不移除」；一旦同时满足「回到前台」或「锁屏」，仍按 3/5 移除。

**3. 退出路径与窗口清理者**

| 退出路径 | 触发 | 清理者 | 现状 / 本轮判断 |
| --- | --- | --- | --- |
| 关闭总开关 | 设置流变化 | 桌面歌词控制器 remove | 设置流已有；控制器 CP3 新建 |
| 撤销悬浮窗授权 | 系统撤权 / 回前台复核 | 控制器 remove，后续 add 前再校验 | 待建；remove 必须幂等 |
| 锁屏 / 息屏 | 动态广播 | 控制器 remove | 待建（§5 R3） |
| 回到应用 | Activity `onStart` | 控制器 remove | `MainActivity` 目前只有 Diag 日志（`MainActivity.kt:32-40`），无前台状态流 |
| 暂停 | `isPlaying=false` | 不移除，保留当前行 | 状态流已有 |
| 停止 / 服务销毁 | `PlaybackService.onDestroy` | `PlaybackService` remove（唯一兜底） | `onDestroy` 已存在（`PlaybackService.kt:185-197`），CP3 接入 |
| 划掉任务且未播放 | `onTaskRemoved` → `stopSelf` → `onDestroy` | 同上 | 已有（`PlaybackService.kt:171-183`） |
| 切歌后无可显示歌词 | 共享歌词读取层 | 控制器 remove | CP2 建读取层 |
| 进程被杀 / 强行停止 | 系统 | 窗口随进程销毁 | 无需代码 |
| `addView` 失败或重复添加 | 异常 / 重入 | 保持单实例；失败只记 Diag，不影响播放 | CP3 实现；不得因窗口失败中断播放 |

结论：除 §5 R1 的「停止/播完」语义外，每种退出路径都有唯一清理者；需要新增的钩子集中在三处——应用级前后台状态、锁屏信号、桌面歌词控制器本身，`PlaybackService.onDestroy` 作为兜底。

**4. 最低支持系统 / 目标 SDK**

| 项 | 值 | 对桌面歌词的影响 |
| --- | --- | --- |
| compileSdk / targetSdk | 37 / 37 | `app/build.gradle.kts:12-19`；target ≥ 26，因此 API 26+ 只能用 `TYPE_APPLICATION_OVERLAY`，旧窗口类型只可能出现在 24/25 |
| minSdk | 24 | `Settings.canDrawOverlays`（API 23+）在全部支持版本可用 |
| 窗口类型 | API 26+ 用 `TYPE_APPLICATION_OVERLAY`；24–25 只有已废弃的 `TYPE_PHONE`/`TYPE_SYSTEM_ALERT` | 建议首版只支持 API 26+，开关在 24/25 隐藏，避免未测的旧窗口分支；若要覆盖 24/25，需在 CP3/CP5 额外真机/模拟器验证 |
| 权限声明 | 需新增 `SYSTEM_ALERT_WINDOW` | 清单声明即可，无运行时权限弹窗；实际授予由系统「显示在其他应用上层」开关控制 |
| 授权入口 | `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` | API 23+；部分 OEM 无对应 Activity，必须捕获 `ActivityNotFoundException` 并提示 |
| 前台服务 | 已有 `FOREGROUND_SERVICE_MEDIA_PLAYBACK` + `foregroundServiceType="mediaPlayback"` | `AndroidManifest.xml:7-9`、`40-42`；窗口由播放服务持有，生命周期与清理点一致，不需要新增服务权限 |

**5. 风险与需审查者拍板的点**

- **R1（影响 CP3/CP5）停止/播完与暂停不可区分。** `PlaybackState` 只有 `isPlaying`，暂停、队列播完（`STATE_ENDED`）、播放错误都表现为 `isPlaying=false` 且 `currentTrack` 保留（`PlaybackEngine.kt:1187-1260`），没有 `stopped/ended` 字段。计划要求「暂停保留、停止隐藏」，两者当前无法区分。建议首版：只把「服务销毁 / 无当前曲目」当作停止，播完与出错按暂停处理（保留最后一行），在 CP5 记录；若必须区分播完，则需在 `PlaybackContracts.kt` 增加 ended 标志（契约改动，单独确认）。
- **R2（阻塞前后台条件）没有应用级前后台状态。** 目前只有 `MainActivity.onStart/onStop` 的 Diag 日志（`MainActivity.kt:32-40`），未声明 lifecycle-process 依赖，也没有 `ActivityLifecycleCallbacks`。建议在 `BiliAudioApp` 注册 `Application.ActivityLifecycleCallbacks`，暴露一个进程级前台 `StateFlow` 给控制器（单 Activity，无需新依赖）；不建议为此引入新库。副作用：打开文档选择器、分享面板、跳 B 站等外部 Activity 都会触发 `onStop`，按「后台」处理时歌词会短暂出现——请确认可接受；若不可接受，需要在发起外跳时加显式抑制标志。
- **R3 锁屏信号需新增。** 全仓库没有 `KeyguardManager`、`ACTION_SCREEN_OFF`、`ACTION_USER_PRESENT` 处理。建议在控制器里动态注册前两个系统广播（target 33+ 用 `RECEIVER_NOT_EXPORTED`），配合 `KeyguardManager.isKeyguardLocked`；不需要新权限。
- **R4 歌词状态的作用域与懒组合。** 歌词 VM 是 Activity 作用域（§1.5），且只有滑到歌词页才创建；Activity 退出后服务继续播放而 VM 已销毁。桌面歌词必须由进程级读取层驱动（CP2），不能把 `LyricsUiState` 直接交给窗口。
- **R5 设置归档边界。** 新开关是设备本地设置，不能进入归档/备份。`settings.json` 目前是白名单三字段 `audioQuality/darkTheme/diagnosticLogsEnabled`（`LibraryArchiveRepositoryImpl.kt:125-129`、`docs/LIBRARY_ARCHIVE.md:224`），新增开关不写入即可，不需要升 version/minReaderVersion。
- **R6 系统叠层限制。** 部分应用/系统界面会通过 `HIDE_OVERLAY_WINDOWS` 隐藏第三方悬浮窗，这是系统行为，不是清理路径；CP5 如实记录为已知限制，不要尝试绕过。
- **R7 窗口上下文/线程约束（CP3 实现注意）。** `WindowManager.addView` 必须在主线程，使用 application context（不要用 Activity context），窗口类型按 §4 分支；拖动/锁定触摸标志在 CP4 处理。
- **R8 日志边界。** 只记录状态转换（显示/隐藏原因、授权结果、锁屏、服务销毁），禁止逐行/逐帧记录；沿用 `Diag` 现有 tag 约定（见 `docs/DEBUGGING.md`）。

**6. 首版取舍确认清单（请审查者逐条确认）**

1. 默认关闭，开关放设置页现有卡片，设备本地，不进归档/备份。
2. 首版只做「当前一行」同步歌词，不做逐字、翻译、双语。
3. 暂停时保留当前行；切歌立即清旧行；无时间轴/无歌词/已关闭歌词时不显示窗口。
4. 停止播放、锁屏、回到应用时隐藏；后台且播放中才显示。
5. 位置可拖动，锁定后触摸穿透，设置内解锁/恢复默认位置。
6. 建议首版只支持 API 26+；24–25 隐藏开关（如需覆盖，按 §4 增加 legacy 分支并补测）。
7. 不改数据层、归档、备份、导航契约；新增窗口与前台/锁屏信号只在播放层与设置层落地。
8. R1 按建议处理（播完/出错≈暂停，保留最后一行），不新增 `ended` 契约字段。

**7. 本轮结论**

CP1 设计核对完成，无代码改动；六个显示维度与全部退出路径已逐一落到清理者。等待审查确认 §6，尤其是 R1（停止语义）与 R2（外跳也算后台）两项。通过后进入 CP2：先提取进程级歌词读取/定位，再谈窗口。

#### CP1 审查结论（2026-12-05）

**通过，可以进入 CP2。** 核对范围为 `08f7625..b414af2`，交付仅含本计划。复查了歌词解析与定位、仓库通知、播放错误与结束事件、服务清理及 SDK 配置。以下结论覆盖交付证据中对应的建议，供后续检查点验收。设计审查采用源码核对和 `git diff --check`，窗口行为留到 CP3–CP5 实测。

| 后续检查点 | 审查决定与验收 |
| --- | --- |
| CP2 · 一份当前曲歌词状态 | `LyricsRepositoryImpl.kt:78–165` 的本地更新流只覆盖本地保存、导入与删除。来源偏好、手选在线、偏移、关闭与恢复均须让页面和桌面消费者读到同一状态。共享当前曲加载，避免两个消费者各自自动匹配和写入。验证页面退出后仍可读取，以及未开启桌面歌词且页面没有订阅时无需额外发起在线匹配。保留历史曲目的存储键回退，校验迟到结果时还要核对实际当前曲，避免空 UID 曲目误认成同一首。 |
| CP2 · 统一定位 | 沿用曲内位置加偏移与现有 `findPlayingIndex`，时长未知时沿用播放页只设下限的规则。首行前视为无可显示行，同时间戳定位到现有算法选中的最后一行。暂停时普通进度停止外推，显式跳播、来源及偏移变化仍按新输入定位。以同一有效时间验证两端，保留播放页的插值。 |
| CP3 · 暂停和停止 | `PlaybackState` 未暴露播完字段，`PlaybackService` 已持有同一个 Media3 播放器（`PlaybackService.kt:111–163`）。由服务通过播放器事件处理 `STATE_ENDED`、停止和播放失败，队列播完或失败时隐藏，并复验重播或重试后恢复。保持 `PlaybackContracts.kt` 公共接口。暂停或暂时缓冲只保留同一曲目已显示的有效行，冷启动暂停与无可显示行时保持隐藏。切歌、回到前台或锁屏清理后，等恢复播放再显示。服务销毁时取消监听和订阅并清理窗口。 |
| CP3 · 前后台及授权 | 首版按 Activity 可见性划分前后台。完全遮挡本应用的外部 Activity 计入后台。仍可见的多窗口及系统弹层以实际生命周期为准。复验主题重建、授权设置往返和首次加载时的可见性。只在用户操作时打开授权设置；服务活跃时通过 AppOps 授权变化信号触发复核，添加窗口前及返回应用时也执行 `canDrawOverlays()`。撤权时验证已有窗口消失并停止更新，即使播放处于暂停态。服务负责注销监听。 [Android AppOpsManager](https://developer.android.com/reference/android/app/AppOpsManager) |
| CP3 · 系统版本与窗口 | 桌面歌词从 API 26 开始支持，24–25 不显示入口。API 30+ 使用与目标显示器关联的窗口 Context，26–29 使用兼容路径。主线程管理单实例，并在初次计算时检查屏幕是否交互和锁屏状态。设备本地总开关默认关闭。 [Android Context](https://developer.android.com/reference/android/content/Context#createWindowContext(int,%20android.os.Bundle)) |
| CP4 · 锁定穿透 | Android 12+ 的跨应用触摸穿透取决于窗口级透明度。锁定时使用 `FLAG_NOT_TOUCHABLE`，将 `LayoutParams.alpha` 控制在系统允许的遮挡阈值内，并用其他应用实际接收点击来验收。另测解锁状态下窗口外触摸和锁定后文本对比度。 [Android WindowManager.LayoutParams](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE) |

CP2 的交付范围是共享歌词状态、定位及对应回归测试。窗口授权、系统窗口和拖动交互按 CP3、CP4 分别交付。

### CP2 · 得到与播放页一致的歌词行

提取两处可共享的最小歌词读取和当前行定位逻辑。后台运行独立于页面 ViewModel 生命周期。切歌立即清旧行，取消或忽略迟到结果；切换本地/在线来源、调整偏移和跳播均重新定位。相同歌词不随播放进度重复读取或解析。用同一组时间输入核对两端，覆盖首行之前、边界、末行、多 P、单 P 分曲和快切；提交回归测试及结果。

#### CP2 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `b414af2`（CP1 通过）→ `0e8aa44`（代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | 新增 `player/lyrics/CurrentLyricsSession.kt`、`data/lyrics/LyricsTimeline.kt`、`LyricsClock.kt`、`LyricsSourcePreferences.kt`、`data/impl/LyricsSourcePreferencesImpl.kt`、3 个测试文件；修改 `NowPlayingLyricsPane.kt`、`LyricsSourceSheet.kt`、`LyricsOffsetSheet.kt`、`AppContainer.kt`；删除 `ui/player/lyrics/LyricsViewModel.kt`；同步 `docs/LYRICS.md` |
| 未改动 | Room/schema、归档/备份、Manifest、`PlaybackContracts.kt`、设置字段、版本号；本轮不产出 APK/ZIP，按计划 CP5 统一发版 |
| 验证方式 | `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`、`:app:testDebugUnitTest`；AVD `biliaudio_api36` 冒烟（Android 16/API36） |
| 未测项 | 多 P 真机切换、授权/窗口行为（CP3）、拖动与锁定（CP4）、桌面消费者实际接入、release/R8 与 dist（CP5） |

**实现要点**

- **一份当前曲状态**：`AppContainer.currentLyrics` 持有进程级 `CurrentLyricsSession`，页面通过 `acquire()/close()` 注册消费者；只有会话读仓库、自动匹配、写库，页面与后续桌面歌词都只订阅 `uiState`/`playback`。
- **按需激活**：歌词页组合时 acquire，收起/离开时 release；消费者为 0 时停止跟踪播放与加载，切歌不会发起在线匹配。已展示状态保留，重新打开仍可读取。
- **本地变更不丢**：会话长期监听 `localLyricsUpdates`；有消费者时立即重载，无消费者时只置 `needsReload`，下次激活补加载（不在后台搜索）。
- **迟到校验**：`generation` + 完整 `LyricsTrackKey`（存储键、trackId、startMs、标题、艺术家、专辑、时长）。`Track.uid` 为空回退 `album:<id>` 时，同专辑不同曲目不会互相覆盖。
- **统一定位**：`LyricsTimeline` 负责 `position + delay` 夹取、首行前无可显示行、同时刻取最后一行；`LyricsClock` 负责两次 250ms tick 间插值且暂停不外推。播放页改用这两个共享实现，删除页面内的重复数学。
- **来源/偏移/关闭/恢复**：全部移到会话；`lyrics_source` 偏好文件与键名保持不变，升级无需迁移。
- **导入**：文件读取与格式校验仍在 UI 层（`readLocalLyricsFile`），会话只接收已校验的原文/文件名并保存，然后由本地更新流触发重载。
- **页面壳**：`NowPlayingLyricsPane` 不再创建 `LyricsViewModel`；直接订阅 `container.currentLyrics`，并在 `DisposableEffect` 中注册消费者。

**回归测试与结果**

| 测试 | 数量 | 覆盖 |
| --- | --- | --- |
| `LyricsTimelineTest` | 10 | 排序、首行前、边界、行间、同时刻取最后一行、末行、空列表、正负偏移、已知时长双端夹取、未知时长只设下限 |
| `LyricsClockTest` | 8 | playing 插值、偏移、时长上限、paused 不外推、paused 仍加偏移、重新 anchor、无 anchor、未知时长下限 |
| `CurrentLyricsSessionTest` | 13 | 无消费者不加载/不搜索、加载共享状态、释放后仍可读、同曲重进不重复读取、换曲重载、空 UID 同专辑不串曲、旧曲迟到结果不覆盖、手选在线跨消费者共享偏好、偏移持久化与 seek、关闭/恢复、无消费者本地变更补加载、导入、进度 tick 不重读/不重解析 |

- `./gradlew :app:testDebugUnitTest`：**281 个测试，0 失败**（基线 250 + 本轮 31）。
- `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`：成功。
- 模拟器冒烟：导入 3 行 LRC 后正确高亮当前行；收起并重新展开歌词页仍可读取；切到 PartB 后旧歌词立即消失并重新匹配；播放推进到第 3 行时高亮随之移动；未出现崩溃/空白页。

**行为变化与已知限制**

- 歌词加载从「Activity 作用域 ViewModel」改为「歌词页组合期消费者」：页面收起后（且桌面歌词未开启）不再为切歌搜索；重新展开时若曲目未变直接复用已展示状态，若期间切歌或本地歌词被改则补加载。这是 CP2 审查要求的行为，不再保留旧 VM 的后台常驻加载。
- `sessionCandidates`（手动在线候选）仍只在本进程缓存；进程重启后回到自动匹配，维持原有行为。
- 进程死亡后共享状态丢失，下次打开按 Room 快照/在线匹配重建；不做持久化。
- 自动匹配的「检查当前曲 → 写库」仍存在极短的进程内窗口；写库后再次校验 key 不会更新 UI，但旧曲若与当前曲共用 `album:<id>` 存储键，理论上可能写入同一行。当前只在切歌时取消加载，未做跨协程写锁；如审查要求完全消除，可再加按存储键的写串行化。
- 未做真机多 P、锁屏/后台（这些属于 CP3/CP5），也未跑 release/R8。

**审查重点**

1. 消费者绑定到歌词页组合期（而非 Activity）是否满足「页面退出后仍可读取 / 无订阅不发起匹配」。
2. 完整 `LyricsTrackKey` 是否足以区分空 UID 的历史曲目；是否还需要 albumId/其他字段。
3. 删除 `LyricsViewModel`、页面直接使用 `AppContainer.currentLyrics` 是否符合现有 UI 架构约定（页面私有 VM 仍是其他页面的默认写法）。
4. `LyricsClock` 的插值/暂停语义是否与旧播放页一致（旧实现按 `elapsedRealtime` 插值，暂停返回状态位置）。

#### CP2 审查结论（2026-12-05）

**需返工，暂缓 CP3。** 审查范围为 `b414af2..34ae32f`。进程级会话和共享时钟的方向符合 CP1，Room 与归档契约无差异。以下问题集中在切歌时的曲目归属及消费者生命周期。 审查独立执行 `./gradlew --offline :app:testDebugUnitTest --rerun`，281 项通过，无失败和跳过。`git diff --check` 通过。下列竞态来自源码核对，现有测试未覆盖对应时序。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P1 | **单曲歌词可能写入下一首。** `NowPlayingLyricsPane.kt:135–146` 先异步读取文件，`CurrentLyricsSession.kt:660–670` 到读取结束才捕获 `currentKey`。A 发起导入、读文件时切到 B，保存使用 B 的键和偏移。 | 发起导入时绑定实际目标曲目。在文件选择或读取期间切歌时，按发起目标保存，或取消并提示。用可控制的文件读取延迟复验，断言 B 的快照和来源偏好都未被改写。 |
| P1 | **同专辑空 UID 曲目会复用上一首的新匹配。** `CurrentLyricsSession.kt:143–147, 271–306, 324–337, 374–389, 572–575` 仍按 `album:<id>` 读写自动快照和缓存在线候选。A 已成功保存后切到同键的 B，即使完整身份触发重载，B 仍可直接读到 A 的歌词。写前检查与事务之间的迟到写入也未覆盖。现有空 UID 测试只断言 trackId 和读取次数。 | 保留历史存储格式和已有用户导入数据，同时给本轮自动匹配及会话候选明确曲目归属。覆盖 A 成功后切 B、A 的保存挂起后切 B，断言 B 的歌词内容和可见状态。 |
| P2 | **歌词内容与播放时钟可跨曲配对。** `CurrentLyricsSession.kt:124–131, 204–210` 由独立订阅发布播放与歌词状态，`NowPlayingLyricsPane.kt:118–125, 193–199` 未校验两份状态对应同曲。无消费者期间切歌再重开时，缓存中仍是旧曲歌词。第 581 行的时钟锚点也未随曲目身份重置。 | 只有当前曲目与歌词身份一致时才渲染和响应点行跳播，并在曲目变化时重置时钟。复验快切、关闭期间切歌再打开，以及两曲切换瞬间位置和播放标志相同。 |
| P2 | **最后一个消费者退出后仍可能触发加载。** `CurrentLyricsSession.kt:720–726` 的恢复写入独立于加载任务。最后一个句柄关闭后，如果恢复此时返回且 `currentKey` 仍相等，会直接调用 `load`。同时，`NowPlayingLyricsPane.kt:114–119` 的句柄按组合生命周期持有，Activity 进入后台后 StateFlow 收集虽暂停，句柄仍可能激活后台搜索。 | 保留用户主动写入，零消费者时只标记待重载。页面消费者应随可见生命周期释放。复验延迟恢复完成及从展开的歌词页按 Home 后切歌，并验证第二个活跃消费者可以继续读取。 |

复审请补齐真实内容断言及覆盖范围。当前新增测试覆盖通用时间边界，尚缺同时覆盖单 P 分曲与多 P 的同输入定位验证。窗口接入仍由后续检查点交付。

#### CP2 返工交付（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `34ae32f`（审查范围）→ `3b6f205`（返工代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | `player/lyrics/CurrentLyricsSession.kt`、`ui/player/lyrics/NowPlayingLyricsPane.kt`、`ui/lyrics/LyricsManagementScreen.kt`、`player/lyrics/CurrentLyricsSessionTest.kt`；同步 `docs/LYRICS.md` |
| 未改动 | Room/schema、归档/备份、Manifest、`PlaybackContracts.kt`、版本号；本轮仍不产出 APK/ZIP（按计划 CP5） |
| 验证方式 | `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`、`:app:testDebugUnitTest`；AVD `biliaudio_api36`（Android 16/API36）冒烟 |
| 未测项 | 空 UID 曲目的真实库 UI、多 P 真机、授权/窗口（CP3）、release/R8 与 dist（CP5） |

**逐条返工**

| 审查发现 | 处理 |
| --- | --- |
| P1 导入可能写到下一首 | 导入按钮在打开文件选择器前调用 `beginLocalImport()`，把当前 `LyricsTrackKey` 和当时 `delayMs` 封成 `LyricsImportTarget`；`importLocal(target, raw, name)` 先比对完整 key 与 trackId，切歌则提示「曲目已切换，已取消导入」且不写库、不清偏好。UI 不再在读完文件后才取 `currentKey`。 |
| P1 空 UID 同专辑串自动匹配/候选 | 新增 `lyricsOwnKey()`：非空 uid 用 uid，空 uid 用 `track:<id>`；`LyricsTrackKey` 增加 `legacyUid`。自动匹配、手动在线候选、会话候选缓存、本地导入都按 own key；读取 own key 失败时才回退 `album:<id>`，且只接受 `isManual` / `LOCAL_FILE` / `suppressed` 的用户资产，旧共享自动行忽略。偏移/关闭/恢复写当前实际读取到的行（`activeStoredUid`）。管理页补 `track:<id>` 关联。 |
| P2 歌词与播放时钟跨曲配对 | 新增 `LyricsUiState.matchesPlayback()`；播放页以 `displayedParsed`（仅 trackId 一致时）驱动同步/纯文本/空态/偏移按钮，切歌瞬间显示加载；点行跳播只在已渲染的同曲歌词上可点。`LyricsClock` 按 `playback.trackId` 重建，锚点 effect 也带 trackId。 |
| P2 最后一个消费者退出后仍加载 / 后台搜索 | `load()` 在零消费者时只置 `needsReload` 并返回；`restoreAuto` 等用户写入保留，但完成后不触发加载。页面消费者从组合期改为 `LifecycleStartEffect`（STARTED 获取、STOP/销毁释放），Home/锁屏后不再跟踪切歌或搜索；返回时重新 acquire 并补加载。 |

**复审要求补充的测试**

新增 9 项，重点断言真实内容而非只看 trackId/次数：

| 测试 | 断言 |
| --- | --- |
| `blankUid_autoMatchIsAttributedToOwnTrack` | A 自动匹配成功写 `track:1`；切 B 后 B 无歌词、不读 A 的行、`album:7` 无新写入 |
| `lateAutoSaveForBlankUid_doesNotLeakToNextTrack` | A 保存挂起时切 B；A 的迟到写入只落在 `track:1`，B 状态与快照均无 A 内容 |
| `blankUid_legacySharedLocalLyricsRemainReadable` | 旧 `album:7` 本地导入仍可读，兼容用户既有数据 |
| `blankUid_legacyAutoRowIsNotReused` | 旧共享自动行被忽略，A 重新匹配而不是直接展示旧结果 |
| `importTarget_afterTrackSwitch_cancelsWithoutWritingNextTrack` | 目标 A、当前 B 时导入取消；B 快照/偏好未改，提示正确 |
| `restoreAfterLastConsumer_marksReloadWithoutLoading` | 延迟 restore 完成后零消费者不加载；重新 acquire 才补加载 |
| `secondActiveConsumer_keepsLoadingUntilLastHandleCloses` | 关闭第一个句柄后第二个仍可触发加载；最后一个关闭后停止 |
| `lyricsStateMatchesPlayback_onlyForSameTrack` | 位置/播放标志相同但 trackId 不同 → 不匹配 |
| `singleAndMultiPageTracks_locateSameLineForSameTrackPosition` | 单 P 与多 P 曲目用相同曲内位置+偏移定位到同一行，时长取曲内时长 |

- `./gradlew :app:testDebugUnitTest`：**290 个测试，0 失败**（上次 281 + 本轮 9）。
- `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`：成功；`git diff --check` 通过。

**模拟器复验**

- 展开歌词页播放 PartA → 按 Home → 通知栏/媒体键连切到 PartB、PartC：后台日志没有新的 `[Lyrics] try album lyrics search`。
- 返回 App：PartC 显示加载/「没有匹配到合适的歌词」，不残留 PartA 的行；随后出现 PartC 的歌词搜索日志。
- 在 PartC 歌词页打开「导入本地歌词」，文件选择器期间用媒体键切到 PartB 再选择文件：页面提示「曲目已切换，已取消导入」，PartB 原有歌词与偏好未变。
- PartA/PartB 的既有本地导入仍正常显示、切行。

**已知限制 / 复审重点**

- 空 UID 曲目的旧 `album:<id>` **手动在线/本地导入/已关闭**仍按历史语义在多首间共享；只有旧自动匹配行被忽略。若要求连用户资产也按曲目隔离，需要迁移策略与用户提示，本轮未做。
- 新 `track:<id>` 键依赖 Room 自增 `Track.id`；归档恢复/重建库后 id 可能变化，歌词属设备缓存，可能需重新匹配。历史 `album:<id>` 用户资产不受影响。
- 导入目标用 `remember` 持有；文件选择器期间进程被杀会丢失目标（结果自然取消），不做恢复。
- `LifecycleStartEffect` 以 Activity STARTED 为准；多窗口/悬浮系统弹层仍按实际生命周期，实测覆盖在 CP5。

#### CP2 第一次复审（2026-12-05）

**需继续返工，暂缓 CP3。** 本轮核对 `34ae32f..95f4a1f`，独立执行 `./gradlew --offline :app:testDebugUnitTest --rerun`，290 项全部通过。单曲导入已绑定发起时的曲目，自动匹配按曲目隔离，零消费者恢复与页面生命周期也已补上。下列问题来自源码核对，现有用例没有覆盖。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P1 | **同一曲目的单曲导入与专辑导入使用不同键。** `CurrentLyricsSession.kt:94–99, 310–320, 726–737` 将空 UID 曲目的单曲导入写到 `track:<id>`，播放时优先读取此键。现有 `AlbumLyricsImportScreen.kt:90–93, 170–176` 仍写 `album:<id>`。先单曲导入 A，再用专辑导入替换 A，页面会报告完成但播放仍读旧文件。同一专辑多个空 UID 曲目在批量导入时还会写同一键。 | 统一播放、单曲导入和专辑导入的曲目键。用两首空 UID 曲目验证批量独立写入、覆盖单曲导入、每首显示各自内容。无分曲的整张专辑和历史共享歌词继续可读。 |
| P1 | **新手选在线歌词仍能覆盖历史共享行。** `CurrentLyricsSession.kt:599–625` 用 `activeStoredUid` 保存手选结果。A 和 B 若仅读到同一份旧手选在线歌词，A 选新候选会改写 `album:<id>`，B 随后也显示 A 的新候选。原交付把手选写入描述为按曲目隔离。 | 当前曲的新来源选择与已有历史共享数据分开处理。令 A、B 先继承同一旧手选行，A 选新版后，断言 B 与旧行仍保留原内容。 |
| P2 | **歌词管理中的历史歌词删除不会使当前会话失效。** `CurrentLyricsSession.kt:182–185, 310–329` 支持回退读取历史键，更新监听只匹配自己的键。`LyricsManagementScreen.kt:116–119` 删除历史本地歌词后，播放同曲并重开歌词页仍可能复用已删除内容。 | 让影响当前解析结果的历史键变动触发重载或标记待刷新。验证最后一个页面消费者退出后删除历史歌词，重开同曲即读最新结果。 |
| P2 | **点行回调仍可跳到另一首。** `NowPlayingLyricsPane.kt:213–218` 的渲染有身份判定，但回调只传时间。`CurrentLyricsSession.kt:693–701` 读取最新播放时长后直接 seek。如果已经切到 B，而 A 的行点击回调仍待处理，B 会跳到 A 的歌词时间。 | 将已渲染行的曲目身份带到跳播入口，在发出命令前与实际播放曲目核对。回归测试先保留 A 的动作，再切到 B 后派发，断言 B 进度未被修改。 |

另外，旧键的来源偏好目前只读新键（`CurrentLyricsSession.kt:332–335`），复审时一并验证历史用户的在线优先选择。文件选择器期间重建 Activity 的结果恢复留待后续 UI 回归，交付中的普通返回路径已有模拟器记录。

#### CP2 第二次返工交付（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `95f4a1f`（第一次复审范围）→ `90e867a`（第二次返工代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | 新增 `data/lyrics/LyricsKeys.kt`、`ui/lyrics/AlbumLyricsImportKeysTest.kt`；修改 `CurrentLyricsSession.kt`、`NowPlayingLyricsPane.kt`、`AlbumLyricsImportScreen.kt`、`LocalAlbumImporter.kt`、`LyricsSourcePreferences.kt`、`LyricsSourcePreferencesImpl.kt`、`CurrentLyricsSessionTest.kt`；同步 `docs/LYRICS.md` |
| 未改动 | Room/schema、归档/备份、Manifest、`PlaybackContracts.kt`、版本号；仍不产出 APK/ZIP（CP5） |
| 验证方式 | `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`、`:app:testDebugUnitTest`、`git diff --check`；本轮未重复完整播放冒烟，上一轮 Home/导入取消记录仍适用 |
| 未测项 | 空 UID 真实库的专辑导入 UI、文件选择器期间 Activity 重建、授权/窗口（CP3）、release/R8 与 dist（CP5） |

**逐条返工**

| 复审发现 | 处理 |
| --- | --- |
| P1 单曲导入与专辑导入键不一致 | 把 `lyricsOwnKey()` / `lyricsLegacyKey()` 提到 `data/lyrics/LyricsKeys.kt`；单曲导入、专辑批量导入（新增 `albumLyricsImportTracks()`）、本地专辑 sidecar 和播放全部用 own key。两首空 UID 曲目分别写 `track:<id>`；专辑导入覆盖单曲导入时命中同一行；无分曲专辑仍回退 `album:<id>`。 |
| P1 新手选在线覆盖历史共享行 | `selectCandidate` 只有「当前读到的旧共享行是本地文件」时才继续写旧行以保留本地原文；其余情况（尤其旧共享手选在线）新选择一律写本曲 own key，旧行保持原内容。写入后 `activeStoredUid` 切到新行，后续偏移也落在新行。 |
| P2 管理页删除历史键不使会话失效 | `localLyricsUpdates` 同时匹配 own key 与 legacy key；有消费者立即重载，零消费者只记脏。删除 `album:<id>` 后重开同曲会重新读库/匹配，不再复用缓存。 |
| P2 点行回调可跳到另一首 | `seekToLine(trackId, lineTimeMs)` 同时校验歌词状态 trackId 与实际播放 trackId；页面把已渲染行的 `state.trackId` 带进回调。切歌后的迟到点击直接丢弃。 |
| 复审附带：旧键来源偏好 | `LyricsSourcePreferences` 增加可区分「未设置」的 `preference(): Boolean?`；当前读历史 `album:<id>` 本地行时继承旧键偏好，新 own key 一旦显式设置就覆盖；导入本地时写 own=false，避免旧 true 反向覆盖。 |

**新增回归（8 项）**

| 测试 | 断言 |
| --- | --- |
| `AlbumLyricsImportKeysTest` ×3 | 空 UID 曲目批量键互不相同；无分曲回退 album 键；非空 uid 保持稳定 uid |
| `bulkImportOwnKeys_writeIndependentlyAndReplaceSingleImport` | 两首空 UID 批量导入各自内容；专辑导入覆盖单曲导入后读到新内容 |
| `manualCandidateOnLegacyManualRow_doesNotRewriteSharedRow` | A、B 继承同一旧手选行；A 选新版后旧行与 B 内容不变，A 的偏移写新行 |
| `deletingLegacyLyricsWhileInactive_marksReload` | 最后消费者退出后删除历史本地歌词，重开同曲不再显示已删除内容 |
| `staleLineTapAfterSwitch_doesNotSeekNewTrack` | A 的迟到点行回调不修改 B 的 seek |
| `legacySourcePreference_isInheritedAndOwnPreferenceOverrides` | 旧 album 偏好可继承；own 显式 false 覆盖后显示本地 |

- `./gradlew :app:testDebugUnitTest`：**298 个测试，0 失败**（上一轮 290 + 本轮 8）。
- `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`：成功；`git diff --check` 通过。

**已知限制 / 复审重点**

- 旧 `album:<id>` 的手动在线/本地导入/已关闭仍可能被同专辑多首空 UID 曲目共享；这是保留历史用户数据的取舍。新自动匹配、手动在线、单曲/专辑导入已按 own key 隔离。
- 历史共享「手选在线」行只读不改写；若用户希望把旧共享行也拆到具体曲目，需要迁移 UI 与确认提示，本轮未做。
- own key 的 `track:<id>` 依赖 Room 自增 id；归档恢复重建库后 id 可能变化（歌词属设备缓存，可能重新匹配）。
- 文件选择器期间 Activity 重建的结果恢复、空 UID 真实库的批量导入 UI 未实测，留待 CP5 UI 回归。

#### CP2 第二次复审（2026-12-05）

**需小范围返工，暂缓 CP3。** 核对范围为 `95f4a1f..94c58ee`。独立运行 `./gradlew --offline :app:testDebugUnitTest --rerun`，298 项通过，无失败和跳过。`git diff --check` 通过。导入键统一、历史歌词删除后的会话失效、旧手选在线行保护均已得到源码与用例支持。以下是剩余边界。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P2 | **旧行点击仍可能携带新曲 ID。** `NowPlayingLyricsPane.kt:120, 213–218` 的 `state` 是 Compose 委托状态，lambda 执行时才读取 `state.trackId`。保留 A 的旧行回调，等状态完成切到 B 后再调用，这个回调会向 `seekToLine` 传 B 的 ID 和 A 的时间。会话防线测试直接传入 A 的 ID，只覆盖了会话拒绝的分支。 | 在渲染时捕获不可变曲目 ID，并让该值随行回调传递。用实际绑定方式复验保留 A 的点击回调、状态切到 B、再执行旧回调，B 的播放位置保持原值。 |
| P2 | **历史共享本地歌词的关闭状态仍可被单曲手选在线改写。** `CurrentLyricsSession.kt:592–622` 在读到本地原文时把手选写入实际存储键，可能是共享的 `album:<id>`。`LyricsRepositoryImpl.kt:99–105` 对已关闭的本地行执行 `resumeLocal`。A 从来源面板选在线候选后，B 下次加载同一历史行也会解除关闭。 | A、B 共享已关闭的历史本地歌词时，A 选在线只影响 A，旧行和 B 仍关闭；B 的本地原文仍可恢复。普通独立曲目的本地/在线切换也要通过。 |

来源偏好另有一处实现与交付记录不一致。`CurrentLyricsSession.kt:323–326` 即使读到新曲目自己的本地行，也会继承旧专辑的在线优先值。请用旧键选在线、再为该曲批量导入新本地文件的场景确认预期，并让代码、文档及测试使用同一规则。文件选择器重建与空 UID 真机批量导入仍留 CP5。

#### CP2 第三次返工交付（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `94c58ee`（第二次复审范围）→ `9aaf816`（第三次返工代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | `player/lyrics/CurrentLyricsSession.kt`、`ui/player/lyrics/NowPlayingLyricsPane.kt`、`player/lyrics/CurrentLyricsSessionTest.kt`；同步 `docs/LYRICS.md` |
| 未改动 | Room/schema、归档/备份、Manifest、`PlaybackContracts.kt`、版本号；仍不产出 APK/ZIP（CP5） |
| 验证方式 | `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`、`:app:testDebugUnitTest`、`git diff --check`；本轮未做真实触摸时序/真机冒烟 |
| 未测项 | 真实 Compose 点击时序、空 UID 真机批量导入、文件选择器 Activity 重建、授权/窗口（CP3）、release/R8（CP5） |

**逐条返工**

| 复审发现 | 处理 |
| --- | --- |
| P2 旧行点击可能携带新曲 ID | 新增 `boundLineSeek(session, trackId)`：播放页在组合时用 `remember(session, state.trackId)` 生成绑定不可变 trackId 的回调，`SyncedLyricsContent` 只接收 `(Long) -> Unit`；行点击不再读取会随重组变化的 `state.trackId`。回归测试保留 A 的回调、切到 B 后执行，断言 B 未被 seek。 |
| P2 共享已关闭本地行被手选在线解除 | `selectCandidate` 不再向旧共享行写候选：若当前读的是 `album:<id>` 本地行，先把本地原文复制到本曲 own key，再缓存候选/设置偏好；旧行保持 `suppressed` 与原文。复制触发的本地更新由 selectCandidate 自己消费（`skipNextLocalUpdateUid`），避免被抢先重载成旧本地歌词。A 仍可正常切回本地，B 保持关闭。 |
| 复审附带：旧键偏好被 own 本地行继承 | 旧 `album:<id>` 偏好只在「当前读到的行就是旧共享行」时参与；本曲 own key 的本地行（例如批量导入）不会继承旧专辑的在线优先值。补「旧键在线 + 批量导入新本地」回归，断言显示新本地。 |

**新增回归（2 项，另把既有 stale seek 测试改为真实绑定入口）**

| 测试 | 断言 |
| --- | --- |
| `manualCandidateOnSuppressedLegacyLocal_keepsSharedRowClosed` | A/B 共享已关闭本地行；A 选在线后 A 显示候选，旧行仍 suppressed、原文不变，B 仍关闭 |
| `ownKeyLocalFromBulkImport_doesNotInheritLegacyAlbumPreference` | 旧 album 在线偏好 + 批量导入 own 本地后，显示新本地且 `prefersOnline=false` |
| `staleLineTapAfterSwitch_doesNotSeekNewTrack`（更新） | 用 `boundLineSeek` 保留 A 的闭包，切 B 后执行，B 的 seek 保持空 |

- `./gradlew :app:testDebugUnitTest`：**300 个测试，0 失败**（第二次复审 298 + 本轮 2）。
- `./gradlew :app:compileDebugKotlin`、`:app:assembleDebug`：成功；`git diff --check` 通过。

**已知限制 / 复审重点**

- 真实 Compose 触摸时序未在 UI 自动化里复现；本轮用生产同款 `boundLineSeek` 闭包覆盖「保留旧回调再切歌」路径。
- 旧共享本地/手选行仍可能被多首空 UID 曲目读取；A 手选在线只做本曲 own 拷贝/隔离，不改写旧行。历史用户仍可通过「使用本地/恢复」回到旧本地。
- own key 的 `track:<id>` 依赖 Room 自增 id；归档恢复重建库后 id 可能变化（歌词属设备缓存）。

#### CP2 第三次复审（2026-12-05）

**通过，可以进入 CP3。** 复审范围为 `94c58ee..cf1a12b`。独立执行 `./gradlew --offline :app:testDebugUnitTest --rerun`，300 项全部通过，无失败或跳过。`git diff --check` 通过。

- 点行回调在渲染时固定曲目 ID，会话发出 seek 前再核对实际播放曲目。回归用例执行切歌前创建的回调，确认新曲进度未被修改。
- 为历史共享的已关闭本地歌词选择在线候选时，原文复制到当前曲的独立键，旧共享行保留原文及关闭状态。回归用例验证另一首曲目仍处于关闭状态。
- 旧专辑的在线优先偏好仅在读取旧共享行时继承。批量导入当前曲的新本地行后，回归用例确认显示新文件。

实际触摸时序、文件选择器期间的 Activity 重建和历史空 UID 曲目的真机批量导入留到 CP5。CP3 实施按 CP1 已确认的显示与清理规则接入共享歌词会话，完成授权和生命周期验收后停下。

### CP3 · 接通授权与窗口生命周期

设置增加默认关闭的设备本地开关，复用现有设置行；用户主动开启时引导系统悬浮窗授权，返回后重新读取实际授权。使用播放服务管理唯一的系统悬浮窗，只在 CP1 条件满足时添加。关闭、撤权、销毁可重复清理；添加失败不影响播放。诊断日志只记状态转换。验收拒绝、授权后返回、连续开关、播放中撤权、息屏再解锁、终止服务；确认无残留窗口和重复请求。

#### CP3 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `cf1a12b`（CP2 第三轮返工后）→ `1b07109`（CP3 代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | 新增 `player/desktop/DesktopLyricsController.kt`、`DesktopLyricsPolicy.kt`、`util/AppVisibility.kt`、`player/desktop/DesktopLyricsPolicyTest.kt`；修改 `PlaybackService.kt`、`AppSettings`/`SettingsRepository`/`SettingsRepositoryImpl`、`SettingsViewModel`、`SettingsScreen.kt`、`BiliAudioApp.kt`、`AndroidManifest.xml`；新增 3 张走查截图 |
| 未改动 | Room/schema、归档/备份 JSON、`PlaybackContracts.kt`、歌词存储语义；仍不产出 APK/ZIP（CP5） |
| 设备 | AVD `biliaudio_api36`（`sdk_gphone64_x86_64`，Android 16 / API 36）；未录屏，保留 Logcat 与 [截图](screenshots/desktop_lyrics_cp3_home.png) |
| 验证方式 | `./gradlew :app:testDebugUnitTest`、`:app:assembleDebug`、模拟器安装走查、`git diff --check` |
| 未测项 | API 26–29 兼容窗口路径、真机 OEM 悬浮窗差异、多窗口、带 PIN 的真实锁屏、真实队列播完/播放失败、写入失败注入、release/R8 与 dist（CP5） |

**实现**

- **设置**：新增设备本地 `desktopLyricsEnabled`（默认 false，写入 `biliaudio_settings`，不进入归档/备份 settings.json）。设置页「播放」区新增「桌面歌词」行，API 26+ 才展示；开启时若未授权，跳 `ACTION_MANAGE_OVERLAY_PERMISSION`，返回/恢复时用 `Settings.canDrawOverlays` 复核，拒绝则提示且保持关闭；权限失效时自动关闭并提示。
- **前后台**：`AppVisibility` 注册 `Application.ActivityLifecycleCallbacks`，按 START/STOP 计数暴露进程级前台 StateFlow；文件选择器、系统授权页等外部 Activity 计为后台。
- **唯一窗口**：`PlaybackService` 持有 `DesktopLyricsController`；控制器只在服务存活时存在，窗口单实例，主线程 add/update/remove。
- **显示策略**：纯函数 `DesktopLyricsDisplayInput` 覆盖开关、授权、前台、屏幕交互、锁屏、当前曲目、播放/暂停、停止/播完/失败、歌词是否属于当前曲且有当前行。暂停只在同曲窗口已显示时保留；切歌/前台/锁屏/停止会清理，等 `isPlaying` 恢复再显示；无时间轴/无当前行/冷启动暂停不显示。
- **播放事件**：服务里的 `Player.Listener` 处理 `STATE_ENDED`、`STATE_IDLE`（`playWhenReady=false` 视为停止）、播放错误；BUFFERING/READY 或重新播放会清掉结束/失败标记。
- **授权变化**：服务活跃时用 `AppOpsManager.startWatchingMode(OPSTR_SYSTEM_ALERT_WINDOW)` 监听授权变化，回调切回主线程处理；前后台切换、添加窗口前也复核 `canDrawOverlays`。撤权会移除窗口、释放歌词消费者、停止后续更新。
- **屏幕/锁屏**：动态注册 `SCREEN_OFF/SCREEN_ON/USER_PRESENT`，结合 `PowerManager.isInteractive` 与 `KeyguardManager.isKeyguardLocked`；服务启动时先取一次初值。
- **窗口类型**：仅 API 26+ 启用；API 30+ 用 `createDisplayContext(display).createWindowContext(TYPE_APPLICATION_OVERLAY)`，26–29 用兼容 context。添加失败（context/权限/BadToken）记录 Diag 并 5 秒退避，不影响播放；销毁时注销监听/广播/AppOps 并移除窗口。
- **本轮窗口内容**：为验证生命周期，用简单的深色圆角 TextView 显示 CP2 的当前行；透明样式、拖动、锁定/恢复位置留给 CP4。

**验收记录（模拟器）**

| 场景 | 结果 |
| --- | --- |
| 默认关闭 / API 门槛 | 设置行默认关；API 36 显示，代码在 24–25 不展示 |
| 拒绝授权 | 开开关 → 系统页返回未授权：Snackbar「未授予悬浮窗权限，桌面歌词未开启」，设置保持 false |
| 授权后返回 | 返回后设置变 true；`[Settings] desktop lyrics enabled=true` |
| 连续开关 | off→on→off→on 日志连续，服务未运行/前台时无窗口残留 |
| 回桌面显示 | 歌词页有 PartA 当前行时按 Home，`window show track=4`，窗口显示当前行 |
| 回到应用隐藏 | 返回 App：`window hide reason=conditions`，截图无遮挡 |
| 暂停保留 | Home 后暂停：窗口保留当前行，不 hide |
| 息屏/亮屏 | SCREEN_OFF 时 hide；亮屏且暂停时不自动显示；恢复播放后 show |
| 播放中撤权 | AppOps deny：回调在主线程，`lyrics consumer release` + `window hide`，窗口消失 |
| 重新授权 | allow 后重新 acquire，播放中后台再次 show |
| 终止服务 | `am stopservice`：`window hide reason=controller stop`，`dumpsys window` 无 DesktopLyrics |
| 切歌 | 窗口随旧曲 hide，新曲有可用行且 isPlaying 后重新 show；新曲无歌词则不显示 |
| 无歌词/冷启动暂停 | 不创建窗口（PartC 无匹配歌词时无窗口；服务停止后 `dumpsys window` 无 DesktopLyrics） |

**回归与构建**

- `./gradlew :app:testDebugUnitTest`：**311 个测试，0 失败**（CP2 300 + 本轮 11 个显示策略测试）。
- `./gradlew :app:assembleDebug` 成功；`git diff --check` 通过。
- 截图：[设置开关](screenshots/desktop_lyrics_cp3_settings.png)、[拒绝授权提示](screenshots/desktop_lyrics_cp3_permission.png)、[桌面窗口](screenshots/desktop_lyrics_cp3_home.png)。

**已知限制 / 复审重点**

- 本轮窗口只是深色底 + 当前行，固定底部居中；透明背景、对比度、拖动、锁定/穿透、位置恢复按 CP4。
- 未在 26–29 真机验证兼容路径；未测多显示器/多窗口、带 PIN 的真实锁屏、真实队列播完/错误与写入失败注入。
- 窗口在 App 前台永远隐藏（CP1 取舍）；暂停保留仅限「同曲窗口已经显示」。切歌/前台/锁屏后必须等 `isPlaying` 恢复才重新显示。
- AppOps 监听只在播放服务存活时生效；服务未启动时由设置页在恢复时复核授权。
- `desktopLyricsEnabled` 属于设备本地设置，不参与归档/备份。

#### CP3 审查结论（2026-12-05）

**需返工，暂缓 CP4。** 审查范围为 `cf1a12b..df2f8e6`。独立执行 `./gradlew --offline :app:testDebugUnitTest --rerun`，311 项通过，无失败或跳过。`git diff --check` 通过。服务持有窗口、AppOps 复核及销毁清理已接入，Room 和归档格式无差异。本轮独立验证为源码和单测，模拟器结果沿用交付记录。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P2 | **授权期间重建会丢失开启请求。** `SettingsScreen.kt:512–542` 把 `awaitingPermission` 存在设置列表行的 `remember` 中。用户打开系统授权页后若 Activity 重建，返回时即使 `canDrawOverlays` 已为 true，待处理标记也会回到 false，开关停在关闭。 | 保留待处理授权状态至一次结果消费。授权页期间重建 Activity，授予后返回应只开启一次，拒绝后保持关闭并有提示。连续触发入口时只打开一个系统授权页。 |
| P2 | **前台 Activity 重建可被误判成退到桌面。** `AppVisibility.kt:23–33` 在最后一个 Activity STOP 时立即发出 false，旧 Activity 重建时也走这条分支。`DesktopLyricsController.kt:209–218` 收到变化就重新渲染。播放中旋转或重建主题时，只要窗口其他条件成立，就会尝试添加桌面歌词，等新 Activity START 再移除。 | 同一前台会话重建期间保持隐藏。用旋转或主题切换验证期间无 add/show，同时按 Home 后仍能显示，返回 App 后清理。 |
| P2 | **逐行写入诊断缓冲。** `DesktopLyricsController.kt:336–339` 每次字幕文字变化都记日志，违背 CP1 R8 以及项目的诊断日志约定。 | 只记录窗口显示、隐藏、授权变化和失败等状态。验证连续切换歌词行时仍更新文字，诊断日志中无逐行记录。 |

复审时请补真实播放器的队列播完、错误及重试证据。纯策略用例只验证最终布尔条件，交付记录中的模拟器测试尚未覆盖 Media3 事件接线的这三条路径。API 26–29、带 PIN 的锁屏与 OEM 差异按设备可得性标注验证结果。

#### CP3 返工交付（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `df2f8e6`（CP3 审查范围）→ `b222575`（返工代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | `SettingsScreen.kt`、`AppVisibility.kt`、`DesktopLyricsController.kt`、新增 `AppVisibilityTest.kt`；新增走查截图 `desktop_lyrics_cp3_error_recovery.png` |
| 未改动 | 窗口显示策略、服务接线、Room/归档；仍不产出 APK/ZIP（CP5） |
| 验证方式 | `./gradlew :app:testDebugUnitTest`、`:app:assembleDebug`、AVD API36 模拟器、Logcat、`dumpsys window`、`git diff --check` |
| 未测项 | API 26–29、带 PIN 的真实锁屏、OEM 悬浮窗差异、重试彻底失败后的手动恢复 |

**逐条返工**

| 复审发现 | 处理 |
| --- | --- |
| P2 授权期间重建丢失开启请求 | 把 `pendingOverlayPermission` 从设置行内部 `remember` 提到 `SettingsScreen` 顶层 `rememberSaveable`；`requestOverlayPermission()` 在 pending 时直接返回，保证连续入口只打开一个系统授权页。`LifecycleResumeEffect(settings.desktopLyricsEnabled)` 在返回/重建后以 `canDrawOverlays` 为准：授予则只开启一次，拒绝则关闭并提示；权限失效同样自动关闭。 |
| P2 前台 Activity 重建误判后台 | `AppVisibility` 在最后一个 Activity STOP 时检查 `activity.isChangingConfigurations`：配置变更造成的 STOP 保持前台，等新 Activity START；新增 `shouldReportBackground()` 纯函数与 4 个测试。 |
| P2 逐行写诊断缓冲 | 删除 `showOrUpdate` 内的逐行 `line update` 日志；`DesktopLyrics` 只保留控制器启停、窗口 show/hide、授权变化、屏幕/锁屏、播放 end/stop/error、添加/移除失败等状态。 |

**实际播放器事件证据（AVD API36）**

队列播完（PartC 已导入本地 LRC，Home 后窗口可见）：

```text
15:32:03.891 [DesktopLyrics] window show track=6
15:32:06.942 [Play] queue ENDED index=2 size=3
15:32:06.957 [DesktopLyrics] playback ended → hide
15:32:06.990 [DesktopLyrics] window hide reason=conditions
# dumpsys window: 0 个 DesktopLyrics
15:32:22.953 [DesktopLyrics] window show track=6   # 媒体键重播后恢复
15:32:22.956 [Play] isPlaying=true index=2 pos=21ms
```

播放失败与重试（断网后 seek 到未缓冲位置，窗口已可见；Media3 自动重试成功）：

```text
15:34:57.167 [DesktopLyrics] window show track=5
15:34:57.223 [Play] player ERROR code=2000 name=ERROR_CODE_IO_UNSPECIFIED index=1 source=ONLINE
15:34:57.229 [DesktopLyrics] playback error ERROR_CODE_IO_UNSPECIFIED → hide
15:34:57.234 [DesktopLyrics] window hide reason=conditions
15:34:57.255 [Play] audio BUFFERING index=1 pos=10ms playWhenReady=true
15:34:58.209 [DesktopLyrics] window show track=5
15:34:58.210 [Play] audio READY index=1
15:34:58.214 [Play] isPlaying=true index=1 pos=31ms
```

该轮错误发生在窗口可见时：controller 先收到 `playback error` 并 hide，Media3 重试成功后窗口自动恢复，`dumpsys window` 重新出现 DesktopLyrics。恢复后的窗口截图见 [恢复后的窗口](screenshots/desktop_lyrics_cp3_error_recovery.png)。

**Activity 重建与诊断日志复验**

- 播放中执行 `cmd uimode night yes` 触发配置变更：Logcat 无 `visibility foreground=false`、无 `DesktopLyrics window show`；Home 后窗口仍能显示，返回 App 正常清理。
- 授权页前台期间执行 `cmd uimode night no` + 授权 allow，返回后设置由 false 变 true（`[Settings] desktop lyrics enabled=true`），待处理标记未丢失。
- 连续切换歌词行时窗口文字更新，但 `[DesktopLyrics]` 日志没有逐行记录；仅 show/hide/错误/授权等状态。
- 拒绝路径仍保持关闭并提示；连续触发入口被 pending 守卫拦截。

**回归与构建**

- `./gradlew :app:testDebugUnitTest`：**315 个测试，0 失败**（CP3 311 + 4 个 AppVisibility 测试）。
- `./gradlew :app:assembleDebug`、`git diff --check` 通过。
- 截图：[恢复后的窗口](screenshots/desktop_lyrics_cp3_error_recovery.png)。

**已知限制 / 复审重点**

- 未在 API 26–29/真机 OEM 验证；未测带 PIN 的锁屏。
- 播放失败证据来自断网 seek 触发的 2000 错误：窗口可见时 hide、自动重试后恢复；未注入“重试彻底失败后手动恢复”的独立用例。
- 窗口样式、拖动/锁定仍按 CP4。

#### CP3 复审结论（2026-12-05）

**通过，可以进入 CP4。** 复审范围为 `df2f8e6..33b38ea`。独立执行 `./gradlew --offline :app:testDebugUnitTest --rerun`，315 项全部通过，无失败或跳过。`git diff --check` 通过。

- 授权待处理状态移到设置页保存，重复触发有入口守卫，返回时以系统实际授权为准。
- 前台 Activity 因配置变化重建时维持前台状态。正常退到桌面仍可触发窗口显示。
- 当前行更新已移除逐行日志。交付的 API 36 模拟器日志覆盖队列播完时隐藏、重播后恢复，以及播放失败时隐藏、自动重试后恢复。本轮复审采用源码、单测及交付日志核对。

API 26–29、带 PIN 的真机锁屏、OEM 差异和重试耗尽后的手动恢复留到 CP5。CP4 按既定范围验收拖动、位置恢复和锁定后的触摸穿透。

### CP4 · 完成桌面交互

接入 CP2 的真实歌词，用透明背景及有对比度的文字显示当前行。拖动只响应窗口区域，位置限制在可见范围；旋转或改变显示尺寸后校正位置。设置提供锁定、解锁及恢复默认位置。验证长句、大字号、明暗壁纸，录制拖动、锁定后点击下方应用、设置解锁全过程。检查切歌及行更新不会重新添加窗口或抢焦点。

#### CP4 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `33b38ea`（CP3 通过）→ `dda1ce0`（CP4 代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | `DesktopLyricsController.kt`、新增 `DesktopLyricsPosition.kt`、`SettingsScreen.kt`、`SettingsViewModel.kt`、`AppSettings`、`SettingsRepository`/Impl、`PlaybackService.kt`；新增 `DesktopLyricsPositionTest.kt`；新增 6 张走查截图 |
| 未改动 | Room/schema、归档/备份格式、`PlaybackContracts.kt`；仍不产出 APK/ZIP（CP5） |
| 设备 | AVD `biliaudio_api36`（`sdk_gphone64_x86_64`，Android 16 / API 36）；未录屏，保留 Logcat、SharedPreferences 与截图 |
| 验证方式 | `./gradlew :app:testDebugUnitTest`、`:app:assembleDebug`、模拟器走查、`dumpsys activity`/`dumpsys window`、`git diff --check` |
| 未测项 | API 26–29、真机 OEM、多显示器、显示挖孔/系统 inset 边界、跨进程重启的位置恢复、锁定时输入法焦点、真实录屏；release/R8 与 dist 留 CP5 |

**实现**

- **视觉**：窗口从纯深色底改为 `0x66000000`（40% 黑）圆角透明底，白色 18sp 文字 + 黑色阴影；最多两行、末行省略，长句不撑出屏幕。背景随壁纸透出，明暗壁纸均保持文字对比度。
- **拖动**：触摸监听只挂在窗口 TextView 上；`FLAG_NOT_TOUCH_MODAL` 保证窗口外触摸继续下传。移动时按屏幕尺寸减视图宽高夹在可见范围；松手后保存归一化 `(x, y)` 到设备本地设置。
- **位置恢复**：新增 `desktopLyricsPoint()` 纯函数；无保存值时默认底部居中（离底 240dp），有保存值时按新屏幕/新视图尺寸映射并夹紧。显示变化监听 `DisplayManager`，字体/方向配置通过 `ComponentCallbacks` 更新字号、最大宽度和位置。
- **锁定**：设置页新增「锁定位置」开关和「恢复默认位置」；锁定写入 `desktopLyricsLocked`，窗口加 `FLAG_NOT_TOUCHABLE` 并把 `LayoutParams.alpha` 设为 0.75（低于 Android 12+ 默认 0.8 遮挡阈值）；解锁移除标志并恢复 alpha=1。锁定状态下窗口内点击穿透到下方应用，解锁状态窗口内触摸被消费、窗口外仍下传。
- **字体/大字号**：字号按 `18sp × fontScale` 实时计算；系统字体比例变化时更新 TextView、最大宽度和位置，窗口无需重建。
- **会话/生命周期**：沿用 CP3 的显示条件与单实例逻辑；行更新仅 setText，不重新 addView；`FLAG_NOT_FOCUSABLE` 保证不抢焦点。锁定与位置均为设备本地设置，不进入归档/备份。

**走查记录（AVD API36）**

| 场景 | 结果 |
| --- | --- |
| 默认位置 | 窗口底部居中、位于桌面图标上方；透明底可见壁纸，文字可读 |
| 拖动 | 窗口从底部拖到左上/右下，位置随手指移动；松手后 SharedPreferences 写入归一化 x/y；窗口外触摸不受窗口影响 |
| 位置恢复 | 窗口隐藏/重新显示后按保存的 x/y 恢复；越界位置被夹回屏幕内；跨进程重启未单独走查 |
| 恢复默认 | 设置「恢复默认位置」清除 x/y（SharedPreferences 仅余 enabled/locked），窗口回到默认位置 |
| 锁定穿透 | 锁定后 Home 窗口位于图标上方，点击窗口区域由桌面/Chrome 接收：`topResumedActivity` 变为 `com.android.chrome/...FirstRunActivity` |
| 解锁 | 设置关闭锁定后 alpha 恢复；窗口内点击被消费（仍停留桌面），窗口可再次拖动 |
| 旋转 | 保持锁定/保存位置旋转到横屏，窗口重新映射到横屏可见区域，未越界 |
| 长句 | 导入长中文 LRC 后显示两行，第二行以省略号结束，窗口未超出屏幕 |
| 大字号 | 窗口显示时切 `font_scale=1.4`，文字实时放大、窗口宽度/位置重算，仍保持两行省略 |
| 明暗壁纸 | 深色桌面与 Chrome 浅色页均截图；40% 黑底 + 白字阴影在两种背景可读 |
| 行更新/切歌 | 连续切行时 Logcat 只有一次 `window show`，无重复 `addView`；切歌沿用 CP3 的隐藏/恢复路径 |

**证据**

- SharedPreferences：拖动后 `desktop_lyrics_x/y` 写入；恢复默认后两项被移除。
- 锁定：`desktop_lyrics_locked=true`；点击穿透后 `dumpsys activity` 显示 Chrome `FirstRunActivity` 前台。
- 解锁：`desktop_lyrics_locked=false`；窗口内点击后仍为 Launcher，随后拖动位置再次写入。
- 截图：[默认窗口](screenshots/desktop_lyrics_cp4_default.png)、[长句](screenshots/desktop_lyrics_cp4_long.png)、[浅色壁纸/Chrome](screenshots/desktop_lyrics_cp4_light.png)、[锁定穿透](screenshots/desktop_lyrics_cp4_locked_passthrough.png)、[横屏](screenshots/desktop_lyrics_cp4_landscape.png)、[大字号](screenshots/desktop_lyrics_cp4_bigfont.png)。

**回归与构建**

- `./gradlew :app:testDebugUnitTest`：**320 个测试，0 失败**（CP3 315 + 5 个位置计算测试）。
- `./gradlew :app:assembleDebug` 成功；`git diff --check` 通过。

**已知限制 / 复审重点**

- 未在 API 26–29、真实 OEM 设备、多显示器验证；窗口可拖到状态栏/导航栏区域（仍算屏幕可见范围），未单独处理系统 inset。
- 未录屏；拖动/锁定/解锁以截图、SharedPreferences 和 `dumpsys activity` 记录。锁定穿透使用固定 alpha=0.75，若设备开发者选项把最大遮挡透明度调低需 CP5 复测。
- 透明底为 40% 黑而不是完全无底；这是为长句/明暗壁纸可读性保留的可读底。若用户要求完全透明，CP5 再按对比度取舍。
- 未验证锁定状态下键盘/输入法焦点、无障碍拖动和横竖屏切换动画。

#### CP4 审查结论（2026-12-05）

**需返工，暂缓 CP5。** 复审范围为 `33b38ea..95243df`。独立运行 `./gradlew --offline :app:testDebugUnitTest --rerun`，320 项全部通过，无失败或跳过。`git diff --check` 通过。以下来自源码核对，模拟器表现采用交付记录。

| 优先级 | 发现与证据 | 复验条件 |
| --- | --- | --- |
| P1 | **拖动时窗口更新失败可中断应用。** `DesktopLyricsController.kt:505–515` 的 `ACTION_MOVE` 在主线程直接调用 `updateViewLayout`，缺少窗口已失效时的异常处理。另两条更新路径虽捕获异常，却在调用前改写缓存参数（第 449–487 行），因此后续可能误判锁定或位置已经应用。 | 统一处理窗口更新失败，终止当前拖动并清理失效窗口，播放继续。验证撤权或窗口失效发生于拖动过程中，并验证失败后重新创建仍正确应用锁定及保存位置。 |
| P2 | **锁定穿透只验证了默认透明度阈值。** 同文件第 449–461、633 行固定 alpha 为 0.75。API 31+ 存在可查询的当前阈值，固定值高于系统阈值时，底下应用可能接不到点击。初次 `addView` 也应直接带上锁定参数，目前是先按可触摸窗口添加再更新。 | 首次添加就应用锁定参数，API 31+ 按系统阈值约束窗口 alpha。验证窗口首次出现后点击覆盖区，底下应用仍收到点击。 [Android InputManager](https://developer.android.com/reference/android/hardware/input/InputManager#getMaximumObscuringOpacityForTouch()) |
| P2 | **拖动和恢复按整块显示范围换算。** 同文件第 469–484、506–542、561–568 行只取窗口 bounds 宽高，未计系统栏和挖孔 inset。现有位置单测也只覆盖整矩形。 | 拖动、保存和恢复使用与窗口布局一致的可用区域。在四个角拖到边界，换横屏与大字号后仍能看全并再次抓住窗口。至少覆盖有系统栏或挖孔的布局。 [Android WindowMetrics](https://developer.android.com/reference/android/view/WindowMetrics#getBounds()) |

补一段短录屏串起拖动、锁定后点击下方应用、回设置解锁，并附设备与系统版本。API 26–29、真实 OEM 与跨进程恢复仍留 CP5 验证。

#### CP4 返工交付（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `95243df`（CP4 审查范围）→ `73aa0da`（返工代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | `DesktopLyricsController.kt`、`DesktopLyricsPosition.kt`、`DesktopLyricsPositionTest.kt`；新增 1 段交互录屏与 4 张 inset 走查截图 |
| 未改动 | CP3 的授权/前后台/播放事件接线、Room/归档；仍不产出 APK/ZIP（CP5） |
| 验证方式 | `./gradlew :app:testDebugUnitTest --rerun-tasks`、`:app:assembleDebug`、AVD API36、Logcat、`dumpsys window/activity/media_session`、录屏 |
| 未测项 | API 26–29、真实 OEM、物理挖孔设备、多显示器、跨进程位置恢复、锁定时输入法焦点；release/R8 与 dist 留 CP5 |

**逐条返工**

| 复审发现 | 处理 |
| --- | --- |
| P1 拖动更新失败可中断应用 | 锁定/位置/拖动三条 `updateViewLayout` 路径统一走 `updateWindowParams()`：先复制 `LayoutParams`，更新成功后才替换缓存；异常时记录 `window update FAILED`、清理失效窗口并 5 秒退避。拖动前检查 `windowView===view`，撤权/系统回收后不再对旧 view 更新。 |
| P2 锁定穿透依赖固定透明度 | API31+ 从系统 `config_maximumObscuringOpacityForTouch` 读取实际阈值（AVD 为 0.8），锁定 alpha 取 `threshold-0.02`（0.78）；`createLayoutParams(lockedAtAdd)` 在首次 `addView` 前就写入 `FLAG_NOT_TOUCHABLE` 与 alpha。读不到时退回 0.8，并记录阈值/alpha。 |
| P2 位置按整块屏幕换算 | 用 `WindowManager.currentWindowMetrics.windowInsets` 的 `systemBars()+displayCutout()` 得到全局安全区域；overlay 的 `LayoutParams.x/y` 以系统 parent frame 局部坐标保存，因此位置/拖动/保存都使用“可用区域局部坐标”，避免重复加状态栏。旋转/字体/inset 变化经 Display/ComponentCallbacks/Insets 监听重算；位置纯函数新增 inset/边角测试。 |

**复验证据（AVD API36）**

- **窗口更新失败与撤权**：播放中从窗口内开始 4 秒拖动，1 秒后 `appops deny`。进程仍存活，MediaSession 保持 `PLAYING(3)`，窗口被清理（`dumpsys window` 0 个 DesktopLyrics），无 FATAL；授权回调后窗口恢复。失败路径本身由 `updateWindowParams` 的 `runCatching` + 清理 + 退避兜底。
- **锁定阈值与首次添加**：控制器日志 `threshold=0.8 lockedAlpha=0.78000003`；窗口首次添加日志 `window show ... locked=true alpha=0.78000003`。锁定窗口覆盖 Gmail 图标时点击，`topResumedActivity` 变为 `com.google.android.gm/.welcome.WelcomeTourActivity`，确认首次锁定参数即可穿透。
- **系统栏/边角**：`safe=0,63,1080,1857`。拖到左上后 frame `[0,63][519,184]`，拖到右下后 frame `[561,1736][1080,1857]`，均在 parent frame `[0,63][1080,1857]` 内；大字号 1.4 时 frame `[386,1708][1080,1857]`；横屏 parent `[0,63][1920,1017]`、窗口 frame `[1226,868][1920,1017]`。四角由同一可用区域函数夹紧。
- **拖动/位置保存**：拖动后 SharedPreferences 保存归一化 x/y；恢复默认清空位置；大字号和旋转后按可用区域重新映射，窗口完整可见。
- **行更新/切歌**：沿用 CP3 的单实例 `setText` 路径，窗口首次 show 后不因行更新重复 `addView`。

**录屏**

[CP4 交互录屏](screenshots/desktop_lyrics_cp4_interaction.mp4)（21.9 秒，3.8MB，AVD `biliaudio_api36` / Android 16 / API 36）：从桌面窗口开始拖动到 Messages 图标位置，进入设置锁定，返回桌面点击窗口区域打开 Messages，再回设置解锁。录屏包含窗口移动、锁定开关和穿透结果。

**截图**

[左上边界](screenshots/desktop_lyrics_cp4_inset_topleft.png)、[右下边界](screenshots/desktop_lyrics_cp4_inset_bottomright.png)、[大字号](screenshots/desktop_lyrics_cp4_inset_font.png)、[横屏](screenshots/desktop_lyrics_cp4_inset_landscape.png)。

**回归与构建**

- `./gradlew :app:testDebugUnitTest --rerun-tasks`：**322 个测试，0 失败**（CP4 交付 320 + 2 个新增 inset/边角测试）。
- `assembleDebug`、`git diff --check` 通过。

**已知限制 / 复审重点**

- API 26–29 使用 legacy root insets + DisplayCutout 分支，未在设备上验证；物理挖孔、OEM 与多显示器留 CP5。
- 锁定阈值读取系统资源；若 OEM 使用非标准阈值或隐藏 API，需以真机复测。
- 跨进程位置恢复、锁定时输入法焦点与无障碍拖动未单独走查。
- 录屏为模拟器输出，未覆盖 API 26–29/OEM。

#### CP4 复审结论（2026-12-05）

**还需修正锁定透明度，暂缓 CP5。** 复审范围为 `95243df..944d0d3`。独立运行 `./gradlew --offline :app:testDebugUnitTest --rerun`，322 项全部通过，无失败或跳过。`git diff --check` 通过。

窗口更新现在统一捕获异常，成功才替换参数，失效时清理并退避。安全区域已统一用于拖动、保存及恢复。抽查了 21.9 秒 AVD 录屏，确认包含桌面歌词移位、设置锁定、进入 Messages 和返回解锁。实际撤权与贴边结果采用交付的模拟器记录。

**P2 · 系统实际穿透阈值仍未读取。** `DesktopLyricsController.kt:94–95, 745–760` 查找系统资源并在失败时退回 0.8。Android 输入框架的实际阈值来自运行时设置，因此交付里默认设备的 0.8 日志无法验证取值正确。计算中的 0.1 下限在系统阈值低于 0.1 时也会超出阈值。已核对本机 API 36 和 37 的 SDK 均公开 `InputManager.getMaximumObscuringOpacityForTouch()`。 [Android InputManager](https://developer.android.com/reference/android/hardware/input/InputManager#getMaximumObscuringOpacityForTouch()) [AOSP 输入设置](https://android.googlesource.com/platform/frameworks/base.git/+/main/core/java/android/hardware/input/InputSettings.java)

返工只需修正阈值读取和边界。API 31+ 用公开接口，在首次添加锁定窗口或切换到锁定时取当前值，保证 alpha 始终不高于系统阈值。补非默认阈值的实际点击或取值证据，以及 0 到 0.1 的计算测试。现有更新失败、边界位置和录屏可沿用。

#### CP4 第二次返工交付（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `944d0d3`（CP4 复审范围）→ `2e748be`（阈值返工代码/测试）→ 本文件所在的 docs 提交 |
| 改动路径 | `DesktopLyricsController.kt`、`DesktopLyricsPosition.kt`、新增 `DesktopLyricsLockAlphaTest.kt` |
| 未改动 | 拖动异常清理、安全区域/边界位置、录屏与其余 CP4 行为沿用上一轮交付 |
| 验证方式 | `./gradlew :app:testDebugUnitTest`、`:app:assembleDebug`、AVD API36、`settings put global maximum_obscuring_opacity_for_touch`、Logcat |
| 未测项 | API 26–29、真实 OEM、物理挖孔、跨进程位置恢复、锁定时输入法焦点；release/R8 与 dist 留 CP5 |

**逐条返工**

| 复审发现 | 处理 |
| --- | --- |
| P2 仍读取系统资源并回退 0.8，未读取输入框架当前阈值；0.1 下限可能高于低阈值 | API 31+ 改用公开 `InputManager.getMaximumObscuringOpacityForTouch()`。首次添加锁定窗口、设置切换锁定都调用 `resolveMaxObscuringOpacity()` 取实时值；`lockedAlphaForThreshold()` 使用 `threshold - 0.001`，不再设 0.1 下限，阈值 0 时 alpha=0。阈值非法/服务不可用时回退 1.0（低版本无此限制），API 31+ 正常路径不依赖资源或固定 0.8。 |

**非默认阈值验证（AVD API36）**

- `adb shell settings put global maximum_obscuring_opacity_for_touch 0.4` 后，控制器启动日志：
  `threshold=0.4 lockedAlpha=0.39900002`。
- 设置页切换锁定并返回桌面，窗口首次添加日志：
  `window show ... locked=true alpha=0.39900002`；`dumpsys window` 的 `mAttrs ... alpha=0.39900002`，低于实际阈值 0.4。
- 验证完成后恢复 `maximum_obscuring_opacity_for_touch=0.8`。
- 阈值边界由 `DesktopLyricsLockAlphaTest` 覆盖：0、0.0005、0.05、0.1、0.8 及非法值，确保计算结果始终不超过阈值且不会把低阈值抬高到 0.1。

**回归与构建**

- `./gradlew :app:testDebugUnitTest`：**325 个测试，0 失败**（上一轮 322 + 3 个锁定透明度测试）。
- `assembleDebug`、`git diff --check` 通过。
- 22 秒 CP4 交互录屏沿用 [上一轮录屏](screenshots/desktop_lyrics_cp4_interaction.mp4)：拖动、锁定后点击下方应用、回设置解锁。

**已知限制**

- 非默认阈值验证为取值 + 首次锁定 alpha 证据；没有再次录屏点击 0.4 alpha 下的下方应用（默认 0.8 的点击穿透已录屏验证）。
- API 26–29、OEM 自定义阈值、物理挖孔与跨进程位置恢复留 CP5。

#### CP4 第二次复审（2026-12-05）

**通过，可以进入 CP5。** 核对范围为 `944d0d3..107cb91`，独立重跑全量单测，325 项通过，无失败或跳过。`git diff --check` 通过。

首次添加锁定窗口及应用锁定状态时，通过公开 InputManager 接口取当前阈值。计算覆盖 0 至 0.1 的低值。交付的 API 36 日志和窗口参数显示，系统阈值设为 0.4 时实际 alpha 为 0.399。默认阈值下的跨应用点击由上一轮录屏覆盖，本轮未独立复跑设备交互。CP5 验收记录继续标注非默认阈值下的实际点击和低版本设备覆盖情况。如果输入服务无法返回有效阈值，当前会退回按 1.0 计算，触摸穿透在该异常路径没有设备验证。

### CP5 · 回归与交付

对照 CP1 状态表逐项记录结果。重点实测从未打开播放页就后台播放、暂停后跳播、切换歌词来源、网络失败、进程重启、通知栏切歌，以及原播放页歌词正常。至少记录一个真实设备的跨应用行为；无法实测的组合写明。更新歌词专题、权限说明、项目状态与变更记录。执行全量单测及 assembleRelease，核验 dist 的版本化 APK 和源码 ZIP、提交与 annotated tag。审查者复核测试、安装包与已知限制，再记录最终结论。

#### CP5 交付证据（2026-12-05）

**交接信息**

| 项 | 值 |
| --- | --- |
| 起止提交 | `107cb91`（CP4 第二次返工通过）→ 本次版本/文档提交 → annotated tag `v0.97.0` |
| 版本 | `versionCode 142` / `versionName 0.97.0`；release APK 使用既有 Android Debug 签名（与历史发行一致） |
| 交付产物 | `dist/biliaudio-v0.97.0-release.apk`、`dist/biliaudio-v0.97.0-source.zip`；`dist/` 不进 git |
| APK | 约 3.5MB；SHA-256 `c9854084aa440dc65cf16dc5f039cc2ddb931db36d4f0e06221157d7472b46b1`；签名证书 SHA-256 `cece2d5117740ee27a0b34eac5ae0ec38b44141448fb63021cce8cc04430f6b8` |
| 设备 | AVD `biliaudio_api36`（`sdk_gphone64_x86_64`，Android 16 / API 36）；**未取得真实设备**，真机/OEM 结果按未测记录 |
| 验证方式 | `./gradlew :app:testDebugUnitTest --rerun-tasks`、`:app:assembleRelease`、release 安装启动、`aapt`/`apksigner`、Logcat、`dumpsys window/activity/media_session`、截图 |

**构建与产物**

- `./gradlew :app:testDebugUnitTest --rerun-tasks`：**325 个测试，0 失败**。
- `./gradlew :app:assembleRelease` 成功（R8 + lintVitalRelease）；release APK 安装到 API36 后显示 `versionCode=142 / versionName=0.97.0`。
- `apksigner verify --print-certs` 通过，签名证书与历史 debug 签名一致。
- 源码 ZIP 由 tag `v0.97.0` 通过 `git archive` 生成；产物实际写入 `dist/` 后才算交付完成。

**CP1 状态表回归**

| 条件/退出路径 | CP5 结果 |
| --- | --- |
| 默认关闭 / API 26+ | 设置「桌面歌词」默认关闭；API36 显示入口，24–25 由代码隐藏（未设备覆盖） |
| 悬浮窗授权 | 授权 allow 后窗口可显示；AppOps 撤权时窗口移除、消费者释放、播放继续；拒绝保持关闭（CP3 证据） |
| App 前后台 | Home/其他应用时显示；回到 App 立即隐藏；外部 Activity 计为后台（CP5 Chrome + CP3） |
| 锁屏/息屏 | CP3 实测息屏 hide、亮屏暂停不显示、恢复播放 show；未复跑带 PIN 真锁屏 |
| 暂停 | CP5 release 背景暂停后窗口保留（`window` 数量仍为 3） |
| 停止/播完/错误 | CP3 实际 Media3 队列 ENDED、error→hide、重播/重试→show；CP5 未重复注入错误 |
| 歌词可用性/来源 | 无同步行/关闭歌词时隐藏；CP5 手动切在线源（`manual select ... source=PartCc - Woye`）后由同一会话驱动；切源加载期间无可用行时窗口保持隐藏 |
| 切歌 | CP3 队列自动切歌隐藏旧曲、恢复新曲；CP5 进程重启后恢复当前曲。通知栏切歌未单独取得成功证据（见未测项） |
| 服务销毁/授权撤销 | CP3 `am stopservice` 清理窗口；AppOps deny 清理；本次 release 未重复停服务 |
| 拖动/锁定/位置 | CP4 录屏与 AVD 走查通过；v0.97.0 release 继承同一代码 |
| 原播放页歌词 | CP5 release 歌词页正常显示本地长句与第二行；桌面窗口在前台为 0（截图链接见下） |

**重点回归记录**

- **从未打开播放页就后台播放**：release 冷启动恢复暂停会话，从首页迷你条起播后立即 Home；窗口显示 `track=6`，未进入播放页。
- **暂停保留**：背景播放中暂停，窗口保留同曲当前行；未自动隐藏。
- **跳播/定位**：release 前景执行 `cmd seek index=2 target=62999ms` 后恢复播放并 Home，窗口按新位置显示（`window show track=6`）。
- **进程重启**：force-stop 后重新启动、起播、Home；窗口按保存位置和锁定状态恢复（`window show ... locked=true alpha=0.799`）。
- **歌曲来源切换**：本地长句导入与在线手动选源均可用；在线候选加载期间无当前行时窗口隐藏，不添加空窗口。
- **跨应用**：窗口显示在 Chrome 浅色页上方（截图），服务保持播放；锁定穿透录屏见 CP4。
- **原歌词页**：release 播放页歌词页正常显示本地长句和下一行。

**截图**

[release 背景窗口](screenshots/desktop_lyrics_v0970_background.png)、[Chrome 跨应用](screenshots/desktop_lyrics_v0970_cross_app.png)、[原歌词页](screenshots/desktop_lyrics_v0970_lyrics_page.png)。

**文档更新**

- `docs/CHANGELOG.md`：v0.97.0。
- `docs/PROJECT_STATUS.md`：版本、功能矩阵、当前离线。
- `docs/LYRICS.md`：桌面歌词数据流、授权、显示条件、交互与边界。
- `docs/DEBUGGING.md`：桌面歌词排障顺序与 `DesktopLyrics` 状态。
- `AGENTS.md`：当前版本与 325 单测。
- 本计划：CP5 证据。

**未测项 / 复审重点**

- **没有真实设备**：真机 OEM、物理挖孔、带 PIN 锁屏、通知栏切歌、锁定时输入法焦点未验证。
- API 26–29 legacy window context/insets 分支未在设备覆盖。
- 通知栏切歌在 release 会话中 `media_session dispatch next` 未触发切歌，未取得独立 release 证据；CP3 的队列自动切歌/切换路径已覆盖服务接线。需要在有真实设备的验收中补测。
- 非默认透明阈值只记录了 0.4 的取值/首次 addView alpha，没有在 0.4 下重复点击穿透录屏；默认 0.8 录屏通过。
- release 包安装后未执行完整 UI 手工回归的每个 CP1 分支；部分分支沿用 CP3/CP4 的 AVD 证据（已在上表标注）。

#### CP5 审查结论（2026-12-05）

**产物核验通过，CP5 待补真机验收。** 核对范围为 `107cb91..c23d9df`。`git diff --check` 通过。annotated tag `v0.97.0` 指向 `c23d9df`。APK 包名、版本号、签名证书和 SHA-256 均与交付记录一致，且与 Release 输出逐字节一致。源码 ZIP 完整性通过，SHA-256 与按该 tag 和相同目录前缀重新生成的归档一致。

API 36 的 Release 截图显示歌词出现在 Chrome 上方，已有测试报告含 325 项通过。独立重跑全量单测与 Release 构建的自动权限审核两次超时。计划要求的真机跨应用验证尚缺。通知栏切歌只有未触发记录，暂停后跳播也仅有前台跳播再恢复播放的记录。低版本、带 PIN 的锁屏与非默认透明阈值下的实际点击穿透继续按设备覆盖记录。

发版前复核已独立重跑全量单测与 `assembleRelease`，325 项全部通过，Release 构建成功。逐项比较 APK 内容，`dist` 中的原交付包与重建包仅有 Git 修订号元数据差异，应用内容一致。v0.96.1 与 v0.97.0 的签名证书一致，原交付包的校验值继续有效。ADB 未连接真机。

用 `dist` 原包在 API 36 模拟器覆盖安装并冷启动成功。后台打开实际通知栏，点击上一首使 PartC 切到 PartB，MediaSession 确认为播放中，桌面歌词窗口显示 PartB。再从通知栏暂停并拖动进度条，MediaSession 保持暂停，位置由约 21 秒跳至 48.818 秒，桌面歌词窗口仍保留。此前两项缺少直接证据的操作已补到模拟器覆盖，真机验收仍待补。
