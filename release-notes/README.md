# Release notes

One file per version, named after `versionName` in `app/build.gradle.kts` (for example `2.0.0.md`).

When `main` gets a new version number, the **Release** workflow (`.github/workflows/release.yml`)
builds and signs the APK and publishes the GitHub release using that version's file here.
The SHA-256 checksum of the APK is added automatically, so don't write it in the file.
If the file is missing, nothing is published and the workflow reports an error.
