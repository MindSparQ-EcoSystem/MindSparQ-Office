package com.example.core.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "GoogleAuthManager"

data class UserProfileState(
    val isSignedIn: Boolean = false,
    val uid: String = "",
    val displayName: String = "MindSparQ Workspace User",
    val email: String = "Local-First Profile (Offline Ready)",
    val photoUrl: String? = null,
    val isEmailVerified: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val initials: String
        get() {
            val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            return when {
                parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "MS"
            }
        }
}

tailrec fun Context?.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * Direct Google Sign-In authentication manager using Jetpack Credential Manager
 * (`GetSignInWithGoogleOption` exclusively — one option per request) backed by Firebase Auth.
 * Keeps MindSparQ Office 100% usable in Local-First mode while allowing explicit Google Sign-In
 * from Settings Profile without auto-signing in unexpectedly.
 */
class GoogleAuthManager {

    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrElse { e ->
        Log.w(TAG, "FirebaseAuth unavailable (google-services.json missing); running in Local-First mode.", e)
        null
    }

    private val _profile = MutableStateFlow(mapUser(auth?.currentUser))
    val profile: StateFlow<UserProfileState> = _profile.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _profile.update { current ->
            val mapped = mapUser(firebaseAuth.currentUser)
            mapped.copy(isLoading = false, errorMessage = current.errorMessage)
        }
    }

    init {
        auth?.addAuthStateListener(authListener)
    }

    fun clearError() {
        _profile.update { it.copy(errorMessage = null) }
    }

    fun signInWithGoogle(
        context: Context,
        scope: CoroutineScope,
        onSuccess: (UserProfileState) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            val msg = "Firebase Sign-In is not configured in this local build. Continuing in Local-First mode."
            _profile.update { it.copy(isLoading = false, errorMessage = msg) }
            onError(msg)
            return
        }

        val activity = context.findHostActivity()
        if (activity == null) {
            val msg = "Unable to launch Google Sign-In without an Activity context."
            _profile.update { it.copy(isLoading = false, errorMessage = msg) }
            onError(msg)
            return
        }

        val webClientId = try {
            val resId = context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                context.packageName
            )
            if (resId != 0) context.getString(resId) else ""
        } catch (_: Exception) {
            ""
        }
        if (webClientId.isBlank()) {
            val msg = "Google Sign-In configuration missing: default_web_client_id not found."
            _profile.update { it.copy(isLoading = false, errorMessage = msg) }
            onError(msg)
            return
        }

        val credentialManager = CredentialManager.create(context)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        _profile.update { it.copy(isLoading = true, errorMessage = null) }

        scope.launch {
            try {
                val result = credentialManager.getCredential(activity, request)
                val cred = result.credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    val firebaseCred = GoogleAuthProvider.getCredential(googleToken, null)
                    val authResult = firebaseAuth.signInWithCredential(firebaseCred).await()
                    val mapped = mapUser(authResult.user)
                    _profile.value = mapped
                    onSuccess(mapped)
                } else {
                    val msg = "Unexpected Google credential type received."
                    _profile.update { it.copy(isLoading = false, errorMessage = msg) }
                    onError(msg)
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                _profile.update { it.copy(isLoading = false) }
            } catch (e: NoCredentialException) {
                Log.w(TAG, "No Google credentials available on device: ${e.message}", e)
                val msg = "No Google account available on this device. Add a Google account in device Settings or continue in Local-First mode."
                _profile.update { it.copy(isLoading = false, errorMessage = msg) }
                onError(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed", e)
                val msg = e.localizedMessage ?: "Google Sign-In failed. Please try again."
                _profile.update { it.copy(isLoading = false, errorMessage = msg) }
                onError(msg)
            }
        }
    }

    fun signOut(
        context: Context,
        scope: CoroutineScope,
        onComplete: () -> Unit = {}
    ) {
        val credentialManager = CredentialManager.create(context)
        _profile.update { it.copy(isLoading = true, errorMessage = null) }
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear Credential Manager state: ${e.message}")
                } finally {
                    auth?.signOut()
                    _profile.value = mapUser(null)
                    onComplete()
                }
            }
        }
    }

    fun dispose() {
        auth?.removeAuthStateListener(authListener)
    }

    private fun mapUser(user: FirebaseUser?): UserProfileState {
        return if (user != null) {
            UserProfileState(
                isSignedIn = true,
                uid = user.uid,
                displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Google Account",
                email = user.email?.takeIf { it.isNotBlank() } ?: "Verified Google User",
                photoUrl = user.photoUrl?.toString(),
                isEmailVerified = user.isEmailVerified,
                isLoading = false,
                errorMessage = null
            )
        } else {
            UserProfileState(isSignedIn = false)
        }
    }
}
