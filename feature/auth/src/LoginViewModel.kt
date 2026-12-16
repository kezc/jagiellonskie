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

enum class LoginStep {
    ENTER_EMAIL,
    VERIFY_CODE,
}

data class LoginUiState(
    val email: String = "",
    val otpCode: String = "",
    val step: LoginStep = LoginStep.ENTER_EMAIL,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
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

    fun onOtpCodeChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(8)
        _uiState.update { it.copy(otpCode = digitsOnly, errorMessage = null) }
    }

    fun changeEmail() {
        _uiState.update {
            it.copy(
                step = LoginStep.ENTER_EMAIL,
                otpCode = "",
                errorMessage = null,
                infoMessage = null,
            )
        }
    }

    fun sendMagicLink() {
        val email = _uiState.value.email.trim()
        if (email.isEmpty() || !email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Podaj poprawny adres e-mail.") }
            return
        }

        val isResend = _uiState.value.step == LoginStep.VERIFY_CODE
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = authRepository.sendMagicLink(email)
            result.fold(
                onSuccess = {
                    val info = if (isResend) {
                        "Wysłaliśmy nową wiadomość na $email."
                    } else {
                        "Wysłaliśmy wiadomość na $email."
                    }
                    _uiState.update {
                        it.copy(
                            email = email,
                            step = LoginStep.VERIFY_CODE,
                            isLoading = false,
                            errorMessage = null,
                            infoMessage = info,
                        )
                    }
                },
                onFailure = { error ->
                    val message = mapAuthErrorToPolish(error.message)
                    _uiState.update { it.copy(isLoading = false, errorMessage = message) }
                },
            )
        }
    }

    fun verifyCode() {
        val current = _uiState.value
        val email = current.email.trim()
        val code = current.otpCode.trim()

        if (code.length < 6) {
            _uiState.update { it.copy(errorMessage = "Wpisz 6-cyfrowy kod z wiadomości e-mail.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = authRepository.verifyEmailOtp(email, code)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, otpCode = "") }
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
            "rate limit" in lower || "over_email_send_rate_limit" in lower || "too many requests" in lower ->
                "Zbyt wiele prób. Odczekaj chwilę i spróbuj ponownie."
            "signups not allowed" in lower || "signup_disabled" in lower || "user not found" in lower ->
                "Ten adres e-mail nie ma dostępu do aplikacji."
            "otp_expired" in lower || "expired" in lower || "invalid" in lower || "token" in lower ->
                "Kod jest nieprawidłowy lub wygasł. Wyślij nowy link."
            "network" in lower || "timeout" in lower || "unable to resolve" in lower ->
                "Brak połączenia z serwerem. Sprawdź internet i spróbuj ponownie."
            else -> "Nie udało się zalogować. Spróbuj ponownie."
        }
    }
}
