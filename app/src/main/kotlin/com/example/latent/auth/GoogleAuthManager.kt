package com.example.latent.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.latent.R
import com.example.latent.security.LatentSecurity
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

class GoogleAuthManager {

    private val auth: FirebaseAuth = Firebase.auth

    private val _currentUser = MutableStateFlow(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    @Volatile
    private var suppressAuthEmit = false

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        if (!suppressAuthEmit) {
            _currentUser.value = firebaseAuth.currentUser
        }
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    suspend fun signInWithGoogle(activityContext: Context): Result<FirebaseUser> {
        return runCatching {
            val webClientId = activityContext.getString(R.string.default_web_client_id)
            val credentialManager = CredentialManager.create(activityContext)

            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = try {
                credentialManager.getCredential(
                    context = activityContext,
                    request = request,
                )
            } catch (e: NoCredentialException) {
                throw IllegalStateException(
                    "No Google account found on this device. Add a Google account in Android Settings and try again.",
                    e,
                )
            } catch (e: GetCredentialCancellationException) {
                throw IllegalStateException("Google sign-in was canceled.", e)
            }

            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user ?: error("Firebase sign-in returned no user.")
                _currentUser.value = user
                user
            } else {
                error("Unsupported credential type returned by Google Sign-In.")
            }
        }
    }

    suspend fun signInWithHandlePassword(
        cleanHandle: String,
        derivedSecret: String,
    ): Result<FirebaseUser> {
        return runCatching {
            val email = LatentSecurity.toSyntheticAuthEmail(cleanHandle)
            val result = try {
                auth.signInWithEmailAndPassword(email, derivedSecret).await()
            } catch (_: FirebaseAuthInvalidUserException) {
                throw IllegalStateException("No handle account found for @$cleanHandle. Check your handle or tap Create Account.")
            } catch (_: FirebaseAuthInvalidCredentialsException) {
                throw IllegalStateException("Incorrect password or handle @$cleanHandle.")
            } catch (_: FirebaseTooManyRequestsException) {
                throw IllegalStateException("Too many attempts. Please wait a moment and try again.")
            }
            val user = result.user ?: error("Sign-in returned no user.")
            _currentUser.value = user
            user
        }
    }

    /**
     * Creates a new Firebase Auth account at `${handle}@auth.latent.app` and runs [claimHandle]
     * atomically before surfacing the user session so collisions with existing Google handles roll back cleanly.
     */
    suspend fun createHandlePasswordAccount(
        cleanHandle: String,
        derivedSecret: String,
        claimHandle: suspend () -> Result<String>,
    ): Result<FirebaseUser> {
        return runCatching {
            val email = LatentSecurity.toSyntheticAuthEmail(cleanHandle)
            suppressAuthEmit = true
            try {
                val result = try {
                    auth.createUserWithEmailAndPassword(email, derivedSecret).await()
                } catch (_: FirebaseAuthUserCollisionException) {
                    throw IllegalStateException("@$cleanHandle is already taken. Sign in or pick another handle.")
                }
                val user = result.user ?: error("Account creation returned no user.")
                val claimRes = claimHandle()
                if (claimRes.isFailure) {
                    runCatching { user.delete().await() }
                    auth.signOut()
                    throw claimRes.exceptionOrNull()
                        ?: IllegalStateException("@$cleanHandle is already taken. Pick another handle.")
                }
                _currentUser.value = user
                user
            } finally {
                suppressAuthEmit = false
            }
        }
    }

    suspend fun signOut(context: Context) {
        auth.signOut()
        _currentUser.value = null
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (_: Exception) {
        }
    }
}
