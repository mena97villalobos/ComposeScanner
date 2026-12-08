# Releasing ComposeScanner / scannerKit

The whole release is driven by `.github/workflows/release.yml`. There is nothing
to run locally.

- **Library coordinates:** `com.mena97villalobos:scanner:<version>` (scanning, and generation
  through its dependency) and `com.mena97villalobos:scanner-generator:<version>` (generation only;
  no camera, no permission). Both are released together, always at the same version, from the
  same tag.
- **iOS XCFramework:** `scannerKit` (built by `scanner`, exporting `scanner-generator`)
- **Distribution:** GitHub Packages (Maven). Maven Central is the eventual home,
  but we have no Sonatype account and no GPG key today — see
  [Moving to Maven Central](#moving-to-maven-central-later).
- **Secrets in play:** only the automatic `GITHUB_TOKEN`. There are no others,
  and in particular **there is no Android release keystore**.

---

## 1. Cutting a release

### Tag format

```
v<major>.<minor>.<patch>              e.g. v1.1.0
```

Each part is 0 to 999, with nothing before or after it: no pre-release suffix. The tag
must be an ancestor of `origin/main`; tags on a side branch are rejected by the
`validate` job. So is a commit on which `ci.yml` has not run the full tier and passed
(the iOS job included): the release does not run the checks again.

### Procedure

1. Land everything you want in the release on `main`.
2. Make sure `README.md` and `scanner/README.md` describe the new public API of both modules.
3. Make sure `ci.yml` passed the full tier on that commit:

   ```shell
   gh run list --commit "$(git rev-parse origin/main)" --workflow ci.yml --json event,conclusion
   ```

   A commit that changed only Markdown files (the changelog, say) starts no `ci.yml` run.
   Start one, wait for it, and tag the commit it ran on:

   ```shell
   gh workflow run ci.yml --ref main
   ```

4. Tag the exact commit on `main` and push the tag:

   ```shell
   git checkout main && git pull
   git tag v1.1.0
   git push origin v1.1.0
   ```

5. Watch the run: <https://github.com/mena97villalobos/ComposeScanner/actions>.
6. When `finalize` goes green the release is public. Until then it is a **draft**
   and invisible to everyone but repository collaborators.

Do **not** create the GitHub Release by hand — the workflow creates it.

---

## 2. What each job does

The design goal is that a release is either fully live or not visible at all.

| Job | Runner | What it does | Idempotent? |
|---|---|---|---|
| `validate` | ubuntu | Resolves the tag, checks the tag format, checks the tag is reachable from `origin/main`, checks that `ci.yml` ran the full tier and passed its iOS step on the tagged commit (a push or manual run, not a pull request's), and fails fast if the version already exists in GitHub Packages | yes |
| `build` | ubuntu | Demo APK, Dokka HTML of both modules; stages the release assets and creates the GitHub Release **as a draft** | yes |
| `publish` | **macOS** | Assembles + zips the XCFramework, attaches it to the draft, then publishes **every** Maven publication of both modules to GitHub Packages | **no** — the publish step is the one irreversible action |
| `deploy-pages` | ubuntu | Deploys the Dokka HTML to GitHub Pages | yes |
| `finalize` | ubuntu | `gh release edit <tag> --draft=false` — the release becomes public here | yes |

The checks are not in this table: lint, every test (the iOS simulator tests included) and
the guards on what gets published (ZXing test-only, the generator's consumer floor,
camera-free) ran in `ci.yml` on the same commit, and `validate` refuses a commit on which
they did not pass (`.github/RUNNERS.md`).

Two properties matter and should not be undone:

- **Everything is published from one job, on macOS.** The root
  `kotlinMultiplatform` module is the one consumers actually depend on
  (`com.mena97villalobos:scanner:<v>`); the `-android` / `-iosarm64` / … modules
  are what it resolves *to*. Publishing them from separate jobs meant a failure
  between the two left a public release whose coordinate did not resolve. One
  Gradle invocation of `:scanner-generator:publishAllPublicationsToGitHubPackagesRepository`
  and `:scanner:publishAllPublicationsToGitHubPackagesRepository` publishes them
  together — and `scanner` together with the `scanner-generator` version its POM
  names. macOS is required for the XCFramework anyway, and it builds the
  Android AAR fine.
- **The release is a draft until `finalize`.** `finalize` needs both `publish`
  and `deploy-pages`, so nothing becomes visible until the artifacts are live.

---

## 3. When a release half-fails

Because the release stays a draft until the very end, a mid-run failure is
usually harmless — but the recovery depends on whether `publish` got as far as
uploading to GitHub Packages.

### The failure happened *before* the publish step

`validate`, `build`, `deploy-pages`, or the XCFramework steps of `publish`.
Nothing irreversible has happened.

1. Fix the problem (on `main`, if it is a code problem). If `validate` refused the commit
   because `ci.yml` had no full run on it, start one (`gh workflow run ci.yml --ref main`),
   wait for it to pass, and re-run.
2. **Re-run the failed jobs** from the Actions UI, or re-drive the whole thing:

   Actions → *Release* → **Run workflow** → enter the tag, e.g. `v1.1.0`.

   That is what the `workflow_dispatch` trigger is for: you never need to delete
   and re-push a tag. If the fix required a code change, move the tag instead
   (see below), because the workflow always checks out the tagged commit.

### The failure happened *after* the publish step

`publish` succeeded but `finalize` failed. The packages are
live; only the visibility flip is missing.

```shell
gh release edit v1.1.0 --repo mena97villalobos/ComposeScanner --draft=false
```

…or just re-run the `finalize` job.

### The publish step itself failed halfway

Gradle publishes module by module, so a network failure can leave some modules
in GitHub Packages and not others. Re-running will fail with
`409 Conflict — already exists` on the modules that made it. Delete the
already-uploaded versions (next section) and then re-run the workflow via
**Run workflow** with the same tag.

### Moving a tag

Only ever do this for a tag whose release never went public.

```shell
git tag -d v1.1.0
git push origin :refs/tags/v1.1.0
git tag v1.1.0 <new-sha>
git push origin v1.1.0
```

Deleting the tag does **not** delete the draft release or any published package
version — clean those up separately.

---

## 4. Deleting a package version and recovering

GitHub Packages **never** lets you overwrite an existing version. To re-publish
the same version you must delete it first. The `validate` job checks for this up
front so you find out in 30 seconds rather than 20 minutes.

Every release publishes ten Maven packages; a re-publish needs **all** of
them gone:

```
com.mena97villalobos.scanner                               # root kotlinMultiplatform module
com.mena97villalobos.scanner-android
com.mena97villalobos.scanner-iosarm64
com.mena97villalobos.scanner-iossimulatorarm64
com.mena97villalobos.scanner-generator                     # root kotlinMultiplatform module
com.mena97villalobos.scanner-generator-android
com.mena97villalobos.scanner-generator-iosarm64
com.mena97villalobos.scanner-generator-iossimulatorarm64
com.mena97villalobos.scanner-generator-jvm
com.mena97villalobos.scanner-generator-wasm-js
```

The `validate` job's duplicate-version guard checks all ten, so a re-run after a half-failed
publish stops in `validate` if any of them is still there.

List what exists:

```shell
gh api /users/mena97villalobos/packages/maven/com.mena97villalobos.scanner/versions \
  --jq '.[] | "\(.id)\t\(.name)"'
```

Delete one version:

```shell
gh api -X DELETE \
  /users/mena97villalobos/packages/maven/com.mena97villalobos.scanner/versions/<VERSION_ID>
```

Or via the UI: repository → **Packages** → the package → **Package settings** →
*Manage versions* → delete.

Notes:

- Deleting requires a PAT with `delete:packages` (plus `read:packages` to list).
  The workflow's `GITHUB_TOKEN` deliberately cannot do this.
- Deleting a version of a **public** package that has been downloaded more than
  5,000 times requires GitHub Support. Prefer burning a patch version
  (`v1.1.1`) over deleting a published one.
- Also delete the corresponding draft/published GitHub Release if you are
  redoing it: `gh release delete v1.1.0 --cleanup-tag`.

---

## 5. Consuming the published library

GitHub Packages requires authentication **even for public repositories**.
Consumers need a classic personal access token with the `read:packages` scope —
an anonymous Gradle build cannot resolve the artifact. This is the main practical
downside of GitHub Packages and the reason to move to Maven Central eventually.

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/mena97villalobos/ComposeScanner")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull
                    ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.token").orNull
                    ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
}
```

with, in `~/.gradle/gradle.properties` (never in the repo):

```properties
gpr.user=your-github-username
gpr.token=ghp_yourTokenWithReadPackagesScope
```

Then:

```kotlin
implementation("com.mena97villalobos:scanner:1.1.0")
```

or, for an app that only draws barcodes (from the first release that has the generator):

```kotlin
implementation("com.mena97villalobos:scanner-generator:<version>")
```

---

## 6. Release assets

| Asset | What it is |
|---|---|
| `scannerKit.xcframework.zip` | The iOS XCFramework, for consumers not using Gradle/KMP. It unzips to `scannerKit.xcframework/` and nothing else; `NOTICE` and `LICENSE` are inside that bundle (it contains the ZXing-derived encoders) |
| `scannerKit-docs-<version>.zip` | The Dokka HTML API reference of both modules (also live on GitHub Pages) |
| `composescanner-demo-<version>-debug.apk` | The demo app |

The demo APK is **debug-signed**. There is no release keystore and no signing
secret in this repository, so the APK is a convenience download for trying the
scanner out — it is not a shippable artifact, it cannot upgrade a Play-signed
install, and it should never be distributed as a product. The `-debug` suffix in
the filename exists to make that impossible to miss. If a properly signed demo
build is ever wanted, add a keystore secret and a `signingConfigs` block to
`androidApp/build.gradle.kts` first.

---

## Moving to Maven Central (later)

Nothing about the workflow shape has to change. When a Sonatype account and a
GPG key exist:

1. Add the Central repository alongside `GitHubPackages` in the `publishing { }`
   block of the root `build.gradle.kts` (it configures every published module), and
   apply the `signing` plugin.
2. Nothing to do for POM metadata — as of v1.1.0 every publication already carries
   the name, description, url, inceptionYear, licenses, developers, scm and
   issueManagement blocks Central requires, and a `-javadoc` and `-sources` jar.
   Verify with `./gradlew :scanner-generator:generatePomFileForKotlinMultiplatformPublication
   :scanner:generatePomFileForKotlinMultiplatformPublication`.
3. Add the Sonatype username/password and GPG key/passphrase as repository
   secrets, and add one more publish step to the `publish` job.

Keep it in the same single macOS job, for the same atomicity reason.
