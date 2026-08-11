#!/usr/bin/env sh
set -e
BASE_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
MAVEN_VERSION=3.9.9
MAVEN_HOME="$BASE_DIR/.mvn/wrapper/dists/apache-maven-$MAVEN_VERSION"
MAVEN_CMD="$MAVEN_HOME/bin/mvn"
if [ ! -x "$MAVEN_CMD" ]; then
  mkdir -p "$BASE_DIR/.mvn/wrapper/dists"
  ZIP="$BASE_DIR/.mvn/wrapper/dists/apache-maven.zip"
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$MAVEN_VERSION/apache-maven-$MAVEN_VERSION-bin.zip" -o "$ZIP"
  else
    wget -q "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$MAVEN_VERSION/apache-maven-$MAVEN_VERSION-bin.zip" -O "$ZIP"
  fi
  unzip -q -o "$ZIP" -d "$BASE_DIR/.mvn/wrapper/dists"
fi
exec "$MAVEN_CMD" "$@"

