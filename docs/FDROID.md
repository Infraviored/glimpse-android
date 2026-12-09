# F-Droid & IzzyOnDroid Submission Guide

This document contains the prepared metadata and submission texts for listing **Glimpse** (`com.infraviored.glimpse`) on **F-Droid** and **IzzyOnDroid**. Do not submit from automation; the repository owner submits these using their own GitLab / Codeberg accounts.

---

## 1. F-Droid (`gitlab.com/fdroid/fdroiddata`)

Fork [fdroid/fdroiddata](https://gitlab.com/fdroid/fdroiddata), add the file below as `metadata/com.infraviored.glimpse.yml`, and open a Merge Request.

> **Note on Reproducible Builds & Fastlane:**
> - `v2.6.0` was tagged before `fastlane/` was added to the repository. F-Droid reads Fastlane metadata from the repository's default branch (`main`), so merging `docs/fdroid` into `main` makes the metadata available immediately.
> - If you want F-Droid to verify **Reproducible Builds** against your signed GitHub Release APK (`Binaries: https://github.com/Infraviored/glimpse-android/releases/download/v%v/glimpse-%v.apk` or whatever exact asset filename you publish), uncomment the `Binaries:` line and match the exact APK filename in your GitHub release. Otherwise F-Droid will build from source and sign with F-Droid's signing key.
> - Verify `Categories` and `AllowedAPKSigningKeys` if using `Binaries:`.

### `metadata/com.infraviored.glimpse.yml`

```yaml
Categories:
  - Multimedia
  - Internet
License: AGPL-3.0-or-later
AuthorName: Infraviored
SourceCode: https://github.com/Infraviored/glimpse-android
IssueTracker: https://github.com/Infraviored/glimpse-android/issues
Changelog: https://github.com/Infraviored/glimpse-android/releases

AutoName: Glimpse

RepoType: git
Repo: https://github.com/Infraviored/glimpse-android.git

Builds:
  - versionName: 2.6.0
    versionCode: 27
    commit: v2.6.0
    subdir: app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 2.6.0
CurrentVersionCode: 27
```

---

## 2. IzzyOnDroid (`codeberg.org/IzzyOnDroid/repodata`)

Open a new issue on [IzzyOnDroid/repodata](https://codeberg.org/IzzyOnDroid/repodata/issues) with the following text:

**Title:**
`[Inclusion Request] Glimpse (com.infraviored.glimpse)`

**Body:**
```markdown
### App Information
- **App Name:** Glimpse
- **Package Name:** `com.infraviored.glimpse`
- **Source Code:** https://github.com/Infraviored/glimpse-android
- **Release / APK URL:** https://github.com/Infraviored/glimpse-android/releases
- **License:** AGPL-3.0-or-later
- **Fastlane Metadata:** Included in repository under `fastlane/metadata/android/` (`en-US` and `de-DE`)

### Description
Glimpse for Android is the companion app for the [Glimpse Nextcloud app](https://apps.nextcloud.com/apps/glimpse) ([server repository](https://github.com/Infraviored/nextcloud-immich-search)), allowing users to search their Nextcloud photos and videos by content and people, powered by their own Immich instance.

### Compliance Notes
- 100% FOSS (Kotlin, Jetpack Compose, OkHttp, Coil 3, Media3 ExoPlayer, kotlinx.serialization).
- No proprietary SDKs (no Google Play Services, Firebase, Crashlytics, or analytics).
- `dependenciesInfo` is disabled (`includeInApk = false`, `includeInBundle = false`).
- Signed release APKs are published on GitHub Releases (currently `v2.6.0`, `versionCode` 27).
- Requires a self-hosted Nextcloud server with the Glimpse app enabled.
```
