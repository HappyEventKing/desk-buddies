#!/usr/bin/env bash
set -euo pipefail
TASK_ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
TASK_JDK="${DESK_JDK_HOME:-${JAVA_HOME:-$HOME/.local/share/android-dev/jdk}}"
mkdir -p "$TASK_ROOT/build/tests"
"$TASK_JDK/bin/javac" --release 8 -encoding UTF-8 -d "$TASK_ROOT/build/tests" \
    "$TASK_ROOT/app/src/main/java/local/deskbuddies/AgentStore.java" "$TASK_ROOT/tests/AgentStoreTest.java" \
    "$TASK_ROOT/app/src/main/java/local/deskbuddies/NightMode.java" "$TASK_ROOT/tests/NightModeTest.java"
"$TASK_JDK/bin/java" -cp "$TASK_ROOT/build/tests" local.deskbuddies.AgentStoreTest
"$TASK_JDK/bin/java" -cp "$TASK_ROOT/build/tests" local.deskbuddies.NightModeTest
