# Contributing

Setup and running the app are in [`README.md`](README.md#build-and-run).

## Checks

CI runs these on every pull request. Run them before you push:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug
(cd cloudflare/worker && npm ci && npm run typecheck)
```

Android Studio also lists them as shared run configurations (stored in `.run/`).

`app/lint-baseline.xml` holds the lint issues that existed when the check was added. New errors fail the build. Fix them instead of adding them to the baseline.

Each CI run uploads the debug APK, so a reviewer can install a pull request without building it.

## Commit messages

The changelog is generated from commit messages, so start each one with a type:

| Type | Changelog section |
| --- | --- |
| `feat:` | Added |
| `fix:` | Fixed |
| `perf:` | Faster |
| `refactor:` | Changed |
| `docs:` | Documentation |
| `build:` `ci:` `chore:` `test:` `style:` | Development |

A scope is optional: `fix(reader): keep zoom after rotation`. Run `./scripts/changelog.sh` to preview the unreleased section.

To describe a bigger change in your own words, add it to `CHANGELOG.md` under `## Unreleased` and `### Highlights`. The release script moves those notes into the new version.

## Releases

1. On `master`, run `./scripts/release.sh 0.4.0`. It updates the version and `CHANGELOG.md`, commits, and tags. It does not push.
2. Review the commit, then run `git push --follow-tags`.
3. The Release workflow builds a signed APK and drafts a GitHub release. Review and publish the draft.

The workflow needs these repository settings (Settings > Secrets and variables > Actions):

| Kind | Name | Value |
| --- | --- | --- |
| Secret | `SIGNING_KEYSTORE_BASE64` | `base64 < your.keystore` |
| Secret | `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD` | Keystore credentials |
| Variable | `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `CLOUDFLARE_WORKER_URL` | Public backend settings. Leave empty for a guest-only build |

Sign with the same key as earlier releases, or Android will refuse to update installed copies.

To sign a release build locally, create `keystore.properties` (ignored by Git) with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`.
