# 项目现状与交接（v0.119.6）

> 最后更新：2027-01-01 · 开发版本 v0.119.6。变更见 [CHANGELOG.md](CHANGELOG.md)。
> 新会话先读本文件，再按需看 [DECISIONS.md](DECISIONS.md) / [DEBUGGING.md](DEBUGGING.md)。

## 1. 当前状态

v0.119.6 批量升级进程退出后可确认恢复，下载和转换独立估时。见[离线缓存](OFFLINE_CACHE.md)。执行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest :app:assembleRelease`，518 项单测通过。未在真机验证杀进程恢复与锁屏停顿提示。

v0.119.5 缓存下载低速时复测 CDN，同一任务内支持换线续传，见[离线缓存](OFFLINE_CACHE.md)。执行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest :app:assembleRelease`，516 项单测通过。使用本地 HTTP 服务验证，尚未在真机上复测实际 CDN。

v0.119.4 缓存列表不再等待下载与转码，批量升级采用单下载、单转换并行，见[离线缓存](OFFLINE_CACHE.md)。 执行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，513 项单测通过。API 36 模拟器通过 3 项 HiResCacheTest，覆盖下载阻塞时列表读取及临时文件保护、下一段下载和当前转码重叠。未在真机实测整批耗时。

v0.119.3 在缓存管理中加入批量升级标准无损。处理范围与任务生命周期见[离线缓存](OFFLINE_CACHE.md)。 全量 511 项单测和 API 36 模拟器 3 项 HiResCacheTest 通过。用两张合成样本专辑走查全选、本机转换及重新扫描，均识别为已完成。未在真机批量下载。

v0.119.2 改进本地音轨解析及缓存容量显示，见[离线缓存](OFFLINE_CACHE.md)。执行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest :app:assembleRelease`，510 项单测通过。API 36 模拟器通过 3 项 HiResCacheTest，含 MP4 外层采样率为 0 时恢复 FLAC 96 kHz 并转换成完整 3 秒的 48 kHz 文件。实际出错的专辑未在新版真机复测。

v0.119.1 将低频专辑操作集中在「管理专辑」底部面板。设置首页按播放、歌词、外观、存储与备份、诊断与维护分区。首页显示日志开关状态，进入日志页可切换记录和查看行数。详见[页面清单](PAGE_INVENTORY.md)。 全量 508 项单测通过。API 36 模拟器使用 Release 验证单 P 菜单、管理面板、删除取消、设置分区与关闭日志记录。

v0.119.0 增加[标准无损缓存与 Hi-Res 探测](OFFLINE_CACHE.md)。全量 508 项单测通过，API 36 模拟器通过两项缓存仪器测试，覆盖取消、替换、回滚、离线转换及 Media3 跳转播放。模拟器验证了设置页面选择、专辑面板沿用选择和未登录时普通音轨的探测结果。真实大会员下载、长专辑锁屏运行及不同厂商的编解码器仍需真机验证。检查点见[计划](STANDARD_FLAC_PLAN.md)。

v0.118.9 增加按输出类型记忆的音量微调，详见 [响度管理](LOUDNESS.md)。执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，506 项单测通过。API 36 模拟器冷启动超时后重跑，面板与缓存播放引擎两项测试通过。Release 实测扬声器微调 −3 dB 后重启保留。模拟插拔未引起实际路由变化，有线、USB、蓝牙切换待真机验证。

v0.118.8 收紧歌词自动匹配，来源面板显示候选封面，详见 [歌词](LYRICS.md)。
执行 `./gradlew --offline --continue --max-workers=3 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，504 项单测通过。API 36 模拟器 LyricsSourceSheetTest 使用模拟数据验证当前项、展开和手选。网易云实测限歌曲元数据与封面响应，未在真机验证端到端取词。

v0.118.7 播放页按音源保留编码和码率，缓冲与跳转期间保持显示。见 [播放页音轨标识](OFFLINE_CACHE.md#播放页音轨标识)。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，502 项单测通过。API 36 模拟器首次启动超时，构建结束后单独重跑播放引擎跳转与播放器分页测试，两项均通过。

v0.118.6 修复缓存升级后队列整体响度的刷新时机，见 [响度管理](LOUDNESS.md)。本地专辑授权兼容按专辑目录 URI 生成的旧 UID，不再按位置猜测。统一 BV 输入框和设置开关，保留改名草稿。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，502 项单测通过。API 36 模拟器 LoudnessDeviceTest 两项通过（合成音频与模拟音质切换），BV 输入、清空检查通过。未在用户真机验证实际 Hi-Res 专辑。

v0.118.5 缓存管理按艺术家展示缓存和本地专辑。统计口径见 [缓存管理](OFFLINE_CACHE.md#4-缓存管理v0200-起v0270-只保留音频)。本地文件只读，未改数据库和归档。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，498 项单测全部通过。API 36 临时模拟器使用旧版导入的两首 WAV 验证 Release，清空缓存后音频合计从 13 MB 变为 2.1 MB，两份原文件校验值不变。改名一份文件后显示大小未知和已知合计。

v0.118.4 精简播放页音质标识，只显示编码和平均码率。来源选择与码率估算逻辑不变。
验证记录：497 项单测通过，Release 构建和冷启动通过，模拟器全量 49 项设备测试通过（含播放页「FLAC · 1200 kbps」显示断言）。未做真机与真实 CDN 检查。

v0.118.3 播放页显示当前音轨格式、平均码率估值和播放来源。计算口径见 [播放页音轨标识](OFFLINE_CACHE.md#播放页音轨标识)。保留 Media3 自动预读，无独立下载任务。
验证记录：497 项单测通过，Release 构建和冷启动通过。模拟器首次启动时多个系统进程及测试进程响应超时，系统就绪后重跑全量 49 项设备测试通过。API 36 模拟器使用两段 10 秒静音 WAV，首曲从缓存播放，下一曲由模拟在线解析返回本机文件。首曲播放期间已触发下一曲解析，自动切歌未进入重新缓冲，标识由缓存切到在线。未验证真实 CDN、弱网或采样级连续性。

v0.118.2 优化队列冷恢复、暂停计时、换源和响度扫描。见 [播放队列](QUEUE_SESSIONS.md) 和 [响度归一化](LOUDNESS.md)。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，496 项单测通过，无跳过。API 36 临时模拟器与 R8 并行时首次测试进程启动超时，分开运行后全量 49 项设备测试通过。关闭通知权限弹窗后，Release 连续三次冷启动进入 MainActivity。未进行真机功耗或线上 CDN 测试。

v0.118.1 混合队列按相关专辑批量读取曲序，整体归一在一次计算内复用相同歌曲的响度切片。不改数据库结构、归一策略或持久化格式。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，495 项单测通过，无跳过。API 36 模拟器 LoudnessDeviceTest 和 LibraryAndPlaybackTest 共 9 项通过，覆盖分批查询、缺曲恢复、混合队列和重复曲目权重。Release 冷启动通过。

v0.118.0 新增[智能响度归一](LOUDNESS.md)。队列和歌单保持平铺，按曲库原序识别完整专辑。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，495 项单测通过，无跳过。API 36 模拟器 LoudnessDeviceTest 和 LibraryAndPlaybackTest 共 9 项通过，覆盖测试信号增益、升级偏好、缺曲书签和重排。Release 冷启动通过。

v0.117.13 队列和自建歌单逐曲编辑，换封面优先显示网易云搜索。见 [播放队列](STRUCTURED_QUEUES.md)。
验证记录：执行 `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:assembleRelease :app:assembleDebug :app:assembleDebugAndroidTest`，493 项单测通过，无跳过。API 36 模拟器冷启动阶段曾出现启动超时，分开重跑 LibraryAndPlaybackTest 和 SharedComponentsTest 共 15 项通过，Release 冷启动成功。

v0.117.12 收起播放设置长列表，统一队列与歌单的专辑层次。

v0.117.11 迷你条与全屏进度条在 SeekVisualization 中分别保存样式，升级时沿用旧选择。

v0.117.10 移除迷你条进度设置中的测试预览控件。详见 [变更记录](CHANGELOG.md)。

v0.117.9 设置 → 播放新增迷你条进度样式。详见 [变更记录](CHANGELOG.md)。

v0.117.8 统一迷你播放器播放键并显示曲目进度。详见 [变更记录](CHANGELOG.md)。

v0.117.7 统一弹层与列表细节。详见 [变更记录](CHANGELOG.md)。

v0.117.6 优化歌词排版和封面流光。详见 [变更记录](CHANGELOG.md)。

v0.117.5 精简导入与管理页面。详见 [变更记录](CHANGELOG.md)。

v0.117.4 调整迷你播放器、队列与设置。深色模式用连体按钮，保留原有跟随系统、浅色、深色三种取值。

v0.117.3 统一编号、播放动条和时长的对齐方式。控制中心按实际授权刷新歌词按钮，回到前台时复核。微信输入时偶现齿轮的原因未确认，不做特定应用适配。

v0.117.2 调整发现页、专辑详情和歌词译文。

v0.117.1 统一功能选项与操作菜单的前导图标，保留内容列表与数值选择器原有标识。

v0.117.0 本地版见 [混合播放队列](STRUCTURED_QUEUES.md)。沿用 Room v7，旧版手动拆分或调序的专辑按散曲显示，保留原播放顺序。

v0.115.1 本地版见 [专辑浏览与歌手整辑播放](ALBUM_DISCOVERY.md)。

v0.114.11 合入第四轮精简，修复 ZIP 在校验前打开并截断目标文件的问题。

v0.114.10 本地实验合并 Room 模型、导入流程和播放状态，见 [第四轮精简与验收](SIMPLIFICATION_B4.md)。

v0.114.9 音乐库和单专辑统一用 ZIP 导入导出。文件格式见 [音乐库归档](LIBRARY_ARCHIVE.md)。

v0.114.8 在换封面弹层恢复网易云专辑搜索，选中后复用本地图片保存流程。

v0.114.7 合并播放映射和备份任务，归档预览与写入互斥。详见 [收尾计划与验收](SIMPLIFICATION_B3.md)。

v0.114.6 移除网易云封面搜索及旧批量文本解析，简化歌词内部模型，保留已保存的封面和歌词原文。详见 [第二阶段计划与回退](SIMPLIFICATION_B2.md)。

v0.114.5 精简登录、备份、归档和歌词来源切换，统一响度参数范围。详见 [第一阶段计划与验收](SIMPLIFICATION_B1.md)。

v0.114.4 统一队列准备和起播决策，见 [实验对比](PLAYBACK_EXPERIMENT.md) 与 [书签提交与定位](QUEUE_SESSIONS.md#书签提交与定位)。

[多播放会话](QUEUE_SESSIONS.md)支持 10 个独立队列。播放页左侧横滑封面，点按切换，长按移除。专辑详情的单按钮随播放状态切换。点播放器顶部艺术家或专辑名，收起后打开当前曲目对应的详情。歌单与单张专辑里的同一首歌分别记忆进度。

音乐库、导入专辑、听歌统计详情共用等宽下划线标签 BiliContentTabs。发现页统计预览、响度筛选、目标响度和时间格式使用 BiliChoiceButtons，文字左右各留 12 dp。

本地 AAC 按实际音频终点处理毫秒取整误差，旧失败项可点「立即分析」重试。

手动响度分析支持锁屏运行。服务生命周期见 [响度管理](LOUDNESS.md)，日志筛选 `loudness manual service`。

验证 v0.113.6 通过 480 项单测和 Release 构建。真机覆盖升级后，5 首原先卡在 99% 的本地 AAC 全部自动补扫成功。手动复查无剩余任务，失败筛选为空。

验证 v0.113.5 通过 480 项单测及 Release 构建。API 36 模拟器手动补扫 900 秒 AAC 缓存，熄屏后完成 1/1，另测取消。两次均释放唤醒锁。

[最后一轮精简](FINAL_SIMPLIFICATION.md)已将冷恢复和新队列准备统一交给 PlaybackEngine.preparation。排查歌词时区分 loading（加载或手选）和 searching（刷新候选），两者由 CurrentLyricsSession 在换曲时取消。页面消息看 ui/template/BiliPageTemplates.kt 的 rememberMessageHost，文件大小校验看 util/BoundedInput.kt。

本轮架构调整纳入 v0.113.4。[检查点记录](ARCHITECTURE_V2_PLAN.md)含迁移边界及验证范围。接手时从[源码根目录](../app/src/main/java/com/wonderlandkid/biliaudio/)进入。

| 任务 | 最短阅读路径 | 回归入口 |
| --- | --- | --- |
| 改上一首、下一首 | player/PlaybackQueue.kt 的 skipTarget 决定目标，PlaybackEngine.skipItem 执行。通知栏上一首另查 PlaybackService.seekToPreviousMediaItem | PlaybackQueueNavigationTest，注意 4 秒整和超过 4 秒 |
| 改在线歌词匹配 | player/lyrics/LyricsSessionPolicy 定查询，LyricsSearch 召回，data/lyrics/LyricsMatcher 评分，CurrentLyricsSession 校验所属曲目再发布 | LyricsSessionPolicyTest、LyricsSessionLifecycleTest |
| 增加导入来源 | ui/imports/ImportState.kt 的 ImportReviewSource 和 ImportViewModel 管理草稿，VideoImportDraftLogic 生成视频分曲，data/impl/AlbumRepositoryImpl 写库。本地授权单独看 LocalAlbumImporterImpl | ImportDraftOwnershipTest、AlbumRepositoryRoomTest |

排障先读 [Diag 日志说明](DEBUGGING.md)，沿上表区分规则错误与执行错误。旧版记录保留在下方。

v0.113.3 按业务拆分设置、专辑、导入和歌词页面，隔离播放统计、音量渐变与导航手势状态。见[可读性重构与验收](READABILITY_PLAN.md)。

v0.113.2 清理未使用代码，统一媒体请求头、根页面注册、导入卡片和部分设置处理。见[精简验收](review/S09.md)，历史问题仍以 [CP14](review/CP14.md) 为准。

v0.113.1 保护重复导入的分曲与封面，修复分 P 时长和歌单跨搜索选择。[全库审查](CODEBASE_REVIEW_PLAN.md)已完成 CP00–14。见[结果、风险和修复顺序](review/CP14.md)。下方版本矩阵仍描述 v0.113.0。

v0.113.0 分割点编辑使用临时队列，支持开头与结尾循环试听。重复导入保留匹配曲目行号，避免丢失响度关联。

v0.112.1 恢复波浪进度条选项，升级保留旧选择。

v0.112.0 单专辑预览按视频章节预填分曲文本，保留手动编辑和清空。

v0.111.3 歌曲行的三根播放动条在封面中央对齐，颜色跟随当前主题。

v0.111.2 三个播放器分页按返回直接收起，重新展开恢复原页。

v0.111.1 队列去掉标题、曲数与分隔线，列表沿用固定歌名槽。按钮与手势共享分页吸附参数。

v0.111.0 当前队列移到封面左侧，歌词在右侧。点歌留在队列，收起再展开保留位置。见 [三页计划](PLAYER_PAGER_PLAN.md)。

v0.110.3 恢复 v0.110.1 的封面播放标记，仅移除圆底。上滑打开队列直接进入展开态，按钮入口保留展开动画。

v0.110.2 统计切榜采用列表上浮淡入，歌词操作统一样式，封面播放指示移除圆底。

v0.110.1 翻阅歌词可回到当前句，优化连续词扫光和译文对比度。

v0.110.0 播放页歌词采用固定字重、逐字渐亮和手动浏览增亮。

v0.109.5 听歌统计双榜切换加入 220ms 交叉淡化。整曲波形按中位高度自适应调整显示对比度。

v0.109.4 修复播放页实时频谱从封面滑到歌词再滑回时约半秒重载的问题：将实时频谱订阅与平滑状态提升到 `HorizontalPager` 分页之外，封面页被回收时不再取消 `LiveSpectrum` 会话、重置采样窗口或从零淡入；保留暂停回落、切歌重置、收起与后台停止采样（收起允许释放）。发现页「听歌统计」预览卡与统计详情页新增左右滑动切换「专辑时长 / 歌曲次数」，保留按钮/Tab 点击、行点击、纵向滚动与 `AppSettings.homeStatsMode` 持久化。完全展开的播放封面页新增从下往上滑打开当前队列，原队列按钮照常，队列 Sheet 复用现有 `ModalBottomSheet`/`PlaylistPanel`，只允许 Hidden/Expanded（等价 `skipPartiallyExpanded=true`），可下拉关闭并保留列表滚动。

v0.109.3 整理设置首页展示顺序：页头/账号 → 播放（音质、在线播放优先、响度管理、播放进度条）→ 桌面歌词（API 26+ 独立分区，开启后显示位置选项）→ 外观（深色模式）→ 存储（缓存管理、歌词管理）→ 备份与恢复（音乐库备份与歌单听歌统计备份同区，去掉「用户数据」标题）→ 诊断与维护。设置列表补齐稳定 key 与 contentType；页头/账号静止，仅首屏顶部播放区按 0..3 轻微错峰入场，其余直接显示且滚动返回不重播；保留现有动效、设置行为、导航与数据。

v0.109.2 清理无用导入，合并曲目行编号绘制与响度弹窗的重复配置。界面行为与持久化格式保持不变。

v0.109.1 移除专辑详情曲目「从 xx:xx 开始」副标题并保留分割点编辑；将缓存管理、歌词管理、我的歌单、最近播放、响度资料库的普通内容列表统一为透明行（不逐行卡片），保留分组缩进、展开/选择/操作与触控范围；设置卡、汇总卡、表单/预览卡不变。列表样式盘点见 DESIGN_SYSTEM §1.2。不修改数据结构与持久化格式。

v0.109.0 调整界面细节：歌词高亮不再改变换行，播放页更多菜单本地与在线来源统一，查看响度与分析详情弹层一次返回关闭，听歌统计双榜统一为带序号的歌曲行且顶部随 Tab 单项汇总，专辑曲目副标题去掉重复序号，两个列表弹层标题补顶部留白，响度管理目标三档改为 M3 Expressive 连接按钮组。不修改数据结构与持久化格式。

v0.108.6 修正缓存选线与下载细节：提前收尾从收到首条完整样本起算 250 ms、区分采样失败与等待超时；并发测速最多 3 条；持续低速改为 5 秒滑动窗口连续 2 个窗口才换线，并加 90% 进度保护；本地写入失败直接终止不换线。v0.108.5 引入完整样本优先排名、下载失败换线与媒体请求去 Cookie。v0.108.4 曾加入主备 CDN 地址小样本测速。v0.108.3 支持在专辑页点击复制 BV 号，取消下载后重试会重新解析音频地址。

响度资料库和任务页支持手动补扫、本轮时长进度和等待原因，见[响度归一化](LOUDNESS.md)。本地及缓存后台分析，在线 PCM 按时间片积累，按播放策略和队列内容选择整体或逐曲模式。取消手动微调，数据结构不变。

- 用户操作见 [使用指南](../README_real.md)，测试入口见 [单元测试导航](TESTING.md)。
- 交付文件位于 `dist/`，同版本的 Release APK 与源码 ZIP 配套使用。

## 2. 工程与产物

| 项 | 值 |
| --- | --- |
| 仓库 | 以当前 Git 工作区为准，远端通过 `git remote -v` 查看 |
| 包名 / applicationId | `com.wonderlandkid.biliaudio` |
| App 名称 | 哔哩专辑 |
| 技术栈 | Kotlin 2.3.21 / Compose BOM 2026.09 / AGP 9.5.0 / Gradle 9.6（腾讯镜像）/ Media3 1.11.1 / Room / OkHttp / Coil / zxing |
| 最低支持 | Android 7.0（API 24），targetSdk 37 |
| 构建 | 交付/性能验收：`./gradlew :app:assembleRelease`（R8，debug 签名可安装）；开发调试用 `assembleDebug` |
| 单测 | `JAVA_HOME=/opt/android-studio/jbr ./gradlew :app:testDebugUnitTest` |
| APK 产物 | `app/build/outputs/apk/release/app-release.apk`（性能验收/交付，发布放置 `dist/biliaudio-vX.Y.Z-release.apk`）；`app-debug.apk` 仅开发调试 |

**环境注意**
- Gradle wrapper 使用 `https://mirrors.cloud.tencent.com/gradle/`；B 站 API / 图片 / 媒体 CDN 可直连。
  GitHub CLI（`gh`）已登录，可发布 GitHub Release，见 [RELEASE.md](RELEASE.md)。
- Android Studio 曾出现「Run 报 `com.example.bilibiliplayer` Activity 不存在」：是旧包名 Gradle 模型缓存，
  处理见 [DEBUGGING.md](DEBUGGING.md)（Sync Project with Gradle Files / 改 Launch options）。
- 模拟器 AVD：`biliaudio_api36`（headless，`scripts/emulator.sh start`）；截图脚本 `scripts/screenshot.sh`。
- 真机（用户）：Xiaomi 23113RKC6C / Android 16，ADB 串号会变（曾为 `7a7ca1d5`）；真机可登录 B 站账号。

## 3. 功能矩阵

| 功能 | 状态 | 备注 |
| --- | --- | --- |
| B 站扫码登录（Cookie 持久化/校验/退出） | ✅ 实现，成功路径待真机扫码确认 | 二维码生成/轮询/过期刷新已实测 |
| BV 号/链接导入（预览、改专辑名/艺术家） | ✅ | 未分割导入=0 首（不再有占位曲） |
| 导入时粘贴分曲文本自动生成分曲 | ✅ | 三种格式：编号+歌名+时间 / 时间+歌名 / 歌名+时间，可混用 |
| 专辑和分割点分享 | ✅ | 接受 v3 分享 JSON，整库请从设置恢复目录 |
| 归档导入/导出 | ✅ | **v3 分域 bundle**：manifest + library + settings + covers；合并/仅更新分割点/覆盖全库（自动备份）；整库与单专辑只接受 ZIP；v1/v2 整库不再兼容 |
| **自定义专辑封面** | ✅ | 导入预览/专辑详情可「换封面」：网易云专辑搜索、相册上传、恢复 B 站封面；本地文件存储优先 |
| 分曲编辑（手动/播放打点/文本导入/排序/保存） | ✅ | 未分割专辑显示「未分割」空态 |
| 播放（ExoPlayer 分曲裁剪、专辑连续、单曲点播） | ✅ | 点歌/专辑播放=单专辑队列；「播放全部歌曲」=全库；艺术家页「随机播放」为预先洗牌的跨专辑队列 |
| 播放队列（专辑、歌单、歌手随机、音乐库） | ✅ | 封面右滑或点队列按钮进入左页，选歌后保留列表位置 |
| 本地专辑导入 | ✅ 实现 | 导入专辑 → 本地导入，可选择专辑文件夹或包含多张专辑的艺术家文件夹；直接读取原文件，批量结果逐张列出 |
| 后台播放 + MediaSession 通知 + 锁屏控制 | ✅ | Android 13+ 通知权限已申请 |
| 响度归一化 | ✅ | [播放设置与分析行为](LOUDNESS.md) |
| 播放进度条 | ✅ | 设置 → 外观 → 播放进度条，可选整曲响度、实时频谱或波浪进度条；实时频谱三页翻页连续，暂停/切歌/收起/后台停止采样 |
| 迷你条进度样式 | ✅ | 设置 → 播放 → 迷你条进度，可选主题色浸染、双向轮廓、封面环绕、液态玻璃浸染、底部细线、无，默认底部细线，选择即时生效并持久化 |
| **在线歌词（SPICaMusic 方案）** | ✅ | 与播放页合一：队列 ↔ 封面页 ↔ 歌词页左右滑动（无「看歌词」按钮）；在线多来源匹配 + Room 缓存 + 来源选择/时间偏移 + 逐行/逐字渐变填充 + Apple Music 式平滑滚动；v0.99.0 用位置离散事件重锚回跳，修复同文异时切行重绘 |
| **桌面歌词** | ✅ | 默认关闭，API 26+；双语当前行，超出设定宽度按时标横向滚动；调色盘调整颜色、字号和宽度；设置开关黑色遮罩、固定宽度和覆盖译文；按水平中心、主歌词行定位；支持键盘避让、媒体卡片三态控制和锁定穿透；外观和位置保存在设备本地 |
| **响度管理** | ✅ | 设置中可查看曲目测量结果、管理扫描与增益上限，目标三档使用 M3 Expressive 连接按钮组。专辑与歌单更多菜单提供响度归一化。 |
| **艺术家歌曲折叠与随机播放** | ✅ | 歌曲区默认折叠、标题行展开，独立随机播放；稳定 uid 去重、同名不同专辑保留；随机模式按可见队列遍历，普通队列恢复默认随机序 |
| **Hi-Res FLAC 大帧兼容** | ✅ AOSP 验证，用户真机待复验 | FLAC 解码器输入缓冲抬高到 1 MiB；仍超限时当前媒体项单次回退普通 AAC，保留位置/暂停意图/队列边界；真实样片与合成大帧已测 |
| 专辑音频离线缓存（按分 P） | ✅ | 多 P 按 `sourceCid` 逐 P 缓存/补缓存；缓存管理按艺术家分组，专辑内聚合各分 P；v0.27.0 起只缓存音频（视频缓存已移除）；v0.99.0 FLAC 缓存共用新的输入缓冲路径 |
| 音乐库歌曲/专辑/艺术家搜索、最近播放 | ✅ | 分曲逐首显示、可搜索 |
| **音乐库三分栏 + A-Z 快速索引** | ✅ | 歌曲/专辑/艺术家；拼音分组、索引拖动定位、拖动气泡 |
| **艺术家详情页** | ✅ | 封面取第一张专辑、专辑网格 + 歌曲列表 |
| **迷你播放条手势** | ✅ | 上滑打开播放页、下滑收起为细条、收起后点击/上滑展开；v0.57.0 修复进场动画、拖动形变与进度卡死；v0.59.0 支持冷启动恢复上次播放会话（暂停态，点播放续播）；v0.80.2 起紧凑态与全屏共用同一布局，封面、标题和控制在卡片内随手势重排（D92） |
| **统一页头与导航转场** | ✅ | 一级 Tab 瞬时切换，详情整页水平进出，迷你播放条上滑展开 |
| **音乐库备份** | ✅ | 设置页整行导出/恢复 v3 分域 bundle；覆盖前自动备份，覆盖时保留手机文件夹导入的专辑并恢复音质、主题和诊断日志设置 |
| **记录诊断日志** | ✅ | 设置→诊断与维护→「记录诊断日志」Switch（v0.58.0 起默认开启）；关闭后不再记录/打印，持久化，历史日志可查看；tag 表见 DEBUGGING.md |
| **列表滚动性能优化** | ✅ | 播放 tick 不重建列表；索引栏读状态隔离；Lazy contentType/稳定 key |
| 浅色/深色主题（Material 3 扁平） | ✅ | material-kolor 动态色板；无液态玻璃 |
| 诊断日志（查看/复制/导出/清空） | ✅ | tag `BiliDiag`；设置 → 诊断与维护 |
| 旧版占位曲自动清理 | ✅ | 启动时迁移旧数据 |
| 多 P 视频自动分曲 | ✅ | v0.25.0 起每个分 P 一首；v0.27.0 起音频缓存也按分 P |
| YAML 只读导入 | ❌ 未做（M3 可选） | 当前只 JSON |
| B 站收藏夹导入 / 自动静音切分 / EQ | ❌ 未做 | 路线图 |

## 4. 版本记录

[版本变更](CHANGELOG.md) · [历次交接与设备验证](PROJECT_HISTORY.md)

## 5. 验证状态

运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest :app:assembleRelease`。414 项单测通过，Release 构建成功。v0.106.0 的 API 36 临时模拟器通过 5 项设备测试，覆盖裁剪分曲、增益重放、离线与在线路径一致性、频谱及暂停切源。在线路径用测试音频模拟，未实测 B 站网络与手机听感。
v0.109.0 运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleRelease`，414 项单测全部通过，Release 构建成功。真机视觉与交互待验收。
v0.109.2 运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleRelease`，414 项单测全部通过，Release 构建成功。未进行真机验证。
v0.113.0 运行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun :app:assembleRelease`，435 项单测通过，Release 构建成功。分割点试听未实机验收。

v0.112.0 运行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun :app:assembleRelease`，435 项单测通过，Release 构建成功。使用实际章节响应验证分曲，未做真机导入。

v0.111.3 运行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun :app:assembleRelease`，432 项单测通过，Release 构建成功。动条视觉效果待实机确认。

v0.111.2 运行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest`，432 项单测和模拟器 PlayerPagerTest 通过。另用 ADB 发送系统返回键，队列与歌词均一次收起，重新展开恢复原页。 `./gradlew --offline --max-workers=4 :app:assembleRelease` 构建成功。

v0.111.1 运行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest` 和 `./gradlew --offline --max-workers=4 :app:assembleRelease`。432 项单测通过，模拟器 PlayerPagerTest 验证长短歌名切换、列表边界和首行位置。真机手感待验。

v0.111.0 运行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest` 和 `./gradlew --offline --max-workers=4 :app:assembleRelease`。432 项单测和模拟器 PlayerPagerTest 通过，Release 构建成功。返回通过 Activity 分发器验证，实际系统手势与真机频谱观感待验。

v0.110.3 运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleRelease`，435 项单测全部通过，Release 构建成功。未做设备视觉验收。

v0.110.2 运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest` 和 `./gradlew --offline --max-workers=4 :app:assembleRelease`，435 项单测全部通过，Release 构建成功。模拟器界面专项测试通过，未做真机视觉验收。

v0.109.4 运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleRelease`，422 项单测通过，Release 构建成功；未进行真机视觉与手势验证。

v0.109.3 审查执行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleRelease`，414 项单测通过，Release 构建成功，未做真机视觉验证。

v0.109.1 运行 `./gradlew --offline --max-workers=4 :app:testDebugUnitTest --rerun :app:assembleRelease`，414 项单测全部通过，Release 构建成功。真机视觉待验收。
v0.108.6 修正测速提前收尾计时与采样失败区分，并发测速限 3 条，低速改 5 秒滑动窗口并加 90% 进度保护，本地写入失败直接终止。414 项单测（含 12 项本地 HTTP 行为测试）通过，Release 构建成功。真机仍未覆盖安装（手机未连 ADB，避免中断用户缓存下载）；待安装后用 line probe / line slow / line switched / line abort 日志复验，并验证普通音轨在线播放与缓存、大会员 Hi-Res、陶喆专辑实际选线速度。
v0.108.5 缓存选线改为完整样本优先并支持下载失败/持续低速换线；409 项单测（含 7 项本地 HTTP 行为测试）通过，Release 构建成功。真机未覆盖安装：手机 ADB 断开且用户正在缓存下载，避免中断；待从 dist 安装后用 AudioCache 的 line probe / line choose / line retry / line switched 日志复验。普通音轨 30280 去掉 Cookie 后已在开发机用 curl 验证 200/206 正常；Hi-Res 无大会员环境未实测。
v0.108.4 新增缓存下载前的主备 CDN 线路测速选线。400 项单测通过，Release 构建成功。真机未覆盖安装：调查时手机已断开 ADB，且用户正在缓存下载，避免中断；待从 dist 安装后用 AudioCache 的 line probe/line choose 日志复验。
v0.108.2 真机验证尾差 1.488188 秒，排除 15 格，手动补扫 15 首后离线 442/442，失败 0。全库 520 首，78 首无可用缓存。

v0.108.1 真机短测同一张约 90 分钟的 AAC 专辑，旧版约 272 秒完成 0/11，新版三路约 84 秒完成 10/11。末曲仍缺 54 个 100 ms 格，未强行标为完成。取消后保留 48/365 首。两次并发负载与缓存条件不同，不作为整库提速保证。

v0.108.0 新增按播放优先级补扫、手动双文件分析及波形复用，尚未在手机上测量提速和温升。

v0.107.1 真机复现 16 首停滞，定位到首尾缺段。兼容后已完成数从 16 增至 23。最终包自动扫描至 22，手动补扫至 23 后取消，日志确认 236 ms 后停止，未跑完整个 365 首离线范围。v0.107.0 真机保留数据覆盖安装并试播缓存歌曲 6 秒后暂停。整组未就绪时实测 appliedDb=0.0，扫描中断前报告两项失败或不完整，原因待查。v0.107.0 模拟器测试进程崩溃，未验证已完成整组的增益。

## 6. 待办 / 下一步

- 性能验收使用 Release。建议在高刷新率设备检查连续跳转、慢速收放、暂停归零以及不同采样率下的低频表现。
- 设备回归可覆盖多 P 导入、Hi-Res 缓存升级、系统媒体卡片、键盘避让和大音乐库滚动。

## 7. 关键设计约束

- **播放**。分曲继承专辑艺术家与封面。普通分曲按时间裁剪，多 P 按实际来源播放。缓存按分 P 共享，见 [音频缓存与频谱](OFFLINE_CACHE.md)。
- **歌词**。队列、封面与歌词左右分页，进度和播放控制随封面页移出。在线匹配、导入与本地管理见 [歌词](LYRICS.md)。
- **数据**。[音乐库归档](LIBRARY_ARCHIVE.md) 与 [歌单和听歌统计](PLAYLISTS_STATS.md) 分开备份。音频缓存和歌词不随音乐库归档迁移。
- **界面**。遵守 [Material 3 Expressive 组件规范](DESIGN_SYSTEM.md) 与 [动效约定](MOTION.md)。一级 Tab 瞬时切换，详情页水平进出，迷你条与全屏播放器共用布局。毛玻璃仅用于静止迷你条。
- **性能与日志**。列表只观察去重后的播放高亮状态，避免进度刷新触发重排。诊断只记录状态变化和异常，详见 [排障手册](DEBUGGING.md)。

## 8. 代码地图（快速定位）

```
app/src/main/java/com/wonderlandkid/biliaudio
├── BiliAudioApp.kt / MainActivity.kt
├── di/AppContainer.kt                 手写 DI（所有仓库/播放器装配）
├── data/
│   ├── model/Models.kt                 Album/Track/...（契约）
│   ├── model/LibraryArchive.kt         归档格式模型
│   ├── repository/Repositories.kt      仓库接口（契约）
│   ├── repository/LibraryArchiveRepository.kt
│   ├── net/BiliApi.kt                  B站 API、wbi、扫码、playurl、搜索
│   ├── net/WbiSigner.kt / StreamSelector.kt / CookieStore.kt / LyricsApiClient.kt
│   ├── lyrics/                         歌词解析（LRC/YRC/AMLL）、格式识别、候选匹配、曲名清洗
│   ├── db/                             Room（albums/tracks/playlists/track_stats/lyrics，v6）
│   └── impl/                           仓库实现 + SplitTextParser +
│                                       LibraryArchiveCodec / LibraryArchiveRepositoryImpl + AudioCacheLogic + Diag 打点
├── player/
│   ├── PlaybackEngine.kt               单 ExoPlayer + ClippingMediaItem 队列（Diag tag Play）
│   ├── PlaybackService.kt              MediaSessionService/通知
│   ├── spectrum/                       频谱取样、FFT 与整曲响度分析
│   └── PlaybackMapping.kt              队列/裁剪/进度映射（纯函数 + 单测）
├── ui/
│   ├── theme/ · components/            设计系统与通用组件（集成层）
│   ├── navigation/AppNavHost.kt        导航与底部栏/迷你播放条
│   ├── home/ library/ album/           发现、音乐库、专辑详情、分曲编辑（含文本导入）
│   ├── imports/                        BV/搜索/归档导入、分割点文本识别预览
│   ├── login/ settings/                扫码登录、设置、备份恢复、诊断日志
│   └── player/                         正在播放（队列/封面/歌词左右分页）、播放列表面板、歌词组件（lyrics/）
└── util/Diag.kt                       诊断日志（内存环形 + Logcat BiliDiag）
```

## 9. 验证用测试数据（便于复现）

| 用途 | 数据 |
| --- | --- |
| 短专辑（3:33，1 个分 P） | `BV1GJ411x7h7`（Never Gonna Give You Up） |
| 长专辑（59:25，13 个分 P，用于分曲/长进度） | `BV1sp4y1B7bH`（【黑胶试听合輯】周杰伦_葉惠美） |
| 长专辑（47:13，用于导入换封面） | `BV1Hj411t7Zn`（The Beatles - Abbey Road 整轨） |
| v0.6 索引测试 | 音乐库现有 2 专辑/18 分曲（Fallious→F、索尼音乐中国→S 验证拼音分组） |
| 分曲文本样例 | [docs/samples/tracklist-formats.sample.txt](samples/tracklist-formats.sample.txt)（三种格式真实样例） |
| 归档样例 | [docs/samples/biliaudio-library-full.sample.json](samples/biliaudio-library-full.sample.json)（library.json）、[biliaudio-segments.sample.json](samples/biliaudio-segments.sample.json)、[biliaudio-settings.sample.json](samples/biliaudio-settings.sample.json)、[biliaudio-archive-manifest.sample.json](samples/biliaudio-archive-manifest.sample.json) |
| 模拟器 | `scripts/emulator.sh start` / `scripts/screenshot.sh <name> <wait>` |

## 10. 文档索引

- [AGENTS.md](../AGENTS.md)（根目录入口）
- [DESIGN.md](DESIGN.md)（初版设计，含当前状态更新）
- [DECISIONS.md](DECISIONS.md)（设计决策）
- [DEBUGGING.md](DEBUGGING.md)（排障）
- [CHANGELOG.md](CHANGELOG.md)（版本）
- [API_NOTES.md](API_NOTES.md)（B 站接口）
- [LIBRARY_ARCHIVE.md](LIBRARY_ARCHIVE.md)（归档格式）
- [OFFLINE_CACHE.md](OFFLINE_CACHE.md)（音频缓存）
- [LYRICS.md](LYRICS.md)（在线歌词方案）
- [IMPORT_FORMATS.md](IMPORT_FORMATS.md)（导入/分割点文本格式）
