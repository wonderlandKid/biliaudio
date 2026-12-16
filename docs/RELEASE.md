# 发版到 GitHub Release

> 面向后续接手的 AI / 开发者：把 `dist/` 里的安装包发布到 GitHub Release。
> 项目发版流程（提升版本号 → 构建 → dist → tag）见 [AGENTS.md](../AGENTS.md) 开发约定第 2 条。

## 一键脚本（推荐）

先确认 tag 已创建、`dist/` 里有对应产物，然后在仓库任意位置执行：

```bash
scripts/release.sh                # 上传 APK，自动生成 changelog
scripts/release.sh --with-source  # 连 source.zip 一起传（约 180 MB）
scripts/release.sh --draft        # 先建草稿，检查后再发布
scripts/release.sh --dry-run      # 只打印 gh 命令，不联网
```

脚本会：

1. 从 `app/build.gradle.kts` 读 `versionName`，得到 `TAG=vX.Y.Z`；
2. 校验本地 tag `vX.Y.Z` 存在、`dist/biliaudio-vX.Y.Z-release.apk` 存在；
3. 查重：同一 tag 已有 release 就中止（不会覆盖）；
4. 执行 `gh release create "$TAG" ... --title "$TAG" --generate-notes`；
5. 打印新 release 的 URL 和附件列表。

默认只传 APK（与现有 GitHub Release 习惯一致）；`dist/` 的 source.zip 仍按项目约定在本地交付。需要手写 changelog 时用 `--notes-file FILE`；需要指定对比起点时用 `--notes-start-tag TAG`。

## 手动命令（等价）

```bash
# 1) 检查登录；scope 至少包含 repo
gh auth status

# 2) 创建 release 并上传安装包
gh release create vX.Y.Z dist/biliaudio-vX.Y.Z-release.apk \
  --title "vX.Y.Z" --generate-notes

# 3) 给已存在的 release 补传 / 替换附件
gh release upload vX.Y.Z dist/biliaudio-vX.Y.Z-release.apk --clobber

# 4) 发布草稿（先建草稿时用）
gh release edit vX.Y.Z --draft=false
```

`gh` 自带仓库识别；在仓库外操作可加 `-R OWNER/REPO`。

## 自动 changelog 的行为

- `--generate-notes` 默认以上一个**已发布的** release 为起点（草稿和预发布不算），不是上一个 tag。像 v0.109.3 这种没有 GitHub Release 的版本会被跳过，v0.109.4 对比的是 v0.109.2。
- GitHub 的自动 notes 主要汇总合并的 PR。本仓库是直接 push 到 `main`，所以正文通常只有一条 `Full Changelog: vOld...vNew` 链接，**不会列出逐个 commit**。这是正常现象。
- 需要具体改动条目时，写文件后用 `--notes-file CHANGELOG_SNIPPET.md` 替换自动 notes，或发布后 `gh release edit vX.Y.Z --notes-file ...`。

## 删除重复 / 传错附件的 release

同一 tag 可能同时存在一条 Draft 和一条 Published（历史事故），`gh release delete vX.Y.Z` 会按 tag 找，可能只删到一条。用 API 按 ID 删除最稳：

```bash
REPO="$(gh repo view --json nameWithOwner --jq .nameWithOwner)"

# 列出 release：ID / tag / 状态 / 附件
gh api "repos/$REPO/releases?per_page=100" \
  --jq '.[] | "\(.id)\t\(.tag_name)\t\(if .draft then "draft" else "published" end)\t\([.assets[].name] | join(","))"'

# 按 ID 删除（只删 release，tag 保留）
gh api --method DELETE "repos/$REPO/releases/<ID>"
```

- 删除 release 默认**保留 tag**；重建时 `gh release create vX.Y.Z ...` 会沿用已有 tag。
- 不要随手加 `--cleanup-tag`，那会把 tag 也删掉。确实要重打 tag 时再单独处理。
- 删除后先确认 `git ls-remote --tags origin "refs/tags/vX.Y.Z"` 仍在，再重建。

## 发布后验证

```bash
# 最新 release、附件、正文
gh release view vX.Y.Z --json url,name,isDraft,assets,body \
  --jq '{url, name, isDraft, assets: [.assets[].name], body}'

# 确认没有多余草稿
gh api "repos/$REPO/releases?per_page=100" \
  --jq '[.[] | select(.draft)] | length'
```

验收标准：release 不是 Draft、附件里有 `biliaudio-vX.Y.Z-release.apk`、正文里有对比上一个 release 的链接（或手写 notes）。

## 登录与常见坑

- `gh auth login` 选 web 流程后，一次性码显示在**运行 gh 的终端**（`! One-time code: XXXX-XXXX`），不是网页上；浏览器打开 `https://github.com/login/device` 只是输入框。终端弄丢了就重新跑一次 `gh auth login` 读新码。
- 当前这台机器已登录 `wonderlandKid`（keyring 存储），权限含 `repo`。新环境先 `gh auth status`。
- `dist/` 在 `.gitignore` 里，是本地交付目录，不要提交。
- 本机 Gradle wrapper 仍走腾讯镜像；GitHub CLI / API 已可用，发 Release 不受影响。
- 源仓库：`git remote -v` 为 `wonderlandKid/biliaudio`（以实际 remote 为准）。

## AI 发版检查清单

1. 版本号、`versionCode`、CHANGELOG、tag 已完成并提交（见 AGENTS.md）。
2. `dist/` 有对应版本的 release APK（以及 source.zip）。
3. 本地 tag `vX.Y.Z` 指向要发布的提交。
4. `scripts/release.sh --dry-run` 看一遍命令。
5. 执行 `scripts/release.sh`（需要源码附件加 `--with-source`）。
6. 用上面的验证命令确认附件与正文，再把链接回复给用户。
