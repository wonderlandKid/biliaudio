# 动效规范（v0.14.0）

> 所有动效统一收口到 `ui/theme/Motion.kt`。目标：**慢一点、有速度曲线、节奏统一**；
> 禁止页面内散写时长，禁止 `LinearEasing` / 匀速。
> 页面分类见 [UI_ARCHITECTURE.md](UI_ARCHITECTURE.md)。

## 1. 总原则

1. **导航类动画固定时长，不跟手势速度联动**：返回手势只提交一次普通 back，
   之后由 NavHost 播放固定时长 pop；快滑/慢滑不会让页面动画变快或变慢。
2. **交互跟手类动画例外**：播放页展开/收起、列表拖拽等由手指位置驱动（这是“跟手”，不是“自动动画”）；
   松手后的归位用 spring。
3. **全部使用曲线**：页面 push/pop 进入与退出使用**同一条 Emphasized 曲线**（只方向相反，保证对称）；
   其他显隐可按进入/退场用 Decelerate/Accelerate；空间归位用 spring；不使用线性插值。
4. 时长集中定义；新动效先加 token，再在页面引用。

## 2. 时长/曲线表

| 动效 | 时长 | 曲线 | 说明 |
| --- | --- | --- | --- |
| 听歌统计切换 | 复用列表入场时长与错峰 | EmphasizedDecelerate | 点击和滑动均让榜单从下方 24dp 淡入，预览最多 4 行、详情前 12 行。标题、汇总和切换控件不移动，同一轮滚动返回不重播。 |
| 顶层 Tab ↔ Tab | 0ms | - | 平级瞬时切换，只保留底部导航/内容入场 |
| 顶层 Tab 内容入场 | 320ms 起，每项 +50ms，封顶 650ms；交错 45ms | EmphasizedDecelerate | 固定页头/搜索/登录卡不动，只有列表/内容区 |
| Tab ↔ 详情页 push/pop | **500ms** | **进出都用 Emphasized（同一条曲线，仅方向相反）** | 完整宽度：详情从右进/向右出，旧页整页向左/上一页从左回位；完全对称 |
| 详情页 ↔ 详情页 | **500ms** | 同上，进出对称 | 同一套层级页转场 |
| 预测式返回预演 | 0ms | - | Manifest 关闭 predictive back；不预演 |
| 迷你播放条显示 | 280ms | EmphasizedDecelerate | 上滑 + 淡入；触发条件 = 当前曲目从无到有（v0.57.0 起，不再是图层首次组合） |
| 迷你播放条隐藏 | 220ms | EmphasizedAccelerate | 下滑 + 淡出；曲目被清空时反向播放 |
| 迷你条底部避让 | spring | damping 1.0 / stiffness 400 | 无过冲，padding 非负兜底 |
| 底部导航出现 | 300ms | EmphasizedDecelerate | 高度扩展 + 淡入；Scaffold 高度同步 |
| 底部导航消失 | 250ms | EmphasizedAccelerate | 高度收缩 + 淡出；迷你条避让同步 |
| 播放页展开/收起（手指） | 跟手 | 手指位置 | 拖动期间实时；这是交互，不是自动动画 |
| 播放页松手归位 | spring | damping 1.0 / stiffness 380 | 临界阻尼、无过冲；带初速度自然收敛 |
| 播放页左右分页（封面 ↔ 歌词） | 跟手 | pager 默认 fling 曲线 | 水平滑动切换；封面页的底部进度/控制随页滑动 |
| 播放页上滑打开当前队列 | 直接触发（M3 默认） | 组件默认 | 仅在完全展开的封面页静止时识别向上拖拽；复用 `ModalBottomSheet`，队列 Sheet 只允许 Hidden/Expanded（等价 `skipPartiallyExpanded=true`，无半展开），支持下拉关闭并保留列表滚动；避开进度条、横滑、歌词滚动、顶部下拉热区与迷你条 |
| 歌词行高亮 | `BiliMotion.LyricsEnterMs`（200ms） / `LyricsExitMs`（350ms） | Emphasized | 固定字重，当前行渐亮、上一行淡出。手动浏览增亮复用同一组时长。 |
| 歌词自动滚动 | `BiliMotion.LyricsScrollMs`（520ms） | Emphasized | 当前行平滑滚动到视口中心（长缓出，Apple Music 手感）；用户手动滚动后暂停 3s 再恢复 |
| 歌词上下边缘渐隐 | - | 渐变遮罩（DstIn） | 歌词在面板上下边缘淡出，避免生硬截断 |
| 全屏播放背景流光 | 起步 1250ms、色场轨迹 28 秒平滑循环；换封面沿用 420ms 色板过渡 | Emphasized 平缓起步，色场独立移动并交汇 | 播放期间流动；暂停立即停在当前相位，续播从同一相位继续；系统动画比例实时响应（为 0 时停止相位更新与帧调度，恢复后从当前相位继续）；收起、页面不可见或 App 退到后台时停止相位更新 |
| 统计、响度目标与导入选项 | M3 Expressive 内置动效 | 组件默认 | 统计与响度目标 ButtonGroup 共享按压交互源驱动宽度和形状，导入 ToggleButton 按选中状态变形。 |
| 播放进度 | 整曲响度 / 实时频谱 | 进度跟随播放位置 | 两种轨道高 64dp，最大柱高 52dp。整曲静态，未缓存时用装饰波形。FFT 最多 25 次/秒，相邻频段按 15%、70%、15% 混合。按样本间隔滑动平均调整指数缓动，40 ms 间隔下走完 90% 距离的时间为 SpectrumRiseMs 50 ms、SpectrumFallMs 120 ms。实时频谱订阅与平滑状态提升到封面/歌词分页之外，左右翻页回切不重启、不清零；暂停停止采样并回落至零，切歌重置，收起或退到后台停止采样。两种模式均可拖动预览。 |
| 逐曲音量滑条显隐 | 松手闲置 3 秒 | 直接显示与隐藏（用户指定例外） | 点按封面右侧显示，拖动期间保持可见。更多菜单七档选项由菜单自身控制。 |
| 迷你条 ↔ 播放页（D92） | 跟手 | 松手 spring(1.0/380) | 封面沿紧凑和全屏边界跟手移动和缩放。紧凑标题随卡片上移并在 6%→42% 渐隐，全屏标题在目标位置 48%→76% 渐显。封面交错时在文字前，收起时反向。只有静止迷你条保留现有 Haze |
| 迷你条 ↔ 歌词页（D92） | 跟手 | 松手 spring(1.0/380) | 沿用标题淡隐交接。迷你封面和基础播放键保持迷你布局，展开前 16% 淡出，反向收起最后 16% 原位渐显 |
| 播放键形状变形（圆 ↔ 饼干形） | 240ms（`BiliMotion.PlayShapeMorphMs`） | Emphasized | 只在播放/暂停切换时触发（v0.65.0） |
| M3 组件内置动画（抽屉/导航/Tab/开关/菜单/按钮/波纹） | 库默认 | `MotionScheme.expressive()`（v0.63.0 起） | 组件自带动画和波纹，普通 `clickable` 由 `AppTheme` 提供按压反馈 |

## 3. 为什么返回“看起来和滑动快慢有关”

- `enableOnBackInvokedCallback=false` 后，返回手势只在**完成时**提交一次 back；
- 真正的页面动画永远是固定 500ms 的 Emphasized 曲线，跟滑动速度无关；
- 快滑时感觉“立刻开始”，慢滑时感觉“等了一下才动”，这是手势识别差异，不是动画速度变化。

## 4. 调参入口

- 页面/局部时长：`BiliMotion.PageTransitionMs / MiniPlayerEnterMs / MiniPlayerExitMs / ...`
- 列表入场：`EntranceBaseMs / EntranceStepMs / EntranceMaxMs / EntranceStaggerMs`
- 播放页弹簧：`AppNavHost` 内 `animatePlayerTo`（交互特殊，保留在调用处）
- 播放页转场：`ui/layers/PlayerSurfaceLayer.kt` 控制卡片边界和材质，`NowPlayingScreen.kt` 测量排布端点，`PlayerCoverLayout.kt` 按手势进度插值封面，`PlaybackControls.kt` 控制按钮间距和大小。
- 任何新增动画必须在本表补一行。

## 5. 否决记录（v0.62.0）

- v0.60.0～v0.61.2-demo 曾尝试「iOS 肉感」：按压缩放回弹、弹簧转场/视差、列表入场弹簧、
  播放页归位弹簧与触觉、Pager 弹簧，以及 Bili 按钮包装层。用户实测无感，v0.62.0 已全部移除，
  恢复 Material 3 原动效（页面转场固定 500ms Emphasized，按钮用 M3 默认 ripple）。
- 结论：不要重复引入同类改动（按压缩放/包装层/手写弹簧转场），除非用户明确要求重新设计。
- v0.61.1 起的独立约定仍然有效：ModalBottomSheet 一律 `dragHandle = null`（不要顶部提示条）。


### 全局封面主题色

`BiliMotion.PaletteTransitionMs` 为 420ms，使用 `EmphasizedDecelerate`。先计算目标色板，再从当前显示的色板逐角色插值，连续切歌时接续当前画面。

### 全屏流光（v0.102.1）

兼容径向渐变使用 PlayerGlowDriftLoopMs（28 秒），流动网格使用 MeshLoopMs（48 秒），MeshFrameNs 将网格的相位更新限制在约 30 次/秒，显示刷新率会影响实际频率。共用 PlayerGlowStartMs 起步缓动和周期曲线。暂停、收起、不可见或关闭系统动画时冻结相位。
