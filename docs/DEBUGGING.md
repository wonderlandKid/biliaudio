# 排障手册

> 遇到问题先看这里；诊断日志在 **设置 → 诊断与维护 → 诊断日志**（可复制/导出），
> 真机也可 `adb logcat -s BiliDiag`。

## 1. 诊断日志（Diag）说明

- 实现：`util/Diag.kt`；内存环形（最近 3000 行）+ Logcat tag `BiliDiag`；设置页可查看/复制/导出/清空。
- **开关**：设置 → 诊断与维护 →「记录诊断日志」Switch，**v0.58.0 起默认开启**（关闭后不记录/不打印，
  立即生效并持久化；历史日志仍可查看/导出）。反馈问题前请确认开关为开启状态。
- 日志格式：`MM-dd HH:mm:ss.SSS +进程运行ms [Tag] 内容 (线程)`。
- 预算：环形缓冲只有 3000 行，所以日志只记**状态跃迁/阈值跨越/失败**；拖拽、进度条等高频链路
  一律去重（`settle`/`drag` 每次手势最多几条），禁止逐帧、禁止 position tick。
- 隐私：不记录 Cookie / 账号 / 二维码 key / 完整签名 URL 等敏感信息。
- Tag 含义：

| Tag | 覆盖内容 |
| --- | --- |
| Relay | 接力配置、目标专辑和离线限制。结合 Play 的 queue ENDED 和 startQueue 判断是否实际接力 |
| `App` | 启动（版本/设备）、前后台切换、通知权限结果、旧数据清理 |
| `Api` | B 站接口请求（path、HTTP、耗时、重试）；搜索 WBI 失败降级 / 疑似风控结论 |
| `Resolver` | 播放流解析：缓存命中、音频清晰度/码率、CDN host、耗时；登录态变化清缓存 |
| `Loudness` | [播放增益与输出电平](LOUDNESS.md)，按专辑和曲目 ID 关联 |
| `Play` | 播放引擎（原 tag `PlaybackEngine` 已统一为 `Play`）：播放/暂停/上下首/seek/跳队列/播放模式、队列与裁剪映射、BUFFERING/READY/ENDED、playWhenReady（音频焦点丢失/耳机拔出）、错误重试、准备失败；**上次会话恢复**（`session RESTORE/RESUME/SKIP/FAILED`）；`startQueue … preShuffled/ids` 记录新队列类型与顺序；FLAC 输入缓冲/降级使用 `flac input buffer`、`audio codec FLAC buffer too small; recover standard quality` |
| `Album` | 专辑名称和艺术家的保存成功或失败 |
| `Service` | 后台播放服务：onCreate/MediaSession 建立/taskRemoved/onDestroy/拉起失败 |
| `Auth` | 启动登录态、refresh 结果（含网络失败保留缓存）、扫码阶段（WAITING/SCANNED/EXPIRED/SUCCESS）、退出登录；只记状态与布尔值 |
| `Shell` | 导航壳：路由/Tab 切换、底栏高度、IME/mini inset、返回键、播放器展开/收起（settle/drag）、**progress 卡死告警** |
| `Surface` | 播放器卡片阶段（`card phase=compact/moving/expanded`），阶段变化才记录 |
| `NowPlaying` | 播放页：封面页 ↔ 歌词页、歌词页返回、播放列表面板开关（`playlist panel OPEN source=button/swipe`）、空态、标题布局交接（`heading layout=compact/expanded`）、实时频谱采样会话启停（`spectrum live session START/STOP`）与采样间隔告警 |
| `Theme` | 全局主题种子色（封面取色/取色失败） |
| `Settings` | 设置持久化失败、归档/用户数据导入导出失败 |
| `Stats` | 听歌统计落库失败、发现预览口径与详情榜单切换（`source=button/tab/swipe`） |
| `Lyrics` | 歌词：自动匹配（`auto matched`）、在线搜索失败、解析失败、手动选源/本地导入、关闭/恢复；位置离散事件使用 `clock reanchor seq/pos`，只在序号变化时记录。专辑导入用 `album folder ready` 查看授权后的曲序，用 `album import confirmed` 确认保存 |
| `LyricsApi` | 在线歌词接口请求（HTTP 失败/解析异常，失败静默返回空列表） |
| `DesktopLyrics` | 桌面歌词窗口：控制器启停、悬浮窗授权/AppOps 变化、屏幕/锁屏、show/hide 原因、添加失败退避、锁定/位置更新失败、播放 end/stop/error；键盘避让记录 `ime inset bottom=…`、`press/drag cancelled by ime` |
| `Cover` | 自定义封面：图片下载/保存、DB 更新（albumId/path） |
| `Import` | 专辑导入（BV/批量/文本/本地文件夹）输入、条目数、耗时、失败原因；本地艺术家目录逐张结果；分割点文本解析统计 |
| `Archive` | 归档导入/导出（模式、条目统计、自动备份路径） |
| `AudioCache` | 离线缓存下载（CDN 线路测速、滑动窗口低速换线、本地写入失败终止、取消）/跳过/失败、缓存管理删除 |

### 1.1 播放器表面 / 迷你条排障（v0.57.0 起重点补充）

先按下面顺序看日志（`Shell` + `Surface` 两组）：

1. **播放时迷你条突然弹出**：检查 `PlayerSurfaceLayer` 中按当前曲目控制的 `AnimatedVisibility` 与
   `BiliMotion.MiniPlayerEnterMs`。
2. **拖动后停在半展开**：核对 `[Shell] drag START/STOP` 与 `settle START/END` 是否成对。
   `[Surface] card phase=moving` 后应回到 `compact` 或到达 `expanded`。
   `[Shell] WARN progress stranded` 表示手指已松开且归位动画也已退出。
3. **中途叠影、封面变形或元素越界**：在开始、半程和接近全屏的位置停住手指，检查紧凑行重排为
   全屏布局的过程。卡片边界和裁剪在 `PlayerSurfaceLayer`。封面经标题时会短暂盖住文字，路径由
   `playerCoverBounds` 在两个布局端点间插值，始终保持正方形。
4. **歌词页恢复或返回异常**：从歌词页按返回时，应看到 `card phase=compact`，重新展开时仍为歌词页。
5. **冷启动没有恢复上次播放**：看 `[Play] session RESTORE …` / `session restore SKIP/FAILED`：
   - 没有 `session RESTORE` → 本地没有会话（首次安装/之前从未播放/被清除数据）；
   - `SKIP: album missing` → 上次专辑已被删除，会话自动清空（符合预期）；
   - 有 `RESTORE` 但点播放不续播 → 看 `session RESUME` 与随后 `startQueue … startPos=…ms`；
     若 `RESUME` 后报错，多为音频流解析失败（看 `Resolver`/`Api` 日志）；
   - 会话保存是 5 秒节流 + 暂停/切歌/seek/播完立即保存；强杀前最后几秒进度可能丢失属预期。
6. **从歌词页滑回封面页后第一次点控制键没反应**：v0.95.2 由实际控件接收点击。回滑中点击已入屏的播放键时，检查 `[NowPlaying] play tap during pager settle` 与播放引擎的状态变化。
7. **响度不一致**。检查 [Loudness] 的来源、参考响度、fallback 和 appliedDb。整体归一默认等待整组完成，调整策略后重新开始队列。
   若同时中断播放，看 `player ERROR` 的错误码和 `audio retry` 的 `from` / `to`。1004 会优先用已打开的来源重试一次，`runtime cause` 记录异常类型和栈帧。
8. **字段含义**：`progress` 0=迷你条、1=全屏；`v` 为松手速度（px/s）；`rule=velocity|projected`
   表示展开/收起是按速度还是按预测位置判定；`source=click|drag|back|switchTab|trackCleared`
   表示这次收敛由谁发起；`settle END 的 reached/forced` 可看出 spring 是否真正跑到目标。

9. **通知栏缺少切歌按钮**：看 `[Service] notification skip` 的 `hidePrevious` / `hideNext`。顺序播放的首曲隐藏上一首、末曲隐藏下一首。列表循环时首尾可互相跳转。
10. **手表或耳机无法切歌**：先播放至少两首组成的队列，在队列中间用设备切歌。`[Service] session skip previous/next` 表示指令已到手机的媒体会话，随后可看 `[Play] transition` 是否切换了曲目。
11. **本地专辑无法播放**：授权或音频引用出错时，在「专辑详情 → 更多 → 重新授权原文件夹」选择原专辑目录或艺术家目录，再按播放重试。找不到原文件时，检查文件是否移动或改名；解码失败时，检查音频是否损坏或格式是否受支持。移到新目录的专辑可按新目录导入。
    艺术家目录批量导入后，结果会列出未导入的专辑和原因；可单独选择失败的专辑目录重试。日志 `[Import] local folder imported=...` 汇总成功/跳过/失败数量。
    诊断日志 `Play` 的 `local audio ERROR` 记录专辑 ID、队列位置和错误码。
12. **播放渐变与流光**：手动暂停时查看 `[Play] pause fade` 及随后 `playWhenReady=false`，检查 `[Surface] glow resume/paused`、`glow static animations=off` 及相位。若背景始终显示占位色，查看 `[Theme] cover appearance unavailable`；成功加载后有 `cover appearance updated neutral=...`。
13. **队列切页异常**：从封面右滑或点击队列按钮检查 `[NowPlaying] page=queue`。连续点歌只应出现 `cmd jump queueIndex`，不应切回封面。按返回应出现 `card phase=compact` 并保留 `page=Queue`。

## 2. 歌词相关

按 `BiliDiag` 里 `[Lyrics]` / `[LyricsApi]` 日志判读：

1. **自动匹配不到歌词**：看 `[Lyrics] auto matched uid=... source=...` 是否出现；
   - 没有 `auto matched` → 看 `[LyricsApi] 网易云搜索/取词`（接口不可达/超时）或候选为空（曲名清洗后搜不到）；
   - `[Lyrics] try album lyrics search` 表示已用曲名和专辑补搜；查看 `[LyricsApi] LRCLIB album search` 的 HTTP 错误或异常类型。
   - 有候选但 `没有匹配到合适的歌词` → 标题/时长相似度低于阈值（宁缺毋滥），
     在歌词页右上角「歌词来源」面板手动选择，或导入本地歌词；
   - 曲名清洗规则见 `data/lyrics/LyricsText.cleanTitle`（去「01、」等分曲序号，保护「7 Years」类真实歌名）。
2. **歌词解析失败/空白**：`LyricsParser.detectFormat` 识别 LRC/YRC/AMLL-TTML/纯文本；
   解析不出行时 `[Lyrics] stored lyrics parse empty ... will search online`；本地导入会校验扩展名+内容。
3. **歌词错位**：歌词页右上角偏移面板 ±0.1s/±0.5s 调整（正数=歌词提前），会持久化到 Room `lyrics.delayMs`。
4. **关闭歌词后想恢复**：来源面板 →「恢复自动匹配」（清快照后重新在线匹配）；
   快照仍在 Room `lyrics` 表（按 trackUid），不需要重装。
5. **在线歌词请求失败**时，先核对网易云 HTTPS 请求和 LRCLIB 补查结果，区分无候选、无同步原文和网络失败。无需增加明文网络例外。详见[歌词说明](LYRICS.md)。

> 逐字 KaraOK（YRC/TTML）在真机尚未用逐字源验证；在线源目前是 LRC（行级时间轴），逐行高亮正常。

## 2.0 桌面歌词

按顺序检查 `DesktopLyrics` 日志与系统状态：

1. 设置开关是否开启；开关默认关闭，且只在 API 26+ 显示。总开关/锁定/位置是设备本地 `biliaudio_settings`，不随归档恢复。
2. `Settings.canDrawOverlays` 与 AppOps `SYSTEM_ALERT_WINDOW` 是否为 allow；拒绝或撤权后窗口会释放歌词消费者并隐藏。
3. 窗口只在 App 后台、屏幕交互、未锁屏、同曲有当前行且 `isPlaying`（或同曲窗口已显示后暂停/缓冲）时显示。看 `window show/hide reason=...`。
4. 无窗口时确认播放状态：`playback ended/stopped/error` 都会 hide，恢复播放后重新 show。
5. 拖动/锁定异常看 `window update FAILED`、`window remove failed`；位置用系统安全区域（`safe=...`）保存，旋转/大字号后应重算。
6. 轻点未锁定的歌词后核对 `palette expanded/collapsed`。调色盘随屏幕边缘选择上方或下方，正文布局保持不变。媒体卡片按关闭、开启、锁定循环，设置里的锁定开关可以直接解锁。字号及颜色从调色盘调整，背景遮罩在设置中开关。
7. 锁定穿透依赖 `InputManager.getMaximumObscuringOpacityForTouch()`：日志 `threshold=... lockedAlpha=...` 的 alpha 必须不高于阈值；低于 0.1 的阈值不会被抬高。长句滚动应随播放暂停、恢复和快进，遇到不同步时先检查歌词源时标和偏移。

## 2.1 自定义封面相关

- 换封面流程：导入预览/专辑详情 → 换封面 → 网易云搜索 / 相册选择 / 恢复 B 站原始封面。搜索无结果可去掉 UP 主名，只搜专辑标题。
- 日志（tag `Cover`）：
  - `search results=N` 为候选数，失败只记操作和异常类型，不记查询词。
  - `cover download bytes=N`：图片下载；失败会记录异常；
  - `save cover album=X bytes=N path=..jpg`：解码压缩保存到 `files/covers/`；
  - `update album=X cover=<bilibili>`：恢复 B 站封面（本地文件路径被清空）。
- 现象「换了封面没变」：先看 `Cover` 日志是否有 `update`；若专辑详情一直显示旧图，检查
  `coverLocalPath` 文件是否存在（App 更新/清数据会丢 files 目录，但归档可恢复）；
  `album.coverUrl` 仅作远程兜底，本地文件优先。
- 归档备份封面：v2 导出 JSON 的 `cover` 对象（MIME/SHA-256/原始字节 ≤2MB）；导入时校验 hash、自动保存并更新；
  非法/超限 base64 会被忽略、不影响导入（见 LIBRARY_ARCHIVE.md）。

## 3. 导入相关

- **导入后没有曲目**：未填分曲文本时按设计就是「未分割专辑」（0 首，播放时整张播放）；
  在分曲编辑里手动添加或「文本导入」即可。
- **文本识别不到/识别少**：检查格式是否属于三种支持格式（见 IMPORT_FORMATS.md），
  日志 `[Import] splitText parsed=N skipped=M`；无法识别的行会在 UI 提示。
- **导入失败/视频不存在**：B 站 view/playurl 返回非 0 code（视频失效、审核、需登录）；
  UI 会展示中文原因，日志有 `[Api]`/`[Import]` 详情。
- **搜索不到/被风控**：B 站搜索接口风控较严（-412/-352 或返回无 video 分组），
  UI 会给可重试错误；可稍后再试。日志 `[Api] GET /x/web-interface/wbi/search/type ...`。
- **归档导入**：
  - 合并模式：`bvid+page` 匹配，存在则更新元信息+分曲，不存在则新建（新建需要联网补 B 站信息）；
  - 仅更新分割点：只替换已存在专辑的分曲，不会新建；匹配不到会跳过；
  - 覆盖全库：先自动备份到 `files/backups/`（保留 10 份）再清空导入，报告里有备份路径。
- **旧版占位曲**：v0.4.0 启动自动清理（单曲、0→总时长、标题=专辑名）；日志 `[App] legacy placeholder cleaned=N`。
- **数据库升级**：v0.5.0 Room v1→v2 仅 `ALTER TABLE albums ADD COLUMN coverLocalPath TEXT`，
  升级保留原有专辑/分曲（真机与模拟器均已实测）；升级失败日志中会出现 Room 异常，可直接看到 SQL 问题。

## 3.5 归档目录形态（SAF）排障

- 设置 → 备份与恢复 → 目录归档：
  - 「导出到文件夹」用系统文件夹选择器；**选择后还会弹一次「允许访问文件」确认，需点 ALLOW**，
    否则不会写入任何文件；
  - Android 10+ 限制直接使用 Download 根目录（提示 Can't use this folder）→ 新建子文件夹再 USE THIS FOLDER；
  - 导出目录结构：`biliaudio-library.json` + `<艺术家>/<专辑>/album.json` + `segments.json`；
  - 导入时递归读取 `*.json`（深度≤8、≤3000 文件、单文件≤8MB），未知文件忽略；选父目录也可以；
  - 导入模式：合并（默认）/ 仅更新分割点 / 覆盖全库（先自动备份；目录无有效专辑时拒绝清库）；
  - 失败提示：空目录/无 json →「没有找到可导入的归档文件」；坏 JSON 会进 parseErrors 但不中断其它专辑。
- 目录导入导出日志（tag `Archive`）：文件数、模式、耗时、created/updated/failed；UI 结果对话框也有统计。

## 3.6 音乐库索引/艺术家

- 分组基于 `android.icu.text.AlphabeticIndex`（中文拼音桶）；若发现中文分组不对，检查是否误调了
  `setMaxLabelCount()`（ICU 77 会稀疏标签集，导致拼音错位，v0.6.0 已踩坑）；
- B 站标题「【官方 MV】」等前缀会被跳过再分组；若新增前缀类型导致全落 `#`，在 `LetterIndex` 的装饰符集合里补充；
- 艺术家封面取该艺术家第一张专辑封面（按仓库专辑顺序）；点艺术家进入详情页。

## 3.7 动效（转场）排障

- 所有转场 token 在 `ui/theme/Motion.kt`（BiliMotion），转场实现集中在 `ui/navigation/AppNavHost.kt`；
  页面内不要写散落的 `tween(...)` 进入动画（v0.6.2 已移除 PageEnterAnimation，避免双重动画/闪白）。
- 页面类型选择标准（Material Motion）：顶级 Tab=fade through；有层级关系页面=shared axis X；
  上下展开（播放页）=shared axis Y；沉浸覆盖层=fade；可交互尺寸变化=spring（M3 standard spatial）。
- 若切页出现「两页同时清晰叠影」：通常是旧页 exit 用了 None 或与新页 alpha 未分段/重叠过多；
  若出现整页空白：检查是否只让新页从 alpha=0 淡入而旧页已先移除（v0.6.1 的问题），当前实现保留了 50~60ms 交叉重叠。
- 系统「动画时长缩放/移除动画」由 Compose 平台层处理；若整机动画被关闭，转场会接近瞬时完成，属预期。

## 4. 构建 / IDE

### Android Studio 点 Run 报 `Activity class {com.example.bilibiliplayer/...} does not exist`

原因：项目最初向导包名是 `com.example.bilibiliplayer`，后来改成 `com.wonderlandkid.biliaudio`，
IDE 的 Gradle 模型缓存/运行配置没刷新（自动同步可能被关闭）。

修复顺序：
1. **File → Sync Project with Gradle Files**，完成后再 Run；
2. 仍报旧包名：Run → Edit Configurations… → 选 `app` → General → Launch Options 选 **Default Activity**
   （或 Specified Activity 填 `com.wonderlandkid.biliaudio.MainActivity`）→ Apply；
3. 还不行：File → Invalidate Caches / Restart；或删掉该 Run Configuration 重新创建；
4. 建议开启：Settings → Build, Execution, Deployment → Build Tools → Gradle →
   「Reload project after changes = Any changes」；
5. 命令行绕过：`adb install -r dist/biliaudio-vX.Y.Z-debug.apk && adb shell am start -n com.wonderlandkid.biliaudio/.MainActivity`。

### Gradle 下载发行版超时

`services.gradle.org` 会 307 到 GitHub（本机 GitHub 连通性曾受限）。wrapper 已改为腾讯镜像：
`gradle/wrapper/gradle-wrapper.properties` 里 `distributionUrl=https\://mirrors.cloud.tencent.com/gradle/gradle-<ver>-bin.zip`。
新建项目若又指向官方地址，改这一行即可（阿里云备用：`https://mirrors.aliyun.com/macports/distfiles/gradle/`）。

### 模拟器

- AVD：`biliaudio_api36`（API 36 x86_64，KVM）；`scripts/emulator.sh start|stop|status`。
- 截图：`scripts/screenshot.sh <name> <wait>` → `docs/screenshots/<name>.png`。
- 注意：模拟器偶发 SystemUI ANR / 软解慢，真机数据更有参考价值。

## 5. B 站接口/登录

- 接口需带桌面 UA + `Referer: https://www.bilibili.com`；**媒体流不带 Referer 会 403**。
- wbi 签名（`WbiSigner`）：nav 的 `wbi_img` 取 key，mixin 重排后 `w_rid=md5(query+mixinKey)`；
  实现在 `data/net/WbiSigner.kt`，单测覆盖固定向量。
- 登录态校验：带 Cookie 请求 `/x/web-interface/nav`，`code=0 && isLogin=true`；`-101` 未登录。
- 扫码登录：`qrcode/generate` 拿 url 生成二维码 → 轮询 `qrcode/poll`（86101 未扫 / 86090 待确认 /
  86038 过期 / 0 成功，成功时从响应头 Set-Cookie 落盘）；成功路径需真实账号验证。
- 风控：412/-352 会出现「请求被风控」；搜索接口尤其敏感；已有限速/重试/错误提示。
- 播放 URL 约 2 小时有效，缓存 30 分钟；Cookie 变化自动清缓存；播放失败自动重试一次，选用在线来源时强制刷新 URL。

## 6. 常见检查清单（提交前）

```bash
JAVA_HOME=/opt/android-studio/jbr ./gradlew clean :app:assembleDebug :app:testDebugUnitTest
# 确认 BUILD SUCCESSFUL、tests 全绿
# 检查 git status 无未跟踪构建物/密钥；dist/ 不提交
```

### 1.8 v0.99.0 新增排查点

- **桌面歌词被键盘盖住/不恢复**：看 `[DesktopLyrics] ime inset bottom=…` 是否在 0 与键盘高度间变化；出现 `press cancelled by ime` 或 `drag cancelled by ime` 表示手势被取消。键盘关闭后应回到保存位置；若不动，检查 window metrics 是否被 ROM 限制或窗口更新失败。
- **控制中心封面角标**：确认角标是否为圆形播放/音符小图标，还是桌面歌词按钮（字幕/锁）。媒体通知小图标见 `dumpsys notification` 的 `icon=Icon(...)` 与 APK 资源表；v0.105.0 应为 `ic_stat_biliaudio`，不是 `media3_icon_circular_play`。
- **艺术家随机播放顺序**：`[Play] playShuffledSongs` 后看 `startQueue … preShuffled=true ids=…`；随机模式下下一首应按该 ids 顺序前进。普通专辑/歌单入口应显示 `preShuffled=false` 并恢复默认随机序。
- **Hi-Res 卡在开头**：看 `[Play] flac input buffer x->y` 是否提升到 1 MiB；仍报输入缓冲不足时看是否出现一次 `codec recovery prepare standard quality` 与 `Resolver … forceStd=true`，并确认不会重复恢复。

### 播放键和顶部加载提示（v0.102.1）

正常预读期间 Media3 仍能播放，onIsLoadingChanged 不再写入播放等待状态。全屏未播放且处于队列准备或实际缓冲时，连续等待 350 毫秒才记录 loading hint visible 并显示顶部细条。结合 Play 的 BUFFERING、READY、playWhenReady、cmd seek 和错误日志判断是否真实中断。暂停拖动可进入缓冲，按钮应保持播放图标。播放状态下拖动，按钮应保持暂停图标。收听统计与歌词时钟仍按实际播放状态运行。

### 手动响度分析与锁屏

检查 BiliDiag 的 `loudness manual service started`、`UI background`、`loudness scan stopped` 和 `manual service stopped`。锁屏时用 `adb shell dumpsys power` 确认 Asleep 和 BiliAudio:ManualScan 部分唤醒锁，结束后应有 REL 记录。

若亮屏时也立即失败，且 tailUs 等于完整曲长，检查源文件首包时间戳。API 36 模拟器上 FFmpeg 生成的 AAC/M4A 首包为 −23.22 ms，出现 missing=9000/9000，使用 -c copy -use_editlist 0 重新封装后成功。疑似 WaveDecoder 把负时间戳判为流末尾，尚未修复。
