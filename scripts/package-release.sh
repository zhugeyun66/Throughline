#!/usr/bin/env bash
# 打包发布物：后端可执行 jar + 三栏工作台静态文件 + 部署模板。
# 用法：
#   ./scripts/package-release.sh            # 先执行后端 mvn verify 与前端测试/构建
#   SKIP_TESTS=1 ./scripts/package-release.sh   # 跳过测试（仅应急/已单独验证时）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/mvn" ]]; then
  MVN="${JAVA_HOME}/bin/mvn"
else
  MVN="mvn"
fi

if [[ "${SKIP_TESTS:-0}" == "1" ]]; then
  if [[ -n "${JAVA_HOME:-}" ]]; then
    JAVA_HOME="$JAVA_HOME" PATH="$JAVA_HOME/bin:$PATH" "$MVN" -B -DskipTests clean package
  else
    "$MVN" -B -DskipTests clean package
  fi
else
  if [[ -n "${JAVA_HOME:-}" ]]; then
    JAVA_HOME="$JAVA_HOME" PATH="$JAVA_HOME/bin:$PATH" "$MVN" -B clean verify
  else
    "$MVN" -B clean verify
  fi
fi

( cd throughline-workbench && npm ci && npm test && npm run build )

RELEASE_DIR="$ROOT/build/release"
rm -rf "$RELEASE_DIR"
mkdir -p "$RELEASE_DIR/workbench"
EXEC_JAR="$(ls "$ROOT"/throughline-app/target/throughline-app-*-exec.jar | head -n 1)"
if [[ -z "$EXEC_JAR" || ! -f "$EXEC_JAR" ]]; then
  echo "未找到可执行 fat jar（throughline-app-*-exec.jar），请检查 spring-boot-maven-plugin repackage 配置" >&2
  exit 1
fi
cp "$EXEC_JAR" "$RELEASE_DIR/throughline-app.jar"
cp -r "$ROOT"/throughline-workbench/dist/. "$RELEASE_DIR/workbench/"
cp -r "$ROOT/deploy" "$RELEASE_DIR/deploy"
cp -r "$ROOT/scripts/db" "$RELEASE_DIR/db"

STAMP="$(date +%Y%m%d-%H%M%S)"
TARBALL="$ROOT/build/throughline-release-$STAMP.tar.gz"
tar -C "$RELEASE_DIR" -czf "$TARBALL" .
echo "Release directory: $RELEASE_DIR"
echo "Tarball:           $TARBALL"
