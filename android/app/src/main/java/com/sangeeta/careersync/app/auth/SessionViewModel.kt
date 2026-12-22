package com.sangeeta.careersync.app.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

internal data class LocalAccount(val uid: String, val displayName: String?)

internal interface SessionGateway {
    val accounts: Flow<LocalAccount?>
    suspend fun signIn(googleToken: String)
    suspend fun token(uid: String, refresh: Boolean): String
    fun signOut()
}

internal class InvalidLocalSession : Exception()

internal class FirebaseSessionGateway(private val auth: FirebaseAuth) : SessionGateway {
    override val accounts = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener {
            trySend(it.currentUser?.let { user -> LocalAccount(user.uid, user.displayName) })
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override suspend fun signIn(googleToken: String) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(googleToken, null)).await()
    }

    override suspend fun token(uid: String, refresh: Boolean): String {
        val user = auth.currentUser?.takeIf { it.uid == uid } ?: throw InvalidLocalSession()
        try {
            return checkNotNull(user.getIdToken(refresh).await().token)
        } catch (_: FirebaseAuthInvalidUserException) {
            throw InvalidLocalSession()
        }
    }

    override fun signOut() = auth.signOut()
}

internal enum class SignInStatus {
    Ready, SigningIn, SigningOut, Cancelled, Failed, SessionExpired, CredentialCleanupFailed, SetupRequired,
}

internal sealed interface BackendStatus {
    data object Idle : BackendStatus
    data object Checking : BackendStatus
    data object Unconfigured : BackendStatus
    data object Unavailable : BackendStatus
    data object Rejected : BackendStatus
    data class Verified(val accountId: UUID) : BackendStatus
}

internal data class SessionState(
    val restoring: Boolean,
    val account: LocalAccount? = null,
    val signIn: SignInStatus = SignInStatus.Ready,
    val backend: BackendStatus = BackendStatus.Idle,
    val accountGeneration: Int = 0,
)

internal data class AccountScope(val uid: String, val generation: Int)

internal val SessionState.accountScope: AccountScope?
    get() = account?.let { AccountScope(it.uid, accountGeneration) }

internal data class SessionDependencies(
    val gateway: SessionGateway?,
    val requestAccount: (suspend (String) -> ApiResult)?,
)

@HiltViewModel
internal class SessionViewModel(
    private val gateway: SessionGateway?,
    private val requestAccount: (suspend (String) -> ApiResult)?,
) : ViewModel() {
    @Inject constructor(dependencies: SessionDependencies) : this(dependencies.gateway, dependencies.requestAccount)

    private val mutableState = MutableStateFlow(
        SessionState(
            restoring = gateway != null,
            signIn = if (gateway == null) SignInStatus.SetupRequired else SignInStatus.Ready,
        ),
    )
    val state = mutableState.asStateFlow()
    private var verification: Job? = null
    private var generation = 0
    private var signingOut = false

    init {
        if (gateway != null) viewModelScope.launch {
            gateway.accounts.collect { account ->
                if (!signingOut) setAccount(account)
            }
        }
    }

    private fun setAccount(account: LocalAccount?) {
        val current = state.value
        if (account?.uid == current.account?.uid) {
            mutableState.value = current.copy(restoring = false, account = account)
            return
        }
        verification?.cancel()
        generation++
        mutableState.value = SessionState(
            restoring = false,
            account = account,
            accountGeneration = generation,
            signIn = if (account == null) SignInStatus.SessionExpired else SignInStatus.Ready,
        )
        if (account != null) retry()
    }

    fun canPublish(scope: AccountScope): Boolean = state.value.let {
        it.accountScope == scope && it.backend is BackendStatus.Verified
    }

    suspend fun publicationToken(scope: AccountScope): String {
        if (!canPublish(scope)) throw CancellationException()
        return checkNotNull(gateway).token(scope.uid, false).also {
            if (!canPublish(scope)) throw CancellationException()
        }
    }

    fun signIn(getGoogleToken: suspend () -> String) {
        val auth = gateway ?: return
        val current = state.value
        if (current.restoring || current.account != null ||
            current.signIn in setOf(SignInStatus.SigningIn, SignInStatus.SigningOut)) return
        mutableState.value = current.copy(signIn = SignInStatus.SigningIn)
        viewModelScope.launch {
            try {
                auth.signIn(getGoogleToken())
            } catch (error: CancellationException) {
                throw error
            } catch (_: GetCredentialCancellationException) {
                mutableState.value = state.value.copy(signIn = SignInStatus.Cancelled)
            } catch (_: Exception) {
                mutableState.value = state.value.copy(signIn = SignInStatus.Failed)
            }
        }
    }

    fun retry() {
        val auth = gateway ?: return
        val account = state.value.account ?: return
        val request = requestAccount
        if (verification?.isActive == true && state.value.backend == BackendStatus.Checking) return
        if (request == null) {
            mutableState.value = state.value.copy(backend = BackendStatus.Unconfigured)
            return
        }
        val expected = generation
        mutableState.value = state.value.copy(backend = BackendStatus.Checking)
        verification = viewModelScope.launch {
            val status = try {
                when (val result = verifyAccount({ auth.token(account.uid, it) }, request)) {
                    is ApiResult.Account -> BackendStatus.Verified(result.id)
                    ApiResult.Unauthorized -> BackendStatus.Rejected
                    ApiResult.Missing -> BackendStatus.Unavailable
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: InvalidLocalSession) {
                if (generation == expected) {
                    auth.signOut()
                    setAccount(null)
                }
                return@launch
            } catch (_: Exception) {
                BackendStatus.Unavailable
            }
            if (generation == expected) mutableState.value = state.value.copy(backend = status)
        }
    }

    fun signOut(clearCredentialState: suspend () -> Unit) {
        val auth = gateway ?: return
        if (state.value.account == null || signingOut) return
        signingOut = true
        generation++
        verification?.cancel()
        mutableState.value = SessionState(restoring = false, signIn = SignInStatus.SigningOut, accountGeneration = generation)
        auth.signOut()
        viewModelScope.launch {
            val status = try {
                clearCredentialState()
                SignInStatus.Ready
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                SignInStatus.CredentialCleanupFailed
            }
            mutableState.value = SessionState(restoring = false, signIn = status, accountGeneration = generation)
            signingOut = false
        }
    }
}
