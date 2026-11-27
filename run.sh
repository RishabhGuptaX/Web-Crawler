#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mvn clean package
exec java -jar target/advanced-web-crawler-1.2.0.jar "$@"
