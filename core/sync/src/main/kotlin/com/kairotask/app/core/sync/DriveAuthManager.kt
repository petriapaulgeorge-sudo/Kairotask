package com.kairotask.app.core.sync

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String, val accountEmail: String?) : DriveAuthOutcome
    data class NeedsConsentResolution(val pendingIntent: PendingIntent) : DriveAuthOutcome
    data class Failure(val reason: String) : DriveAuthOutcome
}

/**
 * Modern Google Identity Auth helper combining:
 * 1) Android Credential Manager (`GetGoogleIdOption`) for user sign-in identity
 * 2) `Identity.getAuthorizationClient` requesting strictly `https://www.googleapis.com/auth/drive.appdata`
 */
@Singleton
class DriveAuthManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val credentialManager by lazy { CredentialManager.create(context) }

    suspend fun requestDriveAppDataAuthorization(): DriveAuthOutcome {
        return runCatching {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(HttpsDriveAppDataClient.DRIVE_APPDATA_SCOPE)))
                .build()

            val result: AuthorizationResult = suspendCancellableCoroutine { cont ->
                Identity.getAuthorizationClient(context)
                    .authorize(request)
                    .addOnSuccessListener { res -> if (cont.isActive) cont.resume(res) }
                    .addOnFailureListener { ex -> if (cont.isActive) cont.resumeWithException(ex) }
            }

            if (result.hasResolution()) {
                val pi = result.pendingIntent
                if (pi != null) {
                    DriveAuthOutcome.NeedsConsentResolution(pi)
                } else {
                    DriveAuthOutcome.Failure("Google Drive consent resolution unavailable.")
                }
            } else {
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    DriveAuthOutcome.Failure("No OAuth access token returned for drive.appdata.")
                } else {
                    DriveAuthOutcome.Authorized(
                        accessToken = token,
                        accountEmail = result.toGoogleSignInAccount()?.email
                    )
                }
            }
        }.getOrElse { err ->
            DriveAuthOutcome.Failure(err.message ?: "Google Play Services authorization failed.")
        }
    }

    fun parseAuthorizationActivityResult(data: Intent?): DriveAuthOutcome {
        if (data == null) return DriveAuthOutcome.Failure("Authorization canceled.")
        return runCatching {
            val res = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = res.accessToken
            if (token.isNullOrBlank()) {
                DriveAuthOutcome.Failure("Access token missing after consent.")
            } else {
                DriveAuthOutcome.Authorized(
                    accessToken = token,
                    accountEmail = res.toGoogleSignInAccount()?.email
                )
            }
        }.getOrElse { err ->
            DriveAuthOutcome.Failure(err.message ?: "Could not parse Google authorization result.")
        }
    }

    /**
     * Optional Credential Manager Google ID sign-in step when a Web Client ID is configured.
     */
    suspend fun signInWithCredentialManager(activity: Activity, webClientId: String): Result<String> =
        runCatching {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(activity, request)
            val googleCred = GoogleIdTokenCredential.createFrom(response.credential.data)
            googleCred.id
        }
}
