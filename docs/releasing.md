# Releasing Pineapple

Phones only accept an update signed with the same key as the installed app. **Lose the key and nobody who has Pineapple can update it.** Keep it in two places outside GitHub, and never commit it.

## Once: give GitHub the key

Repository > Settings > Secrets and variables > Actions > New repository secret, twice:

| Name | Value |
| --- | --- |
| `SIGNING_KEY` | the keystore as one line of text: `base64 -w0 pineapple-release.jks` |
| `SIGNING_PASSWORD` | its password |

GitHub never shows a secret again after saving, so it is not a backup.

## Each release

1. Raise `versionCode` by one and set `versionName` in `app/build.gradle.kts`, and the version in `ui/Panels.kt`. Android refuses an update whose code isn't higher. Push to the default branch and wait for **Check** to turn green.
2. Actions > **Release** > Run workflow. Write a sentence about what's new.
3. It tests, builds, signs, checks the key and makes a draft. Open Releases, install the APK on a phone, then press Publish. Clear the draft box to publish straight away.

It stops if the version is already released, a test fails or the key is not Pineapple's.

## By hand

Build with `PINEAPPLE_KEYSTORE` (path) and `PINEAPPLE_KEYSTORE_PASSWORD` set: `./gradlew :app:assembleRelease`. Then Releases > Draft a new release, make the tag `v` + version, attach the APK, publish.

## Something went wrong

A published version can't be taken back from phones, and Android won't install a lower one over it. Fix it and release a higher version.
