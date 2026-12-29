# 播放队列与自建歌单

## v0.117.13 起的规则

- 专辑是批量选歌入口。按原序追加，或按原序插入当前曲之后。未分曲专辑仍使用一首虚拟整轨。
- 队列以 itemId 区分重复歌曲，曲库 UID 用于定位音源。旧书签中的 group 和旧歌单中的 groupId 不再参与展示、编辑或播放。保留原数据库和备份格式。
- 队列与歌单共用 `EditableTracks.kt`，任何一首都能长按拖动或单独删除。队列即时生效，歌单编辑需保存。歌单按 UID 去重并保留首次出现的顺序。
- `QueueOrder.kt` 处理加入与旧顺序解码，`QueueLoader.kt` 从曲库恢复条目，`PlaybackEngine.kt` 在当前条目前后更新 Media3。播放副本与歌单独立。会话切换见 [多播放会话](QUEUE_SESSIONS.md)。

## 历史验收记录（以下分组规则已移除）

## v0.116.0 本地验收

CP01–CP08 实施完成。执行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`，497 项单测通过，没有跳过。API 36 临时模拟器从 v0.115.1 升级至新版 Debug，确认数据库版本 7 和 groupId 列，44 项设备测试通过。随后覆盖安装 Release 并冷启动，签名与旧版一致。真机长列表拖动手感和大库升级尚待验证。

## v0.116.1 列表重构

歌单和队列共用 `PlaylistPanel.kt` 的 `groupedTracks`。行点击使用原始条目索引，折叠仅影响展示。歌单编辑草稿为空列表代表移除全部，null 代表未编辑。分组写入由仓储统一转换为带位置的记录。

生产代码相对 v0.116.0 净减 233 行。沿用上面的构建命令，497 项单测通过。第一次模拟器测试启动超时，构建完成后在独立 API 36 模拟器重跑 45 项通过，含收起和展开后点歌索引回归测试。Release 冷启动成功。

## v0.117.0 编辑规则

- 只对显式分组校验曲库原序。旧版手动调序、缺曲或歌单去重后不完整的组，保序显示为散曲。多选即使勾全一张专辑也不合并。
- 编辑行和浏览行复用专辑头与歌曲行。编辑时组内无点击、拖动、删除入口。落点基于顶层块计算，不随展开曲目数改变。
- 清除其他播放队列会删除它们的本机进度，不删除专辑、自建歌单或当前队列。确认时若当前队列已变化，取消这次清理。

执行 `./gradlew --offline --max-workers=3 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`，498 项单测无跳过。API 36 模拟器运行 46 项设备测试通过，覆盖收拢与展开、长按跨散曲拖动整辑，以及清理其他队列时保留当前播放位置。单独执行 `:app:assembleRelease` 成功，签名与 v0.116.1 一致。未做真机手感验收。
