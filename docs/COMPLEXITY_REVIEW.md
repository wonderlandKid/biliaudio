# T00–T09 可读性与复杂度审查

本轮基于 v0.113.3（247fa7a），接续[上一轮可读性重构](READABILITY_PLAN.md)。只做本地验收，保留原版本号、数据契约、交互和视觉。39,000–40,000 行是参考目标，禁止为达标删除保护分支、压缩排版或隐藏状态依赖。

| 检查点 | 审查重点 |
| --- | --- |
| T00 | 记录生产 Kotlin 代码规模、复杂度和测试基线 |
| T01 | 用引用和调用链确认死代码，保留反射、序列化和框架入口 |
| T02 | 只合并确实一致的业务流程，保留取消、错误和日志语义 |
| T03 | 诊断页、封面选择、归档导入的状态与内容边界 |
| T04 | 播放器参数、导航与系统边距 |
| T05 | AMLL 格式解析、时间信息、译文和逐字词序 |
| T06 | 歌词身份判定、异步结果和切歌取消 |
| T07 | 桌面歌词的触摸、窗口和生命周期 |
| T08 | 上下首、会话恢复、试听和播放异常处理 |
| T09 | 复查差异、全量单测、设备测试、Lint、签名包和本地交付 |

各目录并行处理，测试由审查方在共享工作区合并运行。历史风险继续跟踪 [CP14](review/CP14.md)，不把纯结构调整视为缺陷修复。

## 代码导航

- 队列生成看 PlaybackQueueBuilder.kt，恢复位置和曲目选择看 PlaybackRestore.kt。PlaybackEngine 仍持有 Media3 回调、协程与队列状态。上下首共用 skipItem，上一首超过 4 秒回到本曲起点的分支仍优先于随机播放。
- 桌面歌词的触摸判定、窗口位置、窗口增删更新分别看 DesktopLyricsTouch.kt、DesktopLyricsWindowGeometry.kt 和 DesktopLyricsWindowHost.kt。控制器保留生命周期和观察者。
- AmllParser 内按 XML 节点和时间信息分解。CurrentLyricsSession 中 matchedTrackKey 对照曲目 ID，activeKey 另校验 UID。搜索和发起导入沿用原来的匹配条件。
- DiagnosticsScreen、CoverPickerSheet 和 ArchiveImportTab 入口保留状态与事件接线。页面注册和返回仍由 AppNavHost 管理。

## 规模与复杂度

与上轮相同，用 Kotlin PSI 统计 app/src/main/java 下的具名函数，含声明和关联注释。Detekt 另按规则统计，两种行数口径不混用。

| 指标 | v0.113.3 | 本地候选 |
| --- | ---: | ---: |
| 生产 Kotlin 文件 | 229 | 234 |
| 生产 Kotlin 行数 | 42,289 | 41,860 |
| 超过 800 行的文件 | 4 | 3 |
| 超过 300 行的函数 | 2 | 0 |
| 超过 150 行的函数 | 12 | 9 |
| 超过 10 个显式参数的函数 | 8 | 5 |
| Detekt 基线条目 | 94 | 81 |

净减 429 行，未达到参考目标。PlaybackEngine、CurrentLyricsSession 和 AmllParser 仍超过 800 行。进一步删减应优先验证恢复时序、歌词异步结果和格式兼容性。

## 独立静态检查

使用 JDK 25，在仓库根目录执行以下命令。

```bash
scripts/readability.sh
scripts/readability.sh --full-report
```

第一条对照已审查的基线，第二条列出所有问题。默认首次下载 Detekt CLI 1.23.8 并校验 SHA256，离线可用 DETEKT_JAR 指定本地文件。检查独立于 Gradle。只有人工核对差异之后才运行 `scripts/readability.sh --generate-baseline`，避免掩盖新增问题。基线按签名识别，已有超限函数继续变长时仍需人工复核。

## 本地验收记录

审查方使用 JDK 25。旧版 457 项 JVM 测试通过。合并改动后的全量测试与修正校验条件后的最终测试均为 479 项全过，包含 22 项新增测试。最终命令如下。

```bash
./gradlew --offline --max-workers=2 :app:testDebugUnitTest --rerun \
  :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:assembleRelease
```

API 36 模拟器运行 AndroidJUnitRunner，41 项全过。Lint 无错误，74 条警告、4 条提示，比基线少一条 ModifierParameter 警告。独立 Detekt 检查通过，在临时副本中增加 12 参数的函数可触发检查失败。R8 安装包通过签名校验。

同一次开机对比旧版与本地候选的发现、音乐库、设置、缓存空态、歌词管理空态、BV 导入、归档导入七页，UIAutomator 文本、内容描述、边界与选中状态一致。未覆盖真机音频输出、窗口权限与所有手势。
