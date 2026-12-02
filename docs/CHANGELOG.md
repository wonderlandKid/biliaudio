# 版本记录

## v0.88.0

- 播放来源移至播放页右上角更多菜单。点封面右侧中部可按歌曲保存七档音量微调，每档约四分之一格。播放器预留三档增益空间，默认音量相应略低。

## v0.87.0（2026-12-02）

- 播放页显示当前使用本地缓存还是在线播放，可保留进度切换。设置可选择在线播放优先。
- 专辑可单独升级 Hi-Res，无需修改全局音质。黑色封面使用中性主题色板。
- 歌词管理支持多选和全选移除。现场版匹配保留版本信息，缺少可信候选时使用 LRCLIB 补搜。
- 逐字歌词唱完的字加粗，逐行歌词仅当前行加粗，普通歌词全篇加粗。
- 专辑详情显示缓存进度、当前分 P 与大致剩余时间，可取消并清理临时文件；已经完成的分 P 和升级前的原缓存保留。
- 删除专辑音频缓存增加确认，Hi-Res 升级保留独立入口。

## v0.86.1（2026-12-02）

- 缓存管理可按分 P 查看实际识别到的音频格式、大小和约数平均码率。
- 拆出缓存文件提交步骤，精简播放地址缓存和音频缓存注释。

## v0.86.0（2026-12-02）

- 播放音质新增「Hi-Res 优先」，可播放和原样缓存 B 站返回的 30251 FLAC 音轨。没有对应音轨或设备无法解码时回退至普通音质。
- 专辑菜单支持升级已有音频缓存。逐分 P 替换，升级失败保留该分 P 的原缓存，混合档位在缓存管理中显示为「混合音质」。

## v0.85.0（2026-12-01）

- 歌词管理按艺术家和专辑逐级展开，显示分组数量。单曲的导出和移除收进更多菜单。
- 设置中的登录、导入分享文件、缓存管理、歌词管理和诊断日志使用统一的整行入口。发现页登录和音乐库艺术家入口复用同一条目。

## v0.84.0（2026-12-01）

- 播放页可切换本地与在线歌词，按曲目记住来源偏好。本地原文保留在歌词管理中。
- 专辑导入增加复核。可补选已跳过的歌曲或更换已选文件，确认后一次保存。目录授权返回仍停留在当前歌曲。

## v0.83.0（2026-12-01）

- 封面主题色过渡缩短为 420ms，快速切歌从当前显示色板继续过渡。冷启动恢复上次保存的封面色。
- 专辑详情 → 更多 → 导入专辑歌词。选择一次文件夹，按曲序点选歌词或跳过，成功项立即保存。
- 设置 → 歌词管理。按艺术家、专辑查看本地歌词，可导出原文或移除本地副本。
- 223 项单测和 9 项模拟器回归通过。

## v0.82.0（2026-12-01）

- 歌单详情区分加载、读取失败和歌单不存在。音乐库读取失败后可保留搜索词重试。
- 详情列表使用导航容器的迷你条避让。设置和播放器使用统一反馈条。
- 音乐库、统计和导入复用内容标签页。归档模式使用 Material 单选分段按钮。
- 专辑、歌单和缓存复用危险确认框。整库覆盖的确认按钮明确标记为「覆盖全库」。
- 曲目行统一当前、播放和暂停状态。字母索引支持读屏跳转，播放键的点击区域覆盖整个按钮外框。

## v0.81.0（2026-12-01）

- 仅整库目录支持覆盖恢复。预检和磁盘备份校验通过后，以单个 Room 事务替换音乐库，保留匹配专辑的本地 ID。
- 单专辑分享和整库备份保留多 P 曲目的来源。导入先验证分曲再写入，并报告封面恢复失败。
- 播放队列按媒体加载解析音频地址，封面由媒体会话加载。冷启动续播失败后可再次尝试。
- 离线缓存下载与清理共用锁。清理后重新读取磁盘结果，删除失败会提示。
- 223 项单测和 3 项模拟器回归通过，覆盖 Room 回滚、队列首曲播放和缓存清理。

## v0.80.4（2026-12-01）

- 歌词页收起时，封面和基础播放键只在末段以迷你条布局一同渐显。重新打开歌词页时，它们在卡片起点淡出。
- 标题沿用淡隐交接，歌词内容随卡片展开。封面页沿用封面跟手移动和缩放。
- 218 项单测通过，模拟器验证慢速收起及重新打开仍恢复歌词页。

## v0.80.3（2026-12-01）

- 封面从拖动开始就同时移动和放大，直接从迷你条位置到达全屏位置。经过标题时由封面短暂遮挡文字。
- 迷你标题随卡片上移并渐隐，随后在全屏目标位置渐显。字号和副标题排版在透明时交接。
- 全屏封面终点按实际标题和进度区布局预先确定，展开与收起共用这条路径。
- 增加两个几何回归用例，覆盖拖动初段、两个端点和高度受限时的正方形封面。218 项单测通过。
- 模拟器逐帧检查慢拖时的标题交接，验证下拉收起、歌词页切换和返回顺序。

## v0.80.2（2026-11-30）

- 播放器展开和收起共用一张卡片和同一组封面、曲名及播放键，跟手改变位置和尺寸；全屏专有控件随空间出现。
- 保留迷你条现有 Haze，展开后使用不透明的 Material 3 表面。
- 216 项单测通过，Release 构建通过（versionCode 109）。模拟器验证了封面页慢拖展开和顶部下拉收起。

## v0.80.1（2026-11-30）

**卡片长大去重：不再同时出现两套标题/封面**

用户真机截图 p≈0.2 时卡片内同时有「播放页大标题 + 迷你条标题/艺术家」和「共享封面 + 迷你条封面」。
修正：

- `MiniPlayerBar` 增加独立 `coverAlpha`：共享封面 overlay 接管后（p>1%）迷你条自身封面立即隐藏，
  只保留 overlay 一个封面。
- 迷你条曲名/艺术家淡出提前到 2%→12%；播放页标题/艺术家/控制 16%→42% 才淡入，两者不重叠。
- 216 测试全绿；release v0.80.1 / versionCode 108，已安装真机。

## v0.80.0（2026-11-30）

**播放器转场改为「同一张卡片长大」（D91，取代 v0.79.0 的独立页淡入）**

用户确认图1的目标后明确：v0.79.0 的「迷你条原地淡出 + Full Player 独立淡入 + 仅封面 hero」
仍是替代方案；要的是迷你条卡片本身连续长大，内容留在卡片内。v0.80.0 重做：

- **唯一卡片**：迷你条卡片就是唯一 surface，边界/圆角/左右留白从迷你条 rect 连续插值到全屏；
  Haze 背景先原位淡出，卡片表面接管；不再有独立播放页淡入/表面拉伸。
- **播放页在卡片内**：播放页仍是全屏布局，但随卡片顶边 `translationY` 平移，并由卡片 mask 裁剪；
  标题/艺术家/封面/控制在卡片内，不设独立标题 overlay，文字不会飞出卡片。
- **迷你条内容不空壳**：Haze 背景、封面/曲名/艺术家、播放键分三档 alpha；曲名/艺术家与播放页同名
  内容交叉淡出，播放键留到播放页底部控制出现；不再 2% 内整条淡空。
- **封面**：共享 overlay 从迷你封面连续插值到播放页封面，真实封面最后一帧才显示，无重影。
- **卡片描边/背景**：独立描边层；播放页背景保留不透明 surface 基底，避免透出首页。
- 216 测试全绿；release 构建。真机安装/验证：手机 ADB 在最后一次安装后断开，待插回后安装
  `biliaudio-v0.80.0-release.apk`；v0.79.0 的验收帧保留在 `docs/screenshots/v079/`（历史，已否决）。

## v0.79.0（2026-11-30）

**播放器转场按用户明确方案重构：迷你条原地淡出 + 播放页独立淡入 + 仅封面 hero**

用户真机反馈 v0.78.2 仍有三个问题：慢拖时标题抖动/比封面和迷你条跑得快、早期飞出；
迷你条内容先淡成空壳；整体仍像新页面顶替。v0.79.0 按用户给出的替代方案整体回退 v0.78 的
表面拉伸/曲名共享，改为：

- **迷你条**：位置完全不动，整条（Haze + 内容）alpha 0→50% 原地淡出；不再有单独 surface 背景、
  mask、translation、appear 动画；迷你条始终保留组合，保证跟手 pointerInput 不被销毁。
- **播放页**：独立全屏页面，在最终布局原地淡入；背景先出现（2%→45%），标题/艺术家/封面/控件
  在固定位置后淡入（10%→85%）；文字不参与任何位移动画，不再有曲名 MorphingTitle。
- **封面**：唯一共享元素。overlay 从迷你封面 rect 连续插值到播放页封面 rect，层级最高
  （`Player+1`，盖住文字变化）；真实封面 98% 才显示，位置/尺寸/圆角完全一致，切换无重影。
- **修复叠影**：`NowPlayingScreen` 的 Expressive 渐变下补不透明 `surface` 基底；否则渐变中段
  45% alpha 会透出首页文字/专辑图。
- **歌词三档字重**：非本句 Normal 400 / 本句 SemiBold 600 / 正在唱的逐字 Black 900。
- 删除 `TitleMorph.kt`、`MorphingTitle`、4 个 `TitleMorphTest`、曲名/艺术家/播放键共享测量与
  alpha 参数、`AppNavHost` 的 mini bar rect 日志；单测 220 → **216**。
- 真机验证（Xiaomi 23113RKC6C / Android 16）：慢拖 2.5s、快速甩开、顶部下拉收起；
  帧/录屏见 `docs/screenshots/v079/`。release 构建并安装。

## v0.78.2（2026-11-29）

**代码整理：曲名过渡逻辑去重、可单测（无 UI 行为变化）**

- 曲名 overlay 的阈值/宽度余量集中到 `ui/layers/TitleMorph.kt` 的 `TitleMorph` 对象，
  `PlayerSurfaceLayer` 不再散落 0.02/0.06/0.80/0.90/0.98 等进度常量。
- 标题位置计算抽成纯函数 `titleMorphFrame()`；`MorphingTitle` 移到同文件；
  `lerpRect` 抽到 `SharedElementGeometry.kt` 由封面/曲名共用。
- 新增 4 个 `TitleMorphTest` 单测锁定起点 / 跟随卡片顶边 / 90% 交接 / 无目标兜底；
  单测 216 → **220**。
- release v0.78.2；模拟器冒烟，无 UI 行为变化。

## v0.78.1（2026-11-29）

**v0.78.0 跟进：曲名过渡两处修正**

- **p≈0.90 不再缺 artist / 中央播放键**：`sharedElementsAlpha` 恢复 1（artist/播放键继续原来的
  `contentAlpha` 55%→92%），新增 `titleAlpha` 只给曲名（90%→98%，在 `MorphingTitle` 背后淡入）。
- **p≈0.30 / 0.60 标题不再压在封面上**：曲名位置改为「卡片顶边 + 顶部留白」——2%→6% 追上卡片顶边，
  之后跟着卡片上移；80%→90% 再混到真实标题当前 `translationY`，90% 时与真实标题重合。
  这样四个检查点曲名都落在封面上方的卡片区域，深色封面不再吃掉标题。
- 迷你条 `contentAlpha` 仍按 v0.78.0 规格在 2% 内整体淡出；只把「播放页真实曲名」拆出独立 alpha。
- 验证：仅 emulator-5554；v0.78.0 vs v0.78.1 慢拖/甩开/收起与 p≈0.02/0.30/0.60/0.90 对照，
  帧见 `docs/screenshots/v0781/`。216 单测全绿；release 构建。

## v0.78.0（2026-11-28）

**播放页「真无缝」Step 1：曲名连续过渡（D89）**

- 迷你条标题 / 播放页标题两端用 `boundsInWindow(clipBounds = false)` 测量；过渡中由
  `PlayerSurfaceLayer` 的 `MorphingTitle` 单实例绘制：rect 绝对定位 + `titleMedium`(16sp) →
  `headlineLarge`(34sp) 的字号/行高/字重/颜色插值，**不用 graphicsLayer scale**（避免放大发虚）。
- 覆盖层窗口 0.1%→98%，形变 6%→90%（90% 到达播放页标题当前屏幕位置并停住）；播放页真实标题
  `sharedElementsAlpha` 改为 90%→98%，在覆盖层背后淡入——98% 撤掉覆盖层时两者完全重合，
  不出现双字重影。目标 rect 跟随播放页 `translationY`，避免 90%~98% 的真实标题与覆盖层错位。
- 迷你条 `contentAlpha` 淡出窗口 22%→2%，不再与播放页之间留下标题空窗；覆盖层从第一帧拖动就与
  迷你条标题重合，规避 0→2% 的一帧空窗。文字宽度额外留 8px，避免测量值取整被 Compose 省略成「…」。
- 保留：`clipBounds = false`、过渡中封面只由 overlay 绘制、迷你条常驻组合、顶部热区独立常驻。
- 验证：仅模拟器 `emulator-5554`；慢拖（>2s）与快速甩开两种手势逐帧对照，p=0.02/0.3/0.6/0.9
  的基准/改后帧与录屏见 `docs/screenshots/v078/`。216 单测全绿；release 构建。
- 本步只做曲名；艺术家、播放键、材质渐变与进度条留给 Step 2（D89）。

## v0.77.0（2026-11-28）

**修复：键盘弹出后覆盖内容（音乐库搜索时最明显）**

- 根因方向：`enableEdgeToEdge()` 下窗口不会自动缩窗，而 NavHost 只预留了系统导航 inset，
  没有消费 IME inset，键盘直接盖在内容上（视觉上像"一张白卡片从下面滑上来"）。
- 改法：NavHost 的底部 padding 拆成「固定系统导航 inset + `imePadding()`」，两者不叠加。
- ⚠️ 模拟器上 Gboard 为悬浮键盘，未能复现 insets 生效，本修复**尚未在真机确认**。

## v0.76.0（2026-11-27）

低风险 M3E 组件替换（第一批）：

- **发现页听歌统计**：「专辑时长 / 歌曲次数」由轻量 `FilterChip` 换成 **`ToggleButton`**
  （有体积的开关按钮，选中态自带形状过渡）。
- **导入页顶部 Tab**：自绘胶囊分段控件换成 **`ButtonGroup` + `toggleableItem`**，
  与本页其它 M3E 组件一致，选中项有弹性展开。
- 未做：设置页的音质/深色模式选中行（互斥单选，正确做法要用 `ButtonGroup` 包裹，
  否则 ToggleButton 的布尔语义与互斥语义冲突），留待下一批。

## v0.75.0（2026-11-27）

- **专辑详情封面视差（M3E C 档签名动作之一）**：滚动时封面放大至 1.18×、下移 5%，
  与列表形成纵深。纯跟手（滚动偏移派生），无自动动画；封面裁在 28dp/32dp 圆角容器内，
  放大正好抵消下移，上下都不露空隙。
- 视差进度按首项滚动 0~700px 映射（约 260dp），滚过一屏后不再变化。

## v0.74.0（2026-11-27）

- **上滑初期封面闪白**：共享封面 overlay 关掉占位色（`CoverImage(showPlaceholder = false)`）。
  首帧组合时 Coil 尚未交付位图，原本会先画 `surfaceVariant` 占位 —— 重装后磁盘缓存为空、
  大尺寸解码更慢，所以白闪概率明显升高。关掉后首帧透明，等位图直接出现。

## v0.73.0（2026-11-27）

- 发现页「听歌统计」胶囊顶部留白 24 → **20dp**（用户指定）。

## v0.72.0（2026-11-27）

- **歌词当前行字重**：原 `Bold(700)` vs `SemiBold(600)` 在中文字体上常渲染不出差异，只剩颜色/透明度区分，
  看起来像"没播放的那行更粗"。改为当前行 `Bold(700)`、非当前行 `Normal(400)`，明确拉开层级。

## v0.71.0（2026-11-27）

- **暂停不再动 waveSpeed**：只收振幅。库内部会动画化 `waveSpeed`，切换时会出现「波浪先转向、
  再慢慢停下」的突兀感；振幅归零本身就够"停住"。
- **主题色过渡改为色板级插值**：不再动画种子色（那会让 materialkolor 每帧重算整套色板，
  中途经过刺眼颜色并闪烁），改为在「旧色板 → 新色板」之间逐 role `lerp`，两端都是成套配色，
  中点不会跑出色域。时长仍 3s。
- 未处理：慢速上滑初期共享封面偶发"发白"一闪（见交接说明，属 Coil 首帧占位，非逻辑错误）。

## v0.70.0（2026-11-27）

- 发现页「听歌统计」的「专辑时长 / 歌曲次数」胶囊顶部留白 16 → **24dp**：
  胶囊是有形状的填充物，和卡片边缘之间需要比无边界文字行更大的视觉留白。
  横向 16dp 不变，下方条目行仍保持紧凑。
- 切歌主题色过渡 900ms → **3000ms**（用户要求更长、更缓）。

## v0.69.0（2026-11-27）

**进度条暂停静止 + 卡片内按钮留白加大**

- 波浪进度条：暂停时 `waveSpeed = 0` 且振幅归零（摊平成普通进度条），只在实际播放时摆动；
  避免"冻住的波浪"看起来像卡住。
- 卡片内左右留白 `BiliLayout.groupItemHorizontal` 12→**16dp**：影响所有卡片内条目与胶囊按钮
  （如发现页听歌统计的「专辑时长 / 歌曲次数」切换、设置卡片行），不再贴卡片边界。

验证：216 单测全绿；release 构建成功；模拟器对比截图确认「暂停=平直、播放=波浪」。

## v0.68.0（2026-11-27）

**手感修复四条：主题色过渡 / 菜单圆角 / 轮播对齐 / 迷你条展开突变**

1. **切歌主题色过渡**：种子色改为 `animateColorAsState` 900ms Emphasized 缓出，色板每帧跟随重算，
   不再整屏闪一下换色。
2. **专辑详情 SplitButton 下拉菜单圆角**：`DropdownMenu(shape = RoundedCornerShape(24.dp))`，
   不再是 M3E 形状尺度下过小的 4dp。
3. **发现页轮播锁定位置**：由「屏幕正中」改为**左边界与页面留白对齐**（和"最近播放"标题、
   下方区块卡片同一条基准线），尾部留白保证最后一张也能停在同一位置。
4. **迷你条展开不再突变**：`PlayerSurfaceLayer` 表面底色原来在 6% 进度内就淡入完成（毛玻璃 → 近不透明卡片），
   慢拖时突兀；拉长到 **3%→35%** 渐变，同时迷你条内容淡出从 10% 延长到 22%，避免先露出半透明空壳。

验证：216 单测全绿；release 构建成功；模拟器截图确认轮播左对齐。
第 1/2/4 条属动效与瞬态，建议真机拖一次迷你条、切一首歌确认手感。

## v0.67.0（2026-11-27）

**发现页「最近播放」升级为 hero 横滑（居中大卡 + 两侧露边 + 按卡吸附）**

- 新增 `AlbumHeroCarousel`：卡宽按屏宽 **72%** 换算，左右**对称留白**（所以首张天然居中、
  两侧露出邻居边缘），`rememberSnapFlingBehavior` 做按卡吸附。
- 没用 `HorizontalCenteredHeroCarousel`：它在 1–2 张数据下会把卡摊成等宽列、边缘卡被裁（v0.66.0 实测）；
  自绘 LazyRow 方案在少量数据下同样成立，无需额外降级分支。
- 卡宽/留白随屏宽自适应，平板与折叠屏不会再出现写死 dp 的偏差。

验证：216 单测全绿；release 构建成功；模拟器截图 docs/screenshots/m3e_v0.65/discover_carousel.png。

## v0.66.0（2026-11-27）

**专辑详情动作栏换 M3E SplitButton**

- 「播放全部」+ 次级操作合成一个分裂按钮：左侧主按钮（`RoundedCornerShape` 左圆 28dp / 右圆 10dp），
  右侧 `FilledTonalIconButton` 下拉菜单收纳「编辑分割点 / 编辑分 P 标题」。
  原来两个等宽胶囊按钮占满一行，现在主次更清楚、也更像新版 Android。
- **发现页 hero 轮播暂缓**：试过 `HorizontalCenteredHeroCarousel`，默认 `preferredItemWidth` 行为下
  两张专辑会被摊成等宽两列、右卡贴边裁切（当前音乐库只有 2 张，样本太少），观感不如现有横向 rail，
  已回退保留 rail。下一轮需要按屏幕宽度换算 item 宽度并处理少量 item 场景后再上。

验证：216 单测全绿；release 构建成功。

## v0.65.1（2026-11-27）

**修复专辑详情 hero 衬底与顶栏之间的硬边**

- 现象：v0.65.0 给专辑详情 hero 加的封面主色衬底从 0.45 透明度直接起跳，
  在顶栏奶油色下方形成一条突兀的水平分界线。
- 修复：渐变改为**两端透明**（顶 0 → 30% 处 0.42 → 底 0），上下都平滑淡入淡出，
  不再有硬边（截图 docs/screenshots/m3e_v0.65/album_hero.png）。

## v0.65.0（2026-11-27）

**M3 Expressive P2 第一批：正在播放 + 迷你条 + 专辑详情 + 发现页 rail**

- **正在播放**：播放键 76→80dp，并在 `MaterialShapes.Circle ↔ Cookie9Sided` 之间做**形状变形**
  （播放/暂停切换时 240ms，`BiliMotion.PlayShapeMorphMs`）；进度条由普通 Slider 换成
  `LinearWavyProgressIndicator`（轨道/振幅按 dp 换算成 px；用统一的 pointerInput 同时处理点按与拖拽 seek，
  分成两个 pointerInput 会互相吞掉 down 事件；补 `progressBarRangeInfo` 保住无障碍）；背景改为封面主色三段渐变（比旧版单色更有层次）。
- **共享封面衔接**：封面圆角在 v0.64.0 改成 32dp 后，`PlayerSurfaceLayer` 的 overlay 插值终点仍是 22dp
  → 交接帧会跳变；本版改为 16→32dp 线性插值，迷你条封面同步 46→48dp / 14→16dp。
- **专辑详情**：hero 封面 72%→82%，下面垫一层封面主色柔和渐变；标题随 token 升到 30sp。
- **发现页**：「最近播放」由纵向 4 行改为**横向卡片 rail**（148dp 大图卡，可左右滑）。
  这是 T1 页面的结构例外，已登记 `docs/PAGE_INVENTORY.md` §5。
- 未做：`SplitButton`、发现页轮播 carousel、专辑详情封面视差（留 P2 第二批）。

验证：216 单测全绿；release 构建成功；模拟器走查截图见 `docs/screenshots/m3e_v0.65/`。

## v0.64.0（2026-11-27）

**M3 Expressive token 层：形状 / 字体 / 调色板上移一档（页面结构未改）**

- 形状：`BiliShapes` 换 M3E 规范尺度 4/8/12/16/28（原 8/12/16/22/28）；卡片圆角 22→**28**（`Dimens.cardCorner`），
  hero 封面（专辑详情 / 播放页）22·28→**32**（新增 `Dimens.heroCorner`）；列表封面 12→14。
  `BiliGroup` 改为消费 `MaterialTheme.shapes.extraLarge`（此前 `MaterialTheme.shapes` 全站引用数为 0）。
  专辑详情 / 分曲编辑 / 登录 / 发现页登录卡 / 播放列表的硬编码大圆角统一收口到 `Dimens.cardCorner`。
- 字体：display 44→**52**、displayMedium 36→**40**、headlineLarge 30→**34**、headlineMedium 26→**30**、
  titleLarge 22→**24**；页头/区块标题/hero 标题整体更重更大，中文不加负字距。
- 颜色：`PaletteStyle.TonalSpot` → **`Vibrant`**（保封面色相、提高彩度）。
  先按 M3E 默认试过 `PaletteStyle.Expressive`：主色粉/次色绿/三级紫互不相干，全站配色散架，已弃用。
- 未改动：页面壳、导航、insets、图层、播放页共享元素几何、动效时长。

验证：216 单测全绿；release 构建成功；模拟器 5 屏前后对比见
`docs/screenshots/m3e_v0.64/compare/`。

## v0.63.0（2026-11-27）

**material3 升到 1.5.0 正式版 + 主题切 `MaterialExpressiveTheme`（视觉零差异）**

- `gradle/libs.versions.toml`：`material3` 单独钉 `1.5.0`（Compose BOM 2026.09.00 仍锁 1.4.0，缺 M3 Expressive 组件）；
  1.5.0 依赖 compose 1.12.0，与项目 1.12.1 兼容。
- 主题：`MaterialTheme(...)` → `MaterialExpressiveTheme(motionScheme = MotionScheme.expressive())`，
  M3 组件（抽屉/导航/Tab/开关/菜单/按钮）获得 Expressive 弹簧空间运动。
- 迁移 1.5.0 的废弃 API：6 处 `rememberModalBottomSheetState` →
  `rememberBottomSheetState(initialValue = Hidden, enabledValues = {Hidden, Expanded})`；
  3 处图标改 `Icons.AutoMirrored.*`；2 处遗留 `dragHandle` 统一为 `null`。
- 未迁移：`Slider(value, …)` 仍为旧重载（v0.65.0 播放页进度条将换 `WavyProgressIndicator`）。
- 验证：216 单测全绿；模拟器逐屏截图与 v0.62.3 **像素级一致**（仅时钟差异）；
  播放列表抽屉开合/下滑关闭、迷你条展开、播放页正常。

## v0.62.3（2026-11-15 · tag `v0.62.3`）

**修复：根 Tab → 不显示迷你条的详情页切换时，正在滑出的旧页会向下「拽一下」**

- 现象：设置 → 缓存管理（同理 设置 → 诊断/登录、发现 → 导入等）时，左侧滑出的设置页内容会突然下移；
  列表越接近底部越明显。
- 根因：根 Tab 列表的底部留白值 `LocalMiniPlayerContentInset` 依赖「目标路由是否显示迷你条」。
  navigate 瞬间该值归零 → 正在滑出的根 Tab 列表 bottom padding 被移除 → 列表接近底部时触发 clamp，
  滚动位置回退，视觉上内容向下跳；同时迷你条全局覆盖层被立即移除，放大了突变感。
- 修复：拆成两个 inset——
  `LocalMiniPlayerContentInset`（根 Tab 列表，稳定值：只要有播放曲目就固定 72dp，不随路由变化）；
  `LocalPageMiniInset`（详情页 Page，路由相关：不显示迷你条的页面不预留）。
  这样旧页在转场期间留白不变、不会 clamp，新页的底部留白语义也保持正确。
- 验证：模拟器录屏逐帧对比（列表停在底部附近）切换过程内容不再下移；
  216 单测全绿；Debug/Release 构建成功。
## v0.62.2（2026-11-15 · tag `v0.62.2`）

**归档/备份 JSON 冻结前收尾（对在用数据零破坏）**

- **歌单域 schema 统一**（`playlists.json` v1，此前从未导出/导入过，无存量文件）：
  定位主键改为 `albumKey + startMs`，`trackId/title` 降为可选辅助——跨设备重新导入同一专辑后仍能定位；
- **用户数据备份**加 `minReaderVersion`（旧备份缺字段按 1 处理，新备份旧 App 忽略，双向兼容）；
- **文档/样例修正**：`albumKey` 示例 `#p1`→`#1`（旧示例会被严格校验拒绝）；补充
  `archiveId/exportedAt/app`、统计字段与多 P 字段说明；`docs/samples/` 新增 playlists/userdata 样例；
- **冻结策略落地**：`docs/LIBRARY_ARCHIVE.md` 新增 §10 兼容规则 + §11 字段速查表（冻结版），
  明确 additive-only、升版本条件、时间格式约定；DECISIONS D89 记录冻结决策；
- **黄金样例测试**：新增 `ArchiveGoldenSamplesTest`（9 个）锁定 library/segments/manifest/settings/playlists/
  userdata 样例的解析与回写结构、未知字段兼容、旧备份兼容；`validateAndNormalize` 对整库按 `albumKey`
  canonical 排序（多次导出字节一致、便于 diff）。

兼容性：library v3 字段零变化，旧整库备份可直接导入；user-data 新旧备份双向兼容；
playlists 域此前未使用，无迁移成本。验证：216 单测全绿；Debug/Release 构建成功；模拟器冒烟。
## v0.62.1（2026-11-15 · tag `v0.62.1`）

**可维护性整理（无功能变更）**

- 删除死代码与未使用资源：
  - UI 组件：`AlbumShelf`、`AlbumCompactRow`、`CoverGlowBackground`、`SquareCover`、
    `NowPlayingBadge`、`rememberPageEntrancePlay`、`DetailContentTopPadding`；
  - `BiliMotion` 未使用 token（Standard/Fade/TopLevel/SharedAxis/BottomBar 等）与 3 个未使用 spring 函数；
    `Dimens` 未使用 token（screenPadding/coverCorner/bottomBarHeight/miniPlayerHeight）；
  - `HomeUiState.statsText`、`LibraryUiState.headerSubtitle`（未使用计算属性）；
  - `Diag.exportToFile`（诊断页已有 SAF 导出实现）、未使用的 data 层 helper
    （`longOrNull/boolOrNull/parseIntOrZero/hasLoginCookie/hasAny/displaySubtitle/failureCount/LyricItem.toNormal`）。
- 精简 17 处超长 KDoc（导入格式、wbi、歌词、播放器表面、导航壳等）：代码内只留 1~3 行结论，
  细节统一指向 docs/IMPORT_FORMATS.md、docs/API_NOTES.md、docs/LYRICS.md、docs/MOTION.md、docs/DECISIONS.md。
- 清理 28 处无用的 import；`PageSlideSpec` 改用 `BiliMotion.PageTransitionMs`（语义更清晰）。
- 文档整理：README 更新到 v0.62.1（207 测、补会话恢复、截图区精简并链到 docs/screenshots）；
  AGENTS 新增「可维护性约定」（注释标准/禁止死代码/文档同步/发版检查）；
  TODO.md 精简为待办 + 维护 backlog；DESIGN_SYSTEM/MOTION 移除已删除组件与 token 的引用。

验证：207 单测全绿；Debug/Release 构建成功；模拟器冒烟（发现/音乐库/设置/播放页/抽屉）。
## v0.62.0（2026-11-15 · tag `v0.62.0`）

**移除 v0.60.0 引入的「肉感动画」全部改动（用户实测无感），恢复 Material 3 原动效；保留所有修复**

- 移除：按压缩放/回弹（`biliPressScale`、`biliClickable`、Bili 按钮包装与全项目按钮迁移）、
  弹簧页面转场与旧页视差、列表入场弹簧、迷你条出现弹簧、播放页归位弹簧/触觉、Pager 吸附弹簧、
  以及 v0.61.2-demo 的参数加强；相关文件恢复到 v0.59.3 的实现，删除 BiliButtons.kt / PressScale.kt。
- 保留（这些是问题修复或独立需求，不回调）：
  v0.59.0 播放会话恢复、v0.59.0/59.1/59.3 迷你条白边与材质/封面重影修复、v0.59.2 根 Tab 内容从迷你条后滚过、
  v0.61.1 底部抽屉去掉拖拽提示条、material3 继续跟随 Compose BOM（不钉 rc01）。
- 页面转场恢复为固定 500ms Emphasized 整页滑动；按钮恢复 M3 原样（默认 ripple）。
- 文档同步：AGENTS/MOTION.md 恢复到 v0.59.3 基线并补「抽屉去提示条」与「不要再引入 iOS 肉感改动」约定；
  DECISIONS D88 记录本次移除与原因。

验证：207 单测全绿；Debug/Release 构建成功；模拟器验证页面转场/按钮/抽屉/播放页交互正常。
## v0.61.2-demo（2026-11-15 · 临时手感加强版，仅供体验，确认后回调参数）

**目的**：v0.60.0 的肉感参数偏保守，真机上几乎感知不到；这版把「按压缩放/回弹、页面视差、
列表入场回弹、播放页落位」整体加强，用于确认用户能感知的强度档位（不改结构，只调参数）。

- 按压缩放：图标按钮 0.90→**0.86**、文字/主按钮 0.96→**0.91**、卡片 0.97→**0.93**、
  封面格 0.95→**0.92**、迷你条 0.985→**0.96**；按下 90ms→**120ms**（更容易看见）。
- 回弹弹簧：按压松手 ζ 0.75/340 → **0.55/300**（明显弹一下）；列表入场/迷你条出现 0.85/500 → **0.68/320**；
  播放页松手归位 0.92/360 → **0.82/300**；面板/分页吸附 0.9/360 → **0.82/320**。
- 页面转场：旧页退出视差 1/3 → **1/2** 屏宽（推进/返回都更明显），弹簧 stiffness 320→300。
- 不包含：可打断转场、边缘侧滑返回、列表回弹 overscroll（按约定不做）。

体验方式：按住播放页底部按钮/主按钮/专辑卡片看缩回与松手回弹；进详情页看旧页退一半；
切 Tab 看列表入场回弹；播放页下拉收起看落位。
## v0.61.1（2026-11-15 · tag `v0.61.1`）

**回撤 material3 1.5.0-rc01 升级；底部抽屉去掉顶部拖拽提示条**

- **回撤 v0.61.0 的 material3 升级**：1.5.0-rc01 + `MotionScheme.expressive()` 实际手感提升不明显，
  不值得为它单独钉版本；material3 回到跟随 Compose BOM（1.5.0-alpha22），移除 `motionScheme` 配置。
  v0.60.0 的弹簧 token / 按压回弹 / 页面转场等自定义肉感动画不受影响。
- **去掉 ModalBottomSheet 顶部拖拽提示条**（6 处：播放列表、歌词来源、歌词偏移、封面选择、
  歌单加歌、导入方式）：`dragHandle = null`，保留下滑关闭手势；不再用条状提示告诉用户可下滑。
- 文档同步：DECISIONS D87 标注回撤原因、MOTION.md/AGENTS 更新约定。

验证：207 单测全绿；Debug/Release 构建成功；模拟器验证播放列表抽屉无提示条、内容布局正常。
## v0.61.0（2026-11-15 · tag `v0.61.0`）

**material3 升级到 1.5.0-rc01，全局启用 MotionScheme.expressive（M3 弹簧物理）**

- v0.60.0 留下的限制：material3 1.5.0-alpha22 的 `MotionScheme` 在 Kotlin 层是 internal，
  无法全局注入弹簧物理。经查 Maven 上 **1.5.0-rc01 已公开该 API**（`MotionScheme.standard/expressive`
  与 `MaterialTheme(motionScheme = …)` 都是 public），且 rc01 依赖的 compose foundation/ui 1.12.0
  与项目 BOM（1.12.1）兼容，升级成本低，因此直接把 material3 单独钉到 `1.5.0-rc01`
  （`gradle/libs.versions.toml` 的 `material3` 版本，其余 compose 仍走 BOM），并启用
  `MotionScheme.expressive()`。
- 升级后自动获得弹簧物理的 M3 组件（rc01 源码确认消费 motionScheme 的组件）：
  **底部抽屉（6 处播放列表/歌词来源/歌词偏移/封面选择/歌单选歌/导入方式）、按钮、图标按钮、
  NavigationBar 底部导航、Tab/TabRow、Switch、Checkbox、RadioButton、ListItem、AppBar、
  DropdownMenu、SearchBar、SnackbarHost、Ripple、PullToRefresh、TextField、SegmentedButton 等**；
- 仍不覆盖：AlertDialog、Slider、CircularProgress（rc01 里这些组件尚未消费 motionScheme），
  弹窗要肉感仍需后续自研包装。
- 注意：material3 现在是显式钉版本（不再跟随 BOM），升级 Compose BOM 时要同步确认 material3
  rc/稳定版兼容性。

验证：207 单测全绿；Debug/Release 构建成功；`./gradlew :app:dependencies` 确认解析到
material3 1.5.0-rc01；模拟器验证播放页/播放列表抽屉（ModalBottomSheet）、底部导航、按钮交互正常，
无崩溃。
## v0.60.0（2026-11-15 · tag `v0.60.0`）

**iOS 式「肉感动画」第一批（P0 + P1 + 页面转场）**

> 参考 mobile-design-system skill 的「滑动肉感三大铁律」（1:1 跟手、离手动量衰减、边界弹簧 ζ≈0.75），
> 只取物理手感，不引入其视觉体系。按约定本轮**不做**：可打断转场、边缘侧滑返回、列表回弹 overscroll
> （安卓原生拉伸已表达“到底”）。

1. **弹簧 token 体系**（`BiliMotion.springPage/springSettle/springSnappy/springBouncy`）：
   整页/大表面临界阻尼不过冲，小控件 ζ=0.85 可见回弹，抽屉/按钮 ζ=0.75 微过冲。
2. **按压肉感**：新增 `Modifier.biliPressScale` / `biliClickable`；
   新增 `BiliButton / BiliTextButton / BiliOutlinedButton / BiliIconButton / BiliFilledIconButton`
   包装（内部用同一 InteractionSource 驱动 M3 组件 + 按压缩放 0.90~0.97 + 松手弹簧回弹），
   全项目 8 个文件的主按钮、20 个文件的 M3 按钮已完成迁移；卡片/封面类自定义点击也有按压回弹。
3. **层级页面转场**：固定 500ms tween 换成临界阻尼弹簧（iOS 式减速落位、整页不回弹），
   旧页退出改为 1/3 屏宽视差（新页整页覆盖），push/pop 对称。
4. **其它**：列表交错入场改弹簧；迷你条出现改弹簧；播放页松手归位改 ζ=0.92；
   封面↔歌词 Pager 吸附改弹簧；播放页展开/收起完成加轻触觉反馈。
5. 说明：material3 1.5.0-alpha22 的 `MotionScheme` 在 Kotlin 层仍是 internal，暂时无法全局注入
   Expressive 弹簧（抽屉/胶囊等 M3 内置动画仍是默认 tween），等版本公开后再补。

验证：207 单测全绿；Debug/Release 构建成功；模拟器验证播放页展开/收起（settle 539ms/385ms）、
详情页 push/pop、弹层与列表交互正常。
## v0.59.3（2026-11-15 · tag `v0.59.3`）

**修复：从播放页收回迷你条时「不透明材质 → 毛玻璃」突变**

- 原因：过渡中曾强制迷你条用不透明底色（避免透出播放页残影），p 落到 0.1% 以下时切回
  Haze 毛玻璃，收起最后一刻材质突变；同时表面背景层只在 0~1% 内淡出，末端变化过于集中。
- 修复：**材质统一为毛玻璃**——展开/收起全过程迷你条始终是同一块 Haze 玻璃，不再切成不透明底；
  表面背景层淡入/淡出区间从 1% 放宽到 6%，收起末端是「表面卡片渐隐 + 玻璃逐渐透出页面内容」的
  渐变过渡（与椒盐音乐的渐变做法一致），不再是硬切换。
- 低版本/无 Haze 环境仍使用高不透明度 fallback 背景，行为不变。

验证：207 单测全绿；Debug/Release 构建成功；模拟器在 p=0.85/0.48/0.17/0.03 多档按住抽帧确认
材质全程一致、收起末端平滑过渡。
## v0.59.2（2026-11-15 · tag `v0.59.2`）

**修复：迷你条看起来像「外接矩形色块」、下方内容在胶囊上沿被裁断**

- 真正原因不是迷你条自己画了矩形：页面内容区（Page/RootTabPage）为迷你条预留了整条高度，
  内容在**胶囊上沿被裁出一条平线**，平线以下是页面背景色；胶囊玻璃与页面背景色接近，
  于是整个外接矩形看起来像一块浅色矩形，胶囊轮廓失去意义；被裁的标题/卡片也像被矩形遮挡。
- 修复：根 Tab 页面**内容改为从迷你条后面滚过去**（只预留底部导航高度），
  胶囊四角能透出下面的内容、玻璃能模糊背后内容；
  迷你条高度改由页面列表的 `contentPadding`（`LocalMiniPlayerContentInset`）保证，
  滚到底时最后一项仍会停在迷你条上方，不会被挡。
- 详情页与登录/导入/编辑等带底部表单按钮的页面保持原样（仍预留迷你条空间），避免按钮被悬浮条遮挡。

验证：207 单测全绿；Debug/Release 构建成功；模拟器验证发现页/音乐库列表可从迷你条后滚过、
胶囊四角透出卡片内容、滚到底最后一项仍完整可见。

## v0.59.1（2026-11-15 · tag `v0.59.1`）

**修复：从完全展开的播放页刚开始向下拖动时专辑封面「重影/发糊」**

- 原因 1（重影）：真实封面在 progress 94%→99.5% 之间与共享封面 overlay 交叉淡入，
  但两者位置/尺寸/圆角并不完全一致（播放页内容整体随 surface 平移，overlay 目标是页面内坐标），
  刚开始拖动就会看到两个位置不同的封面叠在一起。
- 原因 2（发糊）：overlay 封面的容器尺寸随拖动逐帧变化，Coil 按动画中的尺寸反复请求/解码，
  过渡中会停留在低清的迷你条封面位图上放大显示，看起来像重影/卡帧。
- 修复：
  1. 过渡中（0<p<1）**只由共享封面 overlay 绘制封面**，播放页真实封面只在完全展开（p≈1）时显示；
     p=1 时两者位置/尺寸/圆角完全一致，切换无感，不再有交叉淡入重影。
  2. `CoverImage` 新增可选固定解码尺寸 `requestSizePx`：overlay 封面按播放页真实封面目标像素
     解码（未量到目标时 1280，范围 720~1536），容器怎么变都保持同一张高清位图，不再发糊。

验证：207 单测全绿；Debug/Release 构建成功；模拟器 1080x1920 下按住拖动到 progress≈0.49/0.995
抽帧确认封面全程清晰、无重影；从播放页拖回迷你条全程连续。

## v0.59.0（2026-11-15 · tag `v0.59.0`）

**恢复上次播放会话；修复迷你条外接矩形露出表面背景色块**

### 1) 冷启动恢复上次播放会话（用户方向 A）

- 持久化最小会话状态（应用私有 SharedPreferences，轻量 JSON，5 秒节流，不进归档/备份）：
  专辑 id、曲目 id / startMs / index、曲内进度、播放模式（随机/循环）；
- 冷启动时静默重建队列并恢复为**暂停态**：迷你条直接显示上次曲目（封面/标题/艺术家），
  用户点播放即续播；**不在启动时解析音频流**，避免启动即请求网络；
- 首次播放/切歌/seek/跳队列时才真正 prepare 队列（`session RESUME` 日志）；
- 边界处理：专辑已删除/曲目被重新分割（按 id → startMs → index 兜底匹配）、
  进度停在结尾附近时回到开头、损坏 JSON 自动丢弃、播放过程中每 5 秒/暂停/切歌/播完保存；
- 迷你条显示规则保持不变（仅内容页显示；空态不常驻），避免遮挡登录/导入/编辑等页面底部控件。

### 2) 迷你条外接矩形露出表面背景色块（白边）

- 根因：`PlayerSurfaceLayer` 的表面背景层（surfaceContainer）在 p=0 时也绘制，且宽度用
  `LocalConfiguration.screenWidthDp`（整数 dp 取整）换算像素，比迷你条胶囊宽 1~2px；
  浅色主题下胶囊圆角外会露出一圈「白色矩形/色块」。
- 修复：使用真实窗口像素尺寸（`LocalWindowInfo.containerSize`）保证表面背景与胶囊严格对齐；
  并且 p=0（静止迷你条）时不再绘制表面背景——胶囊自身就是 Haze 玻璃，
  外接矩形保持透明；开始拖动后背景与迷你条内容同步淡入/淡出，展开行为不变。

验证：207 单测全绿（新增 3 个会话 JSON 兼容性测试）；Debug/Release 构建成功；
模拟器验证冷启动恢复（`session RESTORE album=1 track=2 pos=6262ms`）→ 点播放续播
（`session RESUME ... pos=6262ms` → `startQueue startPos=6262ms`）；静止迷你条圆角外无背景色块。

## v0.58.1（2026-11-15 · tag `v0.58.1`）

**修复：开始拖动迷你条时共享封面先消失/闪烁**

- 根因：共享封面 overlay 之前只在开始拖动/展开时才进入组合，此时 `CoverImage`（Coil AsyncImage）
  才发起加载，第一帧会先画 `surfaceVariant` 占位色方块；同时迷你条自己的封面按 `contentAlpha`
  快速淡出 → 视觉上「封面先消失，再出现一个新的取代」，中间闪一下。
- 修复：只要在播放且当前是封面页，overlay 就保持组合（透明度仍由共享进度控制），
  图片在开始拖动前已加载完成，跟手第一帧即连续；其余展开/收起/共享元素行为不变。

验证：204 单测全绿；Debug/Release 构建成功；模拟器 9:20 比例下以极慢起手拖动抽帧确认
封面从第一帧起连续、无占位色闪现；展开/收起/返回键回归通过。

## v0.58.0（2026-11-15 · tag `v0.58.0`）

**纯维测日志版本：补齐播放器表面/手势/后台/登录/设置等链路日志（无功能需求）**

本版不新增功能、不改 UI/交互，只提升「出问题时能从导出的诊断日志里自证现场」的能力。

### 诊断设施

- **维测日志默认开启**（`AppSettings.diagnosticLogsEnabled` / SharedPreferences 默认 true）：
  之前默认关闭，全新安装的用户反馈问题导出日志是空的，等于没有日志；老用户显式关闭过的保持关闭，
  设置页文案同步更新；
- `Diag` 线程安全修复：`SimpleDateFormat` 改 `ThreadLocal`，`log()` 整体 `runCatching` 兜底
  （日志量增大 + 多线程写日志时，原先可能乱序/抛异常冒泡到播放/UI 调用方）；
- 不记录 Cookie / 账号 / 二维码 key / 完整签名 URL 等敏感信息。

### 新增日志（tag）

- `Shell`：路由切换、Tab 切换、播放器展开/收起（settle START/CANCEL/END、来源、耗时、reach/forced）、
  拖拽 START/STOP（速度/预测位置/判定规则）、迷你条 rect 变化、底栏高度、IME/mini inset、
  根 Tab 双击返回，以及 **progress 卡死告警**（无手指/无归位动画却停在中间值）；
- `Surface`：表面层进入/退出组合、mini 条进场/退场动画起止、播放页内容 `progress>=0.06` 组合/销毁、
  共享封面目标 rect 异常（非正方形/0 尺寸，v0.57 形变问题的回归探测器）、共享封面 overlay 显隐、
  迷你条毛玻璃/降级模式；
- `NowPlaying`：封面页↔歌词页切换、歌词页返回、播放列表面板开关、空态；
- `Play`（原 `PlaybackEngine` tag 统一为文档里的 `Play`）：播放/暂停/上/下一首/seek/跳队列/模式切换、
  准备失败、BUFFERING/READY/ENDED、`playWhenReady` 变化（音频焦点丢失/耳机拔出等）、错误重试；
- `Service`：后台播放服务 onCreate/会话建立/taskRemoved/onDestroy/拉起失败；
- `Auth`：启动登录态、refresh 结果与网络失败保留缓存、扫码阶段（WAITING/SCANNED/EXPIRED/SUCCESS）、
  退出登录（只记状态与布尔值）；
- `Settings`：归档/用户数据导入导出失败、设置持久化失败；
- `Stats`：听歌统计落库失败；`Theme`：封面取色种子变化与取色失败；
- `Api`：搜索 WBI 失败降级、降级失败、疑似风控（`all/v2` 无 video 分组）；
- `Resolver`：登录态变化导致媒体流缓存被清空。

### 验证

204 单测全绿；Debug/Release 构建成功；模拟器实跑「播放→慢速展开（中途停顿）→收起→点击展开→
歌词页/返回→切 Tab」，整段流程日志约几十行、无逐帧刷屏、无卡死误报（拖拽中途停顿未触发
stranded WARN）；Release 包实跑同样确认默认开启与各 tag 日志正常；`docs/DEBUGGING.md` 已重写
tag 表并新增「播放器表面 / 迷你条排障」章节。

## v0.57.0（2026-11-15 · tag `v0.57.0`）

**播放器表面三处根因修复：迷你条进场动画、共享封面形变、拖动后卡死**

- **点播放时迷你条突然弹出（无过渡）**：出现动画原来绑定在「PlayerSurfaceLayer 首次组合」上，
  但专辑页/根 Tab 路由上该层在开始播放前就一直处于组合中，`appear` 早已跑完；
  且 `rect` 未测量时 early-return 分支与主分支各渲染一个 `MiniPlayerBar` 实例，测到 rect 后
  切换实例会打断 `AnimatedVisibility` 的进场动画。改为按「当前是否有曲目」驱动进场/退场
  （280ms/220ms），迷你条只保留单一稳定调用点，surface 卡片与迷你条一起淡入/上移；
- **慢速拖动时共享封面被拉成长方形**：播放页封面用 `boundsInWindow()` 测量，默认
  `clipBounds = true` 会把超出窗口的 bounds 裁到窗口边缘；展开早期真实封面还在窗口下方，
  量到的是 896×4.1 / 896×508 之类的「动态扁矩形」，overlay 按错误目标独立插值宽高 →
  封面变成长方形（p≈0.22 时最差约 1.75:1）。改用 `boundsInWindow(clipBounds = false)`
  后目标恒为正方形，全程宽高比 1:1；
- **拖动后迷你条「完全卡住」**（半展开卡片 + 迷你条半透明，progress 冻在 ≈0.059）：
  向下拖动时播放页内容（含顶部下拉热区 = 唯一下拉手势节点）按 `progress >= 0.06` 条件组合，
  手势进行中跨过 0.06 时节点被 dispose，draggable 在 detach 状态下丢弃 `onDragStopped`，
  没有 spring 收敛。把热区从播放页内容中提出来常驻组合（跟随 surface 平移、收起态移到屏幕外），
  手势节点不再在拖动中途销毁；另加「曲目清空」时的收敛兜底，避免半展开表面残留；
- 顺带修复 surface 背景比迷你条宽 12dp 的「翅膀」：p=0 时 surface 左右边界按迷你条内边距内缩，
  展开过程中平滑过渡到全屏宽；删除 v0.55 遗留的标题/艺术家/播放按钮测量死代码。

验证：204 单测全绿；Debug/Release 构建成功；模拟器慢放（animator duration scale 10）确认
进场动画逐帧淡入 + 上移（`docs/screenshots/v057_mini_enter.png`）；慢速拖动抽帧确认共享封面
全程正方形、p=0 表面与迷你条等宽（`docs/screenshots/v057_drag_cover.png`）；
上滑展开 / 下滑收起 / 点击展开 / 返回键收起 / 切歌回归通过。

## v0.56.0（2026-11-13 · tag `v0.56.0`）

**共享封面连续性修复：目标校验、禁用 Coil crossfade、迷你卡片背景不淡出**

- 播放页封面目标 bounds 为 0 时不再参与插值，避免封面飞向左上/出现黑边；
- 去掉播放页真实封面的播放/暂停缩放（0.92↔1.0），保证 overlay 与真实封面尺寸完全一致；
- Coil 封面统一关闭 `crossfade`：交接帧不再先淡出占位色，避免末尾闪一下/发灰；
- 迷你条拆成「内容 alpha」和「卡片背景」：文字/按钮淡出，但 Haze 卡片背景保留，
  被 PlayerSurface 自然覆盖，不再整张 miniplayer 渐隐；
- PlayerSurface 背景色改为 surfaceContainer，与迷你条 Haze 底色一致。

验证：204 单测全绿；Debug/Release 构建成功；release 安装 v0.56.0；
截图 `docs/screenshots/v056_cover_handoff.png`。

## v0.55.0（2026-11-13 · tag `v0.55.0`）

**展开动画改为椒盐式：只让封面连续移动，其他元素淡出/淡入**

- 移除标题/艺术家/播放按钮的共享元素插值：之前文字宽度随 progress 变化导致省略号/字号抽动；
- 迷你条上的封面、标题、按钮、背景在拖动前 10% 内快速淡出，避免和播放页元素叠字；
- 共享元素只保留封面：从迷你条 46dp 圆角 → 播放页封面位置，连续放大/移动；
- 播放页其他内容（标题、进度、控制）在 55%→92% 之间整体渐入，不再跟着封面插值；
- 播放页真实封面在 94%→99.5% 才淡入，和 overlay 封面交接；
- 歌词页没有封面：迷你条整体淡出，卡片先成为空白 surface，歌词内容再渐入；
- 保留单一 PlayerSurface、底栏自然遮挡。

验证：204 单测全绿；Debug/Release 构建成功；截图 `docs/screenshots/v055_morph_card.png`。

## v0.54.0（2026-11-13 · tag `v0.54.0`）

**歌词可读性：整体加粗 + 当前行用深色前景**

- 非当前行字重 Medium → SemiBold，当前行保持 Bold；
- 当前行颜色 primary → onSurface（比浅色主题背景更深，明显看出播放到哪一行）；
- 逐字歌词已唱部分同步改为 onSurface，未唱保持 onSurfaceVariant；
- 翻译行字重 Medium，保持低对比度层级。

验证：204 单测全绿；Debug/Release 构建成功；截图 `docs/screenshots/v054_lyrics_contrast.png`。

## v0.53.0（2026-11-13 · tag `v0.53.0`）

**共享元素展开：迷你条 → 播放页（封面页 / 歌词页）连续插值**

### 实现

- 迷你条回调封面/标题/艺术家/播放按钮的窗口 bounds；
- 播放页回调封面/标题/艺术家/播放按钮 bounds，并在过渡期间隐藏自身对应元素；
- `PlayerSurfaceLayer` 增加共享元素 overlay，在 surface mask 内按 progress 插值：
  - 封面：迷你 46dp 圆角 → 播放页大封面 22dp 圆角；
  - 标题：16sp → 30sp；艺术家：12sp → 14sp；
  - 播放按钮：40dp → 76dp，位置从迷你条移动到播放页控制行；
- 收起时反向插值，最后 6% 仍由迷你条接管；
- **歌词页展开**：只插值标题/艺术家；封面/播放按钮按目标页隐藏（歌词页没有封面/控制），
  不把封面硬飞到歌词页；
- 播放按钮全屏目标 bounds 在早期可能尚未稳定，使用全屏布局的兜底位置，避免按钮消失。

### 说明

- 这是 v0.52 单一 surface 的共享元素补全，没有引入新图层；
- 过渡期间真实 mini/player 元素透明，由 overlay 单份绘制，避免双影；
- 204 单测全绿；Debug/Release 构建成功；模拟器中间帧已确认封面/标题/播放按钮连续移动。

## v0.52.0（2026-11-13 · tag `v0.52.0`）

**回到基础播放体验：普通进度条、取消音量微调、底栏与迷你条修复**

### 1. 底栏消失/页面下移修复

- 根 Tab 底栏属于 `RootTabPage`，页面转场时随页面一起滑走；
- 根 Tab 页面内部预留 `底栏高度 + 迷你条内容 inset`；
- `Page` 通过 CompositionLocal 自行消费迷你条 inset，详情页不再受全局 padding 切换影响；
- 恢复底栏高度测量，修复迷你条出现后底栏被 mini inset 推走/消失；
- 修复播放页打开/关闭后底栏消失。

### 2. 普通进度条

- 删除真实 FFT 频谱、Visualizer、RECORD_AUDIO 权限与权限弹窗；
- `PlaybackSeekBar` 改为标准 Material 3 `Slider`，只保留播放位置/拖动 seek；
- 删除 `RealSpectrumAnalyzer.kt`。

### 3. 取消音量微调

- 删除封面右侧音量棘轮 `VolumeFineTune`；
- 删除 `setVolumeOffsetSteps` 契约、状态、引擎逻辑；播放器音量固定 100%（系统音量控制）；
- 删除相关 ViewModel 方法。

### 4. 迷你条出现动画

- 首次从无播放进入迷你条时，PlayerSurface + 迷你条一起从下方 48dp 淡入/上移。

### 验证

- 204 单测全绿；Debug/Release 构建成功；release 安装 v0.52.0；
- 模拟器：播放后底栏保留、播放页打开/关闭后底栏保留、普通 Slider 可拖动；
- 频谱/音量微调相关 UI 已移除。

## v0.51.0（2026-11-13 · tag `v0.51.0`）

**底栏回归根 Tab 页面自身，修复转场时消失/页面下移**

### 问题

- 系统返回/进入设置子页时，根 Tab 底栏由全局 overlay 立刻执行 exit 动画；此时左页仍可见，
  底栏先消失，页面底部 padding 也从“有底栏”切成“无底栏”，导致上一页下移；
- 这是图层顺序 + 全局内容 padding 仍然耦合导致的，不是导航动画本身。

### 修复

- 底栏从全局 `AppLayer` 移除，放进 `RootTabPage`：
  - 根 Tab 页面 = 内容 + 自己的底栏；
  - 转场时底栏和页面一起滑走，不再单独消失；
  - 详情页不再使用全局底栏，天然没有底栏；
- 根 Tab 内容只在页面内部预留底栏高度；全局 Content 只预留系统导航 inset；
- 底栏不再跟随 playerProgress 单独淡出/位移；PlayerSurface 展开时自然盖住它；
- 迷你条底部位置按 `底栏高度 + 系统导航 inset` 计算。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器：设置→诊断日志转场中左侧页面不再下移，底栏随页面滑走；
  设置滚到底→诊断日志→返回 bounds 完全一致；播放页展开正常；
- 截图：`docs/screenshots/v051_home_bar_in_page.png`。

## v0.50.0（2026-11-12 · tag `v0.50.0`）

**最终架构地基：移除 Scaffold，AppNavHost 自管 WindowInsets**

### 架构

- 删除 App 级 `Scaffold`；不再有 Scaffold.bottomBar/内容测量参与；
- `AppNavHost` 统一计算：
  - `safeDrawing` 的 top/start/end；
  - 根 Tab 底部 = 实测底栏高度（包含系统导航 inset）；详情页 = 系统导航 inset；
  - IME 可见时底部 = max(IME, 系统导航)；mini 内容 inset 单独叠加；
- Content 层只保留 NavHost；BottomBar/PlayerSurface 继续由 AppLayerHost 绘制；
- 页面内部不再依赖 App 级 Scaffold 的 innerPadding；
- 保留 v0.49 的 PlayerSurface 全屏布局 + mask 裁剪。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器：首页/设置/详情/播放页布局正常；设置滚到底→诊断日志→返回 bounds 完全一致；
- 截图：`docs/screenshots/v050_home_no_scaffold.png`。

## v0.49.0（2026-11-12 · tag `v0.49.0`）

**PlayerSurface 内部布局修正：全屏测量 + mask 裁剪**

### 问题

- v0.48 PlayerSurface 把播放页内容直接放进「高度随 progress 变化的 Box」里，
  内部 Layout 会跟着 surface 高度重新约束；过渡中间帧出现标题/封面错位、空白区域。
- 共享元素实验因此失败：target bounds 取自不稳定布局，overlay 对不上。

### 修复

- 播放页内容改为**始终按全屏尺寸布局**（`fillMaxSize`），再通过 `graphicsLayer` 的
  `GenericShape` mask（top=0、bottom=当前 surface 高度、圆角随 progress）裁剪到当前 surface；
- surface 背景单独一层，不再承载内容；
- 这样中间帧标题/封面/频谱位置稳定，不再因 surface 高度变化而重排；
- 共享封面/播放按钮 overlay 暂未启用（实验版未通过，已回滚），但 target bounds 已具备稳定基础。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器慢速上滑：中间帧标题/艺术家/封面正常显示，不再空白/错位；
- 截图：`docs/screenshots/v049_surface_mid.png`。

## v0.48.0（2026-11-12 · tag `v0.48.0`）

**PlayerSurface 单一表面：迷你条和播放页合并为一个连续收缩的 surface**

### 架构

- 新增 `PlayerSurfaceLayer`：迷你条和播放页不再各自持有 sheet 背景/层级，而是**同一个 surface**：
  - p=0：surface 边界 = 迷你条 rect，圆角 24dp；
  - p=1：surface 边界 = 全屏，圆角 0；
  - 中间：top/bottom/radius 随 progress 连续插值，播放页内容在 surface 内被裁剪；
  - 迷你条内容只在前 5% 淡出；展开后 surface 位于 MiniPlayer 层之上，避免底栏/迷你条盖住；
  - 收起最后 6% 不再绘制播放页内容，surface 缩到迷你条附近后由迷你条接管，
    消除「最后一帧还能看到一条播放页专辑图」；
  - 过渡期迷你条使用实色背景（不透明），不再透出下方播放页残影；收起完成恢复 Haze。
- 删除 `MiniPlayerLayer.kt` / `PlayerSheetLayer.kt`；播放器相关 chrome 只剩一个 `PlayerSurfaceLayer`。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器：慢速上滑仍可到顶；收起录屏逐帧检查，最后 6% 已无播放页内容残影；
- 截图：`docs/screenshots/v048_player_surface.png`、`v048_surface_close.png`。

## v0.47.0（2026-11-12 · tag `v0.47.0`）

**AppLayerHost 图层架构：持久 chrome 显式分层，删除遗留 morph 层**

### 架构

- 新增 `ui/layers/`：
  - `AppLayer`：`Content(0) < BottomBar(100) < MiniPlayer(200) < Player(300) < Modal(400)`；
  - `AppLayerHost`：所有持久 chrome overlay 必须挂在同一个 Box 下，`zIndex` 才生效；
  - `BottomBarLayer`、`MiniPlayerLayer`、`PlayerSheetLayer`、`SmoothStep` 独立文件；
- `AppNavHost` 从 865 行降到约 713 行，只保留导航、滚动快照、播放进度/手势状态和层调用；
- 页面层内部仍是 NavHost + Pager；不给每个页面单独分配 z 值，避免全局 zIndex 面条。

### 清理

- 删除已停止使用的 `PlayerMorphLayer.kt` 及 AppNavHost/MiniPlayerBar/NowPlayingScreen 里的
  cover/title/artist bounds 回调管线；
- 迷你条注释同步为 PlayerSheetLayer。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器回归：Tab 切换、音乐库、打开/关闭播放页、设置滚到底→诊断日志→返回，
  控件 bounds 完全一致；底部导航/迷你条/播放页层级正常。

## v0.46.0（2026-11-12 · tag `v0.46.0`）

**底栏移出 Scaffold + 控制条并入封面页 + 滚动恢复根治**

### 1. 设置页返回滚动位置（根治）

- 根因：底栏参与 `Scaffold.bottomBar` 测量；从设置进诊断页时底栏隐藏，根页面视口变大，LazyColumn
  被 clamp 到新的最大滚动位置，返回后再恢复已经晚了；
- 修复：底栏改为**内容层之上的固定高度 overlay**（不再参与 Scaffold 内容测量），
  根 Tab 用显式 `bottomBarHeight` 做底部 padding（详情页仍用系统 inset）；
  测过的高度取 max，绝不因退场动画被重置为 0；
  返回根 Tab 时底栏以最终高度出现（不再有 0→全高动画），`requestScrollToItem` 在两帧后恢复；
- 实测：设置滚到底 → 诊断日志 → 返回，`缓存管理/维测日志/诊断日志` 的 bounds 与离开前完全一致。

### 2. 播放按钮和专辑封面变成一页

- 进度/时间/播放控制的 footer 从 pager 外移入**封面页内部**；
- 左滑到歌词时，封面 + 进度 + 播放按钮作为一整页一起横向滑出，歌词页不再出现「按钮突然消失」；
- 播放页展开时 footer 也随整块 sheet 一起上滑。

### 3. 收起闪烁

- sheet 最后 3% 淡出、迷你条只在前 5% 淡出，避免收起中段同时出现「迷你条 + sheet 顶部文字」两层；
- 迷你条随 sheet 顶边上移（`translationY = -anchorTop * progress`），减少「原地换层」感。

### 4. 其他

- v0.45 的慢拖中断修复保留（迷你条不再中途移出组合）；
- 参考：SPICaMusic 的 SubcomposeLayout/分级 reveal；椒盐音乐闭源，按其「整块 sheet 全程跟手」原则实现。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器实测：慢拖不中断、设置返回位置完全一致、封面页控制与封面一起横向移动；
- 截图：`docs/screenshots/v046_player_controls_with_cover.png`。

## v0.45.0（2026-11-12 · tag `v0.45.0`）

**播放页展开重构：整块滑动裁剪 sheet（吸收椒盐/SPICa 思路），修复慢拖卡中间与控件不同步**

### 问题

- 慢速上滑时进度卡在中间：v0.43 为降 Haze 开销，在 `playerProgress > 20%` 时把迷你条移出组合，
  而跟手拖拽的 pointerInput 就挂在迷你条上，手势节点被销毁 → 拖动中断；
- 播放页内容之前是「全屏固定 + alpha 交叉淡入」，封面/标题用 morph 层飞，但底部播放按钮不在同一表面上，
  所以 controls 不会跟着封面走，快速展开/收起时还会出现两层 alpha 的闪色；
- 底栏绘制在内容之上，展开中会盖在 sheet 上。

### 修复

- 播放页改为**整块 sheet 从迷你条位置向上滑动 + 底部锚定圆角裁剪**：
  - `translationY = miniBarTop * (1 - progress)`，顶角半径随进度 24dp→0；
  - 封面、标题、频谱、进度条、播放按钮全部在同一个 sheet 内 → 一起被拖上来；
  - sheet 垫不透明 surface + 页面 scrim，不再出现半透明透字；
- 迷你条**始终保留在组合中**（只把 alpha 淡出），拖拽 pointerInput 不再中途销毁 → 慢速拖动可一路到顶；
- 底栏不再在拖动中收缩高度；改为 0→18% 进度内 alpha 淡出 + 下移，且 mini 内容 inset 保持稳定，
  避免设置页滚到底时的视口跳动/方角；
- 移除 morph 层在展开中的实际渲染（保留旧文件待后续清理）。

### 验证

- 204 单测全绿；Debug/Release 构建成功；
- 模拟器：慢速上滑 1.8s 不中断、sheet 持续上升；快速展开到全屏正常；设置页滚到底展开无底栏方角异常；
- 截图：`docs/screenshots/v045_player_light.png`、`v045_sheet_drag.png`。

## v0.44.0（2026-11-12 · tag `v0.44.0`）

**底栏优雅消失：修复 miniplayer 缓慢上滑时底部导航突然消失/方角圆角闪烁**

### 问题根因

- 底栏 `AnimatedVisibility` 原来在 `playerProgress < 0.02f` 时就开始高度收缩；
  拖动刚开始，底栏就快速 shrink/fade，NavHost 视口高度同时变化，页面内容出现方角/圆角切换、
  「按钮已消失但遮罩还在」的中间态；设置页尤其明显。

### 修复

- 底栏不再在 2% 处收缩：
  - 跟随展开进度淡出并向下位移（`bottomBarHide = smoothStep(0.02, 0.45, playerProgress)`，
    alpha 从 1→0、translationY 0→32dp）；
  - **高度保持到 `playerProgress >= 0.92` 才收起**（此时播放页已经几乎完全覆盖，不会看到裁切/方角）；
  - 收起后 minimorph/播放页继续接管，不再出现「底栏先没、页面视口突然变大」的异常；
- 同时不再在展开 16% 时移除 mini 播放条的底部内容 inset：设置/音乐库滚到底时，
  突然少一块 padding 会让列表重新布局，也是底栏区域抖动的来源；inset 保留到播放页完全铺满（不可见），
  关闭时也不会跳；
- 滚动/返回逻辑不受影响；切换 Tab 时仍会先收起播放页。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器在**设置页滚到底**慢速上滑录屏逐帧检查：底栏随进度淡出、无突然消失、无方角/圆角闪烁；
  收起/展开、切 Tab 正常；截图 `docs/screenshots/v044_bottom_bar_drag.png`。

## v0.43.0（2026-11-12 · tag `v0.43.0`）

**真实 FFT 频谱 + 音量档位加强 + 滚动恢复/展开流畅度修复**

### 1. 真实频谱（去掉假波形）

- `RealSpectrumAnalyzer` 完全重写：`Visualizer` 读取 1024 点 PCM 波形 → Hann 窗 →
  基 2 FFT → 48 个对数频段（约 32Hz~16kHz）能量；不再使用按曲目种子生成的假波形；
- 修正 Visualizer 的采样率单位：回调返回的是 **milliHz**（48000000 = 48kHz），
  之前当成 Hz 导致所有频段映射到同一个 FFT bin，频谱才会「一条平线」；
- 修正 captureSize 选择逻辑（之前错误地一路缩到 128，频率分辨率很差），现在优先 1024；
- 高频做适度等响度视觉补偿，避免频谱永远从左到右递减；
- UI 用 `withFrameNanos` 60fps 平滑逼近 20Hz 的真实回调；暂停时自然衰减；
- 未授权时显示低电平占位，不再假装有频谱。

### 2. 音量微调档位加强

- 每档从 2.5% → **5%**：-3→+3 的 app 音量从 0.70 到 1.00（约 43% 幅度差），
  比较接近 2 个系统音量步的听感；居中档 0.85 保留上行空间。

### 3. 交互流畅度

- 根 Tab 滚动恢复改为**立即恢复**（不再延迟 450ms），去掉「先错位再补一下上滑」的观感；
- 展开超过 20% 后不再组合 Haze 迷你条（morph 已接管视觉），减少满屏展开时的每帧开销；
- morph 层在 progress > 96% 后移除；
- 切换 Tab 时如果播放页正在展开，先收起播放页，避免残留半展开覆盖层。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：频谱来自真实 FFT、随音乐频段变化且 60fps 平滑；音量 -3→+3 听感明显；
  设置滚动恢复无延迟跳位；展开/切 Tab 无残留覆盖层；
- 截图：`docs/screenshots/v043_player_real_spectrum.png`。

## v0.42.0（2026-11-12 · tag `v0.42.0`）

**全局封面取色主题 + 更高频谱、时间行下移**

### 1. 全局颜色主题跟随封面

- v0.41 只在播放页使用封面种子色；v0.42 提升到 **AppTheme 全局**：
  发现 / 音乐库 / 设置 / 详情 / 播放页 / 歌词页 / 底部导航全部跟随当前播放封面；
- 只订阅「当前封面变化」（`produceState` + `distinctUntilChanged`），不会随 250ms 进度 tick 重组整个 App；
- 切歌时保留上一首封面色直到新颜色算完，避免闪回品牌粉；无播放/取色失败仍用品牌粉 `BiliPink`；
- `CoverAccent` 从 player 包移到 `ui/theme`；播放页不再单独套一层主题。

### 2. 频谱高度与时间行

- 频谱进度条高度 40dp → **56dp**，最大竖条 28dp → **40dp**，跳动幅度更大；
- 时间行与频谱之间增加 4dp 间距、整条下移；底部留白相应压缩，控制行位置基本不变；
- 两端时间不再贴/压频谱。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：播放后全局主题切换为封面黄/橄榄色（音乐库、播放页、迷你条同步），
  频谱更高、时间行下移且不遮挡；release 安装验证通过；
- 截图：`docs/screenshots/v042_player_light.png`、`v042_library_themed.png`。

## v0.41.0（2026-11-11 · tag `v0.41.0`）

**反馈修复包 2：封面主题色、不规则整曲波形、音量可用性、拖动衔接/惯性**

### 1. 播放页从封面取主题色

- 新增 `CoverAccent`：Coil 加载 96×96 封面缩略图，按饱和度/明度加权取平均色作为种子；
- 播放页局部使用 `BiliAudioTheme(seedColor = 封面种子)`（不改变全局品牌粉）：
  背景渐变、播放按钮、进度条/频谱、歌词当前行、音量条全部跟随当前封面；
- morph 连续展开层也用同一份封面种子，避免展开末尾出现粉/黄配色跳变；
- 灰度封面得到中性灰主题；取色失败回退到当前主题 primary。

### 2. 频谱图改为不规则整曲波形 + 减负

- 之前 8 段真实频谱插值到全宽，形成规则条纹；现在改为**按曲目种子生成的整曲波形包络**
  （平滑伪随机 + 中段高两端低），看起来像 SoundCloud/CamelPlayer 的整曲 waveform；
- 真实频谱（Visualizer）能量继续驱动整体起伏，保持「随歌曲跳动」；
- 竖条数量减少、宽度加大（2dp→4dp、间距 3dp、上限 96→64），降低绘制开销；
- 未播放灰色、已播放主题色，保留圆点与拖动振幅压缩 30%。

### 3. 音量微调可用性修复

- 根因 1：部分 ROM 的 `AudioManager.getStreamMaxVolume` 报 100+ 档，除以 4 后每档 < 0.5%，
  几乎听不出变化；改为**固定 2.5% 听感步长**（7 档总跨度约 ±7.5%）；
- 根因 2：点按和拖动用了两个 `detect*` 手势检测器，tap 可能吃掉 down 事件；改为单一
  `awaitEachGesture` 手势循环（点按显形 + 上下拖动调档）。
- 刻度顺序保持 +档向上、-档向下。

### 4. 拖动衔接与惯性

- 播放页内容不再是固定位置淡入：改为按展开进度从底部上浮 56dp + 延迟淡入，
  控件像被页面一起拖上来；
- 松手时用 220ms 位移预测 + 速度决定开/关，spring 改为临界阻尼（不回弹/不闪烁），
  初始速度上限降低，避免慢拖一半松手时突然「甩到顶」。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：播放页主题变为封面黄/橄榄色（封面文字颜色）、歌词页同主题；不规则全宽波形
  （灰未播/彩已播）视觉自然；音量条点按显形、上下拖可到 ±3 且音量有可感知变化；
  连续展开/收起未卡死；
- 截图：`docs/screenshots/v041_player_light.png`、`v041_lyrics_light.png`、`v041_volume_reveal.png`。

## v0.40.0（2026-11-11 · tag `v0.40.0`）

**反馈修复包 1：滚动位置、播放页下拉、歌词对齐、封面尺寸、频谱显示、音量方向**

### 1. 根 Tab 滚动位置（设置/发现/音乐库）

- 根因：根 Tab 进入详情页时底部导航收起，NavHost 视口变高，LazyColumn 在「接近底部」时会把
  滚动位置向上 clamp；返回时底栏动画重新变矮，但 clamp 后的位置不会自动恢复 → 看起来「位置变了」。
- 修复：AppNavHost 持有根 Tab 的 LazyListState/LazyGridState；离开根 Tab 时快照
  `firstVisibleItemIndex + offset`，返回根 Tab 且底栏 inset 动画结束后恢复（450ms）。
- 覆盖设置页 / 发现页 / 音乐库三个 Tab（歌曲、专辑、艺术家）；设置 → 诊断日志 → 返回已实测恢复原位。

### 2. 播放页下拉关闭

- 根因：原来的 48dp 下拉热区从屏幕最顶端开始，向下滑时被系统通知栏/快捷设置手势吃掉。
- 修复：下拉热区移到**状态栏下方**并扩大到 112dp，覆盖顶部曲名/艺术家区；封面页与歌词页都可以下拉收起。

### 3. 歌词对齐不一致

- 根因：`LyricItem.WordsLyric` 的非当前行分支仍使用 `TextAlign.Center`，导致逐字歌词居中、
  普通歌词左对齐；修复为统一 `TextAlign.Start`。

### 4. 播放页

- 专辑封面放大（0.84/0.88 → 0.90/0.94），暂停缩放后仍不会压到右侧音量条；
- 慢速拖动时 morph 标题单行省略（`maxLines = 1`），修复「Come / Together」短暂分两行再变一行；
- 音量条刻度方向修正：+档向上、-档向下，与滑动/音量方向一致。

### 5. 频谱进度条

- 整条全宽显示：未播放部分灰色、已播放部分主题色，歌曲开始就能看到完整频谱；
- 振幅加大（最大高度 19dp → 28dp）、竖条更密（2dp 宽）；
- 真实频谱回调频率从 `maxCaptureRate/2` 提到 `maxCaptureRate`（约 20Hz），
  同时叠加 60fps 的逐条相位微动，视觉上更连续、不再「一卡一卡」。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：设置滚到底 → 诊断日志 → 返回位置不变；歌词页/封面页从标题区下拉可收起；
  歌词全部左对齐；封面变大；频谱全宽灰/主题色 + 振幅提升；音量刻度方向正确；
- 截图：`docs/screenshots/v040_player_light.png`、`v040_lyrics_light.png`。

## v0.39.0（2026-11-11 · tag `v0.39.0`）

**代码整理：播放页 UI 拆分、清理无用代码、README 修复（无行为变更）**

### 代码可维护性

- 把 1000+ 行的 `NowPlayingScreen.kt` 拆分为 4 个职责单一的文件：
  - `NowPlayingScreen.kt`：页面壳、顶部标题、分页、权限/频谱状态；
  - `PlaybackSeekBar.kt`：实时频谱 seekbar（Canvas 绘制 + 拖动/点击）；
  - `PlaybackControls.kt`：播放模式/上一首/播放/下一首/播放列表控制行；
  - `VolumeFineTune.kt`：贴边 Haze 音量微调条。
- 删除 v0.34 之前遗留的迷你条「自由拉伸」死代码（`stretchProgress`、拉伸 lerp、进度线），
  mini player 现在只作为 morph 起点；
- 删除未使用的 `PlaceholderScreens.kt`、`LetterIndex.sectionStartIndices()`、`NetEaseCoverApi.TAG` 等；
- 全项目清理未使用的 import，统一 import 分组/排序；修正导入重复和空行；
- 行为、UI、测试数量均不变（204 单测）。

### README 修复

- 删除重复的「## 构建」章节，合并为「## 构建与运行」；
- 修正技术栈里已删除的「第二路视频播放器」描述，补充真实频谱（Visualizer/Goertzel）；
- 更新功能列表、歌词/播放页/音量条/连续展开描述；
- 修正歌词操作位置（来源/偏移在右下角）、歌词页隐藏底部控制、备份/导入编号；
- 更新真实频谱与 `RECORD_AUDIO` 说明；
- 深色播放页截图更新为 `v039_player_dark.png`；
- 修正文档索引（CHANGELOG 版本）、FAQ 安装包版本路径。

## v0.38.0（2026-11-11 · tag `v0.38.0`）

**播放进度条改为成熟「实时频谱 seekbar」+ 音量条完美隐藏/贴边点按显形**

### 1. 进度条：实时频谱 + 染色圆点（参考成熟波形 seekbar 方案）

- 调研结论：成熟音乐 App 的进度条基本是两类——
  1）**纯线性进度**（Spotify / Apple Music / YouTube Music）；
  2）**整曲静态波形 + 已播放染色**（SoundCloud / CamelPlayer 等）。
  实时频谱 seekbar 较少见（如 Flutter `spectrum_seekbar` 的 live spectrum 模式、部分国内播放器），
  通常做法是「竖条频谱充满整条、进度圆点独立渲染」。
- 本版采用 **live-spectrum 模式** 的自绘实现（不新增依赖）：
  - 播放条由竖条频谱组成：**已播放部分**用主题色染色；**未播放部分完全透明**（无底轨）；
  - 小圆点位于已播放/未播放边界，起到「给频谱线染色」的分界作用；
  - 播放时优先使用真实频谱（Visualizer 授权后 8 频段），否则用合成频谱包络回退；
  - **拖动 seek 时振幅压缩到 30%**（`spectrumCompression`），避免跳动影响定位手感；
  - 点击/拖动定位、进度语义、无障碍保持不变。

### 2. 音量微调：完美隐藏 + 点按显形 + 屏幕最右缘

- 平时**完全隐身**（只有 48dp 透明触控区）；**点一下**才在屏幕最右侧显形，随后可上下拖动；
- 视觉条 **24dp × 128dp**，紧贴屏幕右边缘（不占封面空间）；材质为 **Haze 背景模糊**（API31+，
  低版本半透明兜底），上下高光 + 细描边 + 轻微阴影；
- 7 档（-3..+3）不变，20dp 一档；当前档位主题色刻度 + 底部 `±数字`；
- 点按/拖动后 2 秒自动隐藏；拖动过程中保持显形；触觉反馈保留；
- 封面保持 0.84 宽度（不再为控件额外让位）。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：频谱条仅渲染已播放部分、未播放透明、圆点染色边界；拖动 seek 时振幅明显压缩；
  音量条默认完全隐身、点按后贴右缘显形（Haze 模糊）、拖到 +3/-3、2s 后自动隐藏；
- 截图：`docs/screenshots/v038_player_light.png`、`v038_volume_reveal.png`、`v038_seek_drag.png`。

## v0.37.0（2026-11-11 · tag `v0.37.0`）

**音量微调改为缝隙里的液态玻璃细条 + 真实频谱进度条**

### 1. 音量微调：更小巧、完全隐身/显形

- 从「封面右缘的大玻璃球」改为**完全落在专辑封面右侧缝隙里的 26dp 细条**（不再压住封面）：
  - 平时（0 档且未触摸）**完全隐身**，只在右侧缝隙保留透明触控区；
  - 一旦拨动或存在偏移，显示液态玻璃质感细条：上下高光渐变 + 细描边 + 7 个微小刻度，
    当前档位主题色高亮，并在底部显示 `+1..+3` / `-1..-3`；
  - 每档 20dp（比 v0.36 的 34dp 更紧凑，单手可拨、仍避免一次跳两格），7 档 ±3 不变；
  - 缩放动画/触觉反馈保留；封面宽度再略缩到 0.84 给缝隙留空间。

### 2. 真实频谱进度条（需要麦克风权限）

- 新增 `RealSpectrumAnalyzer`：通过 Android `Visualizer` 绑定 ExoPlayer 的 `audioSessionId`，
  用 Goertzel 计算 8 个频段（60Hz~8kHz）的能量并平滑，驱动进度条波浪振幅；
- 首次打开播放页弹一次**说明对话框**：解释只读取当前播放音频能量用于动画、不录音/不保存/不上传；
  - 用户同意 → 申请 `RECORD_AUDIO`，之后播放页显示真实频谱波浪；
  - 拒绝或设备不支持 → **自动回退合成频谱包络**，不影响播放/进度条；
- 只在播放页可见时创建 Visualizer，页面销毁立即 release；任何异常静默回退；
- 真实频谱下波浪会随歌曲低频/高频能量强弱变化。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：首次提示对话框、授权后 `Visualizer session=257` 正常启动、波浪随音频变化；
  音量细条默认隐身、拨动后缝隙内显形 + 7 刻度和 ±数字、方向/边界正常；
- 截图：`docs/screenshots/v037_player_light.png`、`v037_volume_capsule.png`、`v037_spectrum_permission.png`。

## v0.36.0（2026-11-11 · tag `v0.36.0`）

**音量微调改为 7 档棘轮小球 + 波浪式播放进度条**

### 1. 音量微调：7 档小球（封面右侧）

- 改为 **7 个档位（-3..+3）**，每档 = 系统媒体音量单次变化的 **1/4**；中心 0 = 不偏移，
  向上 +3 / 向下 -3（即 ±3/4 个系统音量步）；
- 小球默认与**专辑封面右缘垂直居中**（和封面播放时最右侧平齐）；专辑封面略微缩小（0.94→0.86 宽）
  给小球留空间；
- 未调整时是低调的小圆点；调整后变为**磨砂玻璃质感圆球**并显示 `+1..+3` / `-1..-3`；
- 上下拨动，34dp 一档（避免一次跳两格、单手可拨），每档触觉反馈，±3 边界停止；
- 播放器居中档基础音量留出 +3 档的上行空间（约 -5% 幅度，听感几乎无差）；`PlaybackState.volumeOffsetSteps` 记录档位。

### 2. 波浪式播放进度条（Material 3 Expressive 风格）

- 进度条 active 轨道改为**波浪形**：播放时按合成的节拍/频谱包络摆动，暂停时 420ms 收平为直线；
- 保留原有点击/拖动 seek、进度语义、滑块拖动放大；不新增权限；
- 说明：真正的 FFT 频谱需要 `Visualizer` + `RECORD_AUDIO` 麦克风权限，会弹权限框；
  这里先用与播放状态同步的程序化频谱包络实现视觉摆动，如需要可再加「真实频谱」开关。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：小球默认居中于封面右缘、+3/-3 边界、玻璃球数字、方向与手指一致；
  进度条播放时波浪摆动、暂停收平、点击/拖动 seek 正常；
- 截图：`docs/screenshots/v036_player_light.png`、`v036_volume_knob.png`。

## v0.35.0（2026-11-11 · tag `v0.35.0`）

**歌词页/播放页排版统一、歌词页精简、连续展开适配歌词页、音量微调棘轮**

### 1. 歌词页

- 歌词（同步行 / 逐字行 / 翻译 / 无时间轴）**左对齐**；
- 去掉当前行的字号放大（原 1.09 倍 / 非当前 0.95 倍）：现在只用**主题色填充 + 透明度**区分当前行，
  避免左对齐时缩放造成横移/抖动；
- 歌词页**隐藏底部进度条、时间、上一首/播放/下一首/模式/队列工具栏**，把空间留给歌词；
- 「歌词来源」「时间偏移」从头部移到**右下角浮动操作组**（10dp 圆角矩形，非胶囊，高度接近播放列表入口）；
  弹层逻辑不变；
- 歌词面板内部不再重复显示曲名/艺术家（移交给播放页顶部）。

### 2. 播放页

- 曲名/艺术家从封面下方移到**页面顶部**（封面页 / 歌词页共用）：
  曲名 `headlineLarge`（30sp）+ 艺术家 `bodyMedium`（14sp），比原封面下方标题更大、与歌词页排版统一；
- 封面页下方不再重复曲名/艺术家，封面区域相应变大。

### 3. 连续展开适配歌词页

- AppNavHost 保存当前页（0 封面 / 1 歌词）：在歌词页下拉收起、再拉起时**恢复歌词页**；
- `PlayerMorphLayer` 支持「目标页没有封面」的歌词页：卡片继续连续长到全屏、标题/艺术家飞到顶部标题区，
  封面留在迷你条位置淡出，避免跳变/空白帧。

### 4. 音量微调棘轮（封面右侧）

- 封面右侧有一块**平时隐形**的纵向热区，上下拨动调整播放器音量；
- **棘轮分挡**：每 18dp 走一格，一格 ≈ 系统音量按一次变化值的 1/5（按 AudioManager 最大档位换算），
  适合「按一下太大、按一下太小」的微调；到 0/1 边界停止；
- 拨动时浮现半透明圆角指示器（5 段刻度 + 百分比），1.4s 后自动淡出；每格有触觉反馈；
- 播放器状态新增 `volume`，ExoPlayer 音量直接控制（与系统音量叠加），不改变系统音量。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器实测：歌词左对齐/当前行只着色不缩放、歌词页底部工具栏隐藏、来源/偏移右下角可用、
  顶部曲名/艺术家放大、歌词页收起再拉起恢复歌词页、音量棘轮上下拨动（100→93 等）与指示器正常；
- 截图：`docs/screenshots/v035_*.png`。

## v0.34.0（2026-11-11 · tag `v0.34.0`）

**迷你播放条 → 播放页：单一表面连续展开（shared-element 式）+ 歌词左对齐**

### 1. 连续展开（替代 v0.33 的两段式拉伸）

- v0.33 是「先拉伸迷你条，再展开播放页卡片」两段式；v0.34 改成**同一视觉表面的连续变形**：
  - `AppNavHost` 让 `NowPlayingScreen` 从展开进度 >0 就开始组合（透明），通过 `onGloballyPositioned`
    上报封面/标题/艺术家在窗口中的位置；
  - 新增 `PlayerMorphLayer`：按进度把**迷你条封面**连续放大/移动到播放页封面位置，
    卡片背景（`surfaceContainerHigh` 圆角）从迷你条尺寸连续长到全屏，标题/艺术家在前 12% 快速淡出
    （迷你标题在封面右侧、播放页标题在封面下方，路径会交叉，避免叠字）；
  - 展开后半段播放页内容淡入、morph 层淡出；两端封面位置对齐，避免跳变；
  - 收起时反向播放；mini player 在 morph 层就绪前保持完全可见，避免空白帧。
- 保留 Haze 迷你条静止态；拖动过程由 morph 表面接管。

### 2. 歌词页左对齐

- 歌词行、翻译行、无时间轴歌词全部改为**左对齐**（原来是居中）；
- 顶部信息/来源/偏移按钮布局不变。

### 验证

- 204 单测全绿；assembleDebug/assembleRelease 成功；
- 模拟器（Light/Dark）慢速拖拽 + 点击展开录屏检查连续展开：无空白帧、封面连续飞行、播放页位置对齐，
  收起/返回正常；歌词页左对齐正常；
- 截图：`docs/screenshots/v034_player_light.png`、`v034_lyrics_light.png`、`v034_morph_mid.png`。

## v0.33.0（2026-11-11 · tag `v0.33.0`）

**播放器/迷你条/根页面统一精简**

### 1. 迷你播放条：自由拉伸（类似椒盐音乐/柠檬音乐的展开手感）

- 上滑时先让迷你条自身连续「被拉长」：封面 46→70dp、内边距/圆角变大、信息区变高，
  并在拉伸阶段浮现 2dp 播放进度线（`StretchProgress` 由 AppNavHost 的展开进度驱动）；
- 拉伸到一定进度后播放页卡片再从底部连续展开（0→0.14 拉伸，0.14→1 卡片展开），
  收起时反向收缩；保留下拉收起与返回键关闭；
- 实现文件：`MiniPlayerBar.stretchProgress` + `AppNavHost` 的 `miniStretch/openProgress` 映射。

### 2. 播放页精简与播放模式合并

- 去掉顶栏：左上角收起箭头、「正在播放」标题、右上角跳转专辑按钮全部移除；
- 去掉左右分页指示条（仍可左右滑 / 点封面切歌词页）；
- 去掉「专辑进度 00:27 / 53:51」文字；
- 进度条使用自绘的 Material 3 Expressive 风格样式：8dp 圆角轨道、渐变高光滑块、
  拖动时滑块 6→9dp 放大、支持点击/拖动定位与无障碍进度语义（无新增依赖）；
- 整体播放控制区上移（底部留白），播放按钮接近原进度条位置；
- **播放模式合并为一个按钮**：随机播放 → 顺序播放（播完停止）→ 列表循环 → 单曲循环，
  底部控制区左一为模式按钮；右侧第五个按钮改为「播放列表」（原顶部队列入口下移）；
- 底部控制：模式 / 上一首 / 播放暂停 / 下一首 / 播放列表；
- 实现：`PlaybackMode` 枚举 + `PlaybackState.playbackMode` 派生 + `cyclePlaybackMode()`（引擎映射
  shuffle/repeat 组合）；`NowPlayingScreen` 重写布局；新增 `PlaybackModeTest` 纯逻辑用例。

### 3. 根页面精简

- 发现页：去掉页头「N 首歌曲 · M 张专辑」统计；
- 音乐库：去掉页头数量统计；歌曲/专辑/艺术家仍按字母排序与右侧索引栏，
  但不再渲染 `# A B C…` 字母分隔头（字母索引下标改为纯条目语义，跳转/高亮仍正常）；
- 设置：去掉页头副标题与「关于」分区（版本/版权/技术栈/底部说明文本）。

### 4. 验证与发版

- 204 单测全绿（新增 PlaybackModeTest 2 例；7 条 UI 守卫保持）；
- assembleDebug/assembleRelease 成功；模拟器 Light/Dark 验证：
  迷你条拉伸、播放页新版式、自定义进度条拖动/点击、模式按钮循环、播放列表 Sheet、
  歌词页滑动、音乐库索引跳转、发现/音乐库/设置页头与「关于」清理均正常；
- 截图：`docs/screenshots/v033_*.png`。

## v0.32.0（2026-11-11 · tag `v0.32.0`）

**容器族扩展：Section 支持卡片/无卡片两种模式 + 通用 Shelf；澄清「导航树 ≠ 内容树」**

- 背景：用户询问当前是否强约束（page 必须严格拓扑树、page 只能 group、group 只能 item），
  并建议多发展几种 group，避免阻碍页面设计。
- 澄清（文档化）：
  - **导航拓扑是严格树**（T1/T2/T3/T4、转场只在 AppNavHost），但**页面内容不是**；
  - `BiliGroup`/`BiliSection` 的内容槽本来就是任意 Composable，`BiliGroupItem` 只是常用行 helper；
  - 真正的瓶颈是容器族太少：`BiliSection` 之前总是把内容包进卡片，网格/横向墙/编辑式列表只能页面手写。
- 实现：
  - `BiliSection` 增加 `container = Card（默认）/ Plain`：Plain 直接把内容放在页面背景上（网格/编辑式列表/横向墙可用），
    标题/操作/留白仍由容器统一；
  - 新增通用 `BiliShelf`：带标题栏的横向滚动容器，内容槽是 `LazyListScope`（专辑卡/榜单卡/歌单卡/自定义卡都可放）；
  - `AlbumShelf` 改为复用 `BiliShelf`（视觉不变，消除重复实现）；
  - 容器族说明写入 DESIGN_SYSTEM §1.1，PAGE_INVENTORY/UI_ARCHITECTURE/AGENTS 同步澄清「页面不是只能 group+item」。
- 约束不变：导航/转场/insets/颜色/动效/三态/无障碍仍是强约束；页面版式仍保持严格 M3、不改字体/页头；
  视觉例外仍需登记并经用户确认。
- 验证：202 单测全绿；assembleDebug/assembleRelease 成功；发现页标准版式无变化（容器 API 变更向后兼容）。

## v0.31.1（2026-11-11 · tag `v0.31.1`）

**回退 v0.31.0 发现页大胆版式，恢复严格 Material 3 实用风格**

- 用户反馈：不要改字体（衬线刊头/标题）、不喜欢胶囊（FilterChip 等 pill 元素），
  已决定走「严谨实用」风格；并询问该版式是否违反 Material 3。
- 结论：v0.31.0 发现页**不属于「违反 M3」**（M3 允许自定义字体与版式组合），但它**偏离 M3 默认样式**，
  且引入了用户不想要的衬线字体/超大 hero/页头替换；按用户要求整体回退：
  - 发现页恢复 v0.30 的 `BiliPageHeader` + 四个 `BiliSection`（最近播放/听歌统计/我的歌单/随机专辑，
    各露前 4 条）+ `BiliAlbumRow`/`BiliGroupItem` 标准 M3 卡片/列表；
  - 移除衬线字体、封面故事 hero、横向封面墙、榜单卡、双列封面网格、页面专属入场；
  - 恢复严格模板：T1 一律 `BiliPageHeader`，T2 一律 `BiliDetailScaffold`，当前无 T1/T2 例外；
- **保留 v0.31.0 的骨架改进**（这些属于「严谨实用」的资产）：
  - `docs/PAGE_INVENTORY.md` 页面登记制（新页面先登记）；
  - L0/L1/L2 约束分层，但 L1 恢复为严格默认壳；
  - 两条新增守卫保留：页面级转场只能在 AppNavHost 定义；页面/组件禁止硬编码颜色；
  - 守卫总数 7 条，202 单测全绿。
- 说明：M3 的 `FilterChip` 本身就是胶囊形；当前应用其它页面（导入模式/统计口径）仍使用 M3 chip。
  如需彻底「去胶囊化」，需要另做一次替换（如改用文字 Tab/分段文字），不属于本次回退范围。
- 模拟器 Light/Dark 验证发现页恢复标准 M3 版式；release 构建成功。

## v0.31.0（2026-11-11 · tag `v0.31.0`）

**页面登记制 + 模板自由度分级 + 发现页「杂志式」大胆版式**

### 1. 页面盘点与登记制

- 新增 [PAGE_INVENTORY.md](PAGE_INVENTORY.md)：盘点全部页面并分类——
  17 个导航目的地（3 个 T1 Tab + 14 条 T2 详情路由，12 个 Screen 文件）+ 1 个 T3 沉浸覆盖层（正在播放）
  + T4 弹层（6 个 ModalBottomSheet 使用点 + 8 个页面的对话框）；
  T2 再细分为「内容详情 / 汇总列表 / 导入恢复 / 编辑 / 系统账号」五类；
- 新规则：**新页面必须先登记到 PAGE_INVENTORY**（类型、路由、入口、默认壳、例外），再写代码。

### 2. 模板审查：放宽过紧的、收紧关键的

**放宽（原先限制太紧）**：
- T1 不再强制 `BiliPageHeader`——允许登记例外后使用自定义刊头/版式（发现页首个例外）；
- 发现页不再强制 `BiliSection`/`BiliAlbumRow`——改为语义守卫（保持非列表版式 + 使用共享封面组件）；
- 允许页面专属 Composable（hero/封面故事等），只禁止复制已有共享组件；
- 允许发现页自定义内容入场与 hero 右侧出血等页面级视觉例外（登记制）。

**收紧（新增约束）**：
- 新增守卫：**页面级转场只能在 `navigation/AppNavHost.kt` 定义**；
- 新增守卫：**页面/组件不得硬编码颜色**（Hex 只允许 theme/ 内）；
- T2 默认 `BiliDetailScaffold` 保持强约束（12 页守卫）；例外需在 PAGE_INVENTORY §5 登记。

### 3. 发现页重新设计（Page-specific 版式）

- 用户要求发现页「大胆一点、不要一直用列表」，并认可此前大胆 UI 尝试的排版，因此：
  - 自定义刊头：`BILIAUDIO` overline + 衬线大标题「发现」+ 音乐库统计；
  - **封面故事 hero**：最近播放第一张专辑的大幅封面（左留白、右侧轻微出血）+ 衬线标题 + 打开专辑；
  - **接着听**：最近播放其余专辑的横向封面墙（去重，不再重复 hero）；
  - **听歌统计**：横向榜单卡（大序号 + 封面 + 数据），保留「专辑时长 / 歌曲次数」切换；
  - **我的歌单**：横向卡片墙；
  - **随机专辑**：双列封面网格（换一批 / 导入保留）；
  - 所有原有回调、加载/空态/错误态、登录提示保持不变。
- 仍在 Material 3 基线上：动态色板、共享 `CoverImage`/`AlbumCard`/`EmptyState`、`BiliMotion` 动效 token；
  未改动导航/转场/insets/播放/数据层。

### 4. 验证

- 202 单测全绿（守卫 5 → 7 条）；assembleDebug/assembleRelease 成功；
- 模拟器 Light/Dark 走查发现页新版式（刊头/hero/封面墙/榜单卡/网格）正常，滚动与点击回调可用；
- 截图见 `docs/screenshots/v031_*.png`。

## v0.30.1（2026-11-11 · tag `v0.30.1`）

**修复：分割点文本导入不支持 3 位分钟数（超过 99 分钟的演唱会专辑）**

- 问题：粘贴 John Mayer 演唱会专辑这类「歌名 + 时间」列表时，最后几首时间写成 `103:48`、
  `112:33`、`118:36`（分钟位 3 位），而 `SplitTextParser` 的时间正则只允许分钟位 1–2 位，
  导致这些行被跳过，22 首只识别出 19 首，用户侧表现为「解析失败」。
- 修复：时间 token 改为「三段式 hh:mm:ss 优先、两段式分钟位 1–3 位」，`103:48` 正确解析为
  1:43:48；同时避免把 `01:02:03` 误拆成 `01:02` + 标题。
- 新增：分曲文本导入弹窗（分曲编辑 / 导入预览）增加「时间格式」选择：
  **自动 / 分:秒 / 时:分:秒**，用于手动消除两段式时间歧义（`1:03` = 1 分 3 秒还是 1 小时 3 分），
  现场专辑 / 超过 99 分钟的列表选「分:秒」即可；切换后实时重新识别。
- 覆盖真实用户文本回归测试：22 首全部识别、`skippedLines` 为空、时间点逐一断言；新增
  「3 位分钟数不与 hh:mm:ss 混淆」「手动指定分:秒 / 时:分:秒」「自动模式两段式按分:秒」等用例（200 单测全绿）。
- 仅数据层解析修复，不改播放/存储/UI 结构。

## v0.30.0（2026-11-11 · tag `v0.30.0`）

**直接重置回 v0.28.0 基线（Material 3 扁平 UI），规避 v0.29.0 视觉重设计的副作用**

- 用户反馈 v0.29.0 的 Editorial + Spatial + Modern Skeuomorphism 重设计过于大胆冒险，Material 3 更稳定；
  因此**不采用在 v0.29.0 上打 revert 补丁的方式**，而是直接把代码基线重置到 v0.28.0（tag `v0.28.0`），
  再在其上做版本号提升与发布，避免 revert 合并带来的任何副作用。
- 该基线（v0.28.0）本身就是「换新 UI 之前」的样子：
  - Material 3 + material-kolor 动态色板、`BiliPageHeader`/`BiliDetailScaffold`/`BiliSection`/`BiliGroup` 页面模板、
    卡片/分组布局、M3 进度条与按钮、Haze 迷你条、原底部导航；
  - v0.29.0 引入的 Editorial 设计系统、自定义进度条/运输控件/氛围背景/黑胶等全部不存在。
- **歌词页面功能保留**：歌词仍是「正在播放」页内左右滑动的第二页（封面页 ↔ 歌词页，底部进度/控制固定），
  在线多来源匹配、逐行/逐字高亮、Apple Music 式平滑滚动、来源切换/时间偏移/本地导入均可用；
- **视频歌词方案继续保持移除**（v0.27.0 起已删除视频缓存与视频播放）；
- 版本号提升为 0.30.0（versionCode 43）以覆盖已安装的 v0.29.0；194 单测全绿；release 构建成功；
  模拟器验证首页/专辑/播放页封面页/歌词页（右滑）正常。
- v0.29.0 尝试保留在 git 历史与 tag `v0.29.0` 中，仅作备查，不再使用。

## v0.28.0（2026-11-11 · tag `v0.28.0`）

**歌词并入播放页：封面页 ↔ 歌词页左右滑动 + Apple Music 式平滑滚动**

- 去掉「看歌词」按钮与独立歌词覆盖层：歌词成为「正在播放」页内左右滑动的第二页（HorizontalPager）：
  - 第 1 页：大封面 + 曲名/艺术家，点封面也可进入歌词页；
  - 第 2 页：歌词（紧凑头部 + 来源/偏移 + 歌词区）；
  - 底部进度条/时间/播放控制固定，不随分页滑动；两页间圆点指示器可点击切换；
  - 返回键在歌词页先滑回封面页（AppNavHost 不再有歌词覆盖层与 isImmersive 逻辑）。
- 歌词滚动手感对齐 Apple Music：
  - 自动滚动改为 **520ms Emphasized 长缓出**（`BiliMotion.LyricsScrollMs`），切行快速重定向不跳变；
  - 当前行 1.09 放大 + primary 色 + Bold，非当前行 0.95 缩放 + 分层透明度（380ms Emphasized 过渡）；
  - 歌词区上下边缘 DstIn 渐变遮罩淡出；统一 22sp 大字号 + 翻译行；
  - 点歌词行跳转、手动滚动暂停 3s 后恢复自动滚动保持原有行为。
- 歌词匹配改进（多 P 曲名场景）：
  - `LyricsText.cleanTitle` 支持「专辑_01_歌名」「专辑 02 歌名」前缀剥离，且保护 `7 Years` / `Love 2 Hate` 类真实歌名；
  - 清洗标题搜不到可信候选时自动补搜原始标题并合并候选（`LyricsViewModel.searchCandidatePool`）；
  - `LyricsMatcher`：标题完全相等时兜底 75 分，避免翻唱/现场版因时长差异被误杀（时长仍参与排序）。
- 单测 192 → **194 全绿**（新增曲名清洗用例）；release（R8）构建成功；
- 模拟器（biliaudio_api36）全流程验证并截图：`docs/screenshots/v028_*.png`；
  验证方式：1080x1920 竖屏左右滑动、自动匹配、当前行高亮、录屏逐帧确认平滑滚动、点行跳转、返回链路。

## v0.27.0（2026-11-10 · tag `v0.27.0`）

**移除「看歌词视频」+ 音频缓存按分 P + 在线歌词（SPICaMusic 方案）**

按用户要求做三项改造：

1. **摈弃「看歌词视频」功能（-2388 行）**
   - 删除 `AlbumVideoPlayer` / `VideoContracts` / `VideoSync` / `VideoScreen` / `VideoScreenViewModel`
     及全部引用（AppContainer 注入、AppNavHost 覆盖层、播放页入口按钮、视频选流、`ResolvedStreams.videoUrl/videoHeight`、
     `Dash.video` 解析、视频缓存、视频动效 token、视频错误文案、相关测试）；
   - 保留 B 站视频**元数据/搜索导入**（`videoInfo`/`searchVideos`/`previewVideo`）——那是导入功能，不属于视频播放；
   - 旧版本遗留的 `<bvid>_<cid>_video.*` 视频缓存文件在打开缓存管理/删除/清空时自动清理。
2. **缓存只剩歌曲，并修复多 P 只缓存首 P 的问题**
   - 旧实现只缓存 `album.cid`（多 P 专辑=首 P），其他分 P 离线仍要联网；现已改为按
     `{Track.sourceCid ?: album.cid}` 去重逐 P 缓存，整张专辑离线可用；
   - 专辑详情缓存状态显示「已缓存 x/y 分P」，支持补缓存；缓存管理按专辑聚合（分 P 数/总大小/档位）；
   - 新增纯逻辑 `AudioCacheLogic` + 11 个单测（key/分 P 去重/聚合/删除匹配/详情汇总）；
   - 播放引擎多 P 曲目 `bvid+cid` 缓存命中已确认无需改动。
3. **在线歌词（使用 SPICaMusic 的歌词方案）**
   - 在线多来源歌词 API（参考项目同款接口，按曲名搜索；专辑艺术家是 UP 主，不传给接口）+ 候选按标题/时长自动匹配；
   - 解析器移植：LRC（含增强型逐字/翻译合并/错位降级）、YRC、AMLL/TTML，另有纯文本兜底；
   - Room v6 新增 `lyrics` 表（按 `Track.uid` 存原文/来源/偏移/手动/关闭标记，无外键，不进归档/备份）；
   - 全屏歌词页（播放页上方覆盖层，500ms Emphasized 右进右出）：当前行高亮居中、逐行/逐字上色、
     自动滚动（手动滚动暂停 3s）、点击行跳转、来源面板（在线候选/重新搜索/本地导入 LRC·YRC·TTML·TXT/关闭/恢复）、
     时间偏移面板（±0.1s/±0.5s/重置）；
   - 歌词接口是 HTTP：Manifest 保持 `usesCleartextTraffic=false`，仅通过 `network_security_config` 放行该域名；
   - 新增文档 [LYRICS.md](LYRICS.md)。
- 单测 132 → **192 全绿**（新增 56 歌词 + 11 缓存逻辑 − 7 视频用例）；
- release（R8）真机验证：Room v5→v6 迁移数据完好、在线歌词搜索/解析、歌词页全流程正常；
  截屏 `docs/screenshots/v027_*.png`；
- 说明：在线源目前为 LRC 行级时间轴，逐字 KaraOK 需本地导入 YRC/TTML 后再复验。

## v0.26.1（2026-11-08 · tag `v0.26.1`）

**全局底部安全区：迷你条 / 键盘不再遮挡页面最后内容**

- AppNavHost 内容区增加全局底部 inset：
  - 迷你条实际可见时，所有页面内容整体抬到毛玻璃上方；
  - 键盘弹出时改用 IME inset，并撤销迷你条 inset，避免叠加；
- 移除上一版仅作用于 Snackbar 的局部避让，改由统一内容区处理；
- 多 P 标题编辑页增加额外底部余量；输入框聚焦时随键盘上移；
- 覆盖 Home / Library / Settings 三个 Tab 与专辑、歌单、统计、最近播放等页面；
- 单测 132 全绿。

## v0.26.0（2026-11-08 · tag `v0.26.0`）

**导入→专辑卡顿修复 + Snackbar 避让迷你条 + 多 P 曲名编辑**

- 导入成功「查看专辑」从 `popBackStack() + navigate()` 改为单次 `navigate + popUpTo`，避免一次点击触发两次导航转场；
- 专辑详情缓存文件检查从主线程移到 `Dispatchers.IO`，先显示专辑内容再异步补缓存状态；
- 专辑详情播放状态按 `(trackId,isPlaying,isThisAlbumPlaying)` map + `distinctUntilChanged`，避免播放进度触发整页重组；
- 页面内 `SnackbarHost` 增加迷你播放条底部避让（`LocalMiniPlayerSnackbarInset`），不再被 Haze 迷你条遮住而发黑；
- 多 P 专辑新增「编辑分 P 标题」T2 页面：
  - 逐 P 编辑曲目名，留空回退 P 序号；
  - 只替换标题，保留 `sourceCid/sourcePage` 和时间轴；
  - 保存后返回专辑详情，与单视频「编辑分割点」按钮对应；
- UI 架构守卫补充新编辑页；单测 132 全绿。

## v0.25.0（2026-11-08 · tag `v0.25.0`）

**多 P（分 P）BV 专辑导入 + 无缝播放**

- BV 导入支持多 P 视频：
  - 预览显示「整段视频 / 按分 P 自动分曲」，多 P 默认按分 P；
  - 每个分 P 自动成为一首曲目，标题取分 P 标题；
  - 专辑时长 = 各分 P 时长之和，曲目标题/序号/时长完整保留；
- 数据层 Room v5：
  - `tracks` 新增 `sourceCid/sourcePage/sourceOffsetMs`；旧数据默认沿用专辑单流；
  - 归档 v3 的 `ArchiveSegment` 增加可选分 P 字段，可随归档导出/恢复；
- 播放层：
  - 按曲目解析各自分 P 音频流；所有分 P 在开始播放前一次性预解析并全部入 ExoPlayer 队列；
  - 多 P 曲目为完整分 P 流，不使用 ClippingMediaSource，减少切歌缝隙；
  - ExoPlayer 不暂停在单个 MediaItem 末尾，自动预加载下一分 P；
  - 出错重试会重新解析当前专辑的全部分 P 流；
- UI：多 P 专辑详情显示「N 个分 P」，隐藏不适用的「编辑分割点」；
- 实测 BV1sp4y1B7bH（13 P）导入成功；首曲播放到末尾自动进入下一曲，专辑进度连续（05:44 → 05:53），无手动切歌；
- 单测 131→132 全绿。
- 当前限制：多 P 专辑的「歌词视频 / 音频缓存」仍按第一 P 处理（后续可扩展为按曲目 P 缓存/播放）。

## v0.24.0（2026-11-08 · tag `v0.24.0`）

**设计系统归纳：页面/组件目录 + 共享区块模板 + 架构守卫测试**

- 新增 `BiliSection`：统一「页面左右留白 + 区块标题/操作 + 分组卡片」：
  - 发现页四个区块迁移，页面不再自己加 `padding(horizontal=...)`；
- 新增 `BiliGroupHeader`（原 SettingsHeaderRow 上提）：设置/用户数据/统计卡片统一首行；
- 新增 `BiliAlbumRow`：发现/最近播放统一专辑行；
- `BiliLayout` token：页面留白、组内间距、图标/封面尺寸、迷你条底部留白集中；
- 设置/歌单/统计/缓存/最近播放页的页面 padding 迁移到 token；
- 新增 `docs/DESIGN_SYSTEM.md`：完整页面类型、组件目录、token、选择流程、豁免范围；
- 新增 `UiArchitectureConsistencyTest`（5 个源码级守卫）：详情页模板、空点击、发现区块、设置首行、迷你条底部 token；
- 单测 126→131 全绿；模拟器验证发现页/设置页/最近播放/统计。
- 说明：导入/登录/专辑 Hero/播放页等“领域专用视觉”明确列为豁免，不再假装所有内容都能套同一个卡片。

## v0.23.1（2026-11-08 · tag `v0.23.1`）

**发现页区块顺序/边距修正 + 听歌统计预览口径可切换**

- 发现页四个区块加左右 `Spacing.lg` 边距，与设置页卡片对齐（之前贴边）；
- 区块顺序调整为：最近播放 → 听歌统计 → 我的歌单 → 随机专辑；
- 听歌统计预览支持切换「专辑时长」/「歌曲次数」：
  - 专辑模式显示 Top4 专辑累计收听时长；
  - 歌曲模式显示 Top4 歌曲播放次数；
  - 选择持久化到 `AppSettings.homeStatsMode`，重启仍保留；
- 发现页卡片仍只露前 4 条，详情从右上角「查看全部」进入；
- 单测 126 全绿；模拟器验证间距/顺序/切换与持久化。

## v0.23.0（2026-11-08 · tag `v0.23.0`）

**发现页四区块化 + 随机专辑 + 最近播放详情页 + 设置卡片一致性**

- 发现页移除搜索栏（搜索统一在音乐库）；
- 「我的专辑」改为「随机专辑」：展示 4 张，右上角「换一批」重新随机；保留导入入口；
- 四个区块统一为最近播放式卡片，只露前 4 条：
  - 随机专辑（换一批/导入，专辑行点开详情）
  - 我的歌单（查看全部 → 歌单列表）
  - 听歌统计（查看全部 → 统计页，展示 Top4 专辑时长）
  - 最近播放（查看全部 → 新的最近播放页，详情展示 10 张）
- 新增 `RecentAlbumsScreen`；最近播放详情页也展示迷你播放条；
- 设置页统一卡片首行 `SettingsHeaderRow`（图标 22dp + bodyLarge 标题 + bodySmall 副标题）：
  - 音质、深色模式、整库备份、用户数据、维测日志、关于全部补齐图标/首行结构；
  - 账号头像作为身份例外；其余设置卡片高度/字号/间距统一；
- 单测 126 全绿；模拟器验证四区块、换一批/导入、最近播放详情、设置卡片样式。

## v0.22.1（2026-11-08 · tag `v0.22.1`）

**一致性审计：同类 group/item 行为统一**

- `BiliGroup` 支持整卡点击；`BiliGroupItem` 统一水平内边距（12dp）；
- 设置页「缓存管理」「诊断日志」入口、缓存管理专辑头、歌单列表、发现快捷卡统一使用 `BiliGroup`/`BiliGroupItem`，
  不再手写可点击 Row/卡片；
- 统计页歌曲行从「无反馈 onClick={}」改为真正播放所属专辑，并显示当前播放高亮；
  统计页专辑卡可点击打开专辑详情；
- 歌单详情歌曲行显示当前播放高亮；
- 歌单详情 / 统计页加入迷你播放条（页面底 padding 同步），点歌后有明确反馈；
- 统计专辑标题字号统一为 `bodyLarge`，与 group item 一致；
- UI_ARCHITECTURE 增加“同类 group/item 行为规则”；AGENTS/CHANGELOG/DECISIONS(D48)/PROJECT_STATUS 同步；
- 单测 126 全绿；模拟器复测歌单/统计/缓存/设置页面分组样式与点击行为。

## v0.22.0（2026-11-08 · tag `v0.22.0`）

**用户数据（歌单+统计）独立持久化备份 + 分组/条目 UI 模板统一**

- 歌单/统计仍持久化在 Room v4；新增**独立于音乐库归档**的用户数据备份：
  - 设置 → 用户数据 →「歌单与听歌统计备份」；
  - 导出 JSON 只含歌单/统计，不含专辑/分曲/封面/缓存；
  - 用 `(source,bvid,page) + startMs` 定位歌曲，换机恢复后能重新关联；
  - 歌单按名称合并，统计按 max 合并，避免重复导入翻倍；
- 新增通用分组模板 `BiliGroup` / `BiliGroupItem` / `BiliGroupSectionTitle`：
  - 设置卡片、缓存管理、歌单列表、统计卡片、发现页快捷卡全部迁移；
  - `SettingsCard` 委托 `BiliGroup`，组容器背景/圆角/内边距/字体/点击态只维护一份；
- docs 增加 Group/Item 约定；PLAYLISTS_STATS/AGENTS/PROJECT_STATUS/CHANGELOG/DECISIONS(D47) 同步；
- 单测保持 126 全绿；模拟器验证用户数据导出→删除歌单→导入恢复、歌单/统计入口与分组样式。

## v0.21.0（2026-11-08 · tag `v0.21.0`）

**自建歌单 + 听歌统计（发现页入口）**

- 信息架构调整：音乐库保持纯搜索；歌单/统计等“听歌相关”入口统一放发现页；
  缓存管理继续留在设置；
- 发现页新增「我的歌单」「听歌统计」快捷卡；
- 歌单：
  - 新建/重命名/删除歌单；添加歌曲（底部 Sheet 搜索+多选）、单曲移除、播放全部/点播；
  - Room v4：playlists + playlist_entries，使用稳定 trackUid 关联，唯一防重复；
- 听歌统计：
  - track_stats 按 trackUid 记录播放次数 + 实际收听时长；
  - 播放中每 5 秒批量落库，暂停/切歌 flush；
  - 发现 → 听歌统计：专辑时长榜 + 歌曲次数榜 + 累计汇总；
- 单测保持 126 全绿；模拟器验证歌单创建/添加/播放、统计唱片时长与次数、数据库 v3→v4 迁移。

## v0.20.0（2026-11-08 · tag `v0.20.0`）

**缓存管理页（设置 → 存储 → 缓存管理）**

- 入口：设置 → 存储 → 「缓存管理」；
- 页面展示：
  - 已缓存专辑数、总占用空间；
  - 每张专辑一行：封面/标题/艺术家、音频档位+大小、歌词视频清晰度+大小、合计与更新时间；
  - 单条删除（二次确认）、清空全部（二次确认）；
  - 空状态引导去专辑详情缓存；
- 列表从 `files/audio_cache` 元数据扫描，关联本地专辑表；专辑已删但缓存遗留时显示“已删除的专辑”并允许清理；
- 新增 `AudioCacheRepository.listCached()/removeCached()` 与 `CacheManagementViewModel/Screen`；
- OFFLINE_CACHE/TODO/AGENTS/CHANGELOG/DECISIONS(D45)/PROJECT_STATUS 同步；
- 单测 126 全绿；模拟器验证缓存列表、单条删除确认、总大小显示。

## v0.19.0（2026-11-08 · tag `v0.19.0`）

**修复“缓存了视频但音频不能离线”：视频轨不含音频 + 缓存视频自动补音频**

- 根因：B 站 DASH 视频轨是 video-only，视频文件本身没有音频，缓存视频不能当音频缓存用；
- 「缓存歌词视频」现在会自动确保**音频也已缓存**，菜单文案改为「缓存歌词视频（含音频）」；
- 兼容 v0.18 只缓存视频的旧状态：菜单出现「补缓存音频（视频已缓存）」，点一下补齐音频，无需重新下载视频；
- 播放页封面放大：可用宽度 82%→96%，左右边距 24dp→16dp，接近参考播放器的封面比例；
- 全局按压反馈：所有**可点击**组件统一自绘水波纹 + 按压底色（禁用组件不触发）；
- TODO：触摸反馈、封面放大完成；进度栏重构仍保留；
- 单测 126 全绿；模拟器验证补音频、离线音频/视频、封面尺寸。

## v0.18.0（2026-11-08 · tag `v0.18.0`）

**歌词视频缓存 + TODO.md 若干体验修复**

- 歌词视频缓存：专辑更多菜单新增「缓存歌词视频」；确认后下载整段视频到私有目录
  （清晰度跟随解析结果，可能 480P/1080P），视频页优先读本地文件，断网可看歌词；
  音频/视频缓存独立删除，删除专辑一起清理；
- TODO「查看歌词视频页面最上面有白边」：视频覆盖层不再叠加 Scaffold innerPadding，视频页自己处理 systemBars；
- TODO「点击全屏自动横屏，取消恢复竖屏」：全屏时 `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`，
  退出恢复 `UNSPECIFIED`；Manifest 增加 configChanges，旋转不重建 Activity；
- TODO「导入页跳转 B 站」：BV 预览卡新增「在 B 站打开（看分段/时间点）」；
- TODO「列表正在播放动效不明显」：TrackRow 用三柱均衡器替换静态图标，暂停仍有静态柱高亮；
- TODO「暂停时封面略微缩小」：播放页封面播放时 100%、暂停 92%（Emphasized 曲线）；
- OFFLINE_CACHE 文档升级为音/视频双缓存说明；
- 单测保持 126 全绿；模拟器验证视频缓存后断网播放、全屏自动横屏/退出竖屏。

## v0.17.0（2026-11-08 · tag `v0.17.0`）

**专辑音频离线缓存（第一版）**

- 专辑详情 → 更多菜单新增「缓存整张专辑音频」：
  - 缓存整张专辑对应的完整 DASH 音频一次（分曲共享同一文件，不重复占空间）；
  - 下载完成可「删除音频缓存」，菜单显示当前缓存音质；
  - 删除专辑自动删除缓存。
- 播放引擎优先读取本地缓存：有缓存时离线也能播放，不再消耗音频流量；
  数据源改为 `DefaultDataSource`，同时支持在线 `http(s)` 与缓存 `file://`。
- 下载完整性校验（Content-Length/非空），失败清理临时文件；
- 缓存只存在应用私有目录，**不进入归档/换机备份**；
- 新增 [docs/OFFLINE_CACHE.md](OFFLINE_CACHE.md)：可行性、边界、实现位置、后续规划；
- 单测保持 126 全绿；真机/模拟器验证下载后断网可播放。

## v0.16.0（2026-11-08 · tag `v0.16.0`）

**迷你播放条加“上一首”；歌词视频改为播放页上方覆盖层**

- 迷你播放条：在播放/下一首之间加入「上一首」按钮，接 `PlaybackController.previous()`。
- 歌词视频不再作为独立 NavHost 目的地：
  - 点「看歌词视频」时播放页保持完全展开作为背景，视频层从右侧盖上来；
  - 退出视频时视频层向右滑出，直接露出播放页；不会再闪回专辑/父页面，也不会看到迷你条从下面滑上来；
  - 视频层使用独立 `ViewModelStore`，关闭时 clear，第二路视频播放器及时释放；
  - 关闭视频后播放页保持原状态（进度、滚动、播放列表等不重建）。
- 转场与页面 push/pop 共用 500ms 对称曲线；视频全屏返回逻辑不变。
- 单测保持 126 全绿。

## v0.15.0（2026-11-08 · tag `v0.15.0`）

**修复音乐库→专辑旧页不退出 + 进出完全对称 + 底部导航平滑出现**

- 音乐库/设置两个 Tab 的 `enter/exit/popEnter` 之前还残留写死的 `None`，只有发现生效；
  现在三个 Tab 都按转场目标动态判断：Tab↔Tab 瞬时，Tab→详情 Tab 整页向左退出，详情→Tab 从左侧回位。
- 页面进出完全对称：进入/退出使用**同一时长 500ms、同一 Emphasized 曲线**，只有方向相反
  （之前进入 Decelerate、退出 Accelerate，用户会感觉两侧速度不一致）。
- 底部导航出现/消失加入高度扩展 + 淡入淡出（出现 300ms / 消失 250ms，Emphasized 曲线），
  不再“啪”一下出现；Scaffold 高度与迷你条避让随动画同步过渡，迷你条不会跳。
- 新增 `BiliMotion.BottomBarEnterMs/ExitMs`。
- 单测保持 126 全绿。

## v0.14.0（2026-11-08 · tag `v0.14.0`）

**全量动效节奏统一：更慢、全部带速度曲线，导航动画不再跟手速联动**

- 层级页面 push/pop：400ms → **500ms**（EmphasizedDecelerate 入场 / EmphasizedAccelerate 退场）；
  完整宽度滑动，固定时长，与返回手势快慢无关；
- Tab 列表入场：基础 250→**320ms**，每项 +45→**+50ms**，封顶 550→**650ms**，交错 35→**45ms**；
  固定页头/搜索/登录卡仍保持静态；
- 迷你播放条显示 280ms / 隐藏 220ms，显式 Emphasized 曲线；底部避让 spring 放慢（stiffness 400）；
- 播放页松手 spring stiffness 380→**320**，更柔和；
- 歌词视频控制层 260/200ms、封面占位 300/250ms，全部显式 Emphasized 曲线；
- 新增 [docs/MOTION.md](MOTION.md)：动效时长/曲线总表、跟手例外、返回速度说明、调参入口；
- 单测保持 126 全绿。

## v0.13.1（2026-11-08 · tag `v0.13.1`）

**返回动画修复：关闭系统预测式返回，手势提交后才播放正常 pop**

- 关闭 `android:enableOnBackInvokedCallback`（predictive back）：系统不再对返回手势做预测式预演，
  避免“页面反向扫动/封面扫到左边/很快浮现”的预测动画冲突；
- 手势/返回键现在只提交普通 back，由 NavHost 统一播放 pop：详情整页向右退出、上一页从左侧回位；
- 专辑页更多菜单去掉「更换封面」（封面大图里已有该入口）；
- 单测保持 126 全绿。

## v0.13.0（2026-11-08 · tag `v0.13.0`）

**页面转场拓扑修正 + 深色状态栏 + 歌词视频 1080P + 封面大图模式**

- 转场拓扑：修复「从 Tab 进入详情页时旧页不动」的根因——Tab 路由固定 `ExitTransition.None`，
  导致设置→诊断、发现→专辑只有新页从右进入、旧页没有向左退出。
  现在 Tab 路由按目标动态决定：
  - Tab ↔ 详情：Tab 整页向左退出 / 详情向右进入；返回时高度对称（详情向右退出、Tab 从左回位）；
  - Tab ↔ Tab：仍然瞬时（平级，不做方向动画）。
- 层级页面默认 push/pop 改为完整宽度滑动（旧页整页向左，返回整页向右），不再只有 1/4 视差。
- 深色模式系统栏：`AppTheme` 现在按 App 自己的深色设置调用 `WindowCompat` 设置
  `isAppearanceLightStatusBars/NavigationBars`，深色主题下状态栏时钟/图标变浅色（不再黑字黑底）。
- 歌词视频清晰度：`StreamSelector` 视频上限从 720P 提升到 1080P（4K/HDR 仍不选）；
  音频轨仍由独立 `selectAudio` 选择（192K/132K/64K），与视频分辨率无关。
- 专辑封面：
  - 去掉封面上的「换封面」悬浮按钮；
  - 点击封面进入全屏大图欣赏（保存封面 / 换封面）；
  - 「更换封面」移入右上角更多菜单；
  - 保存封面走系统文件选择器（无存储权限问题）。
- 单测 126 全绿。

## v0.12.1（2026-11-08 · tag `v0.12.1`）

**Tab 入场动画再统一：固定页头不动，只有列表/内容入场**

- 发现：`BiliPageHeader`/搜索/登录卡改为静态；最近播放、我的专辑标题、专辑网格逐项入场；
- 设置：`BiliPageHeader` 保持静态；只有 `SettingsPadded` 包裹的卡片/分区逐项入场；
- 音乐库：保持页头/搜索/Tab 静态，内容区入场；
- 音乐库内部 Tab 切换仍用 replayKey 重播内容入场；
- 单测保持 126 全绿。

## v0.12.0（2026-11-08 · tag `v0.12.0`）

**UI 结构整理：页面分类 + 层级页模板，减少页面间实现漂移**

- 新增 `ui/template/BiliPageTemplates.kt`：
  - `BiliTopBar`：统一的返回 + 标题 + actions 顶栏（titleLarge/顶栏背景/insets 约定）；
  - `BiliDetailScaffold`：层级页面统一 Scaffold（surface 容器、Snackbar、顶栏、innerPadding）；
- 所有 T2 层级页面迁移到模板：
  - 专辑详情（顶栏 actions 保留）、编辑分割点、艺术家详情、导入、诊断日志、扫码登录；
  - 删除各页面手写的 Row 顶栏和各自不一致的标题样式（headlineMedium/titleLarge 混用）；
- Tab 页仍统一 `BiliPageHeader`，不自己套 Scaffold；播放/歌词/弹层保持 T3/T4 例外；
- 新增 [docs/UI_ARCHITECTURE.md](UI_ARCHITECTURE.md)：页面四分类、模板 API、状态/UiState 约定、
  共享组件、导航/返回/动效规则、新页 checklist、迁移状态表；
- AGENTS 的 UI 规范更新为“T1/T2/T3/T4 + 必须用模板/页头”，避免后续页再各写各的。
- 单测保持 126 全绿。

## v0.11.0（2026-11-08 · tag `v0.11.0`）

**预测式返回不预演、一级 Tab 内容入场统一、Tab 平级返回 + 连续两次返回退出**

- 预测式返回（手势预输入）：`predictivePopEnter/ExitTransition` 改为 `None`——手势滑动过程中页面不再先退一半，
  取消手势也不会有残留视觉；只有真正完成返回后才播放普通 pop 转场（整页右滑）。
- 一级 Tab 内容入场统一：修复 `Modifier.entrance` 在 `play=false→true` 时从 1→1 不播放的问题；
  发现/音乐库/设置都使用默认 `play=true` 的入场动画；音乐库内部 Tab 切换继续用 `replayKey` 重播。
- 一级 Tab 改为行为上的平级：在音乐库/设置按返回不再“假装回发现”，而是进入退出流程；
  返回 Toast 提示「再返回一次退出应用」，2 秒内连续第二次才真正退出（键盘弹出时不拦截）。
- 播放页内的播放列表 ModalBottomSheet 优先响应返回（先关弹层，再收播放页）。
- 单测保持 126 全绿。

## v0.10.0（2026-11-08 · tag `v0.10.0`）

**归档/配置 v3：分域 bundle（manifest + library + settings + covers）；维测默认关闭；控制中心自定义封面**

- 归档按域拆分，不再把整库塞进一个 JSON：
  - 整库 = 目录 bundle：`manifest.json` + `library.json` + `settings.json`(可选) + `covers/<sha256>.<ext>`；
  - library 只放专辑/分曲，封面只写 hash 引用；
  - settings 独立文件，默认不覆盖本地，仅覆盖全库恢复时应用；
  - playlists 域 schema 预留，当前导入会提示忽略；
  - 单专辑/分割点仍支持单 JSON 分享（album 可内嵌封面）。
- 数据层：`ArchiveBundleCodec`（manifest/hash/域校验）、`LibraryArchiveCodec` v3（library/album/segments）、
  仓库导出/导入/自动备份/预览全部切到 bundle；单 JSON library 导入明确拒绝。
- UI：设置页“备份与恢复”改为整库 bundle（导出到文件夹 / 从文件夹恢复）+ 导入分享文件入口；
  移除整库单文件导出；自动备份路径改为目录 bundle。
- 维测日志默认关闭：`AppSettings.diagnosticLogsEnabled=false`，SharedPreferences 默认 false；仍可手动开启。
- 控制中心/锁屏封面：播放引擎与歌词视频播放器优先读取 `coverLocalPath` 自定义封面字节作为
  MediaMetadata artworkData，换封面后媒体控制中心随之更新；无自定义封面仍回退 B 站封面。
- 单测 126 全绿（codec/bundle/repository 测试按 v3 重写）。

## v0.9.1（2026-11-08 · tag `v0.9.1`）

**归档单文件大小上限修正（数据 schema 不变）**

- 复核发现：单文件归档上限 5MB，而自定义封面允许 2MB 原图（base64 约 2.7MB），
  多张封面的整库备份会“导出成功但导入被拒绝”；
- 单文件上限改为 **64MB**；大量自定义封面/大库建议使用目录归档（每文件独立）；
- 数据模型/归档字段不变（v2 schema 仍是最终版）。

## v0.9.0（2026-11-08 · tag `v0.9.0`）

**归档数据层 v2：稳定身份 / kind / 新版本策略（不兼容 v1）**

- DB v3：`albums` 增加 `source`，唯一键改为 `(source,bvid,page)`；`tracks` 增加 `uid`（UUID）唯一索引，
  已有数据在 `MIGRATION_2_3` 中保留并回填；
- 归档 v2（`LIBRARY_ARCHIVE_VERSION=2`）：
  - 顶层 `kind`（library/album/segments/index）+ `minReaderVersion` + `features`，旧 v1 明确拒绝；
  - 稳定 `albumKey=source:bvid#page`、分曲 `id`（UUID）、显式 `endMs`；
  - `segments` 空语义：省略/null = 更新时保留；`[]` = 清空回未分割；数组 = 替换；
  - 封面对象 `{mime,sha256,byteLength,dataBase64}`，导入校验 MIME/≤2MB/SHA-256；
  - 新增 `pageCount/updatedAt/source/cidHint`，设置对象独立 version 并包含诊断日志开关；
  - 目录归档根索引 `kind=index` 禁止当单文件导入；合并后做全局校验（重复 albumKey 等）；
- 兼容性：v1 归档不再读取；旧「快捷导入」文本/CSV 仍支持并归一化成 v2；
- 测试：归档 codec/repository 按 v2 重写（v2 往返、kind 门禁、cover hash、空语义、目录往返、REPLACE 备份等），
  单测 126 个全绿。

## v0.8.4（2026-11-08 · tag `v0.8.4`）

**修复 v0.8.3 闪退 / 列表入场不统一 / 系统返回的缩小淡出**

- **闪退根因修复**：进入非一级页面时，迷你条底部 offset 的 spring 动画在过冲时会给出负 padding，
  Android 直接抛 `IllegalArgumentException: Padding must be non-negative`（真机堆栈已确认）。
  修复：`animateDpAsState` 改为无过冲 spring（dampingRatio=1）+ `coerceAtLeast(0.dp)` 兜底；
- **列表入场不统一**：`Modifier.entrance` 在 `play=false` 时初始进度是 1，之后 `play=true` 从 1→1 无动画；
  发现/音乐库因此没有入场效果，设置页（默认 play=true）正常。修复为始终从 0 开始，发现/音乐库/设置
  以及音乐库内部 Tab 现在都会播放「淡入 + 上浮」入场；
- **“缩小退出”根因修复**：navigation-compose 2.10.2 的默认 **预测式返回（predictive pop）** 是
  `scaleOut(0.7f)`！系统返回手势/返回键会触发它，导致音乐库→艺术家、专辑等页面退出时缩小淡出。
  已在 NavHost 全局覆盖 `predictivePopEnterTransition` / `predictivePopExitTransition` 为与普通返回一致的
  整页右滑，所有页面统一；代码里不再有页面级 scale/fade 转场（仅视频控件等局部显隐保留 fade）。
- 单测保持 152 全绿。

## v0.8.3（2026-11-08 · tag `v0.8.3`）

**一级 Tab 内容入场动画 + 迷你条底部位置平滑过渡 + 分割时间确认支持 1 小时以上**

- 参考 SPICaMusic_Android 的 `Modifier.entrance`（35ms 交错、28dp 上浮、250–550ms）：
  - 发现/音乐库/设置页面内容出现时统一做「淡入 + 24dp 上浮」入场，Tab 瞬时切换不再显得生硬；
  - 音乐库内部 Tab（歌曲/专辑/艺术家）切换时通过 replayKey 重播内容入场；
  - 动画只写 graphicsLayer，不触发重组，对列表滚动性能无影响。
- 迷你播放条：进入非一级页面（底部三个 Tab 消失）时，迷你条底部 offset 用 spring 平滑过渡到系统手势区，
  不再瞬间掉到屏幕底部。
- 分割时间确认：`TimeUtils.parseTimeToMs` 支持 `h:mm:ss`，`SplitTextParser` 的时间 token 也支持
  `(?:\d{1,2}:)?\d{1,2}:\d{1,2}`；新增单测覆盖 `01:22:23` = 4,943,000ms（1 小时以上可直接用）。
- 单测 152 全绿（新增 01:22:23 断言）。

## v0.8.2（2026-11-08 · tag `v0.8.2`）

**导航动画统一：一级 Tab 不做滑动，层级页面统一 push/pop（参考 SPICaMusic_Android）**

- 参考项目结构：它的三个一级页（发现/音乐/资料库）是 **同一个 HomeScreen 里的 `when(currentPage)` 切换**，
  根本没有转场动画；所有真正的页面前进/返回统一走一套 `iosStyle` push/pop。
- 本项目对齐：
  - **一级 Tab（发现/音乐库/设置）取消左右滑动/缩放**，改为瞬时切换（仅底部导航指示器有动画），
    解决“三个页面平级却方向/速度不一致”的观感；
  - 层级页面统一一套 push/pop：
    - push：新页从右侧整页滑入，旧页向左 **1/4 视差**（不再整页推挤、不再淡入/缩放）；
    - pop：当前页向右整页滑出，上一页从左侧 1/4 回位；
    - 全程无 alpha、无 scale；Tab 不参与转场，所以底层不会“往右撤”或“缩小消失”。
- 修复：从发现/音乐库打开专辑时，底层页面此前因 Tab 的 exitTransition 被误判方向而向右撤；
  返回音乐库时也因 Tab 参与转场出现缩小消失——现在底层页面保持静止，详情页从上方滑入/滑出。
- 单测保持 152 全绿。

## v0.8.1（2026-11-08 · tag `v0.8.1`）

**修复左右转场重影/缩小淡出、迷你条黑边与模糊深度、播放页下滑关闭**

- 左右转场重影根因：各页面根节点背景是透明的，滑动过程中旧页面内容会从新页面下面透出来，
  看起来像两页叠加/淡入淡出。修复：
  - 每个 NavHost 目的地都包一层不透明 `Page` Surface；
  - 转场改为**完整宽度同步推挤**：进入从右侧整页滑入、旧页整页向左滑出（不再只移动 1/3 视差），
    两页像两张实体卡片一起挤压切换；返回方向完全反向，无 alpha 淡入淡出；
  - Tab 也按序号方向整页推挤；专辑等详情页返回同理（不再缩小/淡出）。
- 迷你播放条：
  - blur radius 22dp → 36dp，底色/色调透明度降低，毛玻璃更深；
  - 移除底部 2dp 进度线（用户反馈的“黑边”来源），边框透明度降低；
  - 不支持 RenderEffect 的设备回退更高不透明度，保证可读。
- 播放页下滑关闭：NowPlaying 顶部栏 + 顶部 48dp 区域都可以向下拖动收起；
  速度/进度判定：向下快滑关闭、向上快滑展开，否则过半判定；返回键同样收起。
- 单测保持 152 全绿。

## v0.8.0（2026-11-08 · tag `v0.8.0`）

**连续展开的播放页 + 全部导航改为左右滑动（去掉淡入淡出）**

- **迷你条 → 播放页改为连续跟手展开**（参考 SPICaMusic_Android 的 HomePlayerScaffold 思路，简化实现）：
  - 播放页不再是导航目的地，而是覆盖在内容层上的卡片；`playerProgress 0→1` 由迷你条上的垂直拖拽距离连续驱动，
    卡片随手指上升、横向留白/顶部圆角随进度收缩，松手用弹簧收敛（>18% 或向上快滑展开，否则收回）；
  - 展开时迷你条淡出、底部导航隐藏；返回键/播放页返回箭头收起（卡片向下滑出）；
  - 从播放页进入歌词视频时卡片让位，视频返回后自动恢复播放页；
  - 迷你条不再有“收起细条”状态（上下关系统一为「播放页卡片 ↔ 迷你条」）。
- **全 App 导航动画改为纯左右滑动**（用户要求「从哪来、回哪去」，不要淡入淡出）：
  - 所有层级页面：进入从右侧滑入、返回向右滑出；退出时旧页向左 1/3 视差，不再使用任何 alpha 淡入淡出；
  - 三个 Tab 按 Tab 顺序决定方向（发现→音乐库→设置 前进 = 从右进入，反向 = 从左进入）；
  - 播放页展开/收起为上下，符合“迷你条退出是上下关系”。
- 删除 v0.6.x 的 Fade through / Shared axis 混合转场实现；动效 token 仍统一在 BiliMotion（400ms/Emphasized）。
- 单测保持 152 全绿。

## v0.7.0（2026-11-08 · tag `v0.7.0`）

**动效节奏润色 + 迷你播放条毛玻璃/跟手拖拽**

- 动效节奏按 M3 官方「Emphasized decelerate 400ms 入场 / Emphasized accelerate 200ms 退场」建议放缓：
  - Tab Fade through 400ms（旧页 200ms 淡出 → 新页延迟 100ms 以 300ms 淡入 + 94%→100%）；
  - 层级页面 Shared axis X 400ms，位移改为屏幕宽 24%（此前 30dp 太含蓄，返回时像“原地缩小淡出”）；
    进入从右滑入、返回向右滑出，严格对称；
  - 播放页 Shared axis Y 400ms（屏高 14%）；歌词页 Fade 250/150ms。
- 迷你播放条（参考 SPICaMusic_Android 的 Haze 实现）：
  - 新增 Haze 2.0.1 毛玻璃（`haze` + `haze-blur` + `haze-blur-material3`）：
    backdrop blur 22dp + 半透明 surface tint + 细边框；API 31+ 生效，软件渲染/低版本用高不透明度 fallback；
  - 去掉顶部拖拽提示条（handle）；底部进度线改为低对比度（不再一条亮线）；
  - 上滑支持**跟手连续拖动**：整条随手指上移（最高 180dp），松手按阈值/速度决定展开播放页或弹簧回位；
    下滑收起为细条（细条也无 handle），点击/上滑重新展开。
- 布局：迷你播放条改为悬浮在内容层底部（盖住列表），位于底部导航之上；HazeState 由 NavHost 的 hazeSource 提供背景采样。
- 参考项目对比补充：SPICaMusic_Android 的迷你条也使用 Haze 2.0（glass + blur material3），我们采用其中的 blur 子集，不引入其玻璃折射/高光整套。
- 单测保持 152 全绿。

## v0.6.3（2026-11-08 · tag `v0.6.3`）

**列表卡顿最终定位并修复：发布构建改用 R8 release（+ 参考项目做法对齐）**

- 真机（Xiaomi 23113RKC6C / Android 16）用同一滚动手势对比：
  | 指标 | debug v0.6.2 | release v0.6.3 |
  | --- | --- | --- |
  | Total frames | 238 | 838 |
  | Janky frames | 7.14% | **0.12%** |
  | 90th / 95th / 99th | 53 / 69 / 93 ms | **8 / 8 / 11 ms** |
  | Slow UI thread | 15 | **0** |
  | Missed Vsync | 9 | **0** |
- 根因：此前交付/安装的都是 **debug 包（无 R8、可调试）**，Compose 在 debug 下重得多；
  `release { isMinifyEnabled = true; isShrinkResources = true; signingConfig = debug }`，
  ProGuard 补 kotlinx.serialization / Room keep 规则；release APK 仅 3.4MB。
- 对齐参考项目 `SPICaMusic_Android` 的列表性能做法：
  - 使用 release + R8（参考项目 release 开启 minify）；
  - 对 `Album/Track/TrackWithAlbum/QueueEntry/PlaybackState/LibraryUiState/HomeUiState/ArtistDetailUiState`
    加 `@Immutable`，提升 Compose 跳过重组；
  - 参考项目还使用 baseline profile（Macrobenchmark 生成）；本版先不做，若启动/首屏仍需优化可再加。
- 发布产物改为 release APK：`dist/biliaudio-v0.6.3-release.apk`（debug 保留给开发调试）。
- 单测 152 全绿；v0.6.2 的 Material Motion 动效在 release 下同样生效且更顺滑。

## v0.6.2（2026-11-08 · tag `v0.6.2`）

**全局动效重写（依据 Material Design 3 Motion 官方规范）**

- 新增 `ui/theme/Motion.kt` 动效 token：
  - M3 Easing：Emphasized / EmphasizedDecelerate / EmphasizedAccelerate / Standard；
  - M3 Duration：short2=100ms、short4=200ms、medium2=300ms；
  - M3 Expressive motion physics 弹簧 token（按 androidx StandardMotionTokens / ExpressiveMotionTokens
    数值本地实现，material3 1.5 的 MotionScheme API 尚为 internal）：default spatial ⌀0.9/stiffness 700 等。
- 转场按 Material transition patterns 重写：
  - 顶级 Tab = **Fade through**：旧页 100ms 淡出 → 新页延后 100ms 以 200ms 淡入 + 92%→100% 放大（共 300ms），
    严格分段、无两页同时清晰叠影（修复 v0.6.1 的 Tab 叠影/空白问题）；
  - 层级页面（专辑/分曲/艺术家/导入/登录/设置子页）= **Shared axis X**：30dp 平移 + 100ms 淡出 / 200ms 淡入（延迟 100ms）；
  - 播放页 = **Shared axis Y**（从迷你条向上展开，30dp）；歌词页 = **Fade**；
  - 迷你播放条收起/展开 = M3 spatial 弹簧（damping 0.9 / stiffness 700）+ 淡入淡出。
- 移除 v0.6.0 的 `PageEnterAnimation`（非 Material 规范、与导航转场叠加造成双重动画/闪白）。
- 性能：AppNavHost 不再直接订阅播放状态，`MiniPlayerHost` 内部订阅，250ms 进度 tick 不再触发导航壳/当前页重组。
- 单测保持 152 全绿；文档记录动效规范来源与选择理由。

## v0.6.1（2026-11-08 · tag `v0.6.1`）

**性能/一致性/过渡/日志开关修复**

- **音乐库滚动卡顿修复**：
  - `LibraryViewModel` 把播放状态压成 `PlaybackHighlight(trackId, isPlaying).distinctUntilChanged()` 再 combine，
    播放进度 tick 不再重建 uiState；艺术家聚合只在搜索/数据库变化时计算一次；
  - 索引栏 `activeLabel` 改为 `activeLabelProvider` 在组件内部读取，跨字母不再整列表 section 重组；
  - 三个 Tab 的 Lazy items 增加 `contentType`，key 保持稳定；ArtistDetail 同步优化；
  - 模拟器 gfxinfo 对比：90/95/99th 37/44/59ms → 32/35/46ms，Slow UI thread −60%，Missed Vsync 2→0
    （headless 软渲染绝对值仅作相对参考）。
- **搜索框 UI 统一**：`SearchField` 重做为 pill 样式（无边框胶囊、surfaceVariant 半透明底、搜索图标、清空按钮），
  新增 `SearchBarEntry` 供发现页使用；发现/音乐库/搜索页三处视觉完全一致。
- **Tab 切换过渡修复**：旧页先移除导致新页淡入期间闪白 → Tab 改为「轻微缩放进入 + 旧页无动画退出」，
  并新增 `PageEnterAnimation`（内容 8dp 上浮 220ms），切页不再出现空白帧；加载态标题显示「正在加载音乐库…」。
- **维测日志开关**：设置 → 诊断与维护 →「维测日志」Switch；关闭后 `Diag` 不再记录/打印（立即生效、持久化、
  历史日志仍可查看/导出）；重启后保持关闭状态。真机/模拟器已双向验证。
- 新增 `AppSettings.diagnosticLogsEnabled` 与 `SettingsRepository.setDiagnosticLogsEnabled`；测试 fake 同步更新。
- 单测保持 152 全绿。

## v0.6.0（2026-11-08 · tag `v0.6.0`）

**UI 调整：页头/转场/迷你条手势/音乐库三分栏索引/归档目录结构**

- **统一三主页面布局**：新增 `BiliPageHeader`，发现/音乐库/设置的左上角大标题位置、字号、顶部留白完全一致
  （模拟器实测三页标题 bounds 均为 `(42,95)-(1038,231)`）。
- **导航转场重做**：Tab 切换淡入淡出；详情页（专辑/分曲/导入/登录/设置子页/艺术家）统一横向共享轴：
  进入从右推入、返回向右退出，进出对称；播放页从底部上滑打开、下滑退出（与迷你条手势一致）；歌词页淡入淡出。
  不再出现「进入淡出、返回缩放」的不一致感。
- **迷你播放条手势**：展开态上滑→打开正在播放页；下滑→收起为细条（带拖动指示条 + 当前曲名）；
  收起态点击/上滑→重新展开。收起状态由 `AppNavHost` 保存，Scaffold 底栏高度动画过渡。
- **音乐库改版**：歌曲 / 专辑 / 艺术家三个分类；右侧 `# A-Z` 快速索引栏（点击/拖动定位、拖动大字气泡、
  当前分组高亮，无数据字母自动跳到下一个有分组）；中文用 `android.icu.text.AlphabeticIndex` 按拼音分组排序
  （周杰伦→Z、陈奕迅→C），B 站标题的「【官方 MV】」等前缀会跳过再分组；
  艺术家从专辑聚合（空→未知艺术家，封面取该艺术家**第一张专辑**封面，副标题 N 专辑 · M 歌曲）；
  新增艺术家详情页（封面/名称/统计 + 该艺术家专辑网格 + 歌曲列表，歌曲点击按单专辑队列播放）。
- **归档目录形态（配置目录）**：
  ```
  顶层/
    biliaudio-library.json          # 根索引（版本/导出时间/设置）
    艺术家/
      专辑/
        album.json                  # 专辑元信息（含内嵌封面 coverBase64）
        segments.json               # 专辑分割点
  ```
  设置 → 备份与恢复新增「导出到文件夹」「从文件夹导入」（SAF 选择目录；导入支持合并/仅更新分割点/覆盖全库，
  覆盖前自动备份；路径安全化与重名去重；REPLACE 无有效专辑时拒绝清库）；原单文件 JSON 备份保留兼容。
- 依赖新增 `androidx.documentfile:documentfile:1.1.0`（SAF 目录读写）。
- 单元测试 141 → **152 全绿**（目录归档 11 个新用例）。

## v0.5.0（2026-11-08 · tag `v0.5.0`）

**自定义专辑封面（本地上传 / 网易云在线搜索）/ 歌词页加载体验修复**

- 自定义封面：
  - 导入预览、专辑详情均可「换封面」：从相册选择本地图片；在线搜索网易云专辑封面；
    可恢复 B 站原始封面；
  - `Album.coverLocalPath`（本地文件优先，回退 B 站远程 coverUrl）；Room v1→v2 迁移新增该列；
  - 封面保存时会解码缩放到长边 ≤1080、JPEG 88 后存入 `files/covers/`；更新/删除专辑会清理旧文件；
  - 归档导出内嵌 `coverBase64`（≤2MB 原图），导入恢复自定义封面，备份/恢复/分享可带走封面；
  - 新增 `NetEaseCoverApi`（网易云专辑搜索 + 图片下载，Referer 头，无需登录）。
- 歌词页加载体验：
  - 视频未出首帧时用**当前专辑封面占位**（替代黑屏），READY 后淡出；
  - 加载覆盖层延迟 500ms 才出现、文案固定「正在缓冲…」，快速加载（真机首帧 289~341ms）全程无 spinner/文案；
  - READY 后因音画校正 seek 引起的短暂 re-buffer 不再显示加载提示（`renderedAlbumId` 锁定 + 覆盖层只在首次加载显示）；
  - 音画漂移阈值 300ms→800ms，两次校正最小间隔 3s，READY 后 1.2s 宽限期，避免 seek→缓冲→再 seek 循环。
- 修复归档 `coverBase64` 解析丢失（codec 归一化漏字段）与单测环境 Base64 桩问题（改用 okio）。
- 单元测试 129 → **141 个全绿**。

## v0.4.0（2026-11-07 · tag `v0.4.0` · commit `36a8843`）

**诊断日志 / 单专辑队列 / 歌词页加载优化 / 旧数据清理**

- 新增 `Diag` 诊断日志（内存环形 3000 行 + Logcat `BiliDiag`），打点覆盖 App/Api/Resolver/Play/Video/Import/Archive；
  设置 → 诊断与维护 → 诊断日志（查看/复制/导出/清空，含设备与版本信息）。
- 音乐库点歌改为**只播放该曲所属专辑**（队列=该专辑分曲）；「播放全部歌曲」保留全库显式播放。
- 歌词页加载体验：分阶段文案（获取视频流/准备播放器/缓冲）+ 已等待秒数；>8s 提示慢加载并可重试
  （重试会作废旧流地址重新解析）；画面显示清晰度标签；视频清晰度上限调整为 720P；
  `setMediaItem(item, startPosition)` 省去一次 seek；未 READY 不做音画漂移校正。
- 启动时自动清理旧版本遗留的「整张专辑占位曲」（单曲、0→总时长、标题=专辑名），并有单测覆盖。
- 单元测试 129 个全绿。

## v0.3.0（2026-11-07 · tag `v0.3.0` · commit `edbdf12`）

**文本识别分割点 / 未分割专辑 / 歌词视频清晰度**

- 导入未指定分割点时不再生成「整张专辑占位曲」，改为 0 首（未分割专辑），播放器虚拟整张播放。
- 新增 `SplitTextParser`：支持三种粘贴格式（可混用）：
  `1.Breakaway00:00` / `00:00 Tap Out` / ` Come Together00:00`；兼容全角、毫秒、编号等。
  接入导入预览「分曲文本（可选）」与分曲编辑「文本导入」。
- 修复歌词视频糊：原选流策略选中 360P HEVC 低码率流（~82kbps）；改为最高分辨率、同分辨率 AVC 优先。
- 新增/更新单测（文本识别 12 例等）。

## v0.2.0（2026-11-07 · tag `v0.2.0` · commit `4f8584c`）

**音乐库归档（备份 / 恢复 / 分割点文件）**

- 定义 `biliaudio-library` JSON v1：一个文件承载整库备份、单张专辑、仅分割点（docs/LIBRARY_ARCHIVE.md）。
- 数据层：`LibraryArchiveCodec`（识别/校验/旧格式归一化）、`LibraryArchiveRepositoryImpl`
  （导出整库/单专辑、preview、三种导入模式）。
- 导入模式：合并 / 仅更新分割点 / 覆盖全库；覆盖前自动备份到 `files/backups/`（保留 10 份）。
- UI：导入页「归档导入」Tab（模式选择、解析预览、结果统计）、设置「备份与恢复」、专辑详情「导出专辑文件」。
- 兼容旧 JSON 数组/CSV/文本块批量导入（归一化后入库）；新增 30 个单测。

## v0.1.0（2026-11-07 · tag `v0.1.0` · commit `fedc0b3`）

**第一版：B 站专辑音乐播放器**

- B 站扫码登录（Cookie 持久化、账号态校验、退出清理）。
- 专辑导入：BV 号/链接解析预览；JSON 数组/CSV/文本块批量导入（含分曲时间点）；B 站视频搜索导入。
- 分曲编辑：时间点+歌名、播放中打点、排序、保存校验、逐点试听。
- 播放：Media3 ExoPlayer 分曲裁剪、专辑连续播放、播放列表=当前专辑分曲、后台播放 + 媒体通知、
  随机/循环。
- 歌词页：独立第二路 ExoPlayer 播放 B 站原视频、音画同步、全屏/非全屏。
- 音乐库：歌曲/专辑/艺术家搜索、最近播放、播放全部。
- 设置：音质、深色模式、账号、关于；Material 3 扁平视觉、动态色板、无液态玻璃。
- 技术：wbi 签名、DASH 流、Room、Coil、手写 DI；Gradle 腾讯镜像；79 个单测。

## 文档 / 工具相关提交（非发版）

- `b442721` docs: 音乐库归档文件格式方案 v1
- `162c7ed` docs: Android Studio 运行配置（旧包名缓存）排障说明
- `2ced30e` chore: 收录真机走查截图与 Gradle parallel sync 设置
- `fedc0b3` 之后初始化 git 仓库并完成第一版快照

## 后续计划

见 [PROJECT_STATUS.md](PROJECT_STATUS.md) 第 6 节「待办 / 下一步」。
