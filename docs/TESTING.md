# 单元测试导航

从 [测试源码](../app/src/test/java/com/wonderlandkid/biliaudio/) 按业务包查找。以下为 v0.118.5 的 498 个 JUnit 测试方法，一行输入样例不单独计数。

| 目录 | 项数 | 关注点 |
| --- | ---: | --- |
| data/lyrics | 91 | 歌词格式、译文、匹配、时钟和时间轴 |
| data/impl | 91 | 导入、缓存、归档、备份和曲目身份 |
| data/repository | 3 | 旧歌单兼容、去重和顺序 |
| data/net | 40 | 链接、签名、登录、音轨选择和接口解析 |
| player 根目录 | 74 | 任务重入、播放队列、分曲、错误提示、恢复、音量与频谱 |
| player/loudness | 17 | 分析触发、智能归一、输出电平、参考音、双门限、覆盖、增益与 PCM 边界 |
| player/lyrics | 45 | 歌词会话生命周期、兼容性、播放同步和来源 |
| player/desktop | 31 | 桌面歌词显示、位置、滚动和通知操作 |
| ui/player 及其子目录 | 27 | 逐曲编辑、封面布局、进度条、逐字填充 |
| ui/components | 2 | 统计横向滑动方向判定 |
| ui/theme | 15 | 统计列表入场、封面取色、流光和对比度 |
| ui/imports、ui/library、ui/lyrics | 24 | 封面写入、视频章节、导入草稿、艺术家队列、歌词导入键 |
| ui/album、ui/playlist | 8 | 分 P 刷新和跨搜索选择 |
| ui 根目录 | 18 | UI 架构守卫（含功能行及菜单图标、平级标签与局部单选、频谱连续性、统计滑动、队列分页与连续选歌） |
| ui/settings | 1 | 本地音频去重、索引缺失、授权失效和大小未知 |
| ui/stats | 1 | 统计排名与总量 |
| util | 10 | 文件读取上限、时间工具和应用可见性 |

## 如何添加用例

- 相同规则只有输入不同，优先在现有表格里加行。断言带上输入或场景名，方便从失败报告定位。表格会在首个失败处停止，独立的故障场景应保留单独方法。
- 时间格式归 util/TimeUtilsTest。分割点的完整粘贴样例放在 [split-text](../app/src/test/resources/split-text/)，短小的异常输入就近写在测试里。
- 歌词会话的模拟仓库、控制器和调度器在 LyricsSessionFixture。按 Lifecycle、Legacy、Playback、Source 选择对应测试类。每个测试创建自己的会话。
- 归档黄金样例和 UI 架构守卫保持独立，以便单独追踪协议和界面约束。
- 审查方运行全量测试。开发阶段按项目约定交接，审查时可先聚焦一个模块，再执行全量。

```bash
./gradlew :app:testDebugUnitTest --tests '*LyricsSession*Test'
./gradlew :app:testDebugUnitTest
```

结果见 app/build/reports/tests/testDebugUnitTest/index.html。设备测试单独统计。

### 迷你播放器进度样式

选择一首时长已知的歌曲并收起播放器。打开设置 → 播放 → 迷你条进度，可选主题色浸染、双向轮廓、封面环绕、液态玻璃浸染、底部细线或「无」，切换后直接观察底部。

检查起点、半程和完整闭合，分别从队列、封面、歌词页收起，确认点击、拖动、暂停和切歌仍正常。

升级检查时，在旧版选择非默认样式，覆盖安装后确认选中项与迷你条一致。改选其他样式并冷启动，确认新选择保留且全屏进度条样式未变。
