# Android 桌面歌词实施与审查计划

基线 v0.96.1。目标是播放时回到桌面或切到其他应用，也能看到与播放页同步的当前歌词。首版默认关闭，仅做逐行显示。暂停时保留当前行，停止播放、锁屏或回到应用时隐藏。无时间轴或找不到歌词时隐藏窗口。位置可拖动，锁定后触摸穿透，可从设置解锁。以上为首版产品取舍，CP1 审查时确认。

## 交接方式

CP1 设计核对已完成（待审查），其余检查点待实施。DeepSeek 每轮只完成一个检查点，然后停下。交接时在本文件对应小节追加起止提交、改动路径、验证命令和结果、未测项；涉及窗口的步骤附设备型号、Android 版本及录屏。唤醒审查时可直接说“按 docs/DESKTOP_LYRICS_PLAN.md 审查 CP2”。审查者对照上次通过的提交检查差异，记录通过或需返工、具体位置和复验结果；通过后再进入下一轮。所有步骤均保留现有数据层结构、归档与备份契约。

### CP1 · 确认状态和所有权

只做设计核对。沿 LyricsViewModel.kt、LyricsParser.kt、PlaybackContracts.kt、PlaybackService.kt 和 AppContainer.kt 标出歌词来源、偏移、曲内时钟、服务销毁及订阅入口。交付一张显示条件表，覆盖开关、悬浮窗授权、前后台、锁屏、播放状态和歌词可用性。核对最低支持系统和目标 SDK。验收看每种退出路径是否都有明确的窗口清理者。

#### CP1 交付证据（2026-12-05，待审查）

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

### CP2 · 得到与播放页一致的歌词行

提取两处可共享的最小歌词读取和当前行定位逻辑。后台运行独立于页面 ViewModel 生命周期。切歌立即清旧行，取消或忽略迟到结果；切换本地/在线来源、调整偏移和跳播均重新定位。相同歌词不随播放进度重复读取或解析。用同一组时间输入核对两端，覆盖首行之前、边界、末行、多 P、单 P 分曲和快切；提交回归测试及结果。

### CP3 · 接通授权与窗口生命周期

设置增加默认关闭的设备本地开关，复用现有设置行；用户主动开启时引导系统悬浮窗授权，返回后重新读取实际授权。使用播放服务管理唯一的系统悬浮窗，只在 CP1 条件满足时添加。关闭、撤权、销毁可重复清理；添加失败不影响播放。诊断日志只记状态转换。验收拒绝、授权后返回、连续开关、播放中撤权、息屏再解锁、终止服务；确认无残留窗口和重复请求。

### CP4 · 完成桌面交互

接入 CP2 的真实歌词，用透明背景及有对比度的文字显示当前行。拖动只响应窗口区域，位置限制在可见范围；旋转或改变显示尺寸后校正位置。设置提供锁定、解锁及恢复默认位置。验证长句、大字号、明暗壁纸，录制拖动、锁定后点击下方应用、设置解锁全过程。检查切歌及行更新不会重新添加窗口或抢焦点。

### CP5 · 回归与交付

对照 CP1 状态表逐项记录结果。重点实测从未打开播放页就后台播放、暂停后跳播、切换歌词来源、网络失败、进程重启、通知栏切歌，以及原播放页歌词正常。至少记录一个真实设备的跨应用行为；无法实测的组合写明。更新歌词专题、权限说明、项目状态与变更记录。执行全量单测及 assembleRelease，核验 dist 的版本化 APK 和源码 ZIP、提交与 annotated tag。审查者复核测试、安装包与已知限制，再记录最终结论。
