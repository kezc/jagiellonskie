package com.wojtek.jagiellonskie.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wojtek.jagiellonskie.domain.repository.AuthRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

@Inject
class LoginViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onEmailChanged(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun signIn() {
        val current = _uiState.value
        val email = current.email.trim()
        val password = current.password

        if (email.isEmpty() || !email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Podaj poprawny adres e-mail.") }
            return
        }
        if (password.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Podaj hasło.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = authRepository.signIn(email, password)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, password = "") }
                },
                onFailure = { error ->
                    val message = mapAuthErrorToPolish(error.message)
                    _uiState.update { it.copy(isLoading = false, errorMessage = message) }
                },
            )
        }
    }

    private fun mapAuthErrorToPolish(raw: String?): String {
        val lower = raw?.lowercase().orEmpty()
        return when {
            "invalid login" in lower || "invalid_credentials" in lower ->
                "Nieprawidłowy e-mail lub hasło."
            "network" in lower || "timeout" in lower || "unable to resolve" in lower ->
                "Brak połączenia z serwerem. Sprawdź internet i spróbuj ponownie."
            else -> "Nie udało się zalogować. Spróbuj ponownie."
        }
    }
}
