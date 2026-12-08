package com.sangeeta.careersync.app.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

internal sealed interface AuthState {
    data object SetupRequired : AuthState
    data object SignedOut : AuthState
    data object SigningIn : AuthState
    data object SigningOut : AuthState
    data object CheckingAccount : AuthState
    data class SignedIn(val accountId: UUID) : AuthState
    data object SignInFailed : AuthState
    data object SignOutCleanupFailed : AuthState
    data object VerificationFailed : AuthState
}

internal class AuthViewModel(
    private val auth: FirebaseAuth?,
    private val api: AccountApi?,
) : ViewModel() {
    private val mutableState = MutableStateFlow<AuthState>(
        if (auth == null || api == null) AuthState.SetupRequired else AuthState.SignedOut,
    )
    val state = mutableState.asStateFlow()

    init {
        if (auth?.currentUser != null && api != null) retry()
    }

    fun signIn(getGoogleToken: suspend () -> String) {
        val firebase = auth ?: return
        if (state.value !in setOf(AuthState.SignedOut, AuthState.SignInFailed, AuthState.SignOutCleanupFailed)) return
        mutableState.value = AuthState.SigningIn
        viewModelScope.launch {
            try {
                val credential = GoogleAuthProvider.getCredential(getGoogleToken(), null)
                firebase.signInWithCredential(credential).await()
                checkAccount()
            } catch (error: CancellationException) {
                throw error
            } catch (_: GetCredentialCancellationException) {
                mutableState.value = AuthState.SignedOut
            } catch (_: Exception) {
                mutableState.value = AuthState.SignInFailed
            }
        }
    }

    fun retry() {
        if (state.value == AuthState.CheckingAccount) return
        mutableState.value = AuthState.CheckingAccount
        viewModelScope.launch { checkAccount() }
    }

    fun signOut(clearCredentialState: suspend () -> Unit) {
        auth?.signOut()
        mutableState.value = AuthState.SigningOut
        viewModelScope.launch {
            try {
                clearCredentialState()
                mutableState.value = AuthState.SignedOut
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.value = AuthState.SignOutCleanupFailed
            }
        }
    }

    private suspend fun checkAccount() {
        val user = auth?.currentUser
        val accountApi = api
        if (user == null || accountApi == null) {
            mutableState.value = AuthState.SignedOut
            return
        }
        mutableState.value = AuthState.CheckingAccount
        try {
            when (val result = verifyAccount(
                token = { refresh -> checkNotNull(user.getIdToken(refresh).await().token) },
                request = accountApi::currentAccount,
            )) {
                is ApiResult.Account -> mutableState.value = AuthState.SignedIn(result.id)
                ApiResult.Unauthorized -> {
                    auth.signOut()
                    mutableState.value = AuthState.SignedOut
                }
                ApiResult.Missing -> mutableState.value = AuthState.VerificationFailed
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: FirebaseAuthInvalidUserException) {
            auth.signOut()
            mutableState.value = AuthState.SignedOut
        } catch (_: Exception) {
            mutableState.value = AuthState.VerificationFailed
        }
    }
}
