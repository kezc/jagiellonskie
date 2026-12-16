package com.wojtek.jagiellonskie.domain.model

data class UserAccount(
    val id: String,
    val email: String,
)

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data class Authenticated(val user: UserAccount) : AuthState
}

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data object Live : SyncStatus
    data class OfflineOrError(val message: String? = null) : SyncStatus
}
