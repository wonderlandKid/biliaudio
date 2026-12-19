# v0.113.1 后的代码精简计划

S00–S09 已验收，见[精简结果](review/S09.md)和[基线报告](review/S00.md)。基线 [v0.113.1](https://github.com/wonderlandKid/biliaudio/releases/tag/v0.113.1)，提交 cc1028c。生产 Kotlin 200 个文件，按 wc -l 计 41,354 行。全量单测 438 项。上轮[风险清单](review/CP14.md)继续有效，精简不关闭缺陷。

## 范围与判断标准

希望减少维护同一规则时必须同步修改的地方。先消除重复，再碰状态机。按下表顺序逐轮交付，阶段之间由 Codex 决定通过、返工或跳过。

- 不改 Room、数据模型、持久化键、归档与备份语义。不改变界面、交互、播放行为、诊断覆盖或权限。修复行为差异另开任务。
- 生产代码、测试、文档分开计数。迁移到其他文件或语言照计，禁止压行、删除必要注释、合并不相关函数、削弱测试。低风险阶段要求合计净减少。单项无净收益时须证明消除了独立维护的业务规则，否则保留原实现。
- 至少两处行为等价、变化原因相同才考虑提取。新增多组布尔参数、间接层或扩大可见性时，优先保留短小重复。大文件仅用来定位，拆文件本身没有收益。
- 下列行号按发布标签，路径相对 app/src/main/java/com/wonderlandkid/biliaudio。候选只代表初筛，尤其要核对相同外形下不同的生命周期和错误处理。

## 检查点

| 进度 | 对象与动作 | 必须保留的边界和验收 | 风险 |
| --- | --- | --- | --- |
| [x] S00 | 固定标签与执行前 HEAD，列出所有本地差异。按重复块、引用关系和调用复杂度列候选，记录每项预计净收益 | 对照 CP14，隔离尚未修复的登录、缓存校验、归档预览和播放恢复问题。跑基线单测与 Lint，输出排序，不改源码 | 低 |
| [x] S01 | 按 util、ui 私有函数、player 内部工具顺序查无调用参数、单纯透传和不可达分支。每次只做一个包 | 同查 Manifest、XML、反射、Room、序列化、预览、R8、测试及变体。无法证明无调用即保留。Release 编译验证 | 低 |
| [x] S02 | BiliAudioApp.kt:29 与 player/MediaHttp.kt:22 重复写 User-Agent 和 Referer。比较现有 baseHeaders 与拦截器，尝试共享最小写入逻辑 | 保留两个客户端、超时、重试、请求头覆盖顺序和凭据边界。用本地请求样例对照有无自定义头及重复头 | 低 |
| [x] S03 | ui/imports/ImportComponents.kt:248、631、737 的卡片容器与 ui/settings/SettingsScreen.kt 的两类备份入口分开评估，优先使用现成组件 | 保留卡片和普通行差别、文案、无障碍、加载和错误态。对照分享导入、整库恢复、歌单备份，避免复用业务回调 | 中 |
| [x] S04 | ui/settings 下 CacheManagementScreen.kt:120、LyricsManagementScreen.kt:204 对照列表外壳。再检查 StatsScreen.kt:147、204 的列表布局 | 不把所有列表改成通用页面。核对稳定 key、折叠、滑动、排名、底部留白和滚动恢复。浅深色及大字号截图对照 | 中 |
| [x] S05 | ui/navigation/AppNavHost.kt:531、560、584 核对一级页重复转场配置。比较直接声明与局部注册函数的行数和可读性 | 保留路由、返回栈、根页瞬切、详情 500ms、页头静止和架构守卫。若需放宽守卫则停止 | 中 |
| [x] S06 | 对照 ImportViewModel、AlbumDetailViewModel、SettingsViewModel 中的任务开始、取消、结束和消息消费。仅合并同一所有者内部完全相同的更新 | 归档预览竞态单独修复。验证快速连点、返回再进入、旧请求迟到、异常后重试。禁止引入通用基类 | 中 |
| [x] S07 | 画出 PlaybackMapping、PlaybackSourcePreference、AudioCacheRepositoryImpl 与响度模块的音源选择表。只提取等价的纯判断 | 对照本地、单 P 分曲、多 P、普通与 Hi-Res、缓存缺失、在线优先、音质切换。缓存键、响度身份、曲目 UID 各自保持契约 | 高 |
| [x] S08 | PlaybackEngine.kt、CurrentLyricsSession.kt、DesktopLyricsController.kt 每次仅选一个，先画事件与状态表，核对重复清理、取消和订阅 | 先补时序测试再动实现。覆盖恢复暂停、草稿试听、通知切歌、seek、歌词偏移、横滑频谱连续性。无设备验证或无法区分旧缺陷时仅交报告 | 高 |
| [x] S09 | 汇总与标签的生产净增删、已消除重复点、保留理由和待验证风险，更新受影响专题 | 重跑单测、Lint、Release 和受影响设备用例。核对无数据格式变化、无新增 Lint 错误、无新增警告类别。另行决定发版 | 低 |

## 执行与验收

每轮开始记录 BEFORE 提交。若工作区已有改动，另存起始差异并按增量核算，不能混入已有改动。新增文件也计入，以下统计命令用于文件已纳入 Git 的情况。S02 后先复盘低风险净收益，S06 后再判断是否值得进入音源与状态机。

```bash
export JAVA_HOME=/opt/android-studio/jbr
git diff --check
git diff --numstat "$BEFORE" -- app/src/main
git diff --numstat v0.113.1 -- app/src/main
git ls-files 'app/src/main/java/*.kt' | xargs wc -l | tail -1
./gradlew --offline --max-workers=2 :app:testDebugUnitTest --rerun
./gradlew --offline --max-workers=2 :app:lintDebug
./gradlew --offline --max-workers=2 :app:assembleRelease
```

每轮 Codex 审查完整差异、运行全量单测，并记录测试总数、失败、错误、跳过和相对上轮变化。Lint 与 Release 至少在 S00、S01、S05、S09 和影响资源、API 或混淆时执行。设备用例使用隔离数据，分清本轮实测和历史证据。发现行为漂移、测试回退或数据风险时停在当前轮，只撤回本轮相关改动，保留用户工作。

每轮记录在 docs/review/Sxx.md，包含基线、候选证据、前后调用点、生产与测试增删、收益、保留项、命令结果、剩余风险和审查结论。无值得实施的候选也可以通过。

## DeepSeek Max 单轮提示词

> 阅读 AGENTS.md、docs/CODE_SIMPLIFICATION_PLAN.md 和相关 CP 报告。只处理指定的 Sxx，先核对当前工作区并说明候选等价依据。S00 仅做盘点。其他轮次只实现有明确收益且可验证的精简，补必要测试并编译，单测交 Codex。不得更改数据结构、行为、界面和版本，不提交、不推送、不发布。报告文件、增删行数、删掉的重复规则、拒绝合并的差异、验证情况及遗留风险。完成后停止，等待审查。
