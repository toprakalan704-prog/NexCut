# Dependency delta

No application dependencies or locks changed. See windows/packages.lock.json, windows/publish.lock.json, windows/sbom.cdx.json, gradle/libs.versions.toml, app/gradle.lockfile and core/gradle.lockfile for exact inputs.

- Studio uses .NET 10 WPF, WebView2 1.0.4314.35, AngleSharp 1.11.1, FFmpeg and FFprobe Gyan essentials 9.1, and Inno Setup 7.1.1. The existing GPL build includes libx264 and libx265. It is unsuitable for an LGPL-only package. Review matching source, patches, build scripts, redistribution terms and codec patents before any public release. See windows/NOTICE.md.
- Mobile uses JDK 17, Gradle 8.13, AGP 8.13.2, Kotlin 2.2.21, Compose BOM 2025.10.01, Activity Compose 1.11.0 and Media3 1.8.0. JUnit 4.13.2 is test-only.
- Development tools outside the applications include Python 3.12 standard library for exchange tests, Node 26, PGlite 0.6.3 for disposable PostgreSQL and Supabase CLI 3.6.0 for local migration scaffolding. No database client or inference runtime ships in either editor.
