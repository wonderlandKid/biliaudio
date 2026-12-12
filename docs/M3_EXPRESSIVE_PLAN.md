# Material 3 Expressive 视觉升级计划（提案）

## v0.104.1 单选按钮升级

- 发现页听歌统计采用 ButtonGroup、首尾连接形状和 animateWidth，超出可用宽度的选项进入菜单。
- 多 P 导入方式采用独立 ToggleButton，在 FlowRow 中按可用宽度换行。归档导入继续使用分段按钮。

## v0.103.0 组件复查

- 专辑详情主操作采用 Medium Button 的尺寸、图标间距和按下形变。共享 LoadingBox 使用 LoadingIndicator，行内小转圈与确定进度保留原样。
- 播放进度沿用主题语义色，按产品要求改用自绘柱状波形。下表中的波浪轨道属于历史方案。

## 历史阶段

> 状态：**实施中**。基线 `main @ 8aec857`（v0.62.3）。
> 已定档：**C 大胆**（含轮播/视差/形状变形），节奏为**先做到 P1 再验收**。
> - ✅ P0 v0.63.0：material3 1.5.0 + `MaterialExpressiveTheme` + `MotionScheme.expressive()`，截图证明零视觉差异
> - ✅ P1 v0.64.0：形状/字体/调色板 token 层，前后对比见 `docs/screenshots/m3e_v0.64/compare/`
> - ✅ P2 第一批 v0.65.0：播放键形状变形、波浪进度条、专辑详情 hero、发现页横向 rail
> - ✅ P2 第二批（部分）v0.66.0：专辑详情 `SplitButton`
> - ✅ P2 第二批 v0.67.0：发现页 hero 横滑（自绘 LazyRow + 屏宽 72% + snap，替代不可控的 CenteredHeroCarousel）
> - ✅ P2 第三批 v0.75.0：专辑详情封面视差；v0.76.0：ToggleButton + ButtonGroup
> - 🔜 P2.5「真无缝过渡」（用户批准松绑 v0.55/v0.59.3，见 DECISIONS D89）：
>   v0.80.0 起播放器转场按图1改为「同一张卡片长大」（D91）：迷你条卡片唯一表面、播放页内容在卡片内平移/裁剪、仅封面 hero；
>   v0.79.0 的独立页淡入已被用户否决。后续播放页只做页面内部视觉，不再做独立页/曲名 overlay
> - ⏭ 之后 P3（ShortNavigationBar / 设置页互斥 ToggleButton）/ P4
>
> **调色板结论（P1 期间推翻计划原假设）**：`PaletteStyle.Expressive` 会让主/次/三级色相各自漂移
> （粉 + 绿 + 紫），全站配色散架；改用 `PaletteStyle.Vibrant`（保色相、提彩度）。见 DECISIONS D88。
>
> 相关文档：[DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) · [UI_ARCHITECTURE.md](UI_ARCHITECTURE.md) ·
> [PAGE_INVENTORY.md](PAGE_INVENTORY.md) · [MOTION.md](MOTION.md) · [DECISIONS.md](DECISIONS.md)

---

## 0. 一句话结论

**把项目从 "Material 3 扁平实用" 升级为 "Material 3 Expressive"，用官方 token 体系换掉「保守」的那一层：
更大的形状尺度、更饱和的封面种子色、更重的标题层级、以及会「动」的组件形态。**

技术上是一次**已验证可行**的依赖升级（material3 1.4.0 → 1.5.0 stable），
视觉上分 5 个版本（v0.63 → v0.67）落地，**每一版都可单独回退**。

已实测（隔离 worktree，未改动仓库）：

| 验证项 | 结果 |
| --- | --- |
| `material3 1.5.0` 与现有 Compose BOM 共存 | ✅ 解析成功，无冲突 |
| 全量 `:app:compileDebugKotlin` | ✅ BUILD SUCCESSFUL（仅 deprecation 警告） |
| `MaterialExpressiveTheme` + `MotionScheme.expressive()` | ✅ 1.5.0 下可直接调用（本次 spike 实测） |
| 全量单元测试 `:app:testDebugUnitTest` | ✅ **216/216 通过** |

---

## 1. 为什么这次和失败的三次不一样

| 版本 | 尝试 | 结局 | 教训 |
| --- | --- | --- | --- |
| v0.29.0 | 自创 Editorial / Spatial / Modern Skeuomorphism | v0.30.0 回退 | 用户认为"过于大胆冒险"；**不要自创视觉语言** |
| v0.60.0 | 「iOS 肉感」按压回弹 / 弹簧转场 / 视差 | v0.62.0 全部移除 | 幅度小的动效**几乎不可感知** |
| v0.61.0 | material3 1.5.0-rc01 + `MotionScheme.expressive()` | v0.61.1 回退 | **只开动效 = 手感提升不明显**，不值得钉版本 |

**结论（本次计划的核心假设）：**

1. **感知来自形状、颜色、字号、组件形态，而不是动效**。M3 Expressive 的"大胆"首先是**看起来**更大胆，
   其次才是动起来。所以计划把 80% 的预算放在前三项。
2. **必须改官方 token 化体系内的东西**。M3 Expressive 是 Material 3 的官方演进（有完整 token / 组件 / 规范），
   不是 v0.29 那种自创语言——这正是它能"大胆"却不"冒险"的原因。
3. **动效依然要做，但只作为收尾**（`MotionScheme.expressive()` 一行拿到，不投入额外工作量）。

**与 v0.61.0 的关键差异**：那次只升级版本 + 开弹簧，视觉 token 一个没动，所以"没感觉"是必然的；
本次的主战场是 `BiliShapes` / `BiliTypography` / 调色板 / 组件形态。

### 必须保留的红线（不因本次改动而放开）

- **不要液态玻璃 / 大面积毛玻璃**：仍然只有迷你条用 Haze；
- **不要 iOS 式手写弹簧/按压缩放/视差**：只用 M3 官方的 `MotionScheme`；
- **不自创设计系统**：所有形状/颜色/字号必须来自 `BiliShapes` / `MaterialTheme` / M3 token；
- 页面壳、导航、insets、图层、播放页共享元素几何**不在本次改动范围内**（只改它们的视觉参数，不改结构）。

---

## 2. 技术地基

### 2.1 版本现状

| 项 | 当前 | 目标 |
| --- | --- | --- |
| `androidx.compose.material3:material3` | **1.4.0**（由 Compose BOM `2026.09.00` 决定） | **1.5.0 stable**（在 `libs.versions.toml` 单独钉版本，其余仍走 BOM） |
| Compose BOM | `2026.09.00` → compose 1.12.1 | 不变（material3 1.5.0 要求 1.12.0，兼容） |
| 主题入口 | `MaterialTheme(...)` | `MaterialExpressiveTheme(...)` + `MotionScheme.expressive()` |
| 新增传递依赖 | — | `androidx.graphics:graphics-shapes:1.0.1`（`MaterialShapes` 用，自动带入） |

> ⚠️ material3 一旦脱离 BOM，后续**每次升级 Compose BOM 都要手工核对 material3 版本**（v0.61.0 的老经验，写进 DECISIONS）。

### 2.2 1.5.0 才有的 Expressive 能力（本计划能用的"新武器"）

`1.4.0` 只有 `MaterialExpressiveTheme` + `MotionScheme`，**组件一个都没有**；`1.5.0` 才有下面这些：

| 能力 | API | opt-in | 本 app 的用途 |
| --- | --- | --- | --- |
| 形状变形按钮（M3E 招牌） | `MaterialShapes`（circle/cookie/burst/clover/gem… 35 种） | `@ExperimentalMaterial3ExpressiveApi` | 播放页大播放键「圆形 ↔ 饼干形」变形 |
| 分段按钮组 | `ButtonGroup` + `ButtonDefaults` 尺寸档 | 否 | 播放页控件、导入模式选择 |
| 开关胶囊 | `ToggleButton` / `IconToggleButton`（含 `ToggleButtonShapes`） | 否 | 音乐库筛选、设置开关、统计切换 |
| 波浪进度 | `WavyProgressIndicator` / `LinearWavyProgressIndicator` | 否 | 播放页进度条（替代普通 Slider） |
| 短导航栏 | `ShortNavigationBar` / `ShortNavigationBarItem` | 否 | 底部导航（3 个 Tab 正好） |
| 主视觉轮播 | `carousel.HorizontalCenteredHeroCarousel` / `HorizontalMultiBrowseCarousel` | 否 | 发现页「最近播放」横向 rail |
| 新 AppBar | `AppBarRow` / `AppBarColumn` | 否 | 后续可选（本次不动页面壳） |
| 加载指示 | `LoadingIndicator` | `@ExperimentalMaterial3ExpressiveApi` | 空态/加载态 |
| 分裂按钮 | `SplitButton` | 否 | 专辑详情「播放全部 ▾」 |

### 2.3 现状盘点（决定"改动预算花在哪"）

| 事实 | 数字 | 含义 |
| --- | --- | --- |
| `MaterialTheme.shapes` 被引用次数 | **0** | 形状系统**完全没接进组件**——`BiliShapes` 定义了但没人用 |
| 硬编码圆角 | **105 处 / 27 文件**（`RoundedCornerShape(50)` 23 处、14dp 16 处、16dp 15 处…） | 形状是"感觉更现代"的第一杠杆，也是最大改造面 |
| `BiliTypography` 自定义 style | 7 个（display/headline/title/label） | 字体层好改；但只"加大加粗"，没有 M3E 的 `*Emphasized` 变体 |
| 裸 `.sp` | 6 行 / 3 文件（索引条、诊断日志、导入预览） | 可忽略 |
| 显式 elevation | 6 处，且卡片全部 0 | 现在深度完全靠 surface 色差 + Haze，没有阴影体系 |
| 主题色来源 | 100% 封面种子色 + `TonalSpot`，无系统 Monet | 换 `PaletteStyle` 即可全局变浓，**零结构风险** |
| 死代码 | `BiliShelf`（0 调用）、`SearchBarEntry`（0 调用） | `BiliShelf` 正好是 P2 发现页 rail 要用的组件 |
| `BiliGroupItem` 单行高度 | ≈44dp | 低于 48dp 触控下限，P4 无障碍要修 |
| M3 原生控件的按压反馈 | 全局 `LocalRippleConfiguration = null`，只有 `Modifier.clickable` 有自绘反馈 | 底栏/按钮目前**没有**按压视觉，P3 要顺带修 |
| 抽屉 `dragHandle` 遗留 | 2 处（`ImportScreen.kt:219`、`CoverPickerSheet.kt:155`） | 与 v0.61.1「6 处统一 null」不一致，P0 顺手清 |

> 另：`materialkolor 5.0.1` 会传递请求 `material3 1.5.0-alpha22`，而 BOM 约束钉回 `1.4.0`（release 依赖清单里能同时看到两个版本号）。
> **钉 1.5.0 stable 会顺手把这条混版解决**——这是升级的额外收益，要写进 DECISIONS。

### 2.4 升级 1.5.0 顺带浮现的 deprecation（P0 一并处理）

| 位置 | 旧 API | 新 API |
| --- | --- | --- |
| 6 处 `rememberModalBottomSheetState` | `rememberModalBottomSheetState(skipPartiallyExpanded=…)` | `rememberBottomSheetState(initialValue = Hidden)` |
| `PlaybackSeekBar.kt:34` | `Slider(value, onValueChange, …)` | `Slider(state = SliderState(...), onValueChange, onValueChangeFinished)` |
| 3 处图标 | `Icons.Rounded.QueueMusic` / `OpenInNew` | `Icons.AutoMirrored.Rounded.*` |

> 抽屉 API 换了语义（初始值从 Hidden 起），P0 必须**单独回归 6 个抽屉的下滑关闭**，不能和视觉改动混在一起发布。

---

## 3. 视觉方向：BiliAudio × M3 Expressive

### 3.1 设计原则（写进 DESIGN_SYSTEM）

1. **形状承担个性**：圆角整体上移一档，卡片像"块面"而不是"描边盒子"；胶囊只给最高优先级的动作。
2. **颜色来自封面，但更饱和**：延续"当前播放封面取种子色"的既有机制，只把调色板风格换得更浓。
3. **字重拉开层级**：标题更重更紧，正文不动；中文不用负 letter-spacing（会挤字）。
4. **动效只做"官方默认"**：`MotionScheme.expressive()` 一行，不手写弹簧。

### 3.2 五个杠杆与落点

| 杠杆 | 现在 | Expressive 后 | 感知强度 | 成本 |
| --- | --- | --- | --- | --- |
| **形状** | xs8 / s12 / m16 / l22 / xl28，卡片 22dp | xs4 / s8 / m12 / l24 / **xl32**；卡片 **28dp**，hero **32dp**，列表封面 12→**14dp**，播放页封面 22→**32dp** | ★★★★★ | 低（改 token） |
| **颜色** | `PaletteStyle.TonalSpot` | `PaletteStyle.Expressive`（或 `Vibrant`）；大色块用 `primaryContainer` 承载 hero/首卡 | ★★★★★ | 低 |
| **字体** | display 44 Black / display 36 Bold / headline 30 Bold | display **52 Black**（页头）/ headline **34 Bold**；节标题 22→**24 Bold**；统计数字用等宽数字 | ★★★★ | 低 |
| **组件形态** | 普通 `Slider`、`NavigationBar`、`FilterChip` | `WavyProgressIndicator`、`ShortNavigationBar`、`ToggleButton`/`ButtonGroup` | ★★★★ | 中 |
| **布局节奏** | 全站垂直卡片堆叠；`BiliShelf` 是**零调用死代码** | 发现页复活 `BiliShelf` 做横向 rail；统计数字块；专辑详情 hero 放大 | ★★★★ | 中高（需登记例外） |
| **动效** | 固定 500ms Emphasized | `MotionScheme.expressive()` 交给组件默认 | ★★ | 极低 |

### 3.3 三档「大胆程度」

| 档 | 内容 | 风险 | 适合 |
| --- | --- | --- | --- |
| **A 保守** | 只做 P0 + P1（依赖 + token 层），页面结构零改动 | 最低 | 只想"现代一点"，不接受任何版式变化 |
| **B 标准（推荐）** | A + P2 核心表面（正在播放 / 迷你条 / 专辑详情 / 发现页 rail）+ P3 组件替换 | 中 | **"更大胆更现代"但每个页面仍然眼熟、好用** |
| **C 大胆** | B + 签名级表达：播放键形状变形、发现页 CenteredHeroCarousel、专辑详情封面视差/边缘到边缘 hero | 较高（接近 v0.29 的冒险区） | 愿意接受"一眼不同"和一定返工 |

> 建议 **B + 1 个 C 的签名动作**（播放键形状变形）。理由：B 档保证全站一致性，单个签名动作给"敢"的记忆点，
> 而它只影响播放页一个组件，回退成本极低。

---

## 4. 分阶段实施

每个阶段 = 一个版本 + 一个 tag + 一组 before/after 截图。**任何阶段不达标就当场回退，不往后滚。**

### P0 地基（v0.63.0）— 只升版本，不加视觉

- **改动**：`gradle/libs.versions.toml`（钉 material3 1.5.0）· `Theme.kt`（`MaterialExpressiveTheme` + `MotionScheme.expressive()`）·
  6 处抽屉 API + `Slider` + 3 个图标迁移 · 顺手清 2 处遗留 `dragHandle` · `DECISIONS.md` 记一条新决策 · `AGENTS.md` 版本说明
- **验收**：
  - 216 单测全绿；debug + **release** 构建成功；
  - 15 个页面截图与 v0.62.3 **视觉无差异**（证明"升级本身不偷改外观"）；
  - 6 个底部抽屉下滑关闭、播放页进度拖动、迷你条展开全部回归。
- **回退**：单 commit，`git revert` 即可。

### P1 Token 层（v0.64.0）— 全站换"骨架"

- **改动**：`Tokens.kt`（`BiliShapes` 上移一档 / `BiliTypography` 加重视层级 / 新增 `BiliElevation`）·
  `Theme.kt`（`PaletteStyle.Expressive`）· **把 `MaterialTheme.shapes` 真正接进共享组件**（现在引用数是 0）·
  共享容器族的形状/字号参数（`BiliGroup`、`BiliSection`、`AlbumCard`、`TrackRow`、`SongRow`、`CoverImage`、`SearchField`）
- **圆角收口**：按频次从高到低替换 105 处硬编码圆角中的"容器类"部分（先做 `RoundedCornerShape(50)` ×23 与
  14/16dp 的卡片类，共约 60 处）；纯"圆形/胶囊"语义的保留
- **不做**：不改任何页面结构、不改导航、不改播放页内部布局
- **验收**：15 页 light/dark 截图走查；中文对比度 ≥ 4.5:1；release 包滚动无掉帧；
  **用户主观确认「一眼能看出更现代」**（这是本阶段唯一硬指标，避免重演 v0.61 的"无感"）
- **回退**：只动 token + 组件参数，回退成本最低。

### P2 核心表面（v0.65.0）— 用户最常看的四个地方

| 目标 | 具体改动 | 备注 |
| --- | --- | --- |
| **正在播放** | 封面 90%→92%、圆角 22→32dp；播放键 76→80dp + 形状变形（C 档签名）；控制行改 `ButtonGroup` 或加大间距；进度改 `WavyProgressIndicator`；背景从单色线性渐变改为**封面主色双色渐变**（不做模糊） | **绝对不动** `PlayerSurfaceLayer` 的转场/封面 overlay 逻辑，只改页面内部视觉 |
| **迷你条** | 24dp 圆角胶囊保留、Haze 保留；封面 46→48dp、圆角 14→16dp；播放键形状与播放页统一 | 注意 v0.59.1/0.59.3 的材质约束 |
| **专辑详情** | hero 封面 72%→80%、圆角 28→32dp；标题 26→30sp；hero 后面加 `primaryContainer` 柔和底；「播放全部」改 `SplitButton`（播放 + 菜单） | 页面壳仍是 `BiliDetailScaffold` |
| **发现页** | 「最近播放」改横向 `BiliShelf` rail（3.5 卡露出）；「听歌统计」改等宽大数字块；「随机专辑」2 列网格 | **T1 结构变化必须先登记 `PAGE_INVENTORY §5` 例外**，并经用户确认 |

#### P2 中的 C 档签名动作（用户已选 C）

1. **播放页播放键形状变形**：`MaterialShapes`（需 `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`）
   圆 ↔ `Cookie9Sided` 之间做 morph，只在 播放↔暂停 状态切换时触发，~240ms；
   按钮本体沿用 `FilledIconButton` 的 primary / onPrimary，不做按压缩放。
2. **发现页轮播**：`HorizontalCenteredHeroCarousel` 承载「最近播放」（居中主卡 + 两侧露出），
   替代现在的纵向 4 行列表；需要 `LazyListScope` 外单独一块，注意与列表滚动的手势冲突。
3. **专辑详情封面视差**：仅在用户**滑动时**做轻微缩放/位移（上限 1.06×，跟手，不加自动动画）；
   边缘到边缘 hero 需要 `AppNavHost` 给该路由开例外，**风险最高，放在 P2 最后做，可单独砍掉**。

### P3 系统级组件（v0.66.0）— 把 Expressive 铺满

- 底部导航：`NavigationBar` → `ShortNavigationBar`（先做 A/B 两版截图对比再定，因为底栏与迷你条/图层强耦合）
- 设置：选项行改 `ToggleButton` / segmented；账号卡用 `primaryContainer` 大色块
- 音乐库：Tab 改 expressive 样式；筛选加 `ToggleButton`
- 导入：模式选择改 `ButtonGroup`；统一 26 处硬编码圆角到 token
- 空态/加载：`EmptyState` 配 `MaterialShapes` 装饰图形；加载用 `LoadingIndicator`
- 弹层：`ModalBottomSheet` 圆角与页面统一（保持 `dragHandle = null`）

### P4 收口（v0.67.0）

- **守卫测试升级**：新增"UI 层禁止硬编码圆角/字号"规则（P1 收口后剩余 ~45 处逐步清零）
- **顺带修复**（盘点时发现，不修会一直脏）：`BiliGroupItem` 单行 44dp → ≥48dp；
  M3 原生控件（底栏/按钮）没有按压视觉（`LocalRippleConfiguration = null` 导致）——给它们接上自绘 `LocalIndication`；
  清理死代码 `SearchBarEntry`（`BiliShelf` 在 P2 复活，保留）
- **文档**：`DESIGN_SYSTEM` / `PAGE_INVENTORY` / `MOTION` / `CHANGELOG` / `PROJECT_STATUS` 全量同步
- **性能验收**：release 包在模拟器与真机走查 15 页滚动、播放页展开/收起、歌单抽屉
- **无障碍**：对比度、触控 ≥48dp、TalkBack 关键路径

---

## 5. 逐页效果意向（before → after）

| 页面 | 现在 | Expressive 后 | 阶段 |
| --- | --- | --- | --- |
| 发现 T1 | 36sp 页头 + 4 个 22dp 圆角垂直卡片 | 52sp 页头；最近播放横向 rail；统计大数字；随机专辑网格 | P1/P2 |
| 音乐库 T1 | 52dp 搜索 + `PrimaryTabRow` + 三 Tab | 搜索更高更圆；Tab expressive；筛选用 ToggleButton | P1/P3 |
| 设置 T1 | 8 张 22dp 卡片 | 28dp 卡片；账号卡大色块；选项变 ToggleButton/segmented | P1/P3 |
| 专辑详情 T2 | 72% 封面 28dp + 纯文本 hero | 80% 封面 32dp + 柔和底色 + SplitButton | P2 |
| 艺术家 T2 | 38% 圆形封面 | 44% 圆形 + 更重标题 | P1 |
| 我的歌单/最近播放 | 每行一张卡片 | 卡片合并分组 + 更大圆角 | P1 |
| 歌单详情 T2 | 纯文本头 | `primaryContainer` 色块头 | P1/P3 |
| 听歌统计 T2 | 两列小数字 + 排行条 | 等宽大数字 + 名次胶囊 | P1/P2 |
| 导入 T2 | 26 处硬编码圆角、50dp 按钮 | 统一 token；模式选择 ButtonGroup | P3 |
| 登录 T2 | 252dp 二维码卡 28dp | 32dp 卡 + 底色，二维码尺寸不变（可扫性优先） | P1 |
| 诊断/缓存/多P编辑 | 功能页 | 只吃 token，不动结构 | P1 |
| 正在播放 T3 | 90% 封面 22dp + 普通 Slider | 92% / 32dp + 波浪进度 + 形状变形播放键 + 双色渐变 | P2 |
| 迷你条 | 24dp Haze 胶囊 46dp 封面 | 48dp 封面 + 形状与播放页统一 | P2 |
| 底栏 | 原生 `NavigationBar` | `ShortNavigationBar`（对比后再定） | P3 |

---

## 6. 风险与对策

| 风险 | 影响 | 对策 |
| --- | --- | --- |
| material3 脱离 BOM | 未来升 BOM 时版本错配 | 在 `libs.versions.toml` 写注释 + DECISIONS 记录；P0 里加一条"升 BOM 检查清单" |
| 抽屉 API 语义变化（`rememberBottomSheetState`） | 6 处抽屉失效 | P0 单独一版只做迁移，逐个人工验证下滑关闭 |
| 播放页转场/封面 hero 回归 | 展开/收起形变、卡顿（v0.55–v0.59 的旧伤） | P2 **只改页面内部视觉参数**，禁止触碰 `PlayerSurfaceLayer` 转场/封面 overlay；每步截图对比 |
| T1 发现页结构变化 | 违反"严格 M3 实用模板"守卫 | 先登记 `PAGE_INVENTORY §5` 例外并获批准，再动手；守卫测试同步更新 |
| 中文排版 | 负 letter-spacing 挤压、行高不足 | 中文不用负 tracking；行高按 1.35–1.45 倍校；每档字号截图核对 |
| 对比度 | `Expressive` 调色板更饱和，`primaryContainer` 上文字可能不达标 | 所有大色块配 `onPrimaryContainer`；P1 做一次 15 页对比度抽查 |
| 性能 | 轮播 + 波浪进度在低端机掉帧 | 只用 release 包验收；发现页 rail 复用一个 `LazyRow`，不引入嵌套滚动 |
| **"改完没感觉"**（最大风险） | 像 v0.61 一样白干 | P1 结束设**主观验收门**：用户确认"一眼更现代"才进入 P2 |

---

## 7. 每版本验收清单

- [ ] `./gradlew :app:testDebugUnitTest` 216 全绿（新增测试按需累积）
- [ ] `./gradlew :app:assembleRelease` 成功，安装到模拟器
- [ ] 15 页 × light/dark 截图归档到 `docs/screenshots/m3e_vXX/`
- [ ] 播放页展开/收起、迷你条拖拽、6 个抽屉、歌单加歌全链路回归
- [ ] `git status` 干净，无 `TEMP`/调试打印
- [ ] 文档同步（CHANGELOG / DECISIONS / 相关专文）
- [ ] 打 tag，`dist/` 产出 release APK + source zip（按发版约定）

---

## 8. 文档与守卫同步清单

| 文件 | 需要的改动 | 阶段 |
| --- | --- | --- |
| `AGENTS.md` §3 用户偏好 | 把"不要主动引入新的视觉语言"改为"**当前已批准的视觉语言 = M3 Expressive**"（用户本次明确要求） | P0 |
| `docs/DECISIONS.md` | 新增一条：material3 1.5.0 + M3 Expressive 决策（含"为何这次不同于 v0.61"） | P0 |
| `docs/DESIGN_SYSTEM.md` | 形状/字体/token 表更新；`MaterialShapes`/`ButtonGroup`/`ToggleButton` 写进组件目录 | P1–P3 |
| `docs/PAGE_INVENTORY.md` §5 | 登记发现页/T1 的结构例外 | P2 前 |
| `docs/MOTION.md` | 补 `MotionScheme.expressive()` 一行 + 保留 v0.62 否决记录 | P0 |
| `UiArchitectureConsistencyTest` | 新增"禁止硬编码圆角/字号"守卫 | P4 |

---

## 9. 待拍板

1. **大胆程度**：A 保守 / **B 标准（推荐）** / C 大胆（含签名形状变形）
2. **节奏**：连续做完 P0–P4，还是**先做到 P1 看效果再决定**（推荐后者：P1 成本最低、感知最强，是先验证假设的最小代价）
3. **范围**：全站统一，还是先只做「发现 / 专辑详情 / 正在播放」三个门面页

> 确认后，我会从 P0 开始：升级依赖 → 迁移 deprecation → 全绿 + 截图证明"零视觉差异"，
> 然后把 P1 的 token 改动做成可对比的两版截图给你看。
