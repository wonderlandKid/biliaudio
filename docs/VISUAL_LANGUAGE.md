# 视觉语言（v0.29.0 重设计）

> Editorial + Spatial + Modern Skeuomorphism。
> 这不是一份「换成更圆的卡片和更多阴影」的皮肤，而是重新定义**信息如何排版、层次如何建立、控件如何被感知**。
> 实现落点：`ui/theme/`（色彩/字体/形状/动效 token）、`ui/components/`（设计系统组件）、各页面。
> 视觉验收截图：`docs/screenshots/v029_*.png`（模拟器 1080×1920 @420dpi，Light/Dark 各一套）。

## 1. 设计原则

1. **容器服务于内容**：能直接放在背景上的内容，不再套 Card。全站主流程（发现/专辑/歌手/正在播放/队列）**零卡片列表**，
   仅设置等工具页保留分组容器（并且是细边、低圆角、非 M3 默认 tonal 卡片）。
2. **中性色打底，封面提供色彩**：背景永远是暖纸白/深石墨，动态色只允许出现在**局部氛围、进度、强调**中；
   不再让 Dynamic Color 决定整个 App 的色板。
3. **层次靠排版与光线建立**：overline → 衬线大标题 → 次要信息 → hairline → 留白；
   实体感只给「真实存在的物体」：封面、主播放键、悬浮迷你条。不是每个组件都有阴影。
4. **动效要有物理含义**：入场用 spring / Emphasized；按压有回弹；切歌有方向；页面转场保持既有的整页左右 push/pop。
5. **克制**：没有大量玻璃拟态/渐变光斑；封面模糊只作为低透明度背景，且仅在 Spatial 页面（首页/专辑/歌手/播放页）出现。

## 2. 色彩

### 2.1 全局（固定，不随封面改变）

| Token | Light | Dark | 用途 |
| --- | --- | --- | --- |
| background | `#F3F2EE` | `#101114` | 页面底色 |
| surfaceContainerLow | `#FBFAF7` | `#15161A` | 次级表面 / 输入框 / 面板 |
| surfaceContainerHigh | `#E9E7E1` | `#22252A` | 悬浮控件、按钮底座 |
| onSurface（textPrimary） | `#222327` | `#F2F0EA` | 主要文字 |
| onSurfaceVariant（textSecondary） | `#6F7278` | `#9A9DA5` | 次要文字 |
| outlineVariant（hairline） | `#E0DDD5` | `#2A2D33` | 1px 分隔线 |
| primary / accent（默认） | `#8A5424`（暖铜） | `#D8A879`（浅铜） | 强调、选中、主操作 |
| tertiary（accentSecondary） | `#4C6355` | `#A8BFAE` | 辅助强调（头像/氛围光斑） |

- 颜色语义通过 `LocalBiliExtras` 暴露：`background / surfaceLow / surfaceHigh / hairline / textPrimary / textSecondary /
  textTertiary / accent / accentSecondary / onAccent / shadow / isDark`。
- **不要**在页面里硬编码浅色值；所有页面同时支持 Light/Dark。

### 2.2 专辑封面取色（ArtworkAmbient）

`ui/components/ArtworkPalette.kt`：从当前封面（本地文件或远程 URL）降采样取色，产出 `ArtworkAmbient`：

- `accent`（主色，暗色主题提亮/亮色主题压暗，保证对比度）；
- `accentSecondary`（辅色）；
- `backdropTop/backdropBottom`（与全局背景混合的柔和渐变）。

使用方式：

- 页面调用 `rememberArtworkAmbient(coverModel)`，再用 `AmbientBackdrop(ambient, coverModel)` 铺背景；
- 控件强调色（进度条、当前歌词行、播放键、队列当前项）跟随 `ambient.accent`，而不是固定主题色；
- 结果按「封面 + 明暗」缓存（LruCache），翻页不重复解码。

## 3. 字体与排版

- **标题 = 衬线（Serif）**：`displayLarge…headlineSmall` 全部改为系统衬线（中文由 Noto Serif CJK 渲染），
  使用紧字距（-0.2 ~ -1.5sp），形成「唱片内页/杂志」的编辑式气质。
- **正文/控件 = 无衬线**：`titleLarge…labelSmall` 保持 Roboto/Noto Sans，按语义使用。
- 扩展字形 `BiliType`：
  - `overline`：10.5sp / SemiBold / 字距 1.9sp（区块上方的装饰性英文标签：`RECENTLY PLAYED`、`LYRICS`…）；
  - `masthead`：40sp 衬线（一级 Tab 页大标题）；
  - `sectionTitle`：24sp 衬线（区块标题）；
  - `timecode`：12sp + `tnum`（时间/数字不跳动）；
  - `trackIndex`：11sp + 字距 + `tnum`（曲目序号 `01 / 02`）。
- 层级模板：`Overline → 衬线标题 → bodySmall 副标题 → 内容`；
  元信息用 `MetaLine`（`13 首 · 59:25 · BV…`），**禁用胶囊 chip**。

## 4. 形状 / 间距 / 高度

- 圆角整体收敛：`extraSmall 3 / small 5 / medium 8 / large 12 / extraLarge 18`；
  封面 4–6dp（像印刷品），输入框 10dp，主操作 14dp，迷你条 14dp。**不再有 20–28dp 的大圆角卡片**。
- 页面左右留白 `BiliLayout.pageHorizontal = 24dp`；区块之间 `BiliLayout.sectionGap = 40dp`；
  页面底部 `pageBottom = 40dp`；有迷你条的列表额外预留 `contentBottomWithMiniPlayer = 104dp`。
- 高度 tokens（`BiliElevation`）：封面 26dp / 详情 hero 34dp / 悬浮条 16dp / 小控件 6dp；
  只有实体组件使用投影，投影色由 `LocalBiliExtras.shadow` 提供（暗色更深）。

## 5. 组件目录（设计系统）

位于 `ui/components/`，新页面必须优先复用：

| 组件 | 用途 |
| --- | --- |
| `AlbumArtwork` | 封面：真实投影 + 上缘高光/下缘暗边 1px 描边 + 克制圆角；列表/hero/迷你条统一 |
| `ArtworkThumb` / `AlbumCard` / `EditorialArtworkItem` | 封面 + 双行编辑式 caption（无卡片） |
| `AmbientBackdrop` | 空间背景：封面模糊（API 31+）+ 两团取色光斑 + 渐变遮罩 |
| `VinylRecord` | 现代拟物黑胶：沟槽 + 取色中心标签 + 播放时恒速旋转（暂停停在当前角度） |
| `BiliPageHeader` | T1 页头：overline + 衬线 masthead + 副标题 + actions |
| `BiliDetailScaffold` / `BiliTopBar` | T2 页面壳：透明背景 + 顶部轻 scrim + 触感圆形返回键 |
| `EditorialSectionHeader` | 区块头：overline + 衬线标题 + 副标题 + 右侧文字操作 |
| `Overline` / `Hairline` / `MetaLine` / `IndexNumber` / `TextAction` / `EditorialEmptyRow` | 编辑式排版基础件 |
| `TrackRow` | 曲目行：序号/均衡器 + 标题 + 副标题 + 等宽时长 + 底部 hairline + 当前曲 accent |
| `BiliScrubber` | 自定义进度条：4dp 轨道 + 取色渐变 + 拖动放大滑块 + 32dp 触控区 |
| `BiliTransportControls` | 运输控件：76dp 实体渐变播放键（内高光 + spring 图标切换）+ 无容器上一首/下一首 + 40dp 触感随机/循环 |
| `TactileIconButton` | 触感圆形按钮：微渐变 + 细边 + 6dp 投影 + 按压缩放 |
| `BiliPrimaryButton` | 主操作 pill：取色渐变 + 投影 + 按压缩放 |
| `BiliPagerIndicator` | 编辑式分页指示（细线，可点击） |
| `EmptyState` / `LoadingBox` / `SearchField` / `MiniPlayerBar` / `BiliBottomBar` | 通用状态/输入/悬浮条/导航 |

禁止事项（由 `UiArchitectureConsistencyTest` 做源码级守卫的一部分）：

- 页面内手写大圆角 Surface 卡片 / 私有 SectionCard；
- 正在播放页使用 M3 `Slider` / 底部导航使用 M3 `NavigationBar`（已被自定义组件替代）；
- 主题使用 Dynamic Color 生成全局色板；
- 空 `onClick={}`。

## 6. 页面结构

| 页面 | 结构 |
| --- | --- |
| 发现 | 封面氛围背景 → `YOUR COLLECTION` + 衬线「发现」→ 登录行（hairline 包裹）→ 最近播放横向封面墙（148dp）→ 听歌统计编辑式榜单（大序号 + 44dp 封面 + timecode）→ 我的歌单极简行 → 随机专辑双列封面墙 |
| 音乐库 | `YOUR LIBRARY` + 衬线标题 → 10dp 输入框 → 编辑式三分栏（歌曲/专辑/艺术家 + 数量 + 下划线）→ ALL TRACKS + 播放全部 → A-Z 分组（overline + hairline）→ 曲目行 |
| 专辑详情 | 封面模糊氛围 → `ALBUM · 专辑` overline → 76% 宽大封面（投影 + 入场缩放）→ 衬线专辑名/艺术家/MetaLine → 播放全部 pill + 文字编辑 + 触感换封面 → `TRACKS` 编辑式曲目列表（无卡片） |
| 正在播放 | 封面氛围背景 → 透明顶栏（`NOW PLAYING` + 触感圆钮）→ 封面页：黑胶在封面右下探出（播放时旋转）+ 大封面（切歌带方向位移/缩放）+ 艺术家 overline + 衬线曲名 + 专辑名 → 歌词页（LYRICS overline + 来源/偏移）→ 分页细线指示 → 精致进度条 + 等宽时间 + 实体运输控件 |
| 艺术家详情 | 首张专辑封面氛围 → `ARTIST / 艺术家` overline + 巨大衬线名 + MetaLine → `ALBUMS` 横向封面墙 → `TRACKS` 曲目列表 |
| 播放队列 | 底部 Sheet：`QUEUE` overline + 衬线「播放队列」+ MetaLine → 行列表（当前曲 accent 左竖线 + 均衡器 + accent 标题；其余序号 + hairline + 等宽时长） |

## 7. 动效

| 场景 | 方案 |
| --- | --- |
| 页面 push/pop | 保留 v0.8 起的整页左右滑动（500ms Emphasized，进出对称），不改为淡入淡出 |
| 一级 Tab 切换 | 瞬时（既有规范），仅内容区入场 |
| 详情 hero 入场 | 0.94→1 缩放 + 淡入（`BiliMotion.expandSpring()` / `HeroEnterMs`），与页面 push 叠加 |
| 切歌封面 | 有方向位移（前进右/后退左）+ 缩放 + 淡入/淡出（340/300ms Emphasized），黑胶同步更新 |
| 黑胶旋转 | 播放时 16s/圈恒速（物理恒速，故使用 LinearEasing；暂停保留角度） |
| 实体控件按压 | `pressSpring()`：播放键 0.93、触感圆钮 0.92、主按钮 0.96；播放/暂停图标 `iconSpring()` 切换 |
| 进度条拖动 | 滑块 1→1.35 放大（`settleSpring()`），取色渐变填充 |
| 列表入场 | 既有 `Modifier.entrance`（发现页内容区块交错） |
| 迷你条 ↔ 播放页 | 既有跟手连续展开（不改） |
| 歌词 | 520ms Emphasized 长缓出滚动 + 当前行 1.09 放大/取色 + 上下 DstIn 渐隐 |

## 8. 后续可继续迭代

1. **Shared Element Transition**：列表封面 → 专辑 hero 的跨页面共享元素（本版用「hero 入场 spring + 整页 push」近似，
   真正 sharedElement 需要把 `SharedTransitionLayout` 贯穿 NavHost，风险/收益比留待下版）；
2. 播放页控件的触觉反馈（HapticFeedback）与滑块刻度感；
3. 队列拖拽排序（需要播放队列数据层支持，本版未改队列逻辑）；
4. 艺术家页封面墙可扩展为「代表作 + 全部作品」两段式编辑排版；
5. 设置/统计/歌单等工具页的卡片容器可进一步去容器化（本版仅统一了圆角/细边与排版）。
