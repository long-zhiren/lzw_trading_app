#!/bin/sh
# Gradle Wrapper 启动脚本
APP_NAME="Gradle"
APP_BASE_NAME=$(basename "$0")
DEFAULT_JVM_OPTS='"-Xmx64m" "-Xms64m"'
MAX_FD=maximum
warn () { echo "$*"; } >&2
die () { echo; echo "$*"; echo; exit 1; } >&2
OS_TYPE=$(uname -s)
case "$OS_TYPE" in
  CYGWIN* | MINGW* | MSYS*) CLASSPATH_SEPARATOR=';' ;;
  *) CLASSPATH_SEPARATOR=':' ;;
esac
PRG=$0
while [ -h "$PRG" ]; do
  ls=$(ls -ld "$PRG")
  link=$(expr "$ls" : '.*-> \(.*\)$')
  if expr "$link" : '/.*' > /dev/null; then PRG=$link; else PRG=$(dirname "$PRG")/"$link"; fi
done
SAVED="$(pwd)"
cd "$(dirname "$PRG")/" >/dev/null
APP_HOME="$(pwd -P)"
cd "$SAVED" >/dev/null
CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar
JAVACMD=${JAVA_HOME:+$JAVA_HOME/bin/}java
if [ ! -x "$JAVACMD" ] && ! command -v java >/dev/null 2>&1; then
  die "ERROR: JAVA_HOME is not set and no 'java' command could be found."
fi
exec "$JAVACMD" $DEFAULT_JVM_OPTS $JAVA_OPTS \
  -classpath "$CLASSPATH" \
  org.gradle.wrapper.GradleWrapperMain "$@"
