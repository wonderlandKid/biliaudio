#!/usr/bin/env bash
# 独立检查生产 Kotlin 复杂度（Detekt 1.23.8 CLI），不依赖 Gradle。
# 用法：scripts/readability.sh [--generate-baseline | --full-report]
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
SOURCE_DIR="$PROJECT_DIR/app/src/main/java"
CONFIG_FILE="$PROJECT_DIR/config/detekt/detekt.yml"
BASELINE_FILE="$PROJECT_DIR/config/detekt/baseline.xml"

DETEKT_VERSION="1.23.8"
DETEKT_SHA256="3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245"
DETEKT_URL="https://repo.maven.apache.org/maven2/io/gitlab/arturbosch/detekt/detekt-cli/${DETEKT_VERSION}/detekt-cli-${DETEKT_VERSION}-all.jar"
CACHE_DIR="$PROJECT_DIR/build/readability-cache"
CACHED_JAR="$CACHE_DIR/detekt-cli-${DETEKT_VERSION}-all.jar"

MODE="check"

usage() {
  cat <<'EOF'
用法：scripts/readability.sh [选项]

仅检查生产 Kotlin（app/src/main/java）的复杂度，不依赖 Gradle。
默认：对照 config/detekt/baseline.xml 拦截新增问题，发现新增时退出码非 0。

选项：
  --generate-baseline  生成/覆盖 config/detekt/baseline.xml（含 --create-baseline 别名）
  --full-report        不读取 baseline，输出全部复杂度问题（仅报告，发现项不使脚本失败）
  -h, --help           显示帮助

环境变量：
  DETEKT_JAR=/path/to/detekt-cli-1.23.8-all.jar  使用本地 jar（仍校验 SHA256）
  未指定时自动下载并缓存到 build/readability-cache/（Maven Central，校验 SHA256）
EOF
}

die() {
  echo "错误：$*" >&2
  exit 1
}

while [ $# -gt 0 ]; do
  case "$1" in
    --generate-baseline|--create-baseline)
      [ "$MODE" = "check" ] || { echo "模式选项只能指定一个" >&2; usage >&2; exit 2; }
      MODE="generate"
      shift
      ;;
    --full-report)
      [ "$MODE" = "check" ] || { echo "模式选项只能指定一个" >&2; usage >&2; exit 2; }
      MODE="full"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "未知参数：$1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

[ -d "$SOURCE_DIR" ] || die "未找到生产源码目录：app/src/main/java"
[ -f "$CONFIG_FILE" ] || die "未找到 Detekt 配置：config/detekt/detekt.yml"
if [ "$MODE" = "check" ] && [ ! -f "$BASELINE_FILE" ]; then
  die "未找到基线 config/detekt/baseline.xml；先运行 scripts/readability.sh --generate-baseline"
fi

sha256_file() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print $1}'
  else
    die "缺少 sha256sum 或 shasum，无法校验 Detekt CLI"
  fi
}

verify_jar() {
  [ "$(sha256_file "$1")" = "$DETEKT_SHA256" ]
}

download_jar() {
  mkdir -p "$CACHE_DIR" 2>/dev/null || die "无法创建缓存目录：$CACHE_DIR"
  local tmp="$CACHED_JAR.part.$$"
  local ok=0
  rm -f "$tmp"
  echo "未找到缓存的 Detekt CLI $DETEKT_VERSION，正在从 Maven Central 下载..." >&2
  if command -v curl >/dev/null 2>&1; then
    if curl -fsSL --retry 3 --connect-timeout 20 --max-time 300 -o "$tmp" "$DETEKT_URL" 2>/dev/null; then
      ok=1
    elif curl -fsSL --noproxy '*' --retry 3 --connect-timeout 20 --max-time 300 -o "$tmp" "$DETEKT_URL"; then
      ok=1
    fi
  elif command -v wget >/dev/null 2>&1; then
    if wget -q -T 20 -t 3 -O "$tmp" "$DETEKT_URL"; then
      ok=1
    fi
  fi
  if [ "$ok" -ne 1 ]; then
    rm -f "$tmp"
    die "下载 Detekt CLI 失败：$DETEKT_URL"
  fi
  if ! verify_jar "$tmp"; then
    local actual
    actual="$(sha256_file "$tmp")"
    rm -f "$tmp"
    die "下载的 Detekt CLI SHA256 不匹配：实际 $actual，期望 $DETEKT_SHA256"
  fi
  mv -f "$tmp" "$CACHED_JAR"
  echo "Detekt CLI 已缓存到：$CACHED_JAR" >&2
}

resolve_jar() {
  if [ -n "${DETEKT_JAR:-}" ]; then
    [ -f "$DETEKT_JAR" ] || die "DETEKT_JAR 文件不存在：$DETEKT_JAR"
    if ! verify_jar "$DETEKT_JAR"; then
      die "DETEKT_JAR SHA256 不匹配：$(sha256_file "$DETEKT_JAR")（期望 $DETEKT_SHA256）"
    fi
    JAR="$DETEKT_JAR"
    return
  fi

  JAR="$CACHED_JAR"
  if [ -f "$JAR" ] && ! verify_jar "$JAR"; then
    echo "缓存 jar 校验失败，重新下载：$JAR" >&2
    rm -f "$JAR"
  fi
  if [ ! -f "$JAR" ]; then
    download_jar
  fi
}

find_java() {
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    echo "$JAVA_HOME/bin/java"
  elif [ -x "/opt/android-studio/jbr/bin/java" ]; then
    echo "/opt/android-studio/jbr/bin/java"
  elif command -v java >/dev/null 2>&1; then
    command -v java
  else
    die "未找到 Java；请设置 JAVA_HOME（例如 /opt/android-studio/jbr）"
  fi
}

resolve_jar
JAVA_CMD="$(find_java)"

JVM_ARGS=()
JAVA_MAJOR="$("$JAVA_CMD" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -n 1 || true)"
if [ -n "$JAVA_MAJOR" ] && [ "$JAVA_MAJOR" -ge 24 ] 2>/dev/null; then
  JVM_ARGS+=(--sun-misc-unsafe-memory-access=allow)
fi

run_detekt() {
  "$JAVA_CMD" "${JVM_ARGS[@]}" -jar "$JAR" \
    --input "$SOURCE_DIR" \
    --config "$CONFIG_FILE" \
    "$@"
}

case "$MODE" in
  check)
    echo "复杂度检查：app/src/main/java（对照 config/detekt/baseline.xml）" >&2
    status=0
    run_detekt --baseline "$BASELINE_FILE" || status=$?
    if [ "$status" -eq 0 ]; then
      echo "通过：未发现新增复杂度问题。" >&2
      exit 0
    fi
    echo "失败：发现新增复杂度问题，或 Detekt 执行异常（退出码 $status）。" >&2
    exit "$status"
    ;;
  generate)
    mkdir -p "$(dirname "$BASELINE_FILE")"
    echo "生成复杂度基线：config/detekt/baseline.xml（覆盖已有文件）" >&2
    run_detekt --baseline "$BASELINE_FILE" --create-baseline
    [ -s "$BASELINE_FILE" ] || die "未生成基线文件：config/detekt/baseline.xml"
    echo "已生成基线：config/detekt/baseline.xml" >&2
    ;;
  full)
    echo "全量复杂度报告：app/src/main/java（不读取 baseline）" >&2
    status=0
    run_detekt --max-issues 2147483647 || status=$?
    if [ "$status" -ne 0 ]; then
      die "Detekt 执行失败（退出码 $status）"
    fi
    echo "全量报告完成：未按 baseline 过滤。" >&2
    ;;
esac
