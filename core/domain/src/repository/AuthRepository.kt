package com.wojtek.jagiellonskie.domain.repository

import com.wojtek.jagiellonskie.domain.model.AuthState
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val authState: Flow<AuthState>

    suspend fun sendMagicLink(email: String): Result<Unit>

    suspend fun verifyEmailOtp(email: String, code: String): Result<Unit>

    suspend fun signOut(): Result<Unit>
}
