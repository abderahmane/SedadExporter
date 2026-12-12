#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=app/src/main/java/mr/sedad/exporter
jar=$(mktemp -d)
trap 'rm -rf "$jar"' EXIT
kotlinc "$base/Transaction.kt" "$base/TransactionParser.kt" "$base/Dedup.kt" "$base/CsvExporter.kt" "$base/HistoryNavigation.kt" app/src/test/java/mr/sedad/exporter/CoreChecks.kt app/src/test/java/mr/sedad/exporter/NavigationChecks.kt -include-runtime -d "$jar/tests.jar"
java -cp "$jar/tests.jar" mr.sedad.exporter.CoreChecks
