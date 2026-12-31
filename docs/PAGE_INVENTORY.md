# 页面清单与模板约束（v0.31.1：严格 Material 3 实用风格）

> 本文回答三件事：**现在有哪些页面、它们怎么分类、模板该管到什么程度**。
> 它是 [UI_ARCHITECTURE.md](UI_ARCHITECTURE.md)（骨架/转场/insets）与
> [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md)（组件/token 目录）之间的「页面登记表」。
>
> 约定：**新页面必须先登记到本文，再写代码**；未登记 = 页面架构不合规。

跨页面功能行、跳转行和操作菜单遵循 [前导图标规则](UI_ARCHITECTURE.md#功能行前导图标)。

平级视图（音乐库、导入专辑、听歌统计详情）使用 BiliContentTabs 下划线标签。局部单选（统计预览、响度筛选、目标响度、分割点时间格式）使用 BiliChoiceButtons 连体按钮。响度资料库只在筛选切换时重建入场追踪器，搜索框和筛选按钮不参与错峰。

## 1. 统计总览

- **导航目的地 19 个**：3 个一级 Tab、16 个层级路由。导入专辑与归档导入共用部分控件、各有入口。
- **沉浸覆盖层 1 个**：正在播放。当前队列、封面和歌词是同层分页。
- **底部弹层**：封面选择、歌词来源、歌词偏移、歌单详情添加歌曲、单曲与整辑入队和队列管理。
- 迷你播放条和底部导航属于常驻界面组件。

## 2. 页面清单

### T1 一级 Tab（3 个）

| 页面 | 路由 | 壳 | 内容结构 | 备注 |
| --- | --- | --- | --- | --- |
| 发现 | `home` | `BiliPageHeader`（v0.33.0 起无数量副标题） | 最近播放横栏 / 听歌统计 / 我的歌单 / 两列随机专辑（复用 `AlbumCard`） | 严格 M3 标准页头与区块模板 |
| 音乐库 | `library` | `BiliPageHeader`（v0.33.0 起无数量副标题） | 搜索 + 歌曲/专辑/艺术家三分栏 + 右侧字母索引，专辑双指缩放 3 至 5 列；**v0.33.0 起不渲染字母分隔头**（排序不变） | 默认模板 |
| 设置 | `settings` | `BiliPageHeader`（v0.33.0 起无副标题） | 分组卡片（`BiliGroup`/`BiliGroupHeader`），顺序：账号 → 播放（音质与播放来源、响度管理） → 歌词（歌词管理、API 26+ 桌面歌词） → 外观（深色模式、播放进度条、迷你条进度） → 存储与备份 → 诊断与维护（记录开关在日志详情）；全部 item 使用稳定 key/contentType；页头/账号静止，仅首屏顶部播放区按 0..2 轻微错峰，其余直接显示且滚动返回不重播；v0.93.0 起单动作行整行点按 | 默认模板 |

### T2 层级详情页（17 条路由）

| 子类 | 页面 | 路由 | 入口 | 内容结构 |
| --- | --- | --- | --- | --- |
| **内容详情** | 专辑详情 | `album/{albumId}` | 发现/音乐库/艺术家/统计/最近播放/导入完成 | 封面 + 曲数与时长 + 播放按钮 + 曲目列表（编号和播放动条共用居中列）。更多菜单保留加入队列或歌单、音频缓存、响度归一化、导出 ZIP 和管理专辑。本地专辑隐藏缓存和导出 |
| | 艺术家详情 | `artist/{artistName}` | 音乐库 | 艺术家名 + 播放全部专辑 + 专辑列表 + 默认折叠的歌曲区块（标题展开/收起、独立随机播放） |
| | 歌单详情 | `playlist/{playlistId}` | 发现/我的歌单 | 歌单信息 + 可折叠分组列表 + 编辑模式 |
| **汇总列表** | 我的歌单 | `playlists` | 发现 | 透明歌单列表 + 新建 |
| | 听歌统计 | `stats` | 发现 | 顶部单项汇总随 Tab 切换 + 统一歌曲行排行（带序号）；支持左右滑动切换两个榜单 |
| | 最近播放 | `recent_albums` | 发现 | 最近播放专辑透明列表（最多 10） |
| **导入/恢复** | 导入专辑 | `import` | 发现 | BV、搜索、归档、本地四个入口；本地可选专辑或艺术家文件夹 |
| | 导入复核 | `import_review/{source}` | 导入专辑 → BV 解析或搜索结果 | 共用专辑信息、封面、分 P 和分曲表单；返回保留上一级输入和草稿 |
| | 归档导入 | `import_archive` | 设置 → 存储与备份 → 音乐库备份 → 导入 ZIP | 选 ZIP 后自动预览，和发现页归档共用内容。只有设置入口的整库预览可确认覆盖全库 |
| **编辑** | 分曲编辑 | `split/{albumId}` | 专辑详情 | 分割点列表 + 工具条 + 保存 |
| | 多 P 曲目标题编辑 | `multi-page-tracks/{albumId}` | 专辑详情（多 P） | 分 P 标题批量编辑 |
| **系统/账号** | 登录 | `login` | 发现/设置 | 扫码登录 + 登录态 |
| | 诊断日志 | `diagnostics` | 设置 → 诊断与维护 → 诊断日志 | 日志开关 + 日志列表 |
| T4 | 管理专辑 | 无 | 专辑详情 → 更多 → 管理专辑 | BiliBottomSheet，编辑、导入歌词、来源维护及删除确认 |
| T2 | 音质与播放来源 | `audio_quality` | 设置 → 播放 | BiliDetailScaffold，在线播放、离线缓存与播放来源。专辑更多菜单用 T4 音频缓存抽屉单独选择 |
| T2 | 响度管理、播放策略、响度资料库、分析任务、高级设置 | `loudness/{section}`（home、policy、library、tasks、advanced） | 设置 → 播放 → 响度管理 | BiliDetailScaffold；当前增益、例外、按艺术家及专辑折叠、扫描管理与保护参数 |
| T4 | 前台响度分析 | 无 | 响度资料库、分析任务 → 立即分析 | AlertDialog，显示进度，返回或取消停止本轮 |
| T4 | 本曲响度、歌曲分析详情 | 无 | 播放页更多、响度资料库 | ModalBottomSheet |
| | 缓存管理 | `cache_management` | 设置 → 存储与备份 → 缓存管理 | 缓存与本地音频统计卡 + 艺术家折叠透明列表 + 分 P 音频详情弹层 + 批量升级标准无损面板（中断恢复确认、下载与转换独立进度和估时） + 清理 |
| **歌词** | 专辑导入歌词 | `album_lyrics/{albumId}` | 专辑详情 → 更多 → 管理专辑 | 选文件夹后按曲序匹配 |
| | 歌词管理 | `lyrics_management` | 设置 → 歌词 → 歌词管理 | 同页展开艺术家 → 专辑 → 本地歌词（透明列表行，保留勾选反馈与操作） |

### T3 沉浸页（1 个）

| 页面 | 形态 | 壳 | 结构 |
| --- | --- | --- | --- |
| 正在播放 | 覆盖层卡片（不在 NavHost） | 页面自管 insets/手势 | 左右分页（当前队列 / 封面页 / 歌词页）；共用曲名（`headlineLarge` 34sp）与艺术家。封面页含专辑封面、`PlaybackSeekBar` （整曲响度、实时频谱或波浪）、时间和播放控制。更多菜单可查看本曲响度、打开音量微调面板（与响度管理共用 T4 抽屉）。歌词左对齐，底部显示来源和时间偏移。展开标题区支持下拉，点艺术家或专辑名收起后打开对应详情，已在同一详情时只收起；迷你条底部显示只读曲目进度，时长未知时隐藏；迷你条与播放页的连续重排见 D92。 |

### T4 弹层/对话框

- **底部弹层**：专辑详情和导入复核的封面选择、歌词页的来源与偏移、歌单详情添加歌曲、单曲与整辑入队和队列管理。
- **设置页独立跳转卡片**统一使用 SettingsNavigationCard，内部为零内边距 BiliGroup 与 BiliNavigationRow。登录、缓存、歌词、响度和诊断入口由 UiArchitectureConsistencyTest 检查。
- **专辑与歌单详情操作菜单**：统一使用 `BiliActionMenuItem`，图标必填。响度入口复用 `LoudnessMenuItem`，由 `UiArchitectureConsistencyTest` 检查。
- **对话框**：编辑专辑信息、封面大图、单条分割点编辑、批量粘贴分割点、新建或重命名歌单、响度设置及删除/清空确认。
- 约束：优先复用现有组件；**不要每个页面复制一套 sheet/dialog 配置**；弹层不参与导航转场。

## 3. 模板约束分级（v0.31.0）

把「模板」拆成三层，避免一刀切：

### L0 全局强制（不可变，违反即 bug）

1. 导航层级/路由、返回行为、页面转场只在 [AppNavHost](../app/src/main/java/com/wonderlandkid/biliaudio/ui/navigation/AppNavHost.kt) 定义
   （Tab 瞬时、详情 push/pop 500ms、播放页跟手、歌词分页）；
2. 系统栏 insets 由 AppNavHost 外层 Scaffold 统一处理；页面不重复加 statusBar padding；
3. 详情列表使用 `BiliLayout.pageBottom`，迷你条避让由导航容器负责。
4. 每个页面必须处理 loading / empty / error；音乐内容行点击必须真正播放并高亮；禁止空 `onClick={}`；
5. 颜色只用 `MaterialTheme` 语义色（禁止硬编码 0xAARRGGBB）；动效只用 `BiliMotion` token；
6. 触控目标 ≥48dp、文字对比度按 Material 基线（Light/Dark 都必须可读）。

### L1 默认页面壳（建议，新页面默认用；例外要登记）

| 类型 | 默认壳 |
| --- | --- |
| T1 | `BiliPageHeader` |
| T2 | `BiliDetailScaffold`（返回 + 标题 + actions + Snackbar） |
| T3 | 页面自管（沉浸 insets/手势） |
| T4 | 复用现有 `ModalBottomSheet`/`AlertDialog` 组件 |

### 已登记的视觉/结构例外（v0.65.0 起）

| 页面 | 例外 | 批准版本 | 原因 |
| --- | --- | --- | --- |
| 发现（T1） | 「最近播放」区块由纵向 `BiliAlbumRow` 列表改为横向 `LazyRow` 卡片 rail（不再套 `BiliSection` 卡片） | v0.65.0（用户批准 M3 Expressive C 档） | 让首页第一屏有"大图 + 横向浏览"节奏；页头/其余三区块/容器族不变 |

> T1 其余约束仍有效：`BiliPageHeader` + `BiliSection`（听歌统计/我的歌单/随机专辑）+ `BiliAlbumRow`（统计区块）。

### L2 页面内部（自由）

> **导航拓扑树 ≠ 页面内容树**。页面是导航层的节点；页面内部由容器族自由组合，
> 不是「page 只能 group、group 只能 item」：
> - 容器族见 [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) §1.1（Section card/plain、CardGroup、Grid、Rank/Form、Message）；
> - `BiliSection` 内容槽是 `ColumnScope`、`BiliGroup` 内容槽是 `ColumnScope`，
>   都可以放任意 Composable；`BiliGroupItem` 只是常用行 helper，不是唯一内容类型；
> - 页面可以不用任何共享容器，直接写页面专属业务结构（但不得复制已有共享组件的实现）。


页面可以自由决定业务结构（区块划分、列表/网格、页面私有 Composable 的组织方式），
但**版式保持实用克制、沿用共享 M3 组件与 token**，不得私自改字体/页头/整体版式；
视觉例外需登记并先经用户确认。只要满足 L0 与「不复制已有共享组件」。

## 4. 模板限制审查（v0.31.0：放宽了什么、收紧了什么）

### 4.1 限制过紧的审查结论（v0.31.1 已回退大胆版式）

v0.31.0 曾尝试放宽以下规则来实现发现页杂志式版式；**v0.31.1 用户确认要「严谨实用 + 严格 Material 3」，
这些放宽全部回退**：

| 原规则 | v0.31.0 尝试 | v0.31.1 结论 |
| --- | --- | --- |
| T1 必须 `BiliPageHeader` | 允许自定义刊头 | **回退**：T1 严格使用 `BiliPageHeader` |
| 发现页必须 `BiliSection` + `BiliAlbumRow` | 改为「非列表版式」语义守卫 | **回退**：发现页恢复 `BiliSection`/`BiliAlbumRow` 模板 + 守卫 |
| 允许页面专属 hero/封面墙 | 发现页使用大 hero/封面墙/榜单卡 | **回退**：发现页恢复标准卡片/列表；页面私有视觉块仅保留给确需的页面并登记 |
| 允许 T1 自定义入场 | 发现页整段入场 | **回退**：保持「固定页头不做入场、内容区入场」 |
| 允许页面级出血/突破 `pageHorizontal` | hero 右侧出血 | **回退**：页面留白统一走 `BiliLayout` token |

保留的是「**页面登记制**」本身：以后如果确需视觉例外，必须先登记、再实现；
当前**没有任何 T1/T2 例外**（唯一非模板页面仍是 T3 正在播放）。

### 4.2 收紧了什么

1. **页面登记制**：新页面必须先在本文件登记类型/壳/入口/数据/空态/例外；
2. **转场唯一来源**：新增守卫，页面文件出现 `enterTransition`/`popEnterTransition` 直接测试失败；
3. **颜色无硬编码**：新增守卫，`ui/` 下（theme 除外）出现 `Color(0x...)` 直接测试失败；
4. **T1/T2 默认壳强约束**：T1 必须 `BiliPageHeader`；T2 详情页必须 `BiliDetailScaffold`；
5. **发现页恢复标准模板**：必须 `BiliSection` + `BiliAlbumRow` + `BiliPageHeader`（守卫）；
6. **设置卡片首行/迷你条留白**：原守卫保留。

### 4.3 守卫清单（`UiArchitectureConsistencyTest`，v0.109.4 共 14 条）

1. 禁止空 `onClick={}`；
2. 所有 T2 页面必须使用 `BiliDetailScaffold`；
3. 发现页必须使用 `BiliPageHeader` + `BiliSection` + `BiliAlbumRow`（严格 M3 模板）；
4. 设置卡片首行必须 `BiliGroupHeader`；
5. 详情列表使用 `BiliLayout.pageBottom`，迷你条避让由导航容器负责。
6. 页面级转场只能在导航层定义；
7. 页面/组件不得硬编码颜色。
8. 设置页单动作整行可点且备份使用约定标题；
9. 导入分栏使用短标签；
10. 本地导入支持艺术家文件夹；
11. 操作菜单图标与响度入口统一；
12. 实时频谱订阅位于封面/歌词分页之外，翻页不重启；
13. 统计预览卡与详情页支持水平滑动且保留点击/纵向滚动。
14. 当前队列位于封面左侧，队列按钮滑到左页。顶部横滑浏览最多十个队列，点击封面切换、长按通过 `BiliDestructiveConfirmation` 确认移除，点歌不离开左页。三页按返回直接收起，共用迷你条过渡。

## 5. 例外登记表

| 页面 | 例外内容 | 原因 | 登记版本 |
| --- | --- | --- | --- |
| 正在播放 | T3 沉浸页：自管 insets、顶部栏、手势 | 播放器需要全屏沉浸 | 既有 |

> v0.31.1 起发现页不再登记例外；当前**没有 T1/T2 视觉例外**。

> 例外只允许「页面视觉/版式」层面；L0 的导航、转场、insets、播放行为与无障碍约束不允许例外。

## 6. 新页面 checklist

1. 在本文 §2 登记：类型（T1/T2/T3/T4）、路由、入口、页面壳、内容结构、例外（如有）；
2. 用 [UI_ARCHITECTURE.md](UI_ARCHITECTURE.md) 的骨架接线（只在 AppNavHost 加路由/转场）；
3. 默认壳：T1 → `BiliPageHeader`；T2 → `BiliDetailScaffold`；T3 自管；T4 复用现有弹层；
4. 页面内布局自由，但用共享组件（`CoverImage`/`TrackRow`/`BiliGroup`/`EmptyState`…）与 token（`Spacing`/`BiliLayout`/`BiliMotion`）；
5. loading/empty/error 三态齐全；内容行可播放可高亮；
6. 需要新例外 → 先在本文 §5 登记并在 PR/提交说明里写原因；
7. 跑全量单测（含 `UiArchitectureConsistencyTest`），Light/Dark 各走一遍。

### 架构分支的迷你播放器路由

根 Tab、艺术家、专辑、分割编辑、我的歌单、歌单详情、听歌统计和最近播放共用 Routes.kt 的 miniPlayerRoutes。详情页的 Page 同步预留底部间距。导入和登录不显示播放器。UiArchitectureConsistencyTest 校验路由集合。
