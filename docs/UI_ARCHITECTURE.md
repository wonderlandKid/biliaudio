# UI 架构与页面模板（v0.31.1：严格 Material 3 实用风格）

> 目的：页面有统一骨架，页面内部保持实用、克制。
> **页面清单/分类/例外登记/新页面 checklist 见 [PAGE_INVENTORY.md](PAGE_INVENTORY.md)（新页面先在那里登记）。**
>
> v0.31.1 要点（用户确认「严谨实用 + 严格 Material 3」）：
> - T1 严格使用 `BiliPageHeader`（发现页大胆版式已回退）；
> - T2 默认/当前一律使用 `BiliDetailScaffold`；T3 沉浸页自管；T4 复用现有弹层；
> - 页面级转场只在 AppNavHost 定义、页面禁止硬编码颜色（两条守卫保留）；
> - 页面内部允许页面专属 Composable，但仅限确需并在 PAGE_INVENTORY 登记；当前无 T1/T2 例外。
>
> 非 Android 开发者也能按“页面类型 → 默认壳 → 状态约定”来理解。

## 1. 页面分四类

| 类型 | 路由/入口 | 有没有底部导航 | 顶栏 | 转场 | 当前页面 |
| --- | --- | --- | --- | --- | --- |
| **T1 一级 Tab 页** | `HOME/LIBRARY/SETTINGS` | 有 | `BiliPageHeader` 大标题页头 | Tab 瞬时切换 + 内容入场 | 发现 / 音乐库 / 设置 |
| **T2 层级详情页** | `ALBUM/SPLIT_EDITOR/ARTIST/IMPORT/IMPORT_REVIEW/IMPORT_ARCHIVE/DIAGNOSTICS/LOGIN` | 无 | `BiliDetailScaffold`（返回 + 标题 + actions） | 层级 push/pop（右进右出） | 专辑详情 / 编辑分割点 / 艺术家 / 导入 / 诊断 / 登录 |
| **T3 沉浸页** | `PLAYER`（卡片覆盖层；页内左右分页：封面/歌词） | 无 | 页面自己处理（播放页顶部栏/下拉关闭） | 播放页上下跟手；页内歌词左右滑动切换 | 正在播放（封面页/歌词页） |
| **T4 弹层/对话框** | ModalBottomSheet / AlertDialog | - | 系统/自定义 | 组件自身 | 播放列表、封面选择、确认框 |

规则：

- **T1 不再自己套 Scaffold**（底部导航/inset 由 `AppNavHost` 的 Scaffold 统一处理）；
  内容用 `BiliPageHeader` + `BiliSection` + 业务列表（发现页 v0.31.1 起恢复标准模板）；
  **固定页头/搜索/登录卡等静态元素不做入场**，只有列表/内容区用 `Modifier.entrance`；
- **发现页结构（v0.24.0）**：不重复放搜索栏（搜索统一在音乐库）；四个预览区块按
  「最近播放 → 听歌统计 → 我的歌单 → 随机专辑」排列，只露前 4 条，统一用 `HomeSectionCard`
  （`BiliGroup` + 左右 `Spacing.lg` 外边距 + 右上角操作）；详情：
  - 随机专辑：换一批/导入；单条打开专辑；
  - 我的歌单：查看全部 → Playlists；
  - 听歌统计：预览卡可点击或左右滑动切换「专辑时长 / 歌曲次数」（持久化 `AppSettings.homeStatsMode`），
    查看全部 → Stats；详情页同样支持左右滑动切换两个榜单；
  - 最近播放：查看全部 → RecentAlbums（详情最多 10 张）；
- **T2 一律用 `BiliDetailScaffold`**（或复杂页面至少用 `BiliTopBar`）；当前无例外。
  禁止在页面里手写 `Row { IconButton(back); Text(title) }` 式顶栏；
- **T3 不使用 T1/T2 模板**：全屏、insets、关闭手势都由页面自己管；
  播放器使用当前队列、封面、歌词三个水平分页。进度与控制跟随中间页。队列按钮滑向左页，点歌不离开队列。
  三页按返回或从顶部下拉均直接收起，保留页码和队列滚动位置。
- **T4 不要再复制一套 `ModalBottomSheet` 的配置**，优先复用现有组件。

## 2. 层级页面模板

### 2.1 `BiliDetailScaffold`

```kotlin
@Composable
fun BiliDetailScaffold(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    snackbarHostState: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
)
```

统一保证：

- `Scaffold` 容器色 = `surface`；
- `contentWindowInsets = WindowInsets(0)`（系统 inset 交给 AppNavHost 外层）；
- 顶栏 = `BiliTopBar`：返回键左侧、标题 `titleLarge`、actions 右侧；
- Snackbar 由传入的 `SnackbarHostState` 统一处理；
- 内容接收 `innerPadding`，不要重复系统栏 padding。

### 2.2 `BiliTopBar`

复杂页面如果自己有 Scaffold/特殊内容，可只用 `BiliTopBar(onBack, title, actions)` 统一顶栏。

### 2.3 什么时候不用模板

- 播放页/歌词页：沉浸全屏、自己的 insets 和手势；
- ModalBottomSheet/AlertDialog：属于 T4；
- 页面内嵌的局部卡片：用 `Surface`/`BiliGroup`（导入页用文件私有 `ImportCard`）等组件，不是页面模板。

## 2.1 内容组合（v0.32.0）

导航拓扑是严格的树；页面内容不是。页面内部用容器族自由组合：
`BiliSection`（Box：Card / Plain）+ `BiliGroup`/`BiliGroupItem` + 页面专属业务块，
内容槽接受任意 Composable（不是只能放 item）。容器族说明见 [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) §1.1。
页面专属业务块不等于视觉实验：字体/页头/整体版式仍按严格 M3 规范，视觉例外必须先登记。

## 3. 状态与数据流约定

每个 Screen 对应一个 ViewModel，Screen 只做：

1. `collectAsStateWithLifecycle()` 收集 `@Immutable` 的 UiState；
2. 把用户事件转发到 ViewModel 方法；
3. 按 `isLoading / error / empty / content` 渲染；
4. 一次性消息（message）通过 `LaunchedEffect` 消费（Snackbar），消费后 `consumeMessage()`。

禁止：

- 在 Composable 里直接访问 Repository / 播放引擎（应通过 ViewModel 或 AppContainer 注入）；
- 在 UI 里做排序/分组等重计算（放 ViewModel / 数据层，并缓存）；
- 多个页面各自定义相同的“加载/错误/空态”文案逻辑（新页面优先复用 `LoadingBox`、`EmptyState`）。

## 4. 共享视觉组件

| 组件 | 位置 | 用途 |
| --- | --- | --- |
| `BiliPageHeader` | `ui/components/PageHeader.kt` | T1 页大标题 + 副标题 |
| `BiliDetailScaffold` / `BiliTopBar` | `ui/template/BiliPageTemplates.kt` | T2 统一容器/顶栏 |
| `BiliGroup` / `BiliGroupItem` | `ui/components/BiliGroup.kt` | 分组卡片与组内条目的统一背景/圆角/内边距/字体/点击态 |
| `BiliGroupSectionTitle` | `ui/components/BiliGroup.kt` | 分组外的小节标题（设置/缓存等统一） |
| `SearchField` / `SearchBarEntry` | `ui/components/Common.kt` | 胶囊搜索框/入口 |
| `TrackRow` / `AlbumCard` / `CoverImage` | `ui/components/` | 列表行/卡片/封面 |
| `EmptyState` / `LoadingBox` | `ui/components/Common.kt` | 空态/加载态 |
| `ImportCard` | `ui/imports/ImportComponents.kt`（文件私有） | 导入页五处卡片容器（加载/视频预览/归档模式/归档预览/导入报告），不跨页复用 |

尺寸、圆角、间距统一用 `ui/theme/Tokens.kt`（`Spacing`/`Dimens`）；动效统一用
`ui/theme/Motion.kt` 的 `BiliMotion` + `Entrance.kt`，不要页面内散写时长/曲线。

### Group / Item 怎么保证一致

- 分组容器统一 `BiliGroup`：`Dimens.cardCorner` 圆角 + `surfaceContainerHigh` + 标准内边距；
- 组内行统一 `BiliGroupItem`：leading/标题/副标题/trailing 的间距、字体、点击裁剪与点击态只维护一份；
- 设置分类卡片直接使用 `BiliGroup`（不再保留页面私有别名）；设置卡片、响度表单、登录预览与统计/缓存汇总卡使用同一套卡片模板；
- 导入页卡片统一复用该文件私有 `ImportCard`（`SearchResultRow` 与 `ArchivePreviewItemRow` 保持专用）；
- 普通内容列表（缓存管理、歌词管理、我的歌单、最近播放、统计榜单、音乐库等）使用透明行直接落在页面底色上，
  不逐行包 `BiliGroup`；折叠分组用 `BiliFolderRow`（缩进 + 展开箭头/状态表达层级），保留选中反馈与操作按钮；
- 标准列表内容留白用 `BiliLayout.listContentPadding`（左右 `pageHorizontal`、顶 `Spacing.sm`、底 `pageBottom`）；已用于 `LyricsManagementScreen`、`PlaylistsScreen`、`CacheManagementScreen` 三处，`RecentAlbumsScreen` 与 `StatsScreen` 双榜由架构守卫锁定保留字面量；
- 组内自定义内容（如统计时长条、缓存音频 chips）只允许在 **BiliGroup 容器内部**做业务排版，
  不重新定义卡片背景/圆角/阴影；
- 列表行统一复用 `TrackRow`/`SongRow`；页面壳统一 T2 模板；空态/加载态统一 `EmptyState`/`LoadingBox`。

### 设置卡片首行模板

设置卡片统一用 `BiliGroupHeader`：24dp 图标 + `bodyLarge` 标题 + `bodySmall` 副标题，
右侧可放 Switch/操作；账号头像属于身份例外。分组容器仍用 `BiliGroup`。

### 同类 Group/Item 的行为规则（v0.22.1 审计）

- **卡片容器**：整组设置/表单/汇总使用 `BiliGroup`；需要整卡点击时用 `BiliGroup(onClick=...)`，不要给内部 Row 再加一个不同命中区域；
- **普通内容列表**：透明行直接放进列表（`TrackRow`/`SongRow`/`BiliGroupItem`/`BiliNavigationRow`），不逐行套卡片背景；
- **组内普通行**：一律 `BiliGroupItem`；`onClick=null` 表示纯展示，右侧按钮承担明确动作；
- **曲目编号**：编号与播放动条共用居中列，切换播放状态不得改变标题起点。有封面时保留排名，动条居中叠于封面。
- **音乐内容行**：一律 `TrackRow`/`SongRow`，点击必须真的播放（不能 `onClick={}` 空实现）；
  - 音乐库/统计歌曲行 → 播放所属专辑并从该曲开始；
  - 歌单详情 → 从歌单队列中该曲开始播放；
  - 当前曲目必须有 highlight（`isCurrent`/`isPlaying`）；
- **管理类列表/卡片**（缓存/诊断等）只提供明确动作（删除/详情/进入），不让整行或整卡点击承载模糊行为；
- 同类卡片/行如果视觉一致但行为不同，必须在设计上能解释（例如“统计专辑卡可打开专辑，缓存卡只做管理”），
  并在新增页面 checklist 里写明。

## 5. 导航/返回/动画规则（摘要）

- 一级 Tab：瞬时切换，内容入场；三个 Tab 行为平级；
- 根 Tab 注册：`AppNavHost` 内的局部 `NavGraphBuilder.rootTabComposable(route, content)` 仅用于 `Routes.HOME`、`Routes.LIBRARY`、`Routes.SETTINGS` 三个 T1 根 Tab，统一瞬时转场、`Page(applyMiniInset = false)` 与 `RootTabPage` 包裹及底栏状态/高度回调；不用于详情页/其他路由，也不跨重组缓存状态；
- 层级页：push 新页从右整页进入、旧页整页向左退出；pop 当前页整页向右退出、上一页从左整页回位；
  Tab↔详情也走这条；Tab↔Tab 才瞬时；**固定 500ms**；无 alpha/scale；
- 所有动画时长/曲线见 [MOTION.md](MOTION.md)；禁止匀速/LinearEasing，导航动画不跟手速联动；
- 预测式返回：Manifest 关闭 predictive back（`enableOnBackInvokedCallback=false`），
  手势只提交普通 back，由 NavHost 播放正常 pop；不做手势预演；
- 深色模式系统栏：`AppTheme` 根据 App 深色设置调整状态栏/导航栏图标明暗；
- 一级 Tab 根返回：第一次 Toast“再返回一次退出应用”，2 秒内第二次才退出；
- 导入复核是导入专辑的子页。返回恢复原输入或搜索；查看导入的专辑时一并移除导入与复核页面。
- 播放页：迷你条 ↔ 播放页上下跟手；播放页内弹层返回优先关弹层。

## 6. 新增页面 checklist

1. **先定类型**：T1 / T2 / T3 / T4，并在路由处选对应转场；
2. **T2 用 `BiliDetailScaffold`**（T1 用 `BiliPageHeader`；T1 页头静态、列表内容入场）；
3. ViewModel 定义 `@Immutable` UiState，Screen 只收集 + 转发事件；
4. loading/error/empty 复用公共组件；一次性提示走 Snackbar + consume；
5. 列表加稳定 key + contentType；重计算放数据层/ViewModel；
6. 不新增页面级手写动画；需要新 token 先加到 `BiliMotion`；
7. 更新本文档的“当前页面”表 + docs/CHANGELOG（如涉及规范）。

## 7. 当前迁移状态（v0.12.0）

| 页面 | 类型 | 模板 |
| --- | --- | --- |
| 发现/音乐库/设置 | T1 | `BiliPageHeader` |
| 专辑详情 | T2 | `BiliDetailScaffold` + actions |
| 编辑分割点 | T2 | `BiliDetailScaffold` + actions |
| 艺术家详情 | T2 | `BiliDetailScaffold` |
| 导入 / 搜索 / 归档导入 | T2 | `BiliDetailScaffold` |
| 诊断日志 | T2 | `BiliDetailScaffold` |
| 扫码登录 | T2 | `BiliDetailScaffold` |
| 正在播放 | T3 | 页面自管 |
| 正在播放（当前队列 ↔ 封面页 ↔ 歌词页，`ui/player/lyrics/`） | T3 | 页面自管（内部左右分页） |
| 播放列表/封面选择/确认 | T4 | ModalBottomSheet/AlertDialog |


### 全局底部安全区（v0.26.1）

`AppNavHost` 统一给 NavHost 内容区加底部 inset：

- 迷你条可见且未展开时：内容区整体上移 `BiliLayout.miniPlayerContentInset`，页面最后一项不会被 Haze 迷你条盖住；
- 键盘弹出时：改用 `imePadding()`，并且迷你条 inset 归零，避免“迷你条 + IME”重复叠加；
- 详情页的迷你条避让由导航容器负责。列表只添加常规末尾间距。根 Tab 将迷你条高度计入列表的 contentPadding。
- 详情页的反馈条随 `BiliDetailScaffold` 布局。设置页和播放页共用 `BiliSnackbarHost`，由各自页面传入底部安全区。

## 功能行前导图标

- 设置、详情和弹层里的独立开关、功能单选和操作行使用 BiliOptionRow。跳转行使用 BiliNavigationRow，传入 optionIcon 或已有封面。常规图标使用 Rounded、24dp 和主题色，强调底色用对应前景色。
- 操作菜单使用 BiliActionMenuItem，长标题最多两行，左侧表达用途，右侧勾选表达当前状态，危险操作使用 error。图标与文本同义时不重复朗读。队列移除复用 `BiliDestructiveConfirmation`。
- 深色模式等短参数用连体按钮；需要比较说明文字的音质和进度条使用单选行。未选中项的图标使用 `onSurfaceVariant`。
- 纯说明、连续数值、分页标签、连体按钮及其溢出列表不加功能图标。内容行保留封面、勾选框或编号，避免叠加标识。
