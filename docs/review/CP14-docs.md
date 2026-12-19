# CP14-docs 非 Kotlin 文档与脚本审查

基线 `a253d3ac10309695d93adf039a79772b15276867` | 范围：38 个基线文档/脚本（AGENTS.md、README.md、README_real.md、TODO.md、scripts/*、docs/**/*.md） | 状态：已审有问题（重点冲突 12 组） | 审查人：DeepSeek

只读静态审查：未改其他文件，未运行测试、构建或仓库脚本，未联网、未访问真实凭证。行号按基线 `a253d3a`。截图二进制、`docs/samples/` 数据、Kotlin 源码、工作区未提交的 CP00/01/03/13 修改不在本报告范围；由 Codex 完成截图素材、完整非 Kotlin 台账、构建与汇总。

## 重点冲突证据与建议

| 编号 | 级别/确定性 | 位置与冲突证据 | 建议 |
| --- | --- | --- | --- |
| CP14-D1 | P2 / 高 | `docs/IMPORT_FORMATS.md:39` 称 `mode="multipage"` 当前不支持、导入会返回 Failure；同文 `:108-113` 的多 P 节称按分 P 生成曲目，`BatchImportParser.kt:102-103` 已映射 `MULTI_PAGE`，`AlbumRepositoryImpl.kt:285` 已处理多 P 导入。该文档自称“唯一格式依据”。 | 删除 line 39 的旧限制，改写 `mode` 说明并补批量 JSON multipage 导入/失败回归；避免调用方按旧文档拒绝合法输入。 |
| CP14-D2 | P2 / 高 | `docs/DEBUGGING.md:90-92` 仍指导“HTTP 第三方歌词服务 + `network_security_config` 放行域名”，但 `docs/LYRICS.md:40-43` 已改为网易云 HTTPS 并移除旧明文例外，基线 `app/src/main/res/xml/network_security_config.xml` 仅有 `cleartextTrafficPermitted="false"`。同文 `:119` 仍写 v2 封面 JSON/base64（v3 为 bundle hash，单专辑才可内嵌），`:163-166` 仍推荐 fade through/shared axis，和 `AGENTS.md:127-131`、`docs/MOTION.md:24-26`、`AppNavHost.kt:519-526` 的固定 500ms push/pop 无 alpha 冲突。 | 将歌词网络排障改为 HTTPS/网易云/LRCLIB；归档封面说明指向 v3 规则；删除旧转场选型段落并改为指向 `MOTION.md`。 |
| CP14-D3 | P2 / 高 | `docs/ARCHIVE_LAYOUT_V3.md:1` 标题仍为“提案，未实施”，但 `:3` 声明已实施（v0.10.0），`AGENTS.md:229` 也标为已实施；`:204` 写登录态存于 `EncryptedSharedPreferences/DataStore`，实际 `CookieStore.kt:22-23` 与 `AuthRepositoryImpl.kt:36-37` 均为普通 `SharedPreferences`（与 `DECISIONS.md:92` D8 一致）；`:164` 所称“同时恢复设置”开关无对应实现，当前规则为仅 `REPLACE` 时应用 settings（`LIBRARY_ARCHIVE.md:152`）。 | 标题/状态改为“已实施（v0.10.0，历史设计）”；把安全表改成真实存储与非加密现状，说明不在归档/备份；删除或实现 line 164 开关并同步归档文档。 |
| CP14-D4 | P2 / 高 | `docs/LIBRARY_ARCHIVE.md:132` 写“`trackId` 为主引用、`albumKey+startMs` 回退”，但同文冻结字段表 `:225`、`data/model/LibraryArchive.kt:177`、`docs/DECISIONS.md` D89（歌单域主键统一为 `albumKey+startMs`）均以 `albumKey+startMs` 为主键；`:163` 还把 Room `playlists` 称为“将来”，而歌单已在 v0.21.0 落地（`PLAYLISTS_STATS.md:19,79`）。 | 修正 line 132 与 line 163，明确归档歌单域仍预留/当前忽略导入，而本地 Room 歌单已存在；冻结规范以 §11/模型为准并保持样例测试一致。 |
| CP14-D5 | P2 / 高 | `docs/PAGE_INVENTORY.md:11,26` 称“19 个导航目的地（3 T1 + 16 T2 路由）”，但 `AppNavHost.kt:610-764` 实际注册 17 个 T2 路由模式（含 5 个响度 section 时共 21 个 T2 目的地，加 3 个 T1 共 20 模式/24 目的地），本文件表格本身也列出 17 个模式；`:54` 写封面页只有“波浪进度条”，当前为整曲响度/实时频谱/波浪三档（`SeekVisualization.kt:26`）。`PAGE_INVENTORY.md:87-93` 已登记 v0.65.0 发现页横向 rail 例外，但 `:125,159` 及 `DESIGN_SYSTEM.md:16,61`、`AGENTS.md:114,123`、`UI_ARCHITECTURE.md:7-10,36` 仍称“无 T1/T2 例外/发现页 4 个 BiliSection”。 | 以 `Routes.kt`/`AppNavHost.kt` 重新生成清单和计数；把 v0.65 rail 例外作为唯一口径同步到四份文档（或删除例外并恢复标准模板），并更新封面页进度条描述。 |
| CP14-D6 | P2 / 高 | `AGENTS.md:155-156` 称底栏是“内容层之上的固定高度 overlay（不参与 Scaffold 内容测量）”，但 `:187-190` 明确“不再使用 App 级 Scaffold；底栏属于根 Tab 页面自身（RootTabPage），不再作为全局 overlay”，`AppNavHost.kt:482,488` 也如此注释。另 `AGENTS.md:63` 仍写“Material 3 扁平风格”，与 `:66` 起唯一批准视觉语言 M3 Expressive 的表述并存。 | 保留 187-190 的现行图层模型，删除/重写 line 155 的旧 overlay 描述；把 line 63 改为“历史基线/被 v0.63.0 M3 Expressive 取代”，避免实现者依据旧规则加全局底栏层。 |
| CP14-D7 | P2 / 高 | `scripts/screenshot.sh:4-7` 宣称用法为 `<文件名> [等待秒数] [adb shell 额外命令]`，示例把 `am start ...` 直接作为第二参数，但脚本 `:14-15` 把 `$2` 当 `WAIT`、`:22` 执行 `sleep "$WAIT"`，且全文未使用 `$3`；按示例执行会因非数字 sleep 在 `set -e` 下失败。 | 要么在启动后执行并校验 `${3:-}`，要么删除第三参文档；示例改为完整的秒数参数 `screenshot.sh album 6`（如保留命令则 `screenshot.sh album 6 'am start ...'`），并校验等待时间为非负数字。 |
| CP14-D8 | P2 / 高 | `scripts/release.sh:64-66` 在 tag 不指向 HEAD 时只打印警告仍继续发布，脚本只检查 APK 文件存在（`:56`），不校验 APK `versionName/versionCode` 或构建提交；而 `AGENTS.md:44` 声称“校验 tag 与 APK 后执行 `gh release create`”。tag 指向旧提交时可用当前 HEAD 的 APK 发布到旧 tag。`RELEASE.md:88-91` 还记录了本机账号/remote，`:60` 手动查重未带 `--paginate`。另 `--generate-notes` 跳过无 release tag 的行为未联网验证。 | tag 与 HEAD 不一致时默认失败（确需发布显式 `--allow-tag-mismatch`），或校验 APK 的版本与提交元数据；检查远端 tag 与 `--notes-file` 存在；文档区分“本地 tag 存在”与“产物/提交匹配”。 |
| CP14-D9 | P2 / 中 | `docs/M3_EXPRESSIVE_PLAN.md:1` 标题仍“提案”，`:15` 标“实施中”，`:302-306` 仍把 A/B/C 档、节奏、范围列为待拍板，但 `:16` 已定档 C、P0–P2 多项已落地。`:11` 写“波浪轨道属于历史方案”，而 v0.112.1 已恢复波浪进度条（`CHANGELOG.md:12-15`，`SettingsScreen.kt:912`、`SeekStyle.WAVE`）。 | 将文档标为“主体实施/收尾计划（历史决策已定）”，关闭待拍板项；把 line 11 改为当前三模式并存，并把已完成/延期阶段单列。 |
| CP14-D10 | P2 / 中 | UI 规范文档与现行 D77/D84/D98 脱节：`UI_ARCHITECTURE.md:25` 仍写“AppNavHost 外层 Scaffold 统一处理 insets”，`:183-190` 仍写迷你条可见时内容整体上移；实际 `AppNavHost.kt:482,488` 无 App 级 Scaffold，根 Tab 从迷你条后滚过并用 `LocalMiniPlayerContentInset`，详情用 `LocalPageMiniInset`（`AGENTS.md:178-185`）。`DESIGN.md:18,44` 仍称歌词是第二页（现为队列/封面/歌词三页），`:48` 把歌单/离线缓存列为未做，`:95` 称多 P 不支持且 Track 无 cid。 | 给 `DESIGN.md` 加显著“初版历史设计，非当前规格”并修正仍以“当前”口吻写的段落；同步 `UI_ARCHITECTURE` 的 Scaffold/底部安全区和页面迁移表。 |
| CP14-D11 | P3 / 高 | `docs/DECISIONS.md:4` 要求编号递增且推翻要写“替代”，但 D88 重复两次（material3 1.5.0 / 移除 iOS 肉感）、D89 重复两次（播放页真无缝 / 归档冻结），缺 D55、D67，末尾另有 13 个非 D 小节且 D95–D90 排在 D88/D87/D88/D89 之前；多处旧决策（如 D6 视频播放器、D9 禁毛玻璃、D5 v1 归档）未在正文标替代。 | 不改历史正文的编号引用，新增文首“当前有效决策索引/别名表”与“替代关系”；后续只追加唯一编号，重复 D88/D89 用别名消歧并标注历史。 |
| CP14-D12 | P3 / 高 | `PROJECT_STATUS.md:176` 的 Room 表清单漏 `playlist_entries`（`Entities.kt:152`），`:182` 把整曲响度分析列入 `player/spectrum/`（实际 `player/loudness/` 含 `OfflineAnalysis.kt`）；`PROJECT_STATUS.md:206-217` 文档索引只有 10 条，`AGENTS.md:214-239` 索引漏 6 个专题/历史文档；多处标题版本滞留（PAGE_INVENTORY/UI_ARCHITECTURE v0.31.1、DESIGN_SYSTEM v0.24.0、MOTION v0.14.0、OFFLINE_CACHE v0.27.0、LYRICS v0.28.0、PLAYLISTS_STATS v0.21.0）。真实设备 ADB 串号 `7a7ca1d5` 出现在 `PROJECT_STATUS.md:68`、`PROJECT_HISTORY.md:276`、`docs/screenshots/v079/README.md:10` 和 `DECISIONS.md` D91。 | 更新代码地图与两份索引（注明 active/archived）；统一主题文档标题版本或改用“适用至”说明；脱敏真实设备串号（仅保留型号/Android 版本）。 |

其余较低影响：`docs/DESIGN.md`、`docs/DEBUGGING.md` 等历史残留见逐文件表；`README.md` 未包含“怎么跑”与 `AGENTS.md:207` 的 README 约定不一致；`TODO.md` 首项与已存在三模式进度条关系不清；`RELEASE.md` 本机账号信息、`API_NOTES.md`/`NETEASE_LYRICS_PLAN.md` 的本地脚本路径均属可移植性/时效性备注。

## 逐文件结论（38/38）

| 文件 | 结论 |
| --- | --- |
| `AGENTS.md` | v0.113.0/435 与基线一致、相对链接有效；但 line 155-156 与 187-190 底栏图层自相矛盾，114/123 无例外与 PAGE_INVENTORY v0.65 例外冲突，63 扁平与 66 Expressive 并存，207 README 契约未被满足（D5/D6）。 |
| `docs/API_NOTES.md` | 接口/HTTPS/选流笔记大体与当前代码一致；line 62 仍称短链“可后置”，但 `BiliRepositoryImpl` 已解析而 `ImportScreen:253` 文案仍说不支持，需统一口径；`~/Music/pipeline` 非仓库路径与 gh 已登录属环境备注；无其他发现。 |
| `docs/ARCHIVE_LAYOUT_V3.md` | 标题仍“提案未实施”但 status/v0.10 已实施（D3）；line 204 加密存储与 `CookieStore`/`AuthRepositoryImpl` 的普通 SharedPreferences 不符；line 164 设置开关无实现；其余为历史 v3 设计记录。 |
| `docs/ARCHIVE_SCHEMA_V2.md` | 头部已明确被 v3 取代，历史内容可索引；仅 line 5 把 `LIBRARY_ARCHIVE.md` 描述为 v1 规范（已是 v3），建议改为“当前 v3/历史 v2”；无实质冲突。 |
| `docs/CHANGELOG.md` | 基线 201 个版本标题从 v0.113.0 到 v0.1.0 单调递减、无重复，相对链接有效；v0.112.1 波浪恢复和旧 HTTP 歌词移除记录可反证其他文档旧说法；历史旧功能记录属预期，无发现。 |
| `docs/COVER_THEME_AND_GLOW_PLAN.md` | 基线方案、CP 验收与 v0.101–v0.102.1 记录完整，和当前取色/流光实现/链接一致；建议头部标注“已实施/历史计划”并保留当前实现指针。 |
| `docs/DEBUGGING.md` | Tag/桌面歌词/归档等排障大体可用，但 line 90-92 HTTP 明文歌词指引、119 v2 封面、163-166 旧 Material Motion 已过时（D2）；应清理旧明文/旧转场说法。 |
| `docs/DECISIONS.md` | ADR 覆盖面完整但编号不满足自身规则：D88/D89 各重复、缺 D55/D67、非 D 小节乱序附加，旧决策替代关系不清（D11）；归档歌单 D89 与 LIBRARY_ARCHIVE line 132 有冲突（D4）。 |
| `docs/DESIGN.md` | 初版设计虽 header 声明以新文档为准，但 line 18/44 歌词第二页、48 歌单/离线缓存列未来、95 多 P 不支持且 Track 无 cid、120 旧圆角、150 旧 debug 构建命令仍与当前冲突（D10）；建议标历史并修“当前”措辞。 |
| `docs/DESIGN_SYSTEM.md` | 组件目录与 v0.109.4 盘点大体可用；标题仍 v0.24.0，line 16/61 的“无例外/发现四个 Section”与 PAGE_INVENTORY v0.65 rail 例外及守卫冲突（D5）；守卫概述称 14 条但括号只列 12 类，建议同步例外与计数口径。 |
| `docs/DESKTOP_LYRICS_CONTROLS_PLAN.md` | CP6–CP9 交接/审查证据、版本、APK 校验和文件引用完整，明确 v0.98.0 模拟器验收与未测项；早期字号等已被当前 LYRICS 接续，建议标题注明历史实施记录；无实质冲突。 |
| `docs/DESKTOP_LYRICS_PLAN.md` | CP1–CP5 基线 v0.96.1→v0.97.0 记录与审查结论明确，引用链接有效；首版 18sp/无调色盘等已被后续阶段替代，建议加历史状态头；无实质冲突。 |
| `docs/IMPORT_FORMATS.md` | JSON/CSV/文本块、分割点与本地导入说明大体可用；line 39 “multipage 不支持”直接违背同文多 P 节和源码（D1），是该格式规范的关键错误，应删旧句并补回归。 |
| `docs/LIBRARY_ARCHIVE.md` | v3 冻结规范主体完整、§10/§11 与样例/模型大体一致；但 line 132 歌单主键说法与 line 225/模型/D89 相反，line 163 仍称 Room playlists“将来”（D4）；修正后方可作为唯一依据。 |
| `docs/LOUDNESS.md` | 使用、分析管理、边界和播放诊断与当前响度实现/默认值一致（含 −16 LUFS、整体/逐曲、手动补扫、峰值保护、两音源策略）；链接有效，无发现。 |
| `docs/LYRICS_GLOW_REVIEW.md` | 标注 v0.101.4 待评审与代码未落地一致（CoverGlowTexture 无占比权重、LyricLineRow 无 0.88 试验），无冲突；未进入 AGENTS 索引/决策，建议明确搁置或排期，避免长期悬挂。 |
| `docs/LYRICS.md` | 会话、HTTPS 网易云/LRCLIB、解析/缓存/三页/桌面歌词/管理描述与当前实现一致，链接有效；line 29 “后续桌面歌词”与 line 102 “v0.36 波浪式”属过时措辞（现为三档进度条），建议同步。 |
| `docs/M3_EXPRESSIVE_PLAN.md` | 历史阶段与 v0.103/104 更新在，但标题“提案”/状态“实施中”/line 302 待拍板与已定档 C、已落地阶段冲突，line 11 称波浪历史与 v0.112.1 恢复波浪冲突（D9）；应更新状态并关闭待拍板。 |
| `docs/MOTION.md` | 三页分页、频谱连续性、歌词/动效 token 与当前实现基本一致；标题 v0.14.0 过时，line 30-31 仍写“Scaffold 高度同步”与无 App Scaffold 相矛盾（P3）；建议补版本适用注记。 |
| `docs/NETEASE_LYRICS_PLAN.md` | 明确标“历史实施草案”并指向现行 `LYRICS.md`，CP1–CP4 内容作为历史可保留；仅 `~/Music/pipeline/...` 为非仓库路径，建议注明历史外部参考；无实质冲突。 |
| `docs/OFFLINE_CACHE.md` | 缓存粒度/多 P/线路测速/Hi-Res/取消/进度条/响应边界覆盖完整且与当前实现一致；标题 v0.27.0 滞后于 v0.108.6 内容（P3），链接有效。 |
| `docs/PAGE_INVENTORY.md` | 页面分类、壳、v0.65 rail 例外有价值，但导航目的地/路由计数与 `Routes.kt`/`AppNavHost.kt` 及自身表格不符，line 54 只写波浪进度，line 125/159 又否认已登记例外（D5）；需重新生成清单。 |
| `docs/PLAYER_PAGER_PLAN.md` | 三页目标、队列/封面/歌词顺序、频谱生命周期和验收与现行实现及 D98/D99 一致；8 行短文无状态/基线，建议标“已完成”并补版本。 |
| `docs/PLAYLISTS_STATS.md` | 歌单/统计 Room 模型、统计规则、用户数据备份字段与 `UserDataBackup.kt`/实现一致，明确不入音乐库归档；标题 v0.21.0 落后于 v0.22.0 内容（P3）；与 LIBRARY line 132 冲突归 D4。 |
| `docs/PROJECT_HISTORY.md` | 明确为历史交接/验证记录，文件与截图引用有效；“旧版待办”仍含 HTTP 第三方歌词等已失效项并自标未复核（建议归历史），真实设备串号需脱敏（D12）；无其他新冲突。 |
| `docs/PROJECT_STATUS.md` | v0.113.0/435/依赖版本与基线一致；line 176 漏 `playlist_entries`、182 错置响度包、206-217 索引不全、68 有设备串号（D12）；基线后 CP00 取消占位曲清理时需同步 line 103 及相关“当前行为”文档。 |
| `docs/RELEASE.md` | 脚本参数、查重流程、手动删重复 release/验证步骤与 `release.sh` 基本一致，链接有效；line 88-91 本机账号/remote 易过期、line 59 手动列表缺 `--paginate`；自动 notes 外部行为未联网验证；与 AGENTS 的 tag/APK 校验措辞需统一（D8）。 |
| `docs/screenshots/v0781/README.md` | 标题、版本、对照文件引用全部存在，p 值误差/局限说明完整；未发现冲突。 |
| `docs/screenshots/v078/README.md` | 标题、版本、对照文件引用完整，已注明模拟器与对比局限；未发现冲突。 |
| `docs/screenshots/v079/README.md` | 已明确历史且 D90 被 D91 取代，文件/环境/预期齐全；line 10 含真实设备 ADB 串号建议脱敏（D12）；截图内容/隐私由 Codex 素材核查。 |
| `docs/TESTING.md` | v0.113.0 435 项按目录计数与基线静态 `@Test` 计数逐项一致（91/107/42/44/14/29/23/25/2/15/16/16/11），命令与分工准确；无发现。 |
| `docs/UI_ARCHITECTURE.md` | 页面分类/模板/动效摘要仍可用，但 line 25 称 AppNavHost Scaffold、line 183-190 旧全局底部上移安全区，与 D77/D84 及当前 `LocalPageMiniInset`/根 Tab 滚动不符，迁移表仍 v0.12（D10）；需同步。 |
| `README.md` | 9 行定位/致谢与 3 个链接正确，但缺“怎么跑”的构建/启动命令或 README_real 运行入口，未满足 AGENTS:207 对根 README 的约定；建议补快速开始指针。 |
| `README_real.md` | 安装、播放、响度、三种进度条、歌词/桌面歌词、离线/缓存、备份与构建排障与当前功能一致，链接有效；未提“点封面进入歌词”不构成冲突；无发现。 |
| `scripts/emulator.sh` | 基本 start/stop/status 流程存在；硬编码 SDK fallback、只识别 `emulator-5554`、未校验目标 AVD、多设备 stop 仍打印 stopped（P3）；建议按目标 serial/AVD 校验并处理 adb 失败。 |
| `scripts/release.sh` | 版本解析/产物存在/tag 存在/查重/notes 分支齐全；但 tag≠HEAD 仅警告、不校验 APK 与 tag/提交一致（D8），本地 tag 未核远端、`--notes-file` 未预检；建议收紧发布门禁。 |
| `scripts/screenshot.sh` | 文档/示例的第 3 参 adb 命令未实现且示例把命令错放等待秒数位，会触发 `sleep` 失败（D7）；另有硬编码 SDK 路径和输出直接落截图根目录，建议修参数并校验 WAIT。 |
| `TODO.md` | 仅 3 项；历史截图清理和 AlertDialog/Slider backlog 仍有效；首项“按 SPICaMusic 样式改进度栏”与已落地三模式进度条/M3E 方向关系不清、无优先级/日期（P3），建议改写为具体验收目标或归档。 |

## 覆盖与交接

- 覆盖：38/38 基线文件均审阅；长文档按标题/版本/关键段落索引（CHANGELOG 201 个版本标题与顺序、DECISIONS 100 个小节/重复编号与缺失编号、PROJECT_HISTORY 与两个桌面歌词计划按阶段/证据索引）。静态检查 Markdown 相对文件链接/内部锚点 0 缺失；`docs/CHANGELOG.md` 与 `docs/TESTING.md` 的版本/测试计数均与基线一致。
- 未验证：未运行测试/构建/Lint/脚本/模拟器/真机/gh/网络；`scripts/release.sh --generate-notes` 的 GitHub 外部行为、截图视频内容与真实发布流程未验证；Kotlin/samples/截图二进制不在本报告。
- 基线后集成提醒（不计入基线发现）：工作区已有 CP00/01/03/13 未提交修复；若合入 CP00 删除旧占位曲启动清理，需同步 `DESIGN.md:13`、`DEBUGGING.md:136`、`PROJECT_STATUS.md:103`、`DECISIONS.md` D3 等“当前行为”描述（CHANGELOG 历史记录保留）；同时重跑测试并更新 AGENTS/TESTING 的测试计数。
