# v0.79.0 播放器转场真机验证

方案：**迷你条原地整条淡出 + 播放页独立原地淡入 + 仅封面 hero**（D90）。
这不是 v0.78 的连续 surface/曲名 MorphingTitle；v0.78.2 的标题飞出/抖动/空迷你条问题按用户要求整体回退。

## 验证环境

- 真机：Xiaomi 23113RKC6C / Android 16 / ADB `7a7ca1d5`
- 安装包：release `biliaudio-v0.79.0-release.apk`（versionCode 106，debug 签名）
- 手势：慢拖 2.5s、快速甩开、顶部下拉收起

## 预期

- 迷你条位置完全不动，整条 alpha 渐隐；全屏页面独立出现。
- 播放页背景先出现（2%→45%），标题/艺术家/控件在最终布局淡入（10%→85%），不做位移动画。
- 只有封面 overlay 从迷你封面连续插值到播放页封面；层级最高；真实封面 98% 才显示。
- 播放页背景有不透明 `surface` 基底，避免 Expressive 渐变中段透出首页文字。

## 文件

| 文件 | 内容 |
| --- | --- |
| `phone-slow.mp4` | release 慢拖（2.5s）全程 |
| `phone-fling.mp4` | release 快速甩开 |
| `phone-close.mp4` | release 顶部下拉收起 |
| `p10.png` / `p30.png` / `p50.png` / `p90.png` | 慢拖的约 10/30/50/90% 帧（页面背景 → 正文 → 封面） |
| `final.png` | 完全展开（真实封面，无重影） |
| `closed.png` | 收起后迷你条原位 |
| `lyrics-three-weights.png` | 歌词三档字重：非本句 400 / 本句 600 / 当前逐字 900（首词更黑） |

## 说明

- 慢拖帧的百分比是按手势位移估算，不绑定 `playerProgress` 的逐帧日志。
- 迷你条在页面背景完全出现前可见；之后被独立播放页覆盖（其整条 alpha 也在淡出）。
- 歌词页没有封面，只淡入歌词页；封面 hero 仅封面页。
