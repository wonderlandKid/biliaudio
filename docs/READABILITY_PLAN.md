# 可读性重构与验收

以 v0.113.2 为基线。读者先看页面或状态入口，再按任务进入一个明确的业务区块。保留数据结构、交互、时序、诊断日志和视觉表现。不同目录可并行，合并到同一个工作区后由审查方统一跑回归。

| 阶段 | 入口与目标 | 重点检查 |
| --- | --- | --- |
| R00 | 统计生产 Kotlin 文件及具名函数 | 建立单测与旧版界面基线 |
| R01 | SettingsScreen 按设置分区阅读 | lazy key、入场顺序、弹窗生命周期 |
| R02 | ImportComponents 按来源拆卡片 | 光标、输入法组合区、草稿切换 |
| R03 | AlbumDetailScreen 与 SplitEditorScreen 区分操作和内容 | 菜单、未保存试听、列表定位 |
| R04 | AppNavHost 分开导航注册与播放器管理 | 转场集中定义，保留返回和手势处理顺序 |
| R05 | NowPlayingLyricsPane 区分布局与滚动跟随 | 拖动、回到当前、逐字时间 |
| R06 | ImportViewModel 区分请求准备与异步状态 | 取消、提交、导入来源 |
| R07 | PlaybackEngine 隔离收听统计及淡入淡出 | 防止重复计时，保留取消顺序 |
| R08 | 播放与歌词控制器先查时序测试，再移动独立逻辑 | 保留回调归属，不顺带更改 [CP14](review/CP14.md) 中的历史问题 |
| R09 | 审查差异与可读性，测试、Lint、Release 交付 | 对比新旧版本，说明残留风险 |

## 审查方法

- 生产 Kotlin 只统计 app/src/main/java。以 Kotlin PSI 的 KtNamedFunction 源文本计行，含注解和局部具名函数，参数只数显式值参数。基线 199 文件、41,168 行，超过 800 行的文件 11 个，超过 150 行的函数 13 个，其中超过 300 行的 5 个，超过 10 个参数的函数 11 个。
- 普通函数超过 80 行、Composable 超过 150 行、文件超过 600 行、参数超过 10 个或嵌套超过四层时重点审查。先找独立职责和真正的状态所有者。禁止用压缩排版、无意义转发或万能上下文满足数字。
- 对保留长函数的情况记录原因。优先复用已有守卫，无需为了历史超限引入新的强制构建依赖。

## R09 结果（v0.113.3）

| 指标 | v0.113.2 | v0.113.3 |
| --- | ---: | ---: |
| 生产 Kotlin 文件数 | 199 | 229 |
| 生产 Kotlin 行数 | 41,168 | 42,289 |
| 超过 800 行的文件 | 11 | 4 |
| 超过 300 行的函数 | 5 | 2 |
| 超过 150 行的函数 | 13 | 12 |
| 超过 10 个参数的函数 | 11 | 8 |

### 按任务找代码

以下路径相对于 [应用源码](../app/src/main/java/com/wonderlandkid/biliaudio/)。行数指具名函数，计算包含函数声明和关联注释。

- 调整设置顺序看 ui/settings/SettingsScreen.kt（495 → 245 行）。卡片按账号、播放、偏好、桌面歌词、备份分开。授权、文件选择和弹窗开关由页面持有，避免跟着列表项离开组合。
- 编辑导入字段看 ui/imports/VideoPreviewComponents.kt 的 VideoPreviewCard（306 → 77 行）。草稿所有权和切换条件看 VideoImportDraftLogic.kt，BV 与搜索请求的取消和结果提交仍看 ImportViewModel.kt。
- 专辑操作看 ui/album/AlbumDetailScreen.kt，列表看 AlbumDetailContent.kt。分曲试听从 SplitEditorScreen.kt 看状态与退出处理，再从 SplitEditorContent.kt 看行操作。
- 页面注册看 ui/navigation/AppNavHost.kt（659 → 257 行）。拖动与归位看 PlayerSurfaceState.kt，曲目清空与手势诊断看 PlayerSurfaceEffects.kt，滚动恢复看 RootTabScrollState.kt。
- 歌词页入口看 ui/player/lyrics/NowPlayingLyricsPane.kt（261 → 187 行）。逐句跟随看 SyncedLyricsList.kt，文件选择看 LyricsLocalImport.kt。
- 播放计时和音量看 player/PlaybackStatsTracker.kt 与 PlaybackVolumeFader.kt。歌词搜索看 player/lyrics/LyricsSessionPolicy.kt，桌面选行看 player/desktop/DesktopLyricsLineResolver.kt。

### 保留的复杂度

拆分增加 1,121 行，包含独立文件的导入、函数声明和显式依赖传递。仍有 12 个超过 150 行的函数。后续优先考虑 DiagnosticsScreen 与 CoverPickerSheet，二者本轮未改。
PlaybackEngine（1,473 行）、DesktopLyricsController（1,005 行）、CurrentLyricsSession（845 行）仍集中持有异步任务和生命周期。进一步拆分前应补齐恢复、取消和窗口交互的时序测试。AmllParser（886 行）不在本轮范围。

### 回归记录

审查方在同一工作区合并验证 R01–R08。最终执行以下任务。

```bash
export JAVA_HOME=/opt/android-studio/jbr
./gradlew --offline --max-workers=2 :app:testDebugUnitTest --rerun \
  :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:assembleRelease
```

- JVM 测试 457 项全过，新增播放统计 4 项、音量渐变 3 项、歌词策略 7 项、桌面歌词选行 4 项。设置守卫自动扫描 Settings 前缀的 Kotlin 文件。
- API 36 隔离模拟器通过 AndroidJUnitRunner 执行 41 项设备测试，全过。Lint 无错误，75 条警告、4 条提示，按问题类型与基线一致。
- 同次开机、相同播放状态下依次安装两个 Release，核对发现、音乐库、设置、缓存空态、歌词管理空态、BV 导入和归档导入。UIAutomator 记录的文字、内容描述、边界及选中状态一致。此项不覆盖逐帧动效、实际联网导入或真机听感。
