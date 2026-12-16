package dev.nexcut.studio.account

/** One open-source or third-party component shipped in the app, with the licence its Maven POM declares. */
internal data class Notice(val name: String, val group: String, val licence: String, val url: String)

private const val APACHE = "Apache License 2.0"
private const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
private const val SDK = "Android Software Development Kit License"
private const val SDK_URL = "https://developer.android.com/studio/terms"

/**
 * Libraries in the app (direct dependencies in app/build.gradle plus the notable runtime ones they bring).
 * Licences were read from each library's POM. NoticesTest fails when a dependency group is added without an entry.
 */
internal val notices = listOf(
    Notice("Jetpack Compose and Material 3", "androidx.compose", APACHE, APACHE_URL),
    Notice("AndroidX Activity", "androidx.activity", APACHE, APACHE_URL),
    Notice("AndroidX Media3 (ExoPlayer, Transformer)", "androidx.media3", APACHE, APACHE_URL),
    Notice("AndroidX Credential Manager", "androidx.credentials", APACHE, APACHE_URL),
    Notice("Sign in with Google (googleid)", "com.google.android.libraries.identity.googleid", SDK, SDK_URL),
    Notice("Google Play services auth", "com.google.android.gms", SDK, SDK_URL),
    Notice("supabase-kt (Auth, Functions)", "io.github.jan-tennert.supabase", "MIT License",
        "https://github.com/supabase-community/supabase-kt/blob/master/LICENSE"),
    Notice("Ktor client", "io.ktor", APACHE, APACHE_URL),
    Notice("Kotlin standard library", "org.jetbrains.kotlin", APACHE, APACHE_URL),
    Notice("kotlinx.coroutines and kotlinx.serialization", "org.jetbrains.kotlinx", APACHE, APACHE_URL),
)
