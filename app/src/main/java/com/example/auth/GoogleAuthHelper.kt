package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

internal fun FirebaseAuth.observeCurrentUser(): Flow<FirebaseUser?> = callbackFlow {
    val authListener = FirebaseAuth.AuthStateListener { instance ->
        trySend(instance.currentUser)
    }
    addAuthStateListener(authListener)
    awaitClose { removeAuthStateListener(authListener) }
}

private tailrec fun Context.unwrapActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.unwrapActivity()
    else -> null
}

object GoogleAuthClient {

    fun trySilentSignIn(
        context: Context,
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onSignedIn: () -> Unit,
        onNeedsInteractiveSignIn: () -> Unit
    ) {
        if (Firebase.auth.currentUser != null) {
            onSignedIn()
            return
        }
        val webClientId = resolveWebClientId(context) ?: run {
            onNeedsInteractiveSignIn()
            return
        }
        val activity = context.unwrapActivity() ?: run {
            onNeedsInteractiveSignIn()
            return
        }

        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        scope.launch {
            try {
                val result = credentialManager.getCredential(activity, request)
                val credential = result.credential
                if (
                    credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    val firebaseCred = GoogleAuthProvider.getCredential(token, null)
                    Firebase.auth.signInWithCredential(firebaseCred).await()
                    onSignedIn()
                } else {
                    onNeedsInteractiveSignIn()
                }
            } catch (_: Exception) {
                onNeedsInteractiveSignIn()
            }
        }
    }

    fun launchInteractiveSignIn(
        context: Context,
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onSignedIn: () -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit
    ) {
        val webClientId = resolveWebClientId(context) ?: run {
            onError("Google Sign-In configuration missing: default_web_client_id not found.")
            return
        }
        val activity = context.unwrapActivity() ?: run {
            onError("Unable to start sign-in from the current screen.")
            return
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        scope.launch {
            try {
                val result = credentialManager.getCredential(activity, request)
                val credential = result.credential
                if (
                    credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    val firebaseCred = GoogleAuthProvider.getCredential(token, null)
                    Firebase.auth.signInWithCredential(firebaseCred).await()
                    onSignedIn()
                } else {
                    onError("Unexpected sign-in credential received.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                onCancelled()
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed", e)
                onError(e.localizedMessage ?: "Google Sign-In failed.")
            }
        }
    }

    fun signOut(
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onFinished: () -> Unit = {}
    ) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to clear Credential Manager state: ${e.message}")
                } finally {
                    Firebase.auth.signOut()
                    onFinished()
                }
            }
        }
    }

    private fun resolveWebClientId(context: Context): String? = try {
        context.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}
