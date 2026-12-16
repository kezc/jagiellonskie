package com.wojtek.jagiellonskie.feature.auth

import com.wojtek.jagiellonskie.domain.model.AuthState
import com.wojtek.jagiellonskie.domain.repository.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `validates email and otp code before calling repository`() = runTest(testDispatcher) {
        var sentEmail: String? = null
        var verifiedPair: Pair<String, String>? = null
        val repo = object : AuthRepository {
            override val authState: Flow<AuthState> = MutableStateFlow(AuthState.Unauthenticated)
            override suspend fun sendMagicLink(email: String): Result<Unit> {
                sentEmail = email
                return Result.success(Unit)
            }
            override suspend fun verifyEmailOtp(email: String, code: String): Result<Unit> {
                verifiedPair = email to code
                return Result.success(Unit)
            }
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
        }

        val vm = LoginViewModel(repo)
        vm.onEmailChanged("niepoprawny")
        vm.sendMagicLink()
        assertNotNull(vm.uiState.value.errorMessage)
        assertNull(sentEmail)
        assertEquals(LoginStep.ENTER_EMAIL, vm.uiState.value.step)

        vm.onEmailChanged("  dom@example.com  ")
        vm.sendMagicLink()
        advanceUntilIdle()

        assertEquals("dom@example.com", sentEmail)
        assertEquals(LoginStep.VERIFY_CODE, vm.uiState.value.step)
        assertNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.infoMessage.orEmpty().contains("dom@example.com"))

        // Short OTP code should not call verifyEmailOtp
        vm.onOtpCodeChanged("12 3")
        assertEquals("123", vm.uiState.value.otpCode)
        vm.verifyCode()
        assertNotNull(vm.uiState.value.errorMessage)
        assertNull(verifiedPair)

        // Valid 6-digit code with spaces/dashes stripped
        vm.onOtpCodeChanged("123-456")
        assertEquals("123456", vm.uiState.value.otpCode)
        vm.verifyCode()
        advanceUntilIdle()

        assertEquals("dom@example.com" to "123456", verifiedPair)
        assertNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("", vm.uiState.value.otpCode)
    }

    @Test
    fun `supports resending magic link and changing email`() = runTest(testDispatcher) {
        var sendCount = 0
        val repo = object : AuthRepository {
            override val authState: Flow<AuthState> = MutableStateFlow(AuthState.Unauthenticated)
            override suspend fun sendMagicLink(email: String): Result<Unit> {
                sendCount++
                return Result.success(Unit)
            }
            override suspend fun verifyEmailOtp(email: String, code: String): Result<Unit> = Result.success(Unit)
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
        }

        val vm = LoginViewModel(repo)
        vm.onEmailChanged("dom@example.com")
        vm.sendMagicLink()
        advanceUntilIdle()
        assertEquals(1, sendCount)
        assertEquals(LoginStep.VERIFY_CODE, vm.uiState.value.step)

        // Resend while on VERIFY_CODE
        vm.sendMagicLink()
        advanceUntilIdle()
        assertEquals(2, sendCount)
        assertTrue(vm.uiState.value.infoMessage.orEmpty().contains("nową wiadomość"))

        // Change email resets to ENTER_EMAIL
        vm.onOtpCodeChanged("123456")
        vm.changeEmail()
        assertEquals(LoginStep.ENTER_EMAIL, vm.uiState.value.step)
        assertEquals("", vm.uiState.value.otpCode)
        assertNull(vm.uiState.value.infoMessage)
    }

    @Test
    fun `maps auth errors to Polish messages`() = runTest(testDispatcher) {
        var nextSendError: Throwable? = IllegalStateException("Signups not allowed for otp")
        var nextVerifyError: Throwable = IllegalStateException("Token has expired or is invalid")
        val repo = object : AuthRepository {
            override val authState: Flow<AuthState> = MutableStateFlow(AuthState.Unauthenticated)
            override suspend fun sendMagicLink(email: String): Result<Unit> =
                nextSendError?.let { Result.failure(it) } ?: Result.success(Unit)
            override suspend fun verifyEmailOtp(email: String, code: String): Result<Unit> =
                Result.failure(nextVerifyError)
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
        }

        val vm = LoginViewModel(repo)
        vm.onEmailChanged("nieznany@example.com")
        vm.sendMagicLink()
        advanceUntilIdle()
        assertEquals("Ten adres e-mail nie ma dostępu do aplikacji.", vm.uiState.value.errorMessage)

        nextSendError = IllegalStateException("over_email_send_rate_limit")
        vm.sendMagicLink()
        advanceUntilIdle()
        assertEquals("Zbyt wiele prób. Odczekaj chwilę i spróbuj ponownie.", vm.uiState.value.errorMessage)

        nextSendError = IllegalStateException("Network timeout while connecting")
        vm.sendMagicLink()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage.orEmpty().contains("Brak połączenia"))

        // Move to verify step and test expired/invalid OTP error
        nextSendError = null
        vm.sendMagicLink()
        advanceUntilIdle()
        vm.onOtpCodeChanged("000000")
        vm.verifyCode()
        advanceUntilIdle()
        assertEquals("Kod jest nieprawidłowy lub wygasł. Wyślij nowy link.", vm.uiState.value.errorMessage)
    }
}
