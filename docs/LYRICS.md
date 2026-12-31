# 在线歌词（v0.28.0，SPICaMusic 方案）

当前维护入口见 [项目交接](PROJECT_STATUS.md)。每次在线查询使用独立的 LyricsSearch，内部持有候选、格式和质量评分。CurrentLyricsSession 负责切歌取消、结果归属和写入。排查没有歌词时先区分本地读取失败、确实无记录、在线请求失败和无匹配。读取失败不能当作空记录触发自动联网。

> 背景：v0.27.0 按用户要求**移除「看歌词视频」功能**（不再播放 B 站原视频），
> 歌词页改用**真实歌词**；方案参考 [SPICaMusic_Android](https://github.com/yangSpica27/SPICaMusic_Android)
> 的多来源歌词实现（在线搜索 → 本地快照 → LRC/YRC/AMLL-TTML 解析 → 逐行/逐字高亮 + 时间偏移）。

## 1. 数据流

```
正在播放的 Track（uid/title）
  │
  ├─ 读 Room `lyrics` 快照（按 trackUid）
  │    ├─ suppressed → 显示「已关闭歌词」
  │    └─ 有原文 → LyricsParser.parse → 歌词页
  │
  └─ 无快照 → 自动在线匹配：
       LyricsText.cleanTitle(标题)            // 去「01、」「专辑_01_」等前缀
       → LyricsApiClient.search(title, artist) // 歌手辅助搜索
       → 按需补搜原始标题、专辑与纯曲名，合并候选
       → LyricsMatcher.rank(候选, 标题, 曲目时长, 版本, 专辑, 歌手, 歌词质量)
       → 未确认同曲、同专辑且时长接近时，用曲名和专辑补查 LRCLIB
       → 命中 → save(isManual = false) 落库 → 解析展示
       → 未命中/失败 → 「暂无歌词」+ 手动选源/本地导入
```

### 1.1 当前曲共享会话（CP2 起）

- `player/lyrics/CurrentLyricsSession`（`AppContainer.currentLyrics`）是进程内唯一的当前曲歌词读取方：页面按可见生命周期（STARTED）通过 `acquire()/close()` 注册消费者，第一个消费者激活跟踪与加载，最后一个退出后停止跟踪但保留状态可读；Home/锁屏/收起后不会在后台为切歌发起在线匹配；
- 页面与后续桌面歌词只订阅同一份 `uiState`/`playback`，不各自搜索/写库；来源偏好、手选在线、偏移、关闭/恢复统一由会话处理；
- 管理页等外部本地歌词变更仍通过 `localLyricsUpdates` 通知：有消费者时立即重载，无消费者时只记脏，下次激活再补；
- 切歌按完整曲目身份（存储键、trackId、起点、标题、时长等）取消旧的加载和搜索。LatestTask 在主线程先登记新任务，再取消旧任务并启动。publish 在更新前确认任务仍有效。文件导入返回时另外核对原目标。空 UID 历史曲目的新自动匹配/手动在线/单曲导入/专辑批量导入/本地专辑 sidecar 统一写在 `track:<id>`（`data/lyrics/LyricsKeys.kt`），旧 `album:<id>` 行只回退用户资产（本地导入/手动选择/已关闭），旧共享自动行直接忽略；
- 自动重新匹配在线歌词时沿用已有记录的时间偏移，避免替换空结果后重置校准。
- 本地导入在发起时绑定目标曲目并携带当时的偏移；文件选择/读取期间切歌则取消并提示，不会把 A 的文件写到 B；单曲/专辑批量导入使用同一 own key；
- 手选在线遇到旧共享本地行时，先把本地原文复制到本曲 own key，再缓存候选/偏好；不解除旧共享行的关闭状态；
- 来源偏好按 own key 存；旧 `album:<id>` 偏好只对当前读到的旧共享行生效，本曲 own 本地行（含批量导入）不继承；
- 定位统一走 `data/lyrics/LyricsTimeline`（曲内位置 + 偏移、首行前无可显示行、同时刻取最后一行）与 `LyricsClock`（250ms tick 间插值，暂停不外推）；播放页与桌面歌词使用同一套有效时间；
- 播放页只有在 `LyricsUiState.trackId == LyricsPlaybackState.trackId` 时才渲染歌词和响应点行跳播；切歌瞬间显示加载而不是上一首的行。

## 2. 在线歌词源

- 首选网易云网站 HTTPS 接口。先用 `/api/cloudsearch/pc` 查询歌曲 ID 和专辑封面，未得到有效歌曲时回退到 `/api/search/get`，再用 `/api/song/lyric` 按 ID 取同步原文和译文。每次搜索最多取五首候选，纯音乐和无同步正文的响应跳过。
- B 站专辑艺术家可能是 UP 主，自动查询会向网易云发送曲名、歌手，必要时也发送专辑名并尝试纯曲名。结果仍按现有曲名、时长、专辑和现场版本规则匹配，必要时通过 [LRCLIB](https://lrclib.net/docs#search-for-lyrics-records) 补搜。
- 网易云译文优先精确匹配，再按最近的原文行一对一配对（≤300ms，等距跳过）。至少四行、行数相同且无精确命中时，检测稳定的整体偏移（≤1.5s，偏差≤60ms）。不同来源之间不拼接译文。网易云网站接口可能调整，取词失败在 `LyricsApi` 记录，不阻塞播放，仍可使用本地导入。
- 旧第三方歌词服务的 HTTP 明文例外已移除。已保存的歌词继续从本机快照读取。

## 3. 格式解析（`data/lyrics/LyricsParser.kt`）

自动识别四种格式（`LyricsParser.detectFormat`）：

| 格式 | 识别特征 | 解析器 | 逐字 |
| --- | --- | --- | --- |
| AMLL / TTML | `<?xml` / `<tt` / TTML 命名空间 | `AmllParser`（保留多语译文、Ruby 正文及时间、和声时间范围。无主唱时显示和声文字。不建立演唱者、罗马音、注音及平台元数据模型） | 是 |
| YRC | 行首 `[行开始,行时长](字开始,字时长,空格数)` | `YrcParser` | 是 |
| LRC | `[mm:ss]` / `[mm:ss.xx]` 时间标签 | `LrcParser`（含增强型 `<mm:ss.xx>` 逐字、同时间戳翻译合并、逐字错位降级） | 视源而定 |
| 纯文本 | 无时间标签 | 内置纯文本兜底（每行一句，`isSynced = false`） | 否 |

普通 LRC 的同一句可以有多个前置时间标签。应用会在每个时间点显示同一句，并按整首歌的时间排序。

- 解析结果统一为 `ParsedLyrics(lines: List<LyricItem>, isSynced, parseError)`；
- `LyricItem.NormalLyric` = 整行歌词（可带翻译）；`LyricItem.WordsLyric` = 逐字歌词
  （`WordWithTiming` 每个词有 start/end）；
- 无时间轴（`isSynced = false`）时歌词页静态展示，不高亮、不自动滚动、不可点行跳转。

## 4. 自动匹配（`data/lyrics/LyricsMatcher.kt`）

- 标题归一化：全角转半角、小写、去 `feat./ft.`、去括号后缀（Live/伴奏/版等）、去噪音词、去标点空白；
- 自动匹配要求归一化曲名相同，或曲名前后仅多出候选歌手名且时长差不超过 3 秒。仅包含或相似的标题留给手选，过滤明显无关项。
- 检查现场、混音、不插电、伴奏、Demo、Radio Edit、翻唱及 Part 编号。版本冲突或已知时长相差超过 20 秒时仅供手选。歌手不同时，须同专辑且时长差不超过 3 秒才允许自动选择，兼容用 UP 主名标注的专辑。
- 同类候选综合标题、版本、歌手、专辑和时长排序。时长差 3 秒以内得满分，未知不加分。同分优先双语，其次逐字。
- 匹配失败时歌词面板显示「暂无歌词」并保留候选列表，用户可在「歌词来源」里手动选择。

## 5. 本机缓存（Room v6 `lyrics` 表）

| 列 | 说明 |
| --- | --- |
| `trackUid` | 主键：优先 `Track.uid`；空 UID 历史曲目的新写入用 `track:<id>`；旧 `album:<id>` 仅作本地/手动/关闭数据的兼容回退 |
| `rawLyrics` | 歌词原文（不解析落库，展示时解析） |
| `sourceType` / `sourceName` | 来源类型（ONLINE / LOCAL_FILE / NONE）与名称（用于来源面板打勾） |
| `delayMs` | 歌词时间偏移（正数 = 歌词提前） |
| `isManual` | 用户手动选择（自动匹配不会覆盖手动选择） |
| `suppressed` | 已关闭歌词（保留快照与偏移，可恢复） |
| `updatedAtMs` | 更新时间 |

- 保存语义：自动匹配保存不会覆盖「手动选择」或「已关闭」；手动选择会清掉关闭状态，切换到在线时保留本地原文；
- 空 UID 曲目的历史共享行：`album:<id>` 下旧版本的自动匹配行归属不明，读取时忽略并重新匹配；本地导入/手动在线/已关闭属于用户资产，继续复用；新自动匹配、手动在线候选与本地导入按 `track:<id>` 归属到具体曲目。
- 无外键（曲目删除后残留的歌词不会被展示，也不影响功能）；
- 歌词属于设备本地缓存，**不进入音乐库归档/用户数据备份**。

## 6. UI（v0.28.0：与播放页合一）

播放器内部使用三个水平分页，共用曲名、艺术家和流光背景。

- 左侧为当前队列，点歌留在列表。
- 中间为默认封面页，进度和播放控制随封面移动。点封面或左滑进入歌词。
- 右侧为歌词，底部保留来源和偏移操作。三个分页按返回都直接收起到迷你条。

歌词渲染（Apple Music 手感，扁平 Material 3、无毛玻璃）：

- 封面页和歌词页共享由封面主色和辅色融合生成的流光，横滑时保持相同的颜色与相位。深浅主题各自限制背景明度，让原文、译文和逐字进度清晰可辨。
- 同步歌词左对齐，长句采用平衡换行，译文与原文间隔 4dp。主行固定 Medium 500，译文使用 `bodyMedium`、固定 Regular 400。切句只改变不透明度，保留相同换行和字形。当前译文随整句渐亮至 92%，原文未唱部分为 60%。手动浏览时其他行升到 62%，当前未唱部分升到 72%，恢复跟随后淡回。
- v0.36 播放进度条为波浪式（歌词页隐藏）；
- 逐字歌词随播放时间填充每个有时间戳的字词，填充宽度根据布局后的实际字形区域计算，换行和混合阅读方向分别处理。翻译行小一号展示。同行、同方向且首尾时间严格相接的词共用 18–28dp 渐变带，停顿、重叠和换行时分开绘制。显式指定渐变画笔的不透明度，防止继承未唱文字的半透明样式。
- 自动滚动到当前行：**520ms Emphasized 长缓出**（`BiliMotion.LyricsScrollMs`），切行快速重定向不跳变；
  用户松手且惯性滚动停止 3 秒后再恢复。
- 翻阅时当前句滑出视口，左下角会出现指向它的箭头。点箭头回到当前句，播放位置不变。点歌词则跳到该句并立即恢复跟随。三个入口共用 `LyricsActionSurface` 的圆角、底色、阴影和至少 48dp 的触控区。窄屏下箭头自动避开来源和偏移按钮。
- 歌词区上下边缘用 DstIn 渐变遮罩淡出，不出现生硬截断；
- 点击某行跳转到该行时间；行在渲染时绑定所属 trackId，切歌后的迟到点击不会 seek 新曲；
- 状态：加载中「正在匹配歌词…」/ 无歌词（重新搜索、导入本地）/ 已关闭（恢复歌词）/ Snackbar 错误；
- 歌词来源面板（ModalBottomSheet）：在线候选按原文去重，优先显示当前项和推荐项，展开后可手选其他版本。候选按曲名、歌手和专辑、时长和歌词格式分行，当前项用主题色和勾标记。仅使用候选自带的网易云封面，按需加载 HTTPS 缩略图，缺图或加载失败显示音符。网易云用正 ID，LRCLIB 用负 ID，按曲目写入设备偏好。无 ID 的旧快照只按正文匹配一项、重新搜索、导入本地歌词文件
  （SAF `OpenDocument`，≤1 MiB，LRC/YRC/TTML/TXT 扩展名 + 内容校验）、关闭歌词、恢复自动匹配；
- 偏移面板（ModalBottomSheet）：`-500 / -100 / +100 / +500 ms` 与重置，调整立即生效并持久化。

## 7. 边界（刻意未做）

- 迷你播放条不显示迷你歌词（`MiniLyric`）——本版先做全屏歌词页；
- 歌词不随音乐库归档迁移。可从歌词管理单独导出本地歌词，在线歌词换机后重新匹配。
- 在线歌词直连网易云 HTTPS，必要时补查 LRCLIB。接口不可用不影响音频播放。
- 歌词搜索使用当前曲目名称和专辑信息，匹配错时可手动选源。

## 8. 实现位置

| 层 | 文件 | 职责 |
| --- | --- | --- |
| 模型 | `data/model/LyricItem.kt`、`data/model/Lyrics.kt` | 歌词行/候选/快照/解析结果 |
| 解析 | `data/lyrics/LrcParser.kt`、`YrcParser.kt`、`AmllParser.kt`、`LyricsParser.kt` | LRC/YRC/TTML 解析 + 格式识别/本地导入校验 |
| 匹配 | `data/lyrics/LyricsMatcher.kt`、`LyricsText.kt` | 候选打分（标题+时长）、曲名清洗 |
| 网络 | `data/net/LyricsApiClient.kt` | 在线歌词接口（OkHttp + kotlinx.serialization） |
| 存储 | `data/model/Lyrics.kt` 中的 StoredLyrics、`data/db/LyricsDao.kt`、`AppDatabase.kt`（v6） | Room `lyrics` 表与迁移 |
| 仓库 | `data/repository/LyricsRepository.kt`、`data/impl/LyricsRepositoryImpl.kt` | 在线搜索 + 本机快照读写语义 |
| 会话 | `player/lyrics/CurrentLyricsSession.kt` | 当前曲歌词共享状态、单飞加载、来源/偏移/关闭动作 |
| 定位 | `data/lyrics/LyricsTimeline.kt`、`data/lyrics/LyricsClock.kt` | 有效时间、当前行、暂停与 tick 间插值 |
| 偏好 | `data/lyrics/LyricsSourcePreferences.kt`、`data/impl/LyricsSourcePreferencesImpl.kt` | 每曲「优先在线」（沿用 `lyrics_source`） |
| UI | `ui/player/lyrics/NowPlayingLyricsPane.kt`、`LyricsViewModel.kt`、`LyricsSourceSheet.kt`、`LyricsOffsetSheet.kt`、`LyricLineRow.kt` | 播放页内嵌歌词 + 两个面板 |
| 入口 | `ui/player/NowPlayingScreen.kt` | 封面页 ↔ 歌词页左右分页（HorizontalPager）；点封面或滑动切换 |
| 容器 | `di/AppContainer.kt` | 注入 `lyricsRepository` |

## 9. 桌面歌词

- **入口**：设置 → 歌词 → 桌面歌词（仅 API 26+ 显示；API 24–25 隐藏入口），默认关闭；开启后保留锁定/恢复默认位置选项。总开关、锁定和归一化位置写入设备本地 `biliaudio_settings`，不进入音乐库归档/备份。
- **授权**：Manifest 只声明 `SYSTEM_ALERT_WINDOW`，不弹运行时权限框。用户主动开启时跳系统「显示在其他应用上层」页；返回/恢复和首次添加前用 `Settings.canDrawOverlays` 复核，服务存活时通过 AppOps 的 `SYSTEM_ALERT_WINDOW` 变化触发复核；撤权会移除窗口并释放歌词消费者。拒绝授权保持关闭并提示。
- **窗口**：`PlaybackService` 持有 `DesktopLyricsController`；控制器在主线程管理歌词窗口和展开时的独立调色盘（均 `TYPE_APPLICATION_OVERLAY`）。API 30+ 使用 display/window context，26–29 使用兼容 context；服务销毁统一注销监听/广播并移除两个窗口。
- **歌词来源与定位**：复用 `AppContainer.currentLyrics` 的 `CurrentLyricsSession`（与播放页同一份 `uiState`/`playback`），不另起在线匹配，不写第二份缓存；当前行仍用 `LyricsTimeline` 的曲内位置+偏移、首行前无可显示行、同刻取最后一行。主行下方按同一当前行显示译文，多语种变体优先中文，缺译文收起第二行；桌面和播放页共用 `preferredTranslation()`。
- **显示条件**：总开关开、悬浮窗授权、App 在前台时隐藏、屏幕交互、未锁屏、当前曲目有匹配且非关闭/非纯文本歌词、有当前行、同曲 `isPlaying`（或同曲窗口已显示且暂停/缓冲）。服务监听 Media3 `STATE_ENDED`、停止（IDLE 且 playWhenReady=false）、播放错误；暂停保留同曲当前行，切歌/回前台/锁屏/停止先清理，恢复播放后重新显示。无时间轴、无歌词或冷启动暂停不显示。
- **长句滚动**：主行、译文各自保持单行，超出调色盘滑杆设定的宽度才横向滚动。逐字歌词按词时标和排版宽度推进，词间停顿时保持位置；仅有行时间戳时，在当前行与下一行之间匀速滚动，首尾短暂停留。最后一行以曲末为止，未知曲长时给该行至少 4 秒。以 Media3 曲内播放位置驱动，歌词偏移同时作用于选行和滚动。暂停、缓冲、跳转时同步到对应位置。
- **外观**：主行默认 28sp，译文约为主行字号的 82%，两行随 Android 字号缩放。轻点未锁定的正文展开独立调色盘，可换色、在 20–46sp 间调字号，以及把宽度设为屏幕安全宽度的 30%–100%。默认 100%。拖滑杆时用轮廓预览宽度，松手保存。黑色半透明遮罩默认开启并随最宽的被覆盖行收缩。在「设置 → 歌词 → 桌面歌词」可关闭遮罩、保持设定的宽度或只遮主行。颜色、字号、宽度和遮罩写入设备本地 `desktop_lyrics_appearance`，不进入归档或备份。
- **交互**：拖动超过 `ViewConfiguration.scaledTouchSlop` 才移动。保存水平中心和纵向位置的屏幕安全区比例；长短句以同一中心定位，贴近屏幕边缘时按可见范围限制。纵向为可能出现的译文留出安全空间，有译文时向下新增一行，主行位置与行高保持稳定。旋转、字号或 inset 变化时重算。旧版已保存的横坐标按中心比例读取，旧位置出现偏移时可重新拖动或恢复默认位置。通知栏媒体卡片的歌词按钮按「关闭 → 开启 → 锁定 → 关闭」循环。应用设置的锁定开关可以直接解锁。锁定时只保留正文窗口，使用 `FLAG_NOT_TOUCHABLE`，alpha 不高于 `InputManager.getMaximumObscuringOpacityForTouch()` 当前阈值。
- **键盘避让（v0.99.0）**：overlay 收不到常规 IME inset 分发，控制器在词窗存在期间低频读取 `WindowManager.currentWindowMetrics.windowInsets` 的 IME bottom。键盘出现且词窗与键盘重叠时临时抬到键盘上方；词窗本来在键盘上方则保持位置；收起键盘恢复保存的归一化位置，临时位置不写入设置。键盘期间禁用拖动/调色盘；拖动或按下未移动时弹键盘会从 `ACTION_DOWN` 起取消整段手势，并吞掉剩余 MOVE/UP/CANCEL，避免误触和临时落库。
- **媒体卡片图标**：媒体通知使用适配小尺寸的单色应用标志 ic_stat_biliaudio。部分系统仍会把它画在封面右下角，桌面歌词按钮独立保留。
- **诊断**：`Diag` tag `DesktopLyrics`，只记录控制器启停、窗口 show/hide、授权/屏幕/锁屏、播放 end/stop/error、添加/更新失败等状态，不记录逐行更新。
- **已知边界**：API 26–29、真机 OEM、物理挖孔、多显示器、锁定时输入法焦点和跨进程位置恢复未在 v0.98.0 设备回归覆盖；媒体卡片槽位/样式由系统决定，Android 13 以下/OEM 需设备实测；双语只显示当前行，不是完整字幕视图。

## 9.1 回跳重锚与同文切行（v0.99.0）

- `PlaybackState.positionDiscontinuitySeq` 由播放器 `onPositionDiscontinuity` 递增，并与位置一起发布给歌词时钟；`LyricsClock.effectiveTimeMs` 在序号变化时把这次位置视为明确离散事件，清空已显示时间下限并重锚，允许主动小幅回跳、同曲循环和点击歌词行立即更新。普通 250ms 进度 tick 不改变序号，仍保留原 300ms 抖动抑制。
- 歌曲/桌面歌词的同一行实现只在文字变化时 `updateLayout()`；同文异时切行会写入新 fraction 但可能不触发布局重绘。v0.99.0 在 `setLine` 重建时间轴后显式 `invalidate()`，主行和译文共用同一重绘路径；仪器测试用两条同文、异时的长行覆盖首帧。
- 诊断 `Lyrics` tag 新增低频 `clock reanchor seq=… pos=…`，只记录序号变化的离散事件。

## 10. 后续可做（未排期）

1. 迷你播放条单行歌词（参考 SPICaMusic `MiniLyric`）；
2. 「歌词搜索」自定义关键词/重新匹配（多来源候选手动切换已支持）；
3. 歌词随用户数据备份导出/导入；
4. 在线歌词源 base URL 可配置（服务迁移时无需发版）；
5. 音译行、对唱歌手标签等 AMLL 高级展示。双语当前行与控制入口见本页「桌面歌词」。


## 专辑导入与歌词管理

在「专辑详情 → 更多 → 管理专辑」打开「导入专辑歌词」，选取包含 LRC、YRC、TTML、XML 或 TXT 文件的文件夹。页面按专辑曲序展示歌名和当前首数，选中文件后暂存配对，再进入下一首。「跳过这首」保留该曲的现有歌词。选择或更换目录时，当前曲目保持不变。逐首配对后进入复核，可点任意歌曲补选、更换或取消配对，点击「确认导入」后才批量保存。

有本地歌词时，在播放页的「歌词来源」可以切换本地与在线歌词。应用按曲目记住偏好，手动在线候选可在本次运行中复用，重启后优先恢复搜索结果中相同的来源 ID，缺失时重新匹配。本地原文仍可在歌词管理中导出。

设置 → 歌词 →「歌词管理」默认按艺术家收拢。艺术家、专辑与本地歌词均为透明列表行（不逐行套卡片），用缩进、展开箭头和图标表达层级；点艺术家展开专辑，再点专辑查看歌词，用每首歌的更多菜单导出或移除。歌词原文保存在应用内的现有 Room 表，选中导出后可把 UTF-8 原文保存到自选位置。移除本地歌词只删除应用内副本，并让对应曲目恢复自动匹配。


## 现场版匹配与歌词字重

曲名或专辑带现场标记时，保留版本语义并筛选现场候选，结合专辑名与时长排序。按专辑搜索后仍缺少合适的现场版本时，使用 LRCLIB 的「曲名 Live」查询补查。自动匹配缺少合适的现场时间轴时，可手动选源或导入本地歌词。

无时间轴歌词使用主题默认字重。本地歌词管理支持多选和全选，确认后批量移除应用内副本。
