# Runners and CI tiers

The ci-pipelines standard, migrated 2026-12-08. `scripts/check.sh` is what CI runs; run the same script locally first.

## Runners

| Job | Runner | Why |
|---|---|---|
| `ci.yml` `check`, `release.yml` `validate`, `build`, `deploy-pages`, `finalize` | GitHub-hosted `ubuntu-latest` | |
| `ci.yml` `ios`, `release.yml` `publish` | GitHub-hosted `macos-latest` | the iOS simulator tests, the `scannerKit` link and the XCFramework need Xcode |

This repository is public. runner-manager's NAS and desk runners would serve it only as an untrusted LIGHT runner
(`self-hosted-runners` section 4), so it has no `composescanner-1` or `composescanner-desk` runner, no `runnermgr`
label and no `RUNNER_PREFERENCE` expression, and it sits outside the NAS's one-slot budget. Moving it would need the
owner's yes and those two runners created first.

Differences from the NAS template, because of the hosted runners:

- `scripts/check.sh` passes `--console=plain` in CI and no memory bounds: a hosted runner has 16 GiB, and
  `gradle.properties` decides the heap there as it does locally. No memory step either; that action reads the NAS
  container's cgroup.
- `setup-gradle` keeps its cache on in `ci.yml` (it writes from `main`'s runs and reads everywhere else), and
  `actions/cache` keeps `~/.konan` in both `ci.yml` jobs: a hosted runner has no volume to keep them on (owner,
  answer 62). `release.yml` caches nothing, so a cache another run wrote never reaches a published build (zizmor
  cache-poisoning); its Kotlin/Native toolchain downloads cold each release.
- No klave fetch and no `id-token: write` in `ci.yml`: the build reads nothing from GitHub Packages. Publishing uses the
  job's `GITHUB_TOKEN`. The only `id-token: write` is `release.yml`'s `deploy-pages`, which GitHub Pages requires.

## Tiers

| Tier | Runs when | What runs | Timeouts |
|---|---|---|---|
| Gate | Every non-draft pull request; a dispatch with `tier=gate` | `check`: `scripts/check.sh gate`, Android lint of both libraries, then `testAndroidHostTest` of both and the generator's `jvmTest`. zizmor when `.github/` changed | step 15, job 30 |
| Full | Every push to `main`, a manual run (default), a pull request from `renovate/*` or one that changes `gradle/**`, `*.gradle.kts`, `gradle.properties`, `gradlew*`, `renovate.json`, `scripts/check.sh` or `.github/**` | The gate, then `scripts/check.sh rest`: the generator's wasm compile, its JVM and Android host tests on the scanner's Compose, the three publication guards (ZXing stays test-only, the generator's consumer floor, the generator stays camera-free), the iOS compile of both modules, `:androidApp:assembleDebug` | step 20, job 30 |
| iOS | After `check` passed, when the plan says `ios=true`: always with the full tier, and on a pull request that changes `scanner/src/**`, `scanner-generator/src/**`, `iosApp/**`, `gradle/**`, `*.gradle.kts`, `gradle.properties` or `scripts/check.sh` (owner, answer 63) | `ios` job: `scripts/check.sh ios`, which boots the newest iOS runtime's first iPhone, runs `iosSimulatorArm64Test` of both modules, the generator's again on the scanner's Compose, and links `scannerKit` | step 50, job 60 |
| Release | A `vX.Y.Z` tag, each part 0 to 999; `workflow_dispatch` with an existing tag to re-drive one | `validate`: tag form, the commit is on `main`, `ci.yml` ran the full tier and passed its iOS step on it (`actions: read`), the version is not in GitHub Packages yet. Then the demo APK, Dokka, the draft release, the XCFramework, the publish, Pages, the flip. No checks are run again | jobs 10, 30, 60 (`publish`), 10, 10 |

Changes to `**.md`, `docs/**`, `.claude/**`, `.cursor/**` and `.gitignore` start no run. Drafts start no job.

What a gate-only pull request leaves to `main`: the generator's wasm compile, its tests on the scanner's Compose, the
three publication guards, the iOS compile and the demo APK, and the iOS simulator tests when `ios=false` (a change
outside the libraries' sources and the build, such as `composeApp/` or `androidApp/`). A pull request that breaks those
passes its checks and turns `main` red, and a release refuses that commit because `main`'s full run on it failed.

What no tier runs: the camera (instrumented tests, a real device), the wasm tests in a browser (compile only), the
`iosApp` Xcode project and `composeApp`'s iOS framework.

A release commit that changed only `CHANGELOG.md` or `README.md` has no `ci.yml` run. Start one before tagging
(`gh workflow run ci.yml --ref main`) and wait for it; `.github/RELEASING.md`, "Procedure".

## Measured

| Where | Gate | Rest | iOS | Notes |
|---|---|---|---|---|
| Before: `main.yml` run 47190352284 (2026-12-03) | 3 min 50 s (lint 158 s, unit tests 72 s) | about 4 min (the other steps of `check`, 8.3 min in all) | 33.6 min (`test-ios`; 39.4 on the pull request of the same day) | every pull request ran all of it, 38 to 39 min wall time; the v3.0.0 release ran it again, 41 min |
| Local, owner's Mac (Apple silicon), fresh worktree, `CI=true`, other Gradle builds running | 2 min 49 s | 3 min 4 s | 6 min 28 s (simulator booted by the script and shut down again) | |
| First `main` run | | | | |
