# 专辑封面取色与流光改造计划

基线为 `v0.100.0`（`3736b2b`）。首版在 `v0.101.0` 实现，以下保留原始方案与检查点。保留 Material 3 Expressive、同一卡片的迷你条转场，以及播放页与歌词页共享背景的要求。改动范围限定在 UI、相关缓存、诊断和测试，数据层结构、归档格式和播放契约保持原样。

## 现状证据

- 从两张反馈截图的相同位置取样，Dark Fantasy 和 channel ORANGE 的封面底色分别约为 `#DB3F4A` 和 `#E37C3A`，播放键实色分别约为 `#865034` 和 `#845231`，背景采样点分别约为 `#EBDED6` 和 `#ECDDD6`（即 RGB 236、221、214）。截图有 JPEG 压缩，这些值只用于说明两者在实际界面上趋同。
- [CoverSeed.kt](../app/src/main/java/com/wonderlandkid/biliaudio/ui/theme/CoverSeed.kt) 把 96×96 封面量化成单个代表色，按相邻色相的总面积选组，再把色度限制在 38、色调固定为 52。 [Theme.kt](../app/src/main/java/com/wonderlandkid/biliaudio/ui/theme/Theme.kt) 再用 Tonal Spot 生成 Material 角色。CP1 先用原始封面逐段记录代表色、种子和控件色，定位红橙在哪一步靠近。
- [PlayerGlow.kt](../app/src/main/java/com/wonderlandkid/biliaudio/ui/layers/PlayerGlow.kt) 只画从 `primary`、`tertiary` 混出的两个径向光斑。封面里的局部颜色及空间分布没有输入绘制路径。提高这两个光斑的饱和度也无法还原金框或蓝色。

## 方案选择

| 公开参考 | 可采用的部分 | 本项目取舍 |
| --- | --- | --- |
| [Material Color Utilities 动态色彩](https://github.com/material-foundation/material-color-utilities/blob/main/concepts/dynamic_color_scheme.md) | HCT、色调调色板、成对语义角色及颜色保真 | 延续 Material 角色体系。对比现有 Tonal Spot 与 Fidelity 的产出，用样例锁定选型。 |
| [YouTube Ambient Mode](https://support.google.com/youtube/answer/12827017?hl=en) | 把媒体画面本身的颜色扩散到周围 | 作为视觉参考。Android 可以用离线预模糊的低分辨率位图验证，YouTube 帮助文档只公开了效果。 |
| [AMLL 背景渲染](https://github.com/amll-dev/applemusic-like-lyrics/blob/main/packages/docs/src/content/docs/en/guides/component/background.md) | 从封面图像生成网格渐变，有独立的暂停和渲染质量控制 | 参考纹理流动及生命周期。需要时用本地 Compose/Canvas 实现小网格，首版无需引入 WebView 或 WebGL。 |

**首选是「Material 控件色 + 从原图生成的共享流光」。** 封面分析一次，控件和背景各自使用适合的输出。控件需要跨界面稳定、可读，流光则保留封面的多种颜色和大致位置。

- **控件色。** 继续用量化与 HCT，合并近似色相时保留各主色簇的真实面积与代表色，使用色相距离的环绕计算。用现有像素样本和原图验证，对比当前 38 色度上限与保色方案。给 Fidelity 和现有方案输出 `primary/onPrimary` 及主表面前景/背景对照，选出色相区分、对比度和浅色页面观感都合格的一套。灰阶封面仍走 Monochrome，避免微弱偏色或角落标贴主导主题。
- **流光。** 用同一次封面加载的低分辨率源图，按完整构图映射到低分辨率纹理，先于绘制离线柔化，再用缓慢、幅度有限的位置形变让色块流动。构图映射保住中心与边缘的辨识色；首轮并排比较「直接模糊」和「降低模糊尺度并保留局部色块」两档。只有同一套参数无法同时抹去文字轮廓和保住较小但成片的颜色时，才试验少量按位置取样的网格控制点。纯色封面可以自然呈现轻微明暗起伏，灰阶背景随原图保留明暗和灰阶。过滤角标、压缩噪点等小离群区域时保留真实的细窄色块，具体面积与色差门槛由 CP1 样例确定。
- **可读性。** 两页使用同一纹理、亮度约束和动画相位。先约束整张纹理在浅色/深色模式下的亮度范围，再验证实际合成像素。标题、正文、译文和关键时间标签以 4.5:1 为项目验收目标，必要时提高文本或控件自身承托面的对比度。当前句与相邻句、已唱与未唱继续靠现有字重和标记区分，维持当前句无底色。测试覆盖歌词滚动区及其渐隐边缘的实际观感。 [WCAG 2.2 对比度参考](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)
- **性能和恢复。** 复用 Coil、封面身份和内存 LRU。低分辨率模糊在换封面时后台执行，播放帧只改变绘制参数，缓存有容量上限。优先验证预模糊纹理方案在项目最低 API 24 上的表现。若后续确有收益才评估 API 31+ RenderEffect，并保留同源的低版本静态或轻量动效路径。首次加载和失败用可读的占位配色；快速换歌按最新封面身份提交结果；冷启动继续恢复上次控件色并重新读取当前封面，处理旧算法缓存。 [Android RenderEffect](https://developer.android.com/reference/android/graphics/RenderEffect)

## 检查点与验收

| 检查点 | 开发交付 | 审查通过条件 |
| --- | --- | --- |
| **CP1 基线与控件色** | 在 `CoverSeed.kt`、`Theme.kt` 路径对照现状与候选。固定样例与截图位置，量出原图代表色、种子、实际按钮色及对比度，补关键取色回归。 | Dark Fantasy 一眼可识别为红，channel ORANGE 一眼可识别为橙，亮暗模式都成立；两者实际按钮色的感知色差大于基线，正文与按钮前景合格。用同一算法验收灰阶与近灰封面，禁止按专辑写规则。 |
| **CP2 静态流光** | 先将预模糊纹理接入 `PlayerSurfaceLayer.kt` 的共享背景路径。给同一封面提交封面页、歌词页的前后并排图和主要文字位置的对比度抽样。 | 暂停画面也能分出两张专辑。Dark Fantasy 红为主，能看到来自原图的次要金色和蓝色区域；channel ORANGE 仍以橙为主。背景看不清封面文字或角标形状。两页同一背景，歌词的当前句和句内进度依然清楚。先审过这一档再加动画。 |
| **CP3 动画、切歌和恢复** | 用 `PlayerGlow.kt` 的生命周期、`BiliMotion` 曲线和主题过渡机制接入缓慢形变，使用单个背景层与动画时钟。诊断只记封面准备、失败和启停。 | 播放时能察觉色块流动，暂停冻结，续播从同一相位继续。横滑无重启或换色，收起、退后台、系统关闭动画时停止调度流光帧。连切 A→B→C、同专辑切歌、无封面、冷启动和深浅切换均无过期结果闪回；换色中间帧也检查对比度。 |
| **CP4 性能与发布验收** | 同一真机、同一刷新率及样例，用 Release 对照基线记录滑页、歌词滚动和持续播放场景的帧数据；覆盖旧版 API 路径。完成相关文档，并按项目规则交付版本。 | 记录卡顿帧比例与 P95/P99 帧时间；如持续变差，先减少纹理分辨率/绘制开销再复测。确认暂停无持续流光绘制，解码缓存无失控，保留对照截图。全量单测由审查方统一运行。 [Android 帧指标](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics) |

样例保留本次红/橙对照及此前的 A Love Supreme（黑白）、Where the Light Is（近灰带少量绿色），再加一张均衡多色的合成图和无封面。原图用于设备验收，单测使用小型合成像素图。对照截图固定分辨率、主题模式和暂停相位，保留背景单层截图用于确认封面取色确实体现在流光上。

## 开发交接提示词

> 按 `docs/COVER_THEME_AND_GLOW_PLAN.md` 从 CP1 开始，每次只做一个检查点并提交验收材料。CP1 先把两张封面从原图到按钮的颜色变化量出来，提供亮暗并排截图和保色候选依据。CP2 先交付静态封面流光和歌词可读性证据，审过后再做动效。使用项目现有 Material 角色、播放器共享背景层、Coil 与动效 token，不改数据层结构。交接时列出改动文件、编译和设备自验、截图与已知问题。单测由 Codex 审查阶段统一运行。

## v0.101.0 首版验证

- 量化后先按邻近色相覆盖面积选组，再取组内面积最大的原色作为种子。小色块落在两组之间时可以帮助统计覆盖面积，最终控件色仍由组内实际占比决定。
- 首版采用预模糊后的 48×48 纹理和 8×8 网格形变。Android 16 模拟器导入反馈截图裁出的两张封面，浅色播放键实测红色 `#BA002A`、橙色 `#9D4400`。红封面的蓝色和暖金色扩散到共享背景中。
- 两页暂停态抽取相同的 300×130 背景区域逐像素比较，差异为 0。双语歌词已在深浅主题检查。模拟器关闭系统动画时，诊断日志确认停止流光更新，间隔两秒抽样两帧的同一区域无像素变化。
- 全量单测 380 项通过，Release 安装、启动和签名验证通过。真机及旧版 Android 尚未实测。

## v0.101.1 背景柔化

v0.101.0 的模糊位图还保留了《Dark Fantasy》中心小画的轮廓。改用同一次取色得到的主色和少量辅色绘制背景，位置不随封面内容分布。保留红橙控件色。背景运动参考 Folia Major「莫奈」的整体漂移，应用内使用平滑、长周期的小幅平移和缩放，暂停时冻结相位。 [Folia 莫奈背景](https://github.com/chthollyphile/folia-major/blob/main/src/components/visualizer/backgrounds/monet/MonetBackgroundLayer.tsx)


## v0.101.3 多色交汇与封面预览

- 控件种子仍选取占比足够的主色，背景另外选取最多两种辅色。近灰封面保留原有灰阶控件和色板，背景可以带出有足够面积的淡色。明暗分布决定缺少辅色时的色调层次。
- 径向渐变按独立轨迹移动，柔软边缘互相叠色。歌词与全屏播放继续共用背景和相位，暂停时冻结。专辑的静态详情预览复用同一配色与初始构图，两端淡入页面底色。
- 参考多点渐变的做法，使用 Android Canvas 实现现有 UI 内的有限色场。 [AMLL 网格渐变](https://github.com/amll-dev/applemusic-like-lyrics/blob/main/packages/docs/src/content/docs/en/guides/component/background.md)

## v0.101.4 专辑详情背景接缝

绘制归一化色团前，先按宿主背景范围裁剪原生画布。预览的上下淡出覆盖完整着色范围，底部更早开始过渡，使播放按钮和曲目区直接接在页面底色上。
