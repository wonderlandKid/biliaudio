# BiliAudio 全库审查计划

基线 v0.113.0，提交 `a253d3ac10309695d93adf039a79772b15276867`。CP00–14 已审，见[总报告](review/CP14.md)、[文档核查](review/CP14-docs.md)与[非 Kotlin 台账](review/CP14-files.md)。基线 276 个 Kotlin 文件，346 个其他文件。勾选代表完成审查，未解决项以总报告和各轮验收说明为准。

**按业务链路审查，逐文件核销。** 每轮从一个用户动作走到持久化或播放输出，再检查取消、重试、恢复及其他调用方。文件清单只指定主审轮次，不能限制跨目录追踪。优先查用户数据丢失、播放错误和最近新增功能，最后才做可读性整理。下述风险都是待检查的假设。

## 执行与交接

1. 每次只启动一个 CP。先记下 HEAD、工作区差异和依赖 CP。以固定提交为准，未提交改动单列。CP00 建立基线后先做 CP01–04，之后依表推进。出现可复现的数据损失或发布阻断时先报告，暂停相关链路的后续验收。
2. DeepSeek 使用 max 做只读初审。先读本轮主审文件及相应测试，沿调用链查其他模块，列出能推翻自己判断的条件。超过约 2,000 行的轮次按表中分号拆成多批，同一文件可分职责审查。PlaybackEngine 按启动、切换、恢复、异常和回调再合并复核。不要只读搜索命中的片段。
3. Codex 独立复核关键路径和全部候选问题，核查调用前提、现有保护与反例，抽查无问题文件。每轮由 Codex 运行全量单测，记录实际数量、失败和跳过项。设备或账号条件缺失就标为待验证。任何修改均另开修复任务，不改数据层结构，不在审查轮次提交、打包发版或推送。
4. 结果写入 `docs/review/CPxx.md`（执行时创建），本文件勾选已核销文件并在对应 CP 标明报告路径。逐文件记一条检查结论或关联问题编号，测试夹具也要有结论。完成本轮后写报告并继续下一轮。下一轮先检查 `git diff --name-status <上轮提交> HEAD`，将变动及新增文件和受影响调用方重新排入审查，删除或改名注明去向。
5. CP 状态为未开始、审查中、待验证、已审有问题、已审无发现。已审表示覆盖完成，不代表已修复。每个问题独立记录待确认、已确认、已排除、接受风险或已修复且回归通过。

## 顺序与验收场景

| CP | 主审内容与分批建议 | 必须给出的证据 |
|---|---|---|
| 00 | 工程入口、依赖注入、应用生命周期；构建与资源基线 | 冷启动到首屏的对象创建顺序、作用域与销毁责任。记录 JDK、SDK、Gradle、基线单测、Lint 和 Release 编译结果，区分既有失败。 |
| 01 | Room、模型、仓储接口；曲目身份与专辑写入 | 画出 albumId、trackId、UID、BV、CID、startMs 的用途和变化表。对比原样重导、改名、移动一处边界、新增删除、重排多 P、删除后重建，核对事务回滚、外键、歌单、歌词、统计、响度和缓存。 |
| 02 | 导入入口、搜索预览；章节和批量解析；本地文件与分 P 编辑 | 单 P 章节、多 P、无章节、重复导入、空标题、超长时间、同名文件、授权撤销、请求逆序。给出预览到入库的字段对照，确认迟到结果不会覆盖手动输入。 |
| 03 | 分割点编辑与草稿试听；保存、退出和原队列恢复 | 用 0、60、120 秒三段，把第二段移至 60.1 秒。普通试听首段应长 60.1 秒，听结尾为 [52.1,60.1)，听开头为 [55.1,65.1)。覆盖连点、暂停微调、循环、短曲、空草稿、保存失败、切别的专辑、冷启动待恢复、旋转和返回。对比试听前后模式、位置、统计、最近播放及响度写入。 |
| 04 | 播放引擎、队列映射；服务、音频焦点、通知；错误恢复 | 画状态迁移表。复核播放中切歌、跨 P、拖动、四种模式、耳机断开、通知操作、进程恢复和 FLAC 失败。检查旧回调覆盖新请求、重复统计、无限重试、音量残留。 |
| 05 | 登录与网络；视频接口、选流和错误处理 | 匿名、登录、退出、凭证失效、超时、限流、缺字段及普通音质回退。列出域名、凭证发送范围、脱敏和取消传播路径，只用授权环境和脱敏样例。 |
| 06 | 离线缓存、下载与 CDN；缓存管理 UI | 冷缓存、同 P 多曲、重复点击、普通升级 Hi-Res、断流切源、取消后清理、并发播放删除、磁盘不足。核对临时文件、实际音轨、元数据与播放读到的文件一致。 |
| 07 | 响度资料库与后台任务；测量、增益及设置 | 复用 CP01 与 CP06 样本，区分待缓存、可分析、分析失败和已完成。覆盖在线积累、短尾差、手动取消、重扫、专辑整体与逐曲、峰值保护。给出质量键、预计和实际增益对照。 |
| 08 | 归档、备份与恢复；兼容及异常中断 | 对照 [归档契约](LIBRARY_ARCHIVE.md) 和黄金样例，检查旧版读取、未知版本拒绝、重复合并、缺封面、坏包、部分失败回滚。只在隔离数据副本上验证，给出恢复前后差异。 |
| 09 | 在线歌词、匹配和解析；本地导入、缓存与会话 | 同名异版、译文缺失、纯音乐、时间偏移、重复时间戳、快速切歌、切来源、导入跳过再确认。核对候选唯一选中、原文译文同步及会话取消。 |
| 10 | 桌面歌词窗口、权限与通知联动 | 开启、锁定、关闭、权限撤销、键盘、旋转、拖宽、单双语切换、长句滚动、暂停及服务重启。记录触摸透传、主行锚点和窗口释放。 |
| 11 | 播放器三页与迷你条；频谱、波浪与歌词绘制 | 慢拖、反向拖、队列连续点选、返回、歌词翻阅、暂停、切歌和 seek。核对采样订阅数量、后台停止、进度闪回、换行稳定。性能用同设备同曲 Release 对照，无法实测不下结论。 |
| 12 | 音乐库、发现、歌单和听歌统计；专辑详情 | 混合本地及在线来源，检查搜索、去重、随机入队、统计阈值、跨页手势、长列表稳定键和返回位置。对照 CP01/04 的实际写入。 |
| 13 | 导航与图层；共享组件、主题、设置及诊断 | 从 [页面清单](PAGE_INVENTORY.md) 对照真实路由。检查深浅色、大字体、窄屏、键盘、底栏遮挡、返回层级、设置持久化、日志脱敏、重复组件及高频重组。 |
| 14 | 全库收尾、测试质量、发布与维护性 | 补齐非 Kotlin 台账，重查基线差异。核对每个高风险路径有行为断言或手工步骤，区分源码字符串守卫和运行时验证。输出按收益、依赖、成本排序的修复批次和未验证清单。 |

## 运行与判定

在仓库根目录使用 `export JAVA_HOME=/opt/android-studio/jbr`。每轮 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest --rerun`，统计 `app/build/test-results/testDebugUnitTest/TEST-*.xml` 的 tests、failures、errors、skipped。基线预期 435 项，以运行结果为准。CP00/14 另跑 `./gradlew --offline --max-workers=3 :app:lintDebug :app:assembleRelease`。串行执行，避免同目录并发构建。设备测试仅在隔离模拟器或已授权测试设备上按类执行，先检查测试是否清数据。保留脱敏的关键日志、设备/API、素材和操作步骤。

- P0 为数据丢失、隐私泄漏或大范围不可用。P1 为核心流程错误或明显回归。P2 为局部问题或有证据的性能、维护风险。P3 为低影响整理。严重度与确定性分开记录。
- 确定问题需可重复步骤或闭合代码路径。待验证项写最小实验和排除条件。已排除项保留反证。成本 S 为半天内，M 为半天至两天，L 为两天以上，含测试与回归。
- 报告首行写提交、范围、状态、审查人。每条使用 `CPxx-序号 | 优先级 | 确定性 | 文件:行号及符号 | 触发条件 | 预期与实际 | 证据及反证 | 建议与收益 | 风险和成本 | 回归步骤`。末尾列覆盖数、未读文件、未跑验证和下一轮入口。相同根因合并，保留各入口。
- 结束条件为基线每个文件都有结论，新增变动已补查，跨模块问题有唯一归属，未验证风险明确列出。最终报告分成发布阻断、近期修复、维护性改进、暂缓四组，无需为了凑数量提出重构。

## DeepSeek max 单轮提示词

> 只读审查 BiliAudio 的 CPxx，先读 AGENTS.md、docs/CODEBASE_REVIEW_PLAN.md 本轮范围及相关专题文档。以指定提交为准，按清单逐文件通读，追到调用者、数据写入点和异常分支。优先尝试推翻疑点。不得改文件、运行单测、操作设备、提交或发布。按计划中的报告格式返回证据、反例、待验证实验、逐文件结论、未覆盖项及建议回归测试。只做本轮，跨模块线索移交给对应 CP。没有发现可以明确说明。

## 非 Kotlin 台账

- [x] CP00 核查根目录、app 和 gradle 的构建配置、wrapper 来源、忽略规则、Manifest、R8/keep、备份和网络规则、资源引用。二进制按来源、用途和引用核对。
- [x] CP02/08/09/11 分别核对章节与分割样例、docs/samples、歌词样例和设备音频夹具，记录对应测试。
- [x] CP14 核对 scripts、AGENTS、README、README_real、TODO 和 docs 全部专题与历史文档。截图按场景分组核对引用、隐私和过时内容。用 `git ls-tree -r --name-only a253d3a | grep -v '\.kt$'` 导出逐项台账，批量结论也需列出所含路径。

## Kotlin 逐文件清单

路径相对各源集的 `java/com/wonderlandkid/biliaudio/`。每项只出现一次；勾选表示已读并在报告中留有依据。跨模块测试由主审轮次负责记录。

### CP00 · 6 个文件

- [x] `main` · `BiliAudioApp.kt`
- [x] `main` · `MainActivity.kt`
- [x] `main` · `di/AppContainer.kt`
- [x] `main` · `ui/AppCompositionLocals.kt`
- [x] `main` · `util/AppVisibility.kt`
- [x] `test` · `util/AppVisibilityTest.kt`

### CP01 · 8 个文件

- [x] `main` · `data/db/AlbumDao.kt`
- [x] `main` · `data/db/AppDatabase.kt`
- [x] `main` · `data/db/Entities.kt`
- [x] `main` · `data/db/TrackDao.kt`
- [x] `main` · `data/impl/AlbumRepositoryImpl.kt`
- [x] `main` · `data/model/Models.kt`
- [x] `main` · `data/repository/Repositories.kt`
- [x] `test` · `data/impl/LegacyPlaceholderCleanupTest.kt`

### CP02 · 17 个文件 · [报告](review/CP02.md)

- [x] `androidTest` · `ui/imports/BiliVideoLauncherTest.kt`
- [x] `main` · `data/impl/BatchImportParser.kt`
- [x] `main` · `data/impl/LocalAlbumImporter.kt`
- [x] `main` · `data/impl/SplitTextParser.kt`
- [x] `main` · `data/net/VideoChapters.kt`
- [x] `main` · `ui/album/MultiPageTrackEditorScreen.kt`
- [x] `main` · `ui/album/MultiPageTrackEditorViewModel.kt`
- [x] `main` · `ui/components/ImportUi.kt`
- [x] `main` · `ui/imports/BiliVideoLauncher.kt`
- [x] `main` · `ui/imports/CoverPickerViewModel.kt`
- [x] `main` · `ui/imports/ImportComponents.kt`
- [x] `main` · `ui/imports/ImportReviewScreen.kt`
- [x] `main` · `ui/imports/ImportScreen.kt`
- [x] `main` · `ui/imports/ImportViewModel.kt`
- [x] `test` · `data/impl/BatchImportParserTest.kt`
- [x] `test` · `data/impl/SplitTextParserTest.kt`
- [x] `test` · `ui/imports/ImportDraftOwnershipTest.kt`

### CP03 · 4 个文件 · [报告](review/CP03.md)

- [x] `main` · `player/DraftPlayback.kt`
- [x] `main` · `ui/album/SplitEditorScreen.kt`
- [x] `main` · `ui/album/SplitEditorViewModel.kt`
- [x] `main` · `ui/album/SplitPreview.kt`

### CP04 · 18 个文件 · [报告](review/CP04.md)

- [x] `androidTest` · `player/PlaybackMappingCacheKeyTest.kt`
- [x] `androidTest` · `player/UnshuffledShuffleOrderPlaybackTest.kt`
- [x] `main` · `player/FlacInputBufferRenderersFactory.kt`
- [x] `main` · `player/MediaHttp.kt`
- [x] `main` · `player/PlaybackContracts.kt`
- [x] `main` · `player/PlaybackEngine.kt`
- [x] `main` · `player/PlaybackMapping.kt`
- [x] `main` · `player/PlaybackService.kt`
- [x] `main` · `player/PlaybackSessionStore.kt`
- [x] `main` · `player/PlaybackSourcePreference.kt`
- [x] `main` · `player/PlayerErrorMessages.kt`
- [x] `test` · `player/FlacInputBufferRecoveryTest.kt`
- [x] `test` · `player/NotificationSkipVisibilityTest.kt`
- [x] `test` · `player/PlaybackMappingTest.kt`
- [x] `test` · `player/PlaybackModeTest.kt`
- [x] `test` · `player/PlaybackRetrySourceTest.kt`
- [x] `test` · `player/PlaybackSessionTest.kt`
- [x] `test` · `player/PlayerErrorMessagesTest.kt`

### CP05 · 27 个文件 · [报告](review/CP05.md)

- [x] `main` · `data/impl/AlbumCoverRepositoryImpl.kt`
- [x] `main` · `data/impl/AuthRepositoryImpl.kt`
- [x] `main` · `data/impl/BiliRepositoryImpl.kt`
- [x] `main` · `data/impl/MediaStreamResolverImpl.kt`
- [x] `main` · `data/net/BiliApi.kt`
- [x] `main` · `data/net/BiliConstants.kt`
- [x] `main` · `data/net/BiliDtos.kt`
- [x] `main` · `data/net/BiliHttp.kt`
- [x] `main` · `data/net/BiliJson.kt`
- [x] `main` · `data/net/BiliTextUtils.kt`
- [x] `main` · `data/net/BiliUrlParser.kt`
- [x] `main` · `data/net/CookieStore.kt`
- [x] `main` · `data/net/CookieUtils.kt`
- [x] `main` · `data/net/JsonExtensions.kt`
- [x] `main` · `data/net/NetEaseCoverApi.kt`
- [x] `main` · `data/net/StreamSelector.kt`
- [x] `main` · `data/net/WbiSigner.kt`
- [x] `main` · `ui/login/LoginScreen.kt`
- [x] `main` · `ui/login/LoginViewModel.kt`
- [x] `main` · `ui/login/QrCodeGenerator.kt`
- [x] `test` · `data/impl/TestHttpServer.kt`
- [x] `test` · `data/net/BiliTextUtilsTest.kt`
- [x] `test` · `data/net/BiliUrlParserTest.kt`
- [x] `test` · `data/net/CookieUtilsTest.kt`
- [x] `test` · `data/net/NetEaseCoverApiTest.kt`
- [x] `test` · `data/net/StreamSelectorTest.kt`
- [x] `test` · `data/net/WbiSignerTest.kt`

### CP06 · 12 个文件 · [报告](review/CP06.md)

- [x] `androidTest` · `HiResCacheTest.kt`
- [x] `main` · `data/impl/AudioCacheLogic.kt`
- [x] `main` · `data/impl/AudioCacheRepositoryImpl.kt`
- [x] `main` · `data/impl/AudioDownloader.kt`
- [x] `main` · `data/impl/AudioLineProbe.kt`
- [x] `main` · `data/repository/AudioCacheRepository.kt`
- [x] `main` · `ui/settings/CacheManagementScreen.kt`
- [x] `main` · `ui/settings/CacheManagementViewModel.kt`
- [x] `test` · `data/impl/AudioCacheLogicTest.kt`
- [x] `test` · `data/impl/AudioDownloaderTest.kt`
- [x] `test` · `data/impl/AudioLineProbeNetworkTest.kt`
- [x] `test` · `data/impl/AudioLineProbeTest.kt`

### CP07 · 15 个文件 · [报告](review/CP07.md)

- [x] `androidTest` · `player/LoudnessDeviceTest.kt`
- [x] `main` · `player/loudness/AnalysisCatalog.kt`
- [x] `main` · `player/loudness/GainSink.kt`
- [x] `main` · `player/loudness/LiveAnalysis.kt`
- [x] `main` · `player/loudness/LoudnessMeter.kt`
- [x] `main` · `player/loudness/LoudnessRenderer.kt`
- [x] `main` · `player/loudness/LoudnessSettings.kt`
- [x] `main` · `player/loudness/LoudnessStore.kt`
- [x] `main` · `player/loudness/Normalization.kt`
- [x] `main` · `player/loudness/OfflineAnalysis.kt`
- [x] `main` · `player/loudness/OutputLevel.kt`
- [x] `main` · `ui/settings/LoudnessCard.kt`
- [x] `main` · `ui/settings/LoudnessLibrary.kt`
- [x] `main` · `ui/settings/LoudnessScreen.kt`
- [x] `test` · `player/loudness/LoudnessTest.kt`

### CP08 · 12 个文件 · [报告](review/CP08.md)

- [x] `main` · `data/impl/ArchiveBundleCodec.kt`
- [x] `main` · `data/impl/LibraryArchiveCodec.kt`
- [x] `main` · `data/impl/LibraryArchiveRepositoryImpl.kt`
- [x] `main` · `data/impl/UserDataBackupRepositoryImpl.kt`
- [x] `main` · `data/model/LibraryArchive.kt`
- [x] `main` · `data/model/UserDataBackup.kt`
- [x] `main` · `data/repository/LibraryArchiveRepository.kt`
- [x] `main` · `data/repository/UserDataBackupRepository.kt`
- [x] `test` · `data/impl/ArchiveBundleCodecTest.kt`
- [x] `test` · `data/impl/ArchiveGoldenSamplesTest.kt`
- [x] `test` · `data/impl/LibraryArchiveCodecTest.kt`
- [x] `test` · `data/impl/LibraryArchiveRepositoryTest.kt`

### CP09 · 40 个文件 · [报告](review/CP09.md)

- [x] `main` · `data/db/LyricEntity.kt`
- [x] `main` · `data/db/LyricsDao.kt`
- [x] `main` · `data/impl/LyricsRepositoryImpl.kt`
- [x] `main` · `data/impl/LyricsSourcePreferencesImpl.kt`
- [x] `main` · `data/lyrics/AmllParser.kt`
- [x] `main` · `data/lyrics/LocalLyricsFile.kt`
- [x] `main` · `data/lyrics/LrcParser.kt`
- [x] `main` · `data/lyrics/LyricTranslation.kt`
- [x] `main` · `data/lyrics/LyricsClock.kt`
- [x] `main` · `data/lyrics/LyricsKeys.kt`
- [x] `main` · `data/lyrics/LyricsMatcher.kt`
- [x] `main` · `data/lyrics/LyricsParser.kt`
- [x] `main` · `data/lyrics/LyricsSourcePreferences.kt`
- [x] `main` · `data/lyrics/LyricsText.kt`
- [x] `main` · `data/lyrics/LyricsTimeline.kt`
- [x] `main` · `data/lyrics/YrcParser.kt`
- [x] `main` · `data/model/LyricItem.kt`
- [x] `main` · `data/model/Lyrics.kt`
- [x] `main` · `data/net/LyricsApiClient.kt`
- [x] `main` · `data/net/NetEaseLrc.kt`
- [x] `main` · `data/repository/LyricsRepository.kt`
- [x] `main` · `player/lyrics/CurrentLyricsSession.kt`
- [x] `main` · `ui/lyrics/AlbumLyricsImportScreen.kt`
- [x] `main` · `ui/lyrics/LyricsManagementScreen.kt`
- [x] `test` · `data/lyrics/AmllParserTest.kt`
- [x] `test` · `data/lyrics/LrcParserTest.kt`
- [x] `test` · `data/lyrics/LyricTranslationTest.kt`
- [x] `test` · `data/lyrics/LyricsClockTest.kt`
- [x] `test` · `data/lyrics/LyricsMatcherTest.kt`
- [x] `test` · `data/lyrics/LyricsParserTest.kt`
- [x] `test` · `data/lyrics/LyricsTextTest.kt`
- [x] `test` · `data/lyrics/LyricsTimelineTest.kt`
- [x] `test` · `data/lyrics/YrcParserTest.kt`
- [x] `test` · `data/net/LyricsApiClientTest.kt`
- [x] `test` · `player/lyrics/LyricsSessionFixture.kt`
- [x] `test` · `player/lyrics/LyricsSessionLegacyTest.kt`
- [x] `test` · `player/lyrics/LyricsSessionLifecycleTest.kt`
- [x] `test` · `player/lyrics/LyricsSessionPlaybackTest.kt`
- [x] `test` · `player/lyrics/LyricsSessionSourceTest.kt`
- [x] `test` · `ui/lyrics/AlbumLyricsImportKeysTest.kt`

### CP10 · 16 个文件 · [报告](review/CP10.md)

- [x] `androidTest` · `player/desktop/DesktopLyricsLineSwitchTest.kt`
- [x] `main` · `player/desktop/DesktopLyricsAppearance.kt`
- [x] `main` · `player/desktop/DesktopLyricsController.kt`
- [x] `main` · `player/desktop/DesktopLyricsMediaButton.kt`
- [x] `main` · `player/desktop/DesktopLyricsPaletteView.kt`
- [x] `main` · `player/desktop/DesktopLyricsPolicy.kt`
- [x] `main` · `player/desktop/DesktopLyricsPosition.kt`
- [x] `main` · `player/desktop/DesktopLyricsScroll.kt`
- [x] `main` · `player/desktop/DesktopLyricsText.kt`
- [x] `main` · `player/desktop/DesktopLyricsWindowView.kt`
- [x] `test` · `player/desktop/DesktopLyricsLockAlphaTest.kt`
- [x] `test` · `player/desktop/DesktopLyricsMediaButtonTest.kt`
- [x] `test` · `player/desktop/DesktopLyricsPolicyTest.kt`
- [x] `test` · `player/desktop/DesktopLyricsPositionTest.kt`
- [x] `test` · `player/desktop/DesktopLyricsScrollTest.kt`
- [x] `test` · `player/desktop/DesktopLyricsTextTest.kt`

### CP11 · 26 个文件 · [报告](review/CP11.md)

- [x] `androidTest` · `player/SpectrumDeviceTest.kt`
- [x] `androidTest` · `ui/LyricLineHighlightTest.kt`
- [x] `androidTest` · `ui/LyricsReturnToCurrentTest.kt`
- [x] `androidTest` · `ui/PlayerPagerTest.kt`
- [x] `main` · `player/spectrum/LiveSpectrum.kt`
- [x] `main` · `player/spectrum/SeekVisualization.kt`
- [x] `main` · `player/spectrum/SpectrumMath.kt`
- [x] `main` · `player/spectrum/WaveDecoder.kt`
- [x] `main` · `ui/player/NowPlayingOptionsMenu.kt`
- [x] `main` · `ui/player/NowPlayingScreen.kt`
- [x] `main` · `ui/player/NowPlayingViewModel.kt`
- [x] `main` · `ui/player/PlaybackControls.kt`
- [x] `main` · `ui/player/PlaybackSeekBar.kt`
- [x] `main` · `ui/player/PlayerCoverLayout.kt`
- [x] `main` · `ui/player/PlaylistPanel.kt`
- [x] `main` · `ui/player/lyrics/LyricLineRow.kt`
- [x] `main` · `ui/player/lyrics/LyricVisuals.kt`
- [x] `main` · `ui/player/lyrics/LyricsBottomControls.kt`
- [x] `main` · `ui/player/lyrics/LyricsOffsetSheet.kt`
- [x] `main` · `ui/player/lyrics/LyricsSourceSheet.kt`
- [x] `main` · `ui/player/lyrics/NowPlayingLyricsPane.kt`
- [x] `test` · `player/SpectrumTest.kt`
- [x] `test` · `ui/player/PlaybackSeekBarTest.kt`
- [x] `test` · `ui/player/PlayerCoverLayoutTest.kt`
- [x] `test` · `ui/player/lyrics/LyricFillProgressTest.kt`
- [x] `test` · `ui/player/lyrics/LyricVisualPolicyTest.kt`

### CP12 · 26 个文件 · [报告](review/CP12.md)

- [x] `androidTest` · `LibraryAndPlaybackTest.kt`
- [x] `main` · `data/db/PlaylistDao.kt`
- [x] `main` · `data/db/TrackStatsDao.kt`
- [x] `main` · `data/impl/PlaybackStatsRepositoryImpl.kt`
- [x] `main` · `data/impl/PlaylistRepositoryImpl.kt`
- [x] `main` · `data/repository/PlaybackStatsRepository.kt`
- [x] `main` · `data/repository/PlaylistRepository.kt`
- [x] `main` · `ui/album/AlbumDetailScreen.kt`
- [x] `main` · `ui/album/AlbumDetailViewModel.kt`
- [x] `main` · `ui/home/HomeScreen.kt`
- [x] `main` · `ui/home/HomeViewModel.kt`
- [x] `main` · `ui/home/RecentAlbumsScreen.kt`
- [x] `main` · `ui/home/RecentAlbumsViewModel.kt`
- [x] `main` · `ui/library/AlphabetIndexBar.kt`
- [x] `main` · `ui/library/ArtistDetailScreen.kt`
- [x] `main` · `ui/library/ArtistDetailViewModel.kt`
- [x] `main` · `ui/library/LetterIndex.kt`
- [x] `main` · `ui/library/LibraryScreen.kt`
- [x] `main` · `ui/library/LibraryViewModel.kt`
- [x] `main` · `ui/playlist/PlaylistDetailScreen.kt`
- [x] `main` · `ui/playlist/PlaylistDetailViewModel.kt`
- [x] `main` · `ui/playlist/PlaylistsScreen.kt`
- [x] `main` · `ui/playlist/PlaylistsViewModel.kt`
- [x] `main` · `ui/stats/StatsScreen.kt`
- [x] `main` · `ui/stats/StatsViewModel.kt`
- [x] `test` · `ui/library/ArtistRandomQueueTest.kt`

### CP13 · 49 个文件 · [报告](review/CP13.md)

- [x] `androidTest` · `ui/BottomBarLayoutTest.kt`
- [x] `androidTest` · `ui/SharedComponentsTest.kt`
- [x] `main` · `data/impl/SettingsRepositoryImpl.kt`
- [x] `main` · `ui/DiagUi.kt`
- [x] `main` · `ui/components/AlbumCard.kt`
- [x] `main` · `ui/components/AlbumHeroCarousel.kt`
- [x] `main` · `ui/components/BiliActionMenuItem.kt`
- [x] `main` · `ui/components/BiliContainers.kt`
- [x] `main` · `ui/components/BiliContentTabs.kt`
- [x] `main` · `ui/components/BiliDestructiveConfirmation.kt`
- [x] `main` · `ui/components/BiliFolderRow.kt`
- [x] `main` · `ui/components/BiliGroup.kt`
- [x] `main` · `ui/components/BiliSection.kt`
- [x] `main` · `ui/components/BottomNav.kt`
- [x] `main` · `ui/components/Common.kt`
- [x] `main` · `ui/components/CoverImage.kt`
- [x] `main` · `ui/components/CoverModels.kt`
- [x] `main` · `ui/components/CoverPickerSheet.kt`
- [x] `main` · `ui/components/HorizontalSwipeSwitch.kt`
- [x] `main` · `ui/components/PageHeader.kt`
- [x] `main` · `ui/components/TrackRow.kt`
- [x] `main` · `ui/layers/AppLayer.kt`
- [x] `main` · `ui/layers/MeshGlow.kt`
- [x] `main` · `ui/layers/PlayerGlow.kt`
- [x] `main` · `ui/layers/PlayerSurfaceLayer.kt`
- [x] `main` · `ui/layers/SmoothStep.kt`
- [x] `main` · `ui/navigation/AppNavHost.kt`
- [x] `main` · `ui/navigation/Routes.kt`
- [x] `main` · `ui/settings/DiagnosticsScreen.kt`
- [x] `main` · `ui/settings/SettingsScreen.kt`
- [x] `main` · `ui/settings/SettingsViewModel.kt`
- [x] `main` · `ui/template/BiliPageTemplates.kt`
- [x] `main` · `ui/theme/BiliPressIndication.kt`
- [x] `main` · `ui/theme/CoverAccent.kt`
- [x] `main` · `ui/theme/CoverGlowTexture.kt`
- [x] `main` · `ui/theme/CoverSeed.kt`
- [x] `main` · `ui/theme/Entrance.kt`
- [x] `main` · `ui/theme/Motion.kt`
- [x] `main` · `ui/theme/Theme.kt`
- [x] `main` · `ui/theme/Tokens.kt`
- [x] `main` · `util/Diag.kt`
- [x] `main` · `util/TimeUtils.kt`
- [x] `test` · `ui/UiArchitectureConsistencyTest.kt`
- [x] `test` · `ui/components/HorizontalSwipeSwitchTest.kt`
- [x] `test` · `ui/theme/ContainerContrastTest.kt`
- [x] `test` · `ui/theme/CoverGlowTextureTest.kt`
- [x] `test` · `ui/theme/CoverSeedTest.kt`
- [x] `test` · `ui/theme/EntranceTrackerTest.kt`
- [x] `test` · `util/TimeUtilsTest.kt`
