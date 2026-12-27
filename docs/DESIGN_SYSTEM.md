# 页面 / 组件设计系统清单（v0.24.0）

带强调底色的入口、选中行和状态卡片使用与容器配对的前景角色。发现页登录入口通过 `optionIcon` 和 `BiliNavigationRow.foregroundColor` 将图标、副标题、辅助文本和箭头统一到 `onPrimaryContainer`，标题继承外层 Surface。全局主题换色按实际容器颜色维持文本对比度。

> 目标：先选“页面种类”，再选“组件种类”，最后只填内容；不再每个页面自己决定卡片/留白/字号。
> 本文是 UI 的**唯一组件目录**；新增页面先查这里，找不到合适组件再新增，不能页面内手写同类实现。
> 一致性由 `app/src/test/java/com/wonderlandkid/biliaudio/ui/UiArchitectureConsistencyTest.kt` 做源码级守卫
> （v0.109.4 起 14 条：空点击 / T2 默认壳 / 发现页标准模板 / 设置组头与单动作行 / 迷你条留白 / 页面转场唯一来源 /
> 禁止硬编码颜色 / 导入标签与本地文件夹 / 操作菜单图标 / 频谱分页连续性 / 统计左右滑动 / 队列分页与连续选歌）。
> 页面清单、分类与例外登记见 [PAGE_INVENTORY.md](PAGE_INVENTORY.md)。

## 1. 页面种类（先选类型）

| 类型 | 规则 | 适用页面 | 页面壳 |
| --- | --- | --- | --- |
| **T1 一级 Tab** | 无自己的 Scaffold；有底部导航；必须 `BiliPageHeader`；内容按区块/列表组织（v0.31.1 起严格 M3，无例外） | 发现 / 音乐库 / 设置 | `BiliPageHeader` + `BiliSection` / 业务列表 |
| **T2 层级详情页** | 有返回、无底部导航；统一 push/pop；页面内系统 inset 由外层管 | 专辑详情、分曲编辑、艺术家、导入、搜索、归档导入、登录、诊断、缓存管理、我的歌单、歌单详情、听歌统计、最近播放 | `BiliDetailScaffold` |
| **T3 沉浸页** | 页面自管 inset/手势；不套 T2 模板 | 正在播放卡片（页内左右分页：封面/歌词） | `NowPlayingScreen` / `NowPlayingLyricsPane` |
| **T4 弹层/对话框** | 盖在当前页上，不参与导航转场 | 播放列表、封面选择、封面大图、确认框、新建/重命名歌单 | `ModalBottomSheet` / `AlertDialog` / `Dialog` |

### 1.1 容器族（v0.32.0）

**导航拓扑树 ≠ 页面内容树**：导航层是严格树（Tab / 详情 / 沉浸 / 弹层），
但页面内部不是「只能 group 包 item」。容器是工具箱，页面自由组合：

| 容器族 | 实现 | 内容槽 | 说明 |
| --- | --- | --- | --- |
| **Section** | `BiliSection` | `ColumnScope`（任意 Composable） | 区块标题 + 操作 + 内容；`container = Card`（默认，卡片）或 `Plain`（直接放页面背景，适合网格/编辑式列表） |
| **CardGroup** | `BiliGroup` + `BiliGroupHeader` + `BiliGroupItem` | `ColumnScope` | 卡片分组；`BiliGroupItem` 只是常用「行」helper，不是唯一允许内容 |
| **Grid** | 页面级：`LazyVerticalGrid` 或 `BiliSection(Plain) { chunked 行 }` | 自定义 | 网格分区目前允许页面自定（有 letter 分组等特殊需求） |
| **Rank / Stat** | 组合 `BiliGroupItem`/`BiliGroupHeader`/自定义行 | 任意 | 统计/榜单没有独立模板，允许页面组合容器 |
| **Form** | `BiliGroupItem` + 输入控件 | 任意 | 设置/导入表单 |
| **Message** | `EmptyState` / `LoadingBox` | - | 空态/加载态 |

容器只负责一致性属性：页面左右留白、区块标题样式、卡片圆角/背景、点击/无障碍、间距 token。
**内容槽接受任意 Composable**；页面可以只用容器、也可以写页面专属业务块（需在 PAGE_INVENTORY 登记）。
不要在每个页面里复制同一套容器（例如再手写一个 `Surface(cardCorner)` 卡片）。

### 1.2 列表样式分类（v0.109.1 盘点）

普通内容列表默认使用**透明行**：行直接放在页面底色上，不逐行套 `BiliGroup` 卡片背景。
卡片只保留给整组设置/表单、汇总信息以及专用预览/编辑/状态卡。

| 样式 | 用途 | 实现 | 盘点（按可见列表区域/页面区块计）与代表 |
| --- | --- | --- | --- |
| **透明内容列表** | 普通内容行与同页折叠分组行 | `TrackRow`/`SongRow`/`BiliGroupItem`/`BiliNavigationRow` 直接放进列表；折叠用 `BiliFolderRow`，子项缩进 + 展开箭头/状态 | 18 处。代表：音乐库歌曲/艺术家、专辑详情曲目、歌单详情、听歌统计双榜、我的歌单、最近播放、缓存管理、歌词管理、响度资料库、播放队列、歌词来源、添加歌曲弹层 |
| **整组/汇总/表单卡片** | 设置分类、统计/缓存汇总、表单、导入预览与结果汇总 | `BiliSection(Card)` / `BiliGroup` / `BiliSection` 卡片内放多行 | 约 12 个页面/区块区域。代表：设置页分组卡、发现页三个 `BiliSection`、多 P 曲名编辑、统计与缓存汇总、播放页缓存进度、诊断设备卡与日志容器、导入/登录卡片 |
| **网格 / 横向封面卡** | 专辑封面网格、横向推荐 rail、封面选择 | `AlbumCard` / `CoverPickerSheet` 网格 | 4 处。代表：音乐库专辑网格、艺术家详情专辑网格、发现页最近播放 rail、封面选择网格 |
| **专用编辑/预览/状态卡** | 需要行级卡片承载编辑选中或导入状态的内容 | 页面专用 `Surface`/`Card` | 3 类。代表：分曲编辑时间轴行、导入搜索结果缩略图卡、归档预览/结果/错误卡 |

> 普通内容列表不再逐行包 `BiliGroup`；本次已移除缓存管理、歌词管理、我的歌单、最近播放、响度资料库的逐行卡片。
> 折叠行保留缩进层级与 `stateDescription`，选中态继续使用勾选/当前项高亮（如歌词多选 Checkbox、`TrackRow` 当前曲、
> `SourceRow` 选中胶囊），操作按钮与 ≥48dp 触控范围不变。设置卡片、汇总卡、表单/预览卡和分曲编辑时间轴行不在此列。


### 页面清单

| 页面 | 类型 | 入口 | 页面壳 |
| --- | --- | --- | --- |
| 发现 | T1 | 底部 Tab | `BiliPageHeader` + `BiliSection` ×4 |
| 音乐库 | T1 | 底部 Tab | `BiliPageHeader` + `SearchField` + `BiliContentTabs`（等宽下划线，含数量） |
| 设置 | T1 | 底部 Tab | `BiliPageHeader` + `BiliGroup` 卡片 |
| 专辑详情 / 分曲编辑 / 分 P 曲名编辑 / 艺术家 / 导入 / 登录 / 诊断 / 缓存管理 | T2 | 各自上游 | `BiliDetailScaffold` |
| 我的歌单 / 歌单详情 / 听歌统计 / 最近播放 | T2 | 发现页四个区块 | `BiliDetailScaffold` |
| 正在播放（当前队列 ↔ 封面页 ↔ 歌词页） | T3 | 迷你条上滑 | 自管（页面内左右分页，v0.28.0） |

## 2. 组件种类（再选组件）

### 2.1 页面壳 / 页头

| 组件 | 用途 | 不要再做 |
| --- | --- | --- |
| `BiliPageHeader` | T1 大标题 + 副标题 | 页面内自写大标题 |
| `BiliDetailScaffold` | T2 返回顶栏 + Snackbar + innerPadding | 手写 Row(back+title) |
| `BiliTopBar` | 复杂 T2 页只用顶栏 | 手写返回图标布局 |

### 2.2 区块 / 分组

| 组件 | 用途 | 说明 |
| --- | --- | --- |
| `BiliSection` | **页面区块**：统一左右留白 + 区块标题/操作 + 分组卡片 | 发现页四区块；不要再 `BiliGroup(modifier=Modifier.padding(horizontal=...))` |
| `BiliGroup` | 整组设置/表单/汇总卡片背景、圆角、内边距、整卡点击 | 纯容器；不作为普通内容列表的逐行背景 |
| `BiliGroupHeader` | 卡片首行：24dp 图标 + bodyLarge 标题 + bodySmall 副标题 + 可选 trailing | 设置卡片、歌单与听歌统计备份、统计汇总 |
| `BiliGroupSectionTitle` | 组外小节标题（设置页等统一） | 不要自写 titleMedium/primary 文本 |
| `BiliGroupDivider` | 组内分割线 | 不要逐条猜间距 |

### 2.3 行 / 条目

| 组件 | 用途 | 点击行为 |
| --- | --- | --- |
| `BiliGroupItem` | 分组内标准条目（leading/title/subtitle/trailing） | `onClick=null` = 纯展示；有回调 = 整行可点击 |
| `BiliOptionRow` | 带功能图标的操作、单选、开关 | 纯展示和内容列表沿用 BiliGroupItem |
| `BiliNavigationRow` | 打开子页面的整行入口 | 共用最小行高、间距与右箭头。展开同页内容用展开箭头，文件选择和开关保留对应控件 |
| `BiliFolderRow` | 同页可展开分组，透明行，提供展开箭头和 TalkBack 状态 | 歌词管理与缓存管理；子项缩进，列表间距 4dp，不包 `BiliGroup` 卡片 |
| `BiliAlbumRow` | 专辑行（封面 48dp + 标题/艺术家 + trailing） | 打开专辑详情 |
| `TrackRow` / `SongRow` | 歌曲行 | 可同时显示行首序号与封面；当前曲显示播放或暂停，带封面的行只在封面中央显示三根水平和垂直居中的主题主色实心柱，不加圆形底色 |

### 2.4 状态 / 搜索 / 媒体

| 组件 | 用途 |
| --- | --- |
| `SearchField` / `SearchBarEntry` | 可编辑搜索 / 搜索入口 |
| `LoadingBox` / `EmptyState` | 加载 / 空态 |
| `CoverImage` | 统一封面加载 + 圆角 |
| `PlayerSurfaceLayer` 的紧凑态 | 静止时的 Haze 毛玻璃 |
| `LyricLineRow` / 歌词面板等 | T3 歌词页专用，不参与页面模板 |

### 2.5 选择与反馈

先判断切换的范围。不同浏览视图、独立流程或完整榜单之间的导航使用等宽下划线标签。同一张卡片内切换指标、过滤当前列表或设置单个参数使用连体按钮。选项数量相同也可能适用不同组件。

例如，发现页统计预览只改变卡片内的统计口径，用连体按钮。进入统计详情后，用户在两个完整排行榜间导航，用下划线标签。两处都保留点击和左右滑动。切换时只重播内容入场，选择控件保持原位。

| 组件 | 用途 |
| --- | --- |
| `BiliContentTabs` | 平级视图使用 M3 PrimaryTabRow。适用于音乐库、导入专辑、听歌统计详情 |
| `horizontalSwipeSwitch` | 统计预览卡/详情榜单左右滑动切换；只消费水平拖拽阈值后的移动，保留子项点击与纵向滚动 |
| `BiliChoiceButtons` | 局部单选使用 M3 Expressive 连体按钮，按文字宽度左右各留 12 dp（`Spacing.md`），空间不足时提供溢出菜单。适用于统计预览、响度筛选、目标响度和分割点时间格式 |
| `BiliDestructiveConfirmation` | 显示危险操作的影响、执行中状态和可重试错误 |
| `BiliSnackbarHost` | 统一反馈条横向边距，由页面壳提供底部安全区 |

## 3. 设计 token

| token | 内容 | 规则 |
| --- | --- | --- |
| `BiliLayout.pageHorizontal` | 页面左右留白 16dp | 所有页面级左右 padding |
| `BiliLayout.listContentPadding` | 标准列表内容留白：左右 `pageHorizontal`、顶部 `Spacing.sm`、底部 `pageBottom` | 已用于 `LyricsManagementScreen`、`PlaylistsScreen`、`CacheManagementScreen` 三处；`RecentAlbumsScreen` 与 `StatsScreen` 双榜受架构守卫约束保留现有字面量 |
| `BiliLayout.sectionHeaderVertical` | 区块间距 | `BiliSection` 内部使用 |
| `BiliLayout.groupItemHorizontal/vertical` | 组内条目 padding | `BiliGroupItem` 内部使用 |
| `BiliLayout.leadingIconSize` | 24dp | 组头及功能图标 |
| `BiliLayout.listCoverSize/Corner` | 48dp / 12dp | 专辑行封面 |
| `BiliLayout.contentBottomWithMiniPlayer` | 96dp | 有迷你条的列表底部 |
| `Spacing` / `Dimens` | 基础间距 / `cardCorner` 28dp / `heroCorner` 32dp | 不要散写魔法数字 |
| `BiliShapes`（`MaterialTheme.shapes`） | M3E 尺度 4/8/12/16/28 | 组件形状优先取 `MaterialTheme.shapes.*`，别再写裸 `RoundedCornerShape(数字)` |
| `BiliTypography` | display 52/40、headline 34/30、titleLarge 24（v0.64.0） | 标题层级只从这里取，页面内不要 `fontSize = …sp` |
| `BiliMotion` + `Entrance` | 动效时长/曲线 | 见 docs/MOTION.md |

## 4. 新页面选择流程

1. 先定页面类型（T1/T2/T3/T4）；
2. 选页面壳：`BiliPageHeader` / `BiliDetailScaffold` / 自管；
3. 页面内容按区块：`BiliSection` → `BiliGroup` → `BiliGroupItem`/`BiliAlbumRow`/`TrackRow`；
4. 卡片首行用 `BiliGroupHeader`；小节标题用 `BiliGroupSectionTitle`；
5. 状态用 `LoadingBox`/`EmptyState`；搜索用 `SearchField`；
6. 页面级左右 padding 用 `BiliLayout.pageHorizontal`；有迷你条的列表底部用 `BiliLayout.contentBottomWithMiniPlayer`；
7. 不写空点击、不复制卡片、不硬编码卡片圆角/背景。

## 5. 尚未统一的部分（明确豁免）

这些不是“漏改”，而是**领域专用内容**，不属于通用 group/item 类：

- 导入页私有容器：`ui/imports/ImportComponents.kt` 文件内 `ImportCard` 统一 `ImportLoadingCard`、`VideoPreviewCard`、`ArchiveModeSelector`、`ArchivePreviewCard`、`ArchiveImportReportCard` 五处卡片（满宽 + `extraLarge` + `surfaceContainerHigh`）；`SearchResultRow` 与 `ArchivePreviewItemRow` 保持专用不套用；登录页二维码卡片仍为内容形态专用，页面壳已经是 T2 模板；
- 专辑详情的 Hero/封面大图、分曲编辑的时间轴行：专用媒体组件；页面壳/顶栏已统一；
- 播放页/歌词页：T3 沉浸页，按设计自管；
- 封面选择/播放列表等 T4 弹层：组件自身状态；
- 设置里的歌单与听歌统计备份按钮区（导出/导入歌单与统计）：一张卡有两个独立动作，保留并排按钮；
  音乐库备份的导出/恢复已改为整行可点的标准 `BiliGroupItem`，不再需要右侧小按钮。

## 6. 自动守卫

`UiArchitectureConsistencyTest` 当前检查：

- 详情页必须使用 `BiliDetailScaffold`；
- UI 层禁止 `onClick = {}` 空实现；
- 发现页必须用 `BiliSection`/`BiliAlbumRow`，不能恢复私有卡片；
- 设置卡片必须用 `BiliGroupHeader`，单动作行必须整行可点；
- 导入页短标签与本地文件夹导入、操作菜单图标；
- 详情列表底部留白由导航容器负责，使用 `BiliLayout.pageBottom`；
- 页面转场只在导航层定义，页面/组件不得硬编码颜色；
- 实时频谱订阅位于封面/歌词分页之外，翻页不重启；
- 统计预览卡与详情页支持水平滑动，保留按钮/Tab 与纵向滚动；
- 队列复用播放器水平分页，选歌后保留页面和列表位置。

新增组件时，同步更新本文档与守卫测试；否则视为未完成。
