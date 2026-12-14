# NexCut Mobile · 14 December 2026

Private alpha 0.1.0-alpha02, code 3. The offline Gradle build produced a debug APK, unsigned standalone release APK and unsigned AAB. Seven JVM tests passed. Both lint reports were clean. The manifest merger warned about a redundant INTERNET removal rule. The merged release requests only its own receiver permission, with no INTERNET or ACCESS_NETWORK_STATE permission.

The unsigned APK passed package, version, permission and ZIP alignment inspection. The graphics path library had 16 KiB LOAD alignment on all four packaged ABIs. The release check rejected a debug APK and rejected the unsigned APK in signed mode. No production key was used. A positive check against a trusted production certificate remains pending.

No device runtime tests performed. Test restoration of unsaved edits after rotation, URI access after restart, space pressure, cancellation, foreground playback, HDR and source preservation. Exact URI comparison cannot detect every alias provided by different document providers. Review the [submission draft](APKMIRROR.md) and [device plan](../TESTS.md) before distribution.
