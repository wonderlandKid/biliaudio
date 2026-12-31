# 哔哩专辑 · BiliAudio

> B 站专辑音乐播放器（Android / Kotlin / Jetpack Compose / Material 3）。
> 把 B 站「一整张专辑装在一个视频里」的内容，转成可搜索、可分曲、可后台播放的音乐库。

## 当前状态（先读这个）

- **版本：v0.119.0**（[标准无损缓存与 Hi-Res 探测](docs/CHANGELOG.md)）
- 详细交接信息见 **[docs/PROJECT_STATUS.md](docs/PROJECT_STATUS.md)**
- 设计决策记录见 **[docs/DECISIONS.md](docs/DECISIONS.md)**
- 排障手册见 **[docs/DEBUGGING.md](docs/DEBUGGING.md)**
- 版本变更见 **[docs/CHANGELOG.md](docs/CHANGELOG.md)**
- 单元测试：**508 个**（v0.119.0；含 18 个 UI 架构守卫 + 9 个归档/备份黄金样例测试；检查点单测由审查方执行）

## 快速开始

```bash
export JAVA_HOME=/opt/android-studio/jbr        # 本机 JDK（Android Studio 自带 JBR 25）
./gradlew :app:assembleDebug                     # 构建 APK
./gradlew :app:testDebugUnitTest                 # 单元测试（v0.119.0: 508 个，检查点单测由审查方执行）
./gradlew :app:assembleRelease                   # 性能/日常安装请用 release（R8）
# 产物：app/build/outputs/apk/debug/app-debug.apk（开发调试，滚动会明显偏慢）
#       app/build/outputs/apk/release/app-release.apk（R8 + debug 签名，可安装）

# 模拟器（AVD: biliaudio_api36，headless）
scripts/emulator.sh start
scripts/screenshot.sh home 8
```

- 包名 / applicationId：`com.wonderlandkid.biliaudio`；App 名称：**哔哩专辑**
- 源码入口：`app/src/main/java/com/wonderlandkid/biliaudio/`
- 本机环境注意：Gradle wrapper 使用腾讯镜像；B 站 API/CDN 可直连；GitHub CLI（`gh`）已登录，可直接发 Release（见下）。

## 发版到 GitHub Release（`gh`）

发版完整流程见 [docs/RELEASE.md](docs/RELEASE.md)。打完 tag 并确认 `dist/` 产物后，一键上传：

```bash
scripts/release.sh                # 上传 dist/biliaudio-vX.Y.Z-release.apk，自动生成 notes
scripts/release.sh --with-source  # 连 source.zip 一起传（约 180 MB）
scripts/release.sh --dry-run      # 只打印命令
```

- 脚本按 `app/build.gradle.kts` 的 `versionName` 得到 tag `vX.Y.Z`，校验 tag 与 APK 后执行 `gh release create ... --generate-notes`；同一 tag 已有 release 会中止。
- 自动 notes 以上一个**已发布**的 release 为起点（跳过没有 release 的 tag），且只汇总 PR；本仓库直接 push 到 main，所以正文通常只有 `Full Changelog` 对比链接。要具体条目用 `--notes-file`。
- 同一 tag 可能同时有 Draft 和 Published 两条；删除时按 release ID 调 API（不要 `--cleanup-tag`），命令与验证方法见 [docs/RELEASE.md](docs/RELEASE.md)。
- `gh auth login` 的一次性码在运行 gh 的终端里，网页只负责输入；先 `gh auth status` 确认已登录。`dist/` 不进仓库。

## 开发约定（重要）

1. **契约文件不要随意改**：`data/model/Models.kt`、`data/repository/Repositories.kt`、
   `player/PlaybackContracts.kt`、`data/model/Lyrics.kt`、`data/repository/LyricsRepository.kt`、
   `di/AppContainer.kt`、
   `ui/navigation/**`、`ui/theme/**`、`ui/components/**`、`AndroidManifest.xml`、`build.gradle.kts`
   属于集成层，改动前先确认影响面（或按 docs/DECISIONS.md 的架构约定来）。
2. **每次改动完成必须发版并交付到 dist**：用户始终从 `dist/` 取安装包。必须确认对应版本的 release APK 和源码 ZIP 都已实际写入 `dist/`，才能宣告发版完成；遇到构建或权限阻塞时明确报告，不能把仅有源码包当作发版完成。
   按改动范围选择 `versionName`，`versionCode +1` → 全量单测（检查点审查方执行）+ **构建 release**（性能验收/交付用；
   debug 包仅开发调试）→ 提交（feat/fix/docs/chore + 详情）
   → annotated tag `vX.Y.Z` → 复制 release 产物到 `dist/biliaudio-vX.Y.Z-release.apk`
   （需要排查时再附 debug）并 `git archive` 生成 `dist/biliaudio-vX.Y.Z-source.zip`
   （`dist/` 被 .gitignore 忽略，不进仓库）→ 推送提交与 tag 后用 `scripts/release.sh`
   发布 GitHub Release（默认传 APK + 自动 notes；详见 [docs/RELEASE.md](docs/RELEASE.md)）。
3. **用户偏好**：中文 UI/中文沟通；Material 3 扁平风格。后台毛玻璃只用于静止迷你播放条（Haze）。
   **v0.29.0 曾尝试 Editorial/Spatial/Modern Skeuomorphism 重设计，用户认为过于大胆冒险，v0.30.0 已直接重置回
   v0.28.0 基线（Material 3 扁平 UI）。以后不要主动引入新的视觉语言/设计系统；视觉方向改动必须先获得用户明确批准。**
   **v0.63.0 起：用户明确要求改用「Material 3 Expressive」（更大胆更现代），这是当前唯一批准的视觉语言**；
   形状/字体/颜色一律走 `BiliShapes` / `BiliTypography` / `MaterialTheme.colorScheme`，不要自创；
   计划与分阶段见 [docs/M3_EXPRESSIVE_PLAN.md](docs/M3_EXPRESSIVE_PLAN.md)。
   单曲不设独立实体，直接继承专辑艺术家；[播放队列](docs/QUEUE_SESSIONS.md)按来源保留最多十组独立进度；追求「点一下就能听」的轻量体验。
   **普通内容列表（v0.109.1）**：行直接落在页面底色上，不逐行套卡片背景；折叠分组用缩进/箭头表达层级，
   保留选中反馈、操作与 ≥48dp 触控范围；设置卡、汇总卡、表单/导入预览卡和分曲编辑行保留卡片。
4. **信息架构（v0.31.0）**：音乐库只做搜索；发现页不放搜索栏，四个 4 条预览区块按
   最近播放 → 听歌统计 → 我的歌单 → 随机专辑排列（详情从右上角进入；最近播放详情 10 张）；
   听歌统计预览卡与详情页均支持左右滑动切换专辑时长/歌曲次数，预览选择持久化到
   `AppSettings.homeStatsMode`；保留按钮/Tab 点击、纵向滚动与原持久化行为；
   设置卡片首行用 `BiliGroupHeader` 统一图标/标题/副标题；缓存管理属于设备维护，放设置。
   设置首页（v0.109.3）分区顺序：页头/账号 → 播放（音质与播放来源、响度管理、播放进度条、迷你条进度）→
   桌面歌词（API 26+ 独立分区，保留开启后的位置选项）→ 外观（深色模式）→ 存储（缓存管理、歌词管理）→
   备份与恢复（音乐库备份、歌单与听歌统计备份同区）→ 诊断与维护；每项保留/补齐稳定 key 与 contentType，
   页头/账号静止，仅首屏顶部播放区按 0..3 轻微错峰，其余直接显示且滚动返回不重播。歌单用 Room v4 的 playlists/playlist_entries
   （trackUid 关联，唯一防重复）；统计用 track_stats（播放次数+实际收听时长，5 秒批量落库）。
   多 P BV：`ImportMode.MULTI_PAGE` 每个分 P 一首，Room v5 的 `tracks.sourceCid/sourcePage` 记录来源；
   完整队列先入队，Media3 在加载音频时按需解析分 P 来源；完整分 P 不裁剪；
   歌单/统计持久化在 Room v4；**不进入音乐库归档**，通过设置 → 备份与恢复 →「歌单与听歌统计备份」
   独立 JSON 导出/导入（按专辑稳定键 + startMs 关联，统计恢复用 max 合并）；详见 [docs/PLAYLISTS_STATS.md](docs/PLAYLISTS_STATS.md)。
5. **离线缓存（v0.27.0 只缓存音频、按分 P）**：`AudioCacheRepository` 按 `Track.sourceCid` 逐 P
   把整段 DASH 音频缓存到应用私有目录 `files/audio_cache`（同一 P 的分曲共享同一文件）；
   缓存**不进入 Room/归档/备份**；播放引擎优先读缓存（`bvid+cid` key），删除专辑一起清理；
   多 P 专辑「音频缓存」可选跟随、AAC、标准无损和原始 Hi-Res，逐 P 处理，支持补缓存（已缓存 x/y 分P）；
   **歌词视频缓存及其视频播放功能已在 v0.27.0 整体移除**（旧 `_video` 文件自动清理）；
   设置 → 存储 → **缓存管理** 可查看总量、逐条删除、清空全部；
   详见 [docs/OFFLINE_CACHE.md](docs/OFFLINE_CACHE.md)。
6. **歌词（v0.28.0：与播放页合一，参考 SPICaMusic_Android 方案）**：在线多来源歌词 API（优先按歌手和曲名搜索，
   多 P 曲名会去掉「专辑_01_」前缀，匹配不到时补搜原始曲名）→ 按标题、时长和专辑匹配，版本信息不足时以曲名和专辑补搜 LRCLIB →
   Room v6 `lyrics` 表按 `Track.uid` 缓存原文 → `LyricsParser` 解析 LRC / YRC / AMLL-TTML / 纯文本。
   **歌词是「正在播放」页内左右滑动的第三页**（v0.35：曲名/艺术家在页面顶部共用；歌词页隐藏底部进度/控制），
   不是独立路由、也不是覆盖层；返回键直接收起播放器。滚动用 `BiliMotion.LyricsScrollMs` 长缓出 +
   主行固定 Medium 500、译文 Regular 400。切句和逐字进度通过不透明度呈现，不描边、不加竖线。翻阅时用方向按钮回到当前句，保持播放进度。
   逐字歌词依照实际排版的字形与词内时间推进。内容左对齐，配合上下渐隐遮罩；来源/偏移在歌词页右下角；
   支持来源选择、本地导入、时间偏移、逐行/逐字高亮。
   歌词是设备本地缓存，**不进入归档/备份**；在线歌词直连网易云 HTTPS，必要时补查 LRCLIB；
   详见 [docs/LYRICS.md](docs/LYRICS.md)。
7. **问题排查 / 维测日志**：先看 `Diag` 诊断日志（设置 → 诊断与维护 → 诊断日志；Logcat tag `BiliDiag`；
   v0.58.0 起默认开启），再按 docs/DEBUGGING.md 的流程判断。
   新增/修改状态机、手势、动画、网络、后台、登录等链路时**同步补 Diag 日志**（tag 表见 DEBUGGING.md）：
   只记状态跃迁/阈值跨越/失败，禁止逐帧、禁止 position tick（环形缓冲只有 3000 行）；
   高频回调必须去重/节流；禁止记录 Cookie、账号、二维码 key、完整签名 URL 等敏感信息。
8. **UI 规范（v0.32.0：严格 Material 3 实用风格 + 页面登记制 + 容器族）**：
   - **新页面先登记到 [docs/PAGE_INVENTORY.md](docs/PAGE_INVENTORY.md)**（类型 T1-T4、路由、入口、默认壳、例外），再写代码；
   - **L0 全局强制**：导航/转场只在 AppNavHost 定义；insets 由外层统一；迷你条留白用 `BiliLayout`；
     loading/empty/error 三态齐全；内容行可播放可高亮；禁止空 `onClick={}`；颜色只用 `MaterialTheme` 语义色；
     动效只用 `BiliMotion` token；触控 ≥48dp、Light/Dark 对比度达标；
   - **L1 页面壳（严格）**：T1 一律 `BiliPageHeader`（发现页 v0.31.1 起恢复标准模板）；T2 一律 `BiliDetailScaffold`
     （复杂页至少 `BiliTopBar`）；T3 沉浸页自管；T4 复用现有弹层。当前无 T1/T2 例外；
     确需例外必须先登记 PAGE_INVENTORY §5，经用户确认后再做；
   - **L2 页面内部实现自由，但版式保持实用克制**：不得私自改字体/页头/版式风格；视觉例外需登记并先经用户确认；
     页面私有 Composable 只用于业务结构（不是视觉实验），且不得复制已有共享组件；
   - **导航拓扑树 ≠ 页面内容树**：页面内部不是「只能 group 包 item」，而是自由组合容器族
     （`BiliSection` Card/Plain、`BiliGroup`、页面专属块；内容槽接受任意 Composable）；
     容器族见 [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) §1.1；
   - 共享组件是工具箱：`CoverImage`/`AlbumCard`/`TrackRow`/`BiliGroup`/`BiliSection`/`SearchField`/`EmptyState` 等按需使用；
     设置卡片首行仍用 `BiliGroupHeader`；
   - 发现页保持标准 M3 模板（`BiliPageHeader` + `BiliSection` + `BiliAlbumRow`），由守卫保证；不要擅自改字体/版式；
   - 功能行用 BiliOptionRow，跳转用带前导标识的 BiliNavigationRow，操作菜单用 BiliActionMenuItem。内容和纯数值无需重复图标。
   - 平级子页面使用下划线标签 `BiliContentTabs`，卡片内切换、筛选和参数单选使用连体按钮 `BiliChoiceButtons`。
   - 新增规则要同步 `UiArchitectureConsistencyTest` 与 PAGE_INVENTORY；详见
     [docs/UI_ARCHITECTURE.md](docs/UI_ARCHITECTURE.md) / [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md)。
9. **动效规范（v0.8.2 起，参考 SPICaMusic_Android 统一）**：
   - **一级 Tab（发现/音乐库/设置）是平级页面，禁止滑动/缩放转场**：瞬时切换（EnterTransition.None），
     只保留底部导航指示器动画（参考项目就是同一个 HomeScreen 内 `when` 切换）；
   - **层级页面统一 push/pop（完整宽度）**：push = 新页从右侧整页滑入、旧页同时整页向左滑出；
     pop = 当前页整页向右滑出、上一页从左侧整页回位；**固定 500ms、进出同一条 Emphasized 曲线**
     （只方向相反，保证对称），不跟手势速度联动；无 alpha、无 scale；Tab↔详情同理，Tab↔Tab 才瞬时；
   - **预测式返回不预演**：Manifest `enableOnBackInvokedCallback=false`，系统不做预测式预演；
     手势只提交普通 back，之后走 NavHost 普通 pop（方向稳定，避免反向扫动/快速浮现）；
   - **一级 Tab 行为平级**：音乐库/设置返回不回到发现，进入退出流程；根 Tab 返回需 2 秒内连续两次
     （第一次 Toast 提示「再返回一次退出应用」）；键盘弹出时 BackHandler 让位给键盘；
   - 播放页内部是**左右分页**（v0.28.0；v0.33.0 去掉分页指示条）：左侧队列、中间封面（默认）、右侧歌词；
     横向滑动切换；v0.46 起进度/播放控制放在封面页内部，随封面一起横向滑走，歌词页无控制；
     三页按返回均直接收起，重新展开保留原页；
     迷你条 ↔ 播放页按 D92 共用同一张卡片与播放器布局：卡片边界/圆角/留白随进度插值；
     同一组封面、曲名/艺术家、上一首/播放/下一首在卡片内部随手势重新排布。全屏专有控件随可用
     空间出现。封面由紧凑态与全屏边界随手势直接插值，经过标题时短暂盖在文字前。迷你标题随卡片
     上移渐隐，全屏标题在目标位置渐显，两套排版在透明时交接。
     顶部标题区支持下拉，点艺术家或专辑名收起后打开对应详情。
     歌词左对齐，收起后保留当前页。两侧页沿用标题淡隐交接，封面和基础播放键只在迷你条位置于
     收起末段渐显，展开初段反向淡出；
     实时频谱订阅与平滑状态提升到三页分页之外，左右翻页回切保持连续，不重启、不清零；
     暂停、切歌、收起与后台仍停止采样以节能；
     从封面右滑或点击队列按钮进入左页，连续选歌保留队列和滚动位置。见 [三页计划](docs/PLAYER_PAGER_PLAN.md)；
     播放模式为单按钮四态（随机/顺序/列表循环/单曲循环），底部第五个按钮为播放列表；
     曲名/艺术家在页面顶部（曲名默认 34sp，长标题最低 24sp）共用；**全局主题从当前播放封面取种子色**（AppTheme 级别，
     发现/音乐库/设置/详情/播放页/歌词页/底栏统一；按代表色面积取色，彩色用 Fidelity，近灰封面使用灰阶。专辑预览、播放页与歌词页共用基于封面取色的背景。冷启动恢复上次保存的种子色，首次安装使用品牌粉）；进度条为 `PlaybackSeekBar` 的 整曲响度 / 实时频谱 / 波浪轨道（设置 → 播放 → 播放进度条）（拖动 seek）；
     系统音量键保持原行为。响度管理配置自动归一，音量微调按输出类型记忆，播放页更多菜单也可调整。
   - 一级 Tab 入场规则：**固定页头/搜索/登录卡等静态元素不动；只有列表/内容区播放「淡入 + 上浮」**
     （320ms 起、50ms/项、封顶 650ms、交错 45ms；音乐库内部 Tab 用 replayKey 重播；Tab 切换本身无转场）；
   - 底部导航是内容层之上的固定高度 overlay（不参与 Scaffold 内容测量）；根 Tab 用显式 bottom padding，
     详情页用系统 inset；出现/消失只做 alpha/位移，返回根 Tab 时直接以最终高度出现，保证滚动恢复不 clamp；
   - **所有自动动画必须有速度曲线**（Emphasized 或 spring），禁止 LinearEasing/匀速；时长统一用
     `BiliMotion` token，详见 [docs/MOTION.md](docs/MOTION.md)；
   - **ModalBottomSheet 一律 `dragHandle = null`**：底部抽屉不需要顶部条状提示条，下滑关闭手势保留
     （v0.61.1 起 6 处抽屉统一处理）；
   - **不要再引入「iOS 肉感」类改动**：v0.60.0 曾做按压缩放回弹/弹簧转场/视差/触觉实验（含 Bili 按钮包装、
     `biliPressScale`），用户实测无感，v0.62.0 已全部移除，恢复 Material 3 原动效；
     除非用户明确要求，不要重复引入按压缩放、按钮包装层或手写弹簧转场；
   - **按压反馈**：普通 `clickable` 继承 `AppTheme` 的自绘反馈。Material 3 按钮、菜单、底部导航
     和选择控件依靠组件自带的 ripple。反馈只对 enabled 的可点击组件生效。
10. **迷你条**：Haze blur（dev.chrisbanes.haze 2.0.1，API31+；低版本 fallback 半透明）+ 跟手拖拽；
    **D92**：紧凑态与全屏使用同一个播放器布局，内部封面、标题与基础播放控件始终留在卡片遮罩内。
    拖动中保持同一个手势节点。封面是正方形，`CoverImage` 用固定解码尺寸 `requestSizePx`；
    现有 Haze 仅供静止迷你条使用。收起时保持当前页、再次打开可恢复歌词页。
   **v0.59.0**：冷启动恢复上次播放会话（暂停态，点播放才解析音频流续播，见 docs/DECISIONS.md D82）。
   底部导航消失/出现时，迷你条底部位置用 spring 平滑过渡（`animateDpAsState`，**必须无过冲 + 非负兜底**，
   否则会抛 `Padding must be non-negative` 闪退）。

11. **列表性能规范**：ViewModel 里不要直接 combine `playbackController.state`（会随进度 tick 重建）；
   要 map 成 `(trackId,isPlaying)` 后 distinctUntilChanged；重计算（分组/排序）放数据变化阶段；
   Lazy 列表加 contentType + 稳定 key；索引栏高亮用 provider 在组件内部读取，父级不要读滚动派生状态。

12. **页面底部安全区（v0.59.2 起；v0.62.3 拆分 inset）**：根 Tab（发现/音乐库/设置）页面内容
    **从迷你条后面滚过去**（`RootTabPage` 只预留底栏高度），迷你条高度由各根页面列表的
    `contentPadding` 加上 **`LocalMiniPlayerContentInset`（稳定值）** 保证，滚到底最后一项仍完整可见；
    该值只取决于「是否有播放曲目 + 键盘」，**不随目标路由变化**（否则离开根 Tab 的瞬间旧页列表会
    clamp 向下跳）；详情页 `Page` 用 **`LocalPageMiniInset`（路由相关）**，不显示迷你条的页面不预留；
    详情页 / 登录 / 导入 / 编辑等带底部表单按钮的页面仍用 `Page(applyMiniInset=true)` 预留迷你条空间，
    避免悬浮条遮挡按钮；
    键盘打开时全局 `imePadding()` 接管，并撤销迷你条 inset，避免重复叠加；页面不要再单独写 Snackbar 迷你条避让。

13. **图层架构（v0.53.0）**：不再使用 App 级 Scaffold；insets 由 AppNavHost 统一计算。
    底栏属于根 Tab 页面自身（`RootTabPage`），不再作为全局 overlay；持久 chrome 只有播放器：
    `Content(0) < Player(300) < Modal(400)`。
    - Content 只保留 NavHost；根 Tab 页面内部预留自己的底栏高度，详情页只预留系统导航 inset；
    - 页面切换（根 Tab、详情 push/pop、队列↔封面↔歌词 Pager）都在 Content 层内部完成，不要给每个页面分配 z 值；
    - `PlayerSurfaceLayer` 是播放器唯一卡片：边界、圆角和留白随进度变化，内容随实际卡片尺寸重排。
      展开标题的下拉节点与文字共用父容器，拖动中保留节点。
    - `ui/layers/AppLayer.kt` 是唯一深度来源；新增长期覆盖层必须在这里登记。
    - 系统 Window（Dialog/Popup/IME/状态栏）不受应用内层控制，产品要求「某层永远高于弹层」时必须用应用内弹层。

## 可维护性约定（v0.62.1 起）

1. **行内注释只写“为什么/约束”**，1~3 行为宜；历史背景、格式规范、评分算法等长篇内容放 docs/，
   并在注释里给文档路径（如 `见 docs/LYRICS.md`）。已按此标准精简 17 处超长 KDoc。
2. **不要留死代码**：未使用的组件/工具函数/token 及时删除（v0.62.1 清理了 AlbumShelf/AlbumCompactRow、
   CoverGlowBackground/SquareCover、NowPlayingBadge、rememberPageEntrancePlay、未使用的 BiliMotion token、
   Dimens token、Diag.exportToFile、若干 data 层 helper）；新增后 6 个月无人引用的代码优先怀疑是死代码。
3. **token 与公共组件从实际使用反推**：`BiliMotion` 只保留在用 token；新增前先确认引用点，
   改完 `./gradlew :app:compileDebugKotlin` 检查。
4. **文档与代码同 PR/同版本更新**：改行为/接口/约定时同步更新 CHANGELOG、PROJECT_STATUS、
   DECISIONS（重大决策）与相关专题文档；README 只放“能干什么 + 怎么跑 + 文档索引”，不写版本细节。
5. **发版前检查**：`git status` 无遗漏文件、无临时调试代码（`TEMP`/`TODO` 调试打印）、文档链接有效。
6. **检查点单测由审查方统一执行**：开发方负责补齐所需测试、编译与设备自验，交接时写明单测待审查方执行。DeepSeek 开发阶段跳过单测执行。Codex 审查时运行全量单测，记录命令、数量及结果。发版以对应交付代码的审查单测结果作为验收依据。
7. **持久化 JSON 已冻结（v0.62.2 起）**：`docs/LIBRARY_ARCHIVE.md` §10/§11 是唯一依据；
   只允许「加可选字段/加 optional 文件」，改字段/语义必须升 version + minReaderVersion 并记录；
   `docs/samples/` 是黄金样例，`ArchiveGoldenSamplesTest` 会锁住结构——改 schema 必须同步样例与文档。

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/LOUDNESS.md](docs/LOUDNESS.md) | 响度测量、自动增益及在线积累 |
| [docs/TESTING.md](docs/TESTING.md) | 单元测试分类、样例与合并原则 |
| [docs/RELEASE.md](docs/RELEASE.md) | **发版到 GitHub Release：脚本、gh 命令、自动 notes、删除重复 release、排错** |
| [docs/PROJECT_STATUS.md](docs/PROJECT_STATUS.md) | 当前版本、功能矩阵、验证状态、待办、交接说明 |
| [docs/DECISIONS.md](docs/DECISIONS.md) | 关键设计决策与原因（虚拟歌曲、队列语义、归档格式、缓存/歌词等） |
| [docs/DEBUGGING.md](docs/DEBUGGING.md) | 诊断日志、常见故障排查（转圈、导入、Studio、网络） |
| [docs/CHANGELOG.md](docs/CHANGELOG.md) | v0.1.0 → v0.114.11 版本记录 |
| [docs/DESIGN.md](docs/DESIGN.md) | 初版架构设计（含当前状态更新说明） |
| [docs/API_NOTES.md](docs/API_NOTES.md) | B 站接口实测笔记（wbi、登录、播放流、选流策略） |
| [docs/LIBRARY_ARCHIVE.md](docs/LIBRARY_ARCHIVE.md) | **归档 v3 格式规范（整库和专辑 ZIP）** |
| [docs/ARCHIVE_SCHEMA_V2.md](docs/ARCHIVE_SCHEMA_V2.md) | 归档 v2 历史设计（已被 v3 分域布局取代） |
| [docs/ARCHIVE_LAYOUT_V3.md](docs/ARCHIVE_LAYOUT_V3.md) | 归档/配置布局 v3（已实施：library/playlists/settings/covers + manifest bundle） |
| [docs/PAGE_INVENTORY.md](docs/PAGE_INVENTORY.md) | **页面清单/分类/默认壳/例外登记/新页面 checklist（新增页面前必读）** |
| [docs/UI_ARCHITECTURE.md](docs/UI_ARCHITECTURE.md) | **页面骨架 + 转场/状态/insets 规范（新增页面前必读）** |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | **页面种类 / 组件目录 / token / 选型流程 / 豁免清单（新页面唯一入口）** |
| [docs/MOTION.md](docs/MOTION.md) | **动效时长/曲线总表、跟手例外、调参入口（新增动效前必读）** |
| [docs/PLAYLISTS_STATS.md](docs/PLAYLISTS_STATS.md) | **歌单与听歌统计：信息架构、Room v4、记录规则、边界** |
| [docs/OFFLINE_CACHE.md](docs/OFFLINE_CACHE.md) | **专辑音频离线缓存：按分 P 缓存、多 P 专辑、缓存管理、边界** |
| [docs/LYRICS.md](docs/LYRICS.md) | **在线歌词：数据流、格式解析、自动匹配、Room 缓存、歌词页边界** |
| [docs/IMPORT_FORMATS.md](docs/IMPORT_FORMATS.md) | 专辑导入与分割点文本格式（三种粘贴格式） |
| [docs/samples/](docs/samples/) | 归档示例、分割点文本真实样例 |
| [docs/screenshots/](docs/screenshots/) | 模拟器/真机走查截图 |
