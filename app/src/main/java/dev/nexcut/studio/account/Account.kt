package dev.nexcut.studio.account

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dev.nexcut.studio.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.functions.functions
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

/** What the Account area shows. Only the email and display name are read from the session. */
data class AccountUser(val email: String, val name: String?)

/**
 * Optional Google sign-in through Supabase Auth.
 *
 * Nothing here runs unless the user opens Account (or was already signed in and opens it).
 * Editing and export never call into this class.
 */
class Account {

    val configured: Boolean = BuildConfig.SUPABASE_URL.startsWith("https://") &&
        BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotBlank() &&
        BuildConfig.GOOGLE_WEB_CLIENT_ID.endsWith(".apps.googleusercontent.com")

    var user by mutableStateOf<AccountUser?>(null)
        private set

    // Created on first use so a signed-out user never makes a Supabase request.
    private val client: SupabaseClient by lazy {
        check(configured)
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY) {
            install(Auth)
            install(Functions)
        }
    }

    /** Loads a previously stored session from this device (and refreshes it if needed). */
    suspend fun restore() {
        if (!configured) return
        runCatching { client.auth.awaitInitialization() }
        user = client.auth.currentUserOrNull()?.toAccountUser()
    }

    /** Returns null on success or a short message for the user. */
    suspend fun signIn(activity: Activity): String? {
        if (!configured) return "Sign-in isn't set up in this build."
        val rawNonce = ByteArray(32).also(SecureRandom()::nextBytes)
            .let { Base64.encodeToString(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
        // Google receives the SHA-256 of the nonce; Supabase receives the raw value and checks it.
        val hashedNonce = MessageDigest.getInstance("SHA-256").digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setNonce(hashedNonce)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                return "Unexpected sign-in response."
            val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            client.auth.signInWith(IDToken) {
                this.idToken = idToken
                provider = Google
                nonce = rawNonce
            }
            user = client.auth.currentUserOrNull()?.toAccountUser()
            if (user == null) "Signed in, but the account could not be read." else null
        } catch (e: CancellationException) { throw e }
        catch (_: GetCredentialCancellationException) { null }
        catch (_: NoCredentialException) { "No Google account is available on this device." }
        catch (_: GetCredentialException) { "Google sign-in didn't complete. Check your connection and try again." }
        catch (_: Exception) { "Sign-in failed. Check your connection and try again." }
    }

    suspend fun signOut(activity: Activity) {
        if (configured) runCatching { client.auth.signOut() }
        if (configured) runCatching { client.auth.clearSession() }
        runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
        user = null
    }

    /**
     * Calls the delete-account Edge Function with the current session. The function deletes the
     * auth user and every row they own. Local projects and media on this device are not touched.
     */
    suspend fun deleteAccount(activity: Activity): String? {
        if (!configured || user == null) return "You're not signed in."
        return try {
            val response = client.functions.invoke("delete-account")
            if (!response.status.isSuccess()) return "Couldn't delete the account (${response.status.value}). Try again."
            runCatching { client.auth.clearSession() }
            runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
            user = null
            null
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "Couldn't reach the server. Your account was not deleted." }
    }

    private fun UserInfo.toAccountUser(): AccountUser? {
        val mail = email ?: return null
        val meta = userMetadata
        val name = (meta?.get("full_name") ?: meta?.get("name"))?.toString()?.trim('"')
        return AccountUser(mail, name?.takeIf { it.isNotBlank() })
    }
}
