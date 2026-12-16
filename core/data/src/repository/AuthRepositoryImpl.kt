package com.wojtek.jagiellonskie.data.repository

import com.wojtek.jagiellonskie.data.supabase.authRedirectUrl
import com.wojtek.jagiellonskie.domain.model.AuthState
import com.wojtek.jagiellonskie.domain.model.UserAccount
import com.wojtek.jagiellonskie.domain.repository.AuthRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.scan

class AuthRepositoryImpl(
    private val client: SupabaseClient,
    private val onSignedOut: suspend () -> Unit,
) : AuthRepository {

    override val authState: Flow<AuthState> = client.auth.sessionStatus
        .scan<SessionStatus, AuthState>(AuthState.Loading) { previous, status ->
            when (status) {
                is SessionStatus.Initializing -> AuthState.Loading
                is SessionStatus.Authenticated -> {
                    val user = status.session.user
                    AuthState.Authenticated(
                        UserAccount(
                            id = user?.id.orEmpty(),
                            email = user?.email.orEmpty(),
                        ),
                    )
                }
                is SessionStatus.RefreshFailure -> {
                    // PWA & offline grocery store support: keep cached authenticated session
                    // when token refresh fails while offline.
                    val cachedUser = client.auth.currentUserOrNull()
                    when {
                        cachedUser != null -> AuthState.Authenticated(
                            UserAccount(
                                id = cachedUser.id,
                                email = cachedUser.email.orEmpty(),
                            ),
                        )
                        previous is AuthState.Authenticated -> previous
                        else -> AuthState.Unauthenticated
                    }
                }
                is SessionStatus.NotAuthenticated -> AuthState.Unauthenticated
            }
        }

    override suspend fun sendMagicLink(email: String): Result<Unit> = runCatching {
        client.auth.signInWith(OTP, redirectUrl = authRedirectUrl()) {
            this.email = email.trim()
            createUser = false
        }
    }

    override suspend fun verifyEmailOtp(email: String, code: String): Result<Unit> = runCatching {
        client.auth.verifyEmailOtp(
            type = OtpType.Email.EMAIL,
            email = email.trim(),
            token = code.trim(),
        )
    }

    override suspend fun signOut(): Result<Unit> = runCatching {
        try {
            client.auth.signOut()
        } catch (_: Throwable) {
        }
        onSignedOut()
    }
}
