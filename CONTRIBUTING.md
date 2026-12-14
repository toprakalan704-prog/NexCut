# Working on NexCut

Use main for reviewed snapshots and development/v0.5.0 for the active milestone. Branch from the active milestone for focused changes. Use a pull request with the affected platform, scope, reproduction steps, tests, limitations and rollback plan. Never attach private media, credentials, machine logs or signing material.

## Verification

- Windows changes require the fresh-directory checks in HANDOFF.md. Verify the installer separately and keep the application, installer and SBOM versions aligned.
- Mobile changes require core tests, lint and APK verification. Record device tests separately. Keep the application ID stable and increase versionCode for each distributed build.
- Website changes require keyboard navigation, valid internal links, responsive layouts and accurate build labels. Host only site/ if publication is approved.

## Release policy

Use studio-vX.Y.Z and mobile-vX.Y.Z tags only for approved releases. For a release candidate record the source commit, tool versions, checksums, signing identity, license review and limitations. Keep debug keys and unsigned bundles out of release assets. Require a second-machine Windows test and an Android device export test for the respective platform. No release tags, automation, hosting or public downloads are enabled by this snapshot.
