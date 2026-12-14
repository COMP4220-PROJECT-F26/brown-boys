#!/bin/bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

JAVA_BIN=java
if [[ -n "${JAVA_HOME:-}" ]]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
fi
java_major=$("$JAVA_BIN" -XshowSettings:properties -version 2>&1 |
  awk '/java\.specification\.version = / { print $NF }' || true)
if [[ ! "$java_major" =~ ^[0-9]+$ ]] || (( java_major < 21 )); then
  echo 'Install Java 21 or newer, then open this launcher again.'
  exit 1
fi

if [[ "${1:-}" == --check-only ]]; then
  bash ./mvnw package
  exit 0
fi

if [[ -f study-planner.jar ]]; then
  app=study-planner.jar
else
  if [[ -n "${JAVA_HOME:-}" ]]; then
    javac_bin="$JAVA_HOME/bin/javac"
  else
    javac_bin=javac
  fi
  if ! "$javac_bin" -version >/dev/null 2>&1; then
    echo 'Building from GitHub needs the Java 21 JDK. Install the JDK or use the prebuilt app.'
    exit 1
  fi
  echo 'Building Study Planner. The first build downloads dependencies.'
  bash ./mvnw -DskipTests package
  app=target/study-planner.jar
fi
exec "$JAVA_BIN" -jar "$app" --open-browser
