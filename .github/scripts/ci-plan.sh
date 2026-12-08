#!/bin/bash
# Decides what one CI run does, and prints it as key=value lines for $GITHUB_OUTPUT:
#   tier       gate (lint and unit tests) or full (the gate, then everything else Linux can check)
#   workflows  true when a file under .github changed, so the workflow audit runs
#   ios        true when the macOS job runs the iOS simulator tests: always with the full tier, and on a pull request
#              that changes the libraries' sources, the iOS app, the build or scripts/check.sh
# Reads EVENT, BASE, HEAD_REF and INPUT_TIER from the environment (ci.yml sets them).
#   main, a manual run, a Renovate branch, or a pull request that changes the build: full.
#   Any other pull request: gate.
# When the changed files cannot be listed, it answers full, true and true.
# Try it locally: EVENT=pull_request BASE=origin/main HEAD_REF=my-branch .github/scripts/ci-plan.sh
set -euo pipefail

say() {
  local ios="$3"
  if [ "$1" = full ]; then ios=true; fi
  printf 'tier=%s\nworkflows=%s\nios=%s\n' "$1" "$2" "$ios"
  exit 0
}

base="${BASE:-}"
case "${EVENT:-}" in
  workflow_dispatch) say "${INPUT_TIER:-full}" true false ;;
  pull_request) tier=gate; range="$base...HEAD" ;;
  *) tier=full; range="$base..HEAD" ;;
esac

case "${HEAD_REF:-}" in renovate/*) tier=full ;; esac

case "$base" in ''|0000000000000000000000000000000000000000) say full true true ;; esac
git cat-file -e "$base^{commit}" 2>/dev/null || say full true true

workflows=false
ios=false
while IFS= read -r f; do
  case "$f" in
    .github/*) workflows=true; tier=full ;;
    gradle/*|*.gradle.kts|gradle.properties|gradlew|gradlew.bat|renovate.json|deploy/*|Dockerfile|*/Dockerfile|scripts/check.sh)
      tier=full ;;
  esac
  case "$f" in
    scanner/src/*|scanner-generator/src/*|iosApp/*|gradle/*|*.gradle.kts|gradle.properties|scripts/check.sh) ios=true ;;
  esac
done < <(git diff --name-only "$range")

say "$tier" "$workflows" "$ios"
