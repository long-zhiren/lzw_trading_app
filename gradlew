#!/bin/sh
# Gradle Wrapper 启动脚本（修复版）
APP_HOME="$(cd "$(dirname "$0")" && pwd -P)"
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
JAVACMD="${JAVA_HOME:+$JAVA_HOME/bin/}java"
if [ ! -x "$JAVACMD" ] && ! command -v java >/dev/null 2>&1; then
  echo "ERROR: JAVA_HOME is not set and no 'java' command found." >&2
  exit 1
fi
exec "$JAVACMD" -Xmx64m -Xms64m \
  -classpath "$CLASSPATH" \
  org.gradle.wrapper.GradleWrapperMain "$@"
