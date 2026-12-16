#!/usr/bin/env bash
# 把 dist/ 中当前版本的安装包发布为 GitHub Release。
# 用法：scripts/release.sh [--with-source] [--draft] [--notes-file FILE]
#                         [--notes-start-tag TAG] [--dry-run]
# 默认只上传 APK，changelog 由 GitHub 按上一个已发布 release 自动生成。
# 完整发版流程与排错见 docs/RELEASE.md。
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$PROJECT_DIR"

WITH_SOURCE=0
DRAFT=0
DRY_RUN=0
NOTES_FILE=""
NOTES_START_TAG=""

usage() {
  cat <<'EOF'
用法：scripts/release.sh [选项]

  --with-source              连同 dist 的 source.zip 一起上传（约 180 MB）
  --draft                    创建为草稿，发布前可在网页/gh 中检查
  --notes-file FILE          使用手写 changelog（默认 --generate-notes）
  --notes-start-tag TAG      自动 notes 的对比起点（默认上一个已发布 release）
  --dry-run                  只打印命令，不联网
  -h, --help                 显示帮助
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --with-source) WITH_SOURCE=1; shift ;;
    --draft) DRAFT=1; shift ;;
    --dry-run) DRY_RUN=1; shift ;;
    --notes-file)
      [ $# -ge 2 ] || { echo "缺少 --notes-file 的参数" >&2; exit 2; }
      NOTES_FILE="$2"; shift 2 ;;
    --notes-start-tag)
      [ $# -ge 2 ] || { echo "缺少 --notes-start-tag 的参数" >&2; exit 2; }
      NOTES_START_TAG="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "未知参数：$1" >&2; usage >&2; exit 2 ;;
  esac
done

VERSION="$(sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' app/build.gradle.kts | head -n1)"
if [ -z "$VERSION" ]; then
  echo "无法从 app/build.gradle.kts 读取 versionName" >&2
  exit 1
fi
TAG="v$VERSION"
APK="dist/biliaudio-$TAG-release.apk"
SRC="dist/biliaudio-$TAG-source.zip"

[ -f "$APK" ] || { echo "缺少安装包：$APK（先构建 release 并复制到 dist/）" >&2; exit 1; }
if [ "$WITH_SOURCE" = 1 ]; then
  [ -f "$SRC" ] || { echo "缺少源码包：$SRC" >&2; exit 1; }
fi
git rev-parse -q --verify "refs/tags/$TAG" >/dev/null || {
  echo "本地没有 tag $TAG（先 git tag -a $TAG -m ... 并推送）" >&2
  exit 1
}
if [ "$(git rev-list -n1 "$TAG")" != "$(git rev-parse HEAD)" ]; then
  echo "注意：$TAG 不在当前 HEAD（HEAD=$(git rev-parse --short HEAD)），仍按 tag 发布。" >&2
fi

if [ "$DRY_RUN" = 0 ]; then
  command -v gh >/dev/null || { echo "未安装 GitHub CLI（gh）" >&2; exit 1; }
  gh auth status >/dev/null 2>&1 || { echo "gh 未登录；先运行 gh auth login 并输入终端里的一次性码" >&2; exit 1; }

  REPO="$(gh repo view --json nameWithOwner --jq .nameWithOwner)"
  EXISTING="$(gh api "repos/$REPO/releases?per_page=100" --paginate \
    --jq ".[] | select(.tag_name == \"$TAG\") | \"\(.id) \(if .draft then \"draft\" else \"published\" end)\"")"
  if [ -n "$EXISTING" ]; then
    echo "已存在 $TAG 的 release：" >&2
    echo "$EXISTING" >&2
    echo "同一 tag 可能同时有 draft 和 published 两条，需要先删除再重发；命令见 docs/RELEASE.md。" >&2
    exit 1
  fi
fi

CMD=(gh release create "$TAG" "$APK")
[ "$WITH_SOURCE" = 1 ] && CMD+=("$SRC")
CMD+=(--title "$TAG")
[ "$DRAFT" = 1 ] && CMD+=(--draft)
if [ -n "$NOTES_FILE" ]; then
  CMD+=(--notes-file "$NOTES_FILE")
else
  CMD+=(--generate-notes)
  [ -n "$NOTES_START_TAG" ] && CMD+=(--notes-start-tag "$NOTES_START_TAG")
fi

if [ "$DRY_RUN" = 1 ]; then
  printf 'dry-run:'; printf ' %q' "${CMD[@]}"; echo
  exit 0
fi

"${CMD[@]}"

echo "已创建："
gh release view "$TAG" --json url,isDraft,assets \
  --jq '"\(.url)  draft=\(.isDraft)  assets=\([.assets[].name] | join(", "))"'
