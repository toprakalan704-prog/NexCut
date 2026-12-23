package dev.nexcut.studio.account

/** One open-source or third-party component shipped in the app, with the licence its Maven POM declares. */
internal data class Notice(val name: String, val group: String, val licence: String, val url: String)

private const val APACHE = "Apache License 2.0"
private const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

/**
 * Libraries in the app (direct dependencies in app/build.gradle plus the notable runtime ones they bring).
 * Licences were read from each library's POM. NoticesTest fails when a dependency group is added without an entry.
 */
internal val notices = listOf(
    Notice("Jetpack Compose and Material 3", "androidx.compose", APACHE, APACHE_URL),
    Notice("AndroidX Activity", "androidx.activity", APACHE, APACHE_URL),
    Notice("AndroidX Media3 (ExoPlayer, Transformer)", "androidx.media3", APACHE, APACHE_URL),
    Notice("Kotlin standard library", "org.jetbrains.kotlin", APACHE, APACHE_URL),
    Notice("kotlinx.coroutines", "org.jetbrains.kotlinx", APACHE, APACHE_URL),
    Notice("Inter typeface", "fonts.inter", "SIL Open Font License 1.1", "https://github.com/rsms/inter"),
    Notice("Manrope typeface", "fonts.manrope", "SIL Open Font License 1.1", "https://github.com/googlefonts/manrope"),
)
