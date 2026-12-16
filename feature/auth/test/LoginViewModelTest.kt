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
    fun `validates email and password before calling repository`() = runTest(testDispatcher) {
        var called = false
        val repo = object : AuthRepository {
            override val authState: Flow<AuthState> = MutableStateFlow(AuthState.Unauthenticated)
            override suspend fun signIn(email: String, password: String): Result<Unit> {
                called = true
                return Result.success(Unit)
            }
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
        }

        val vm = LoginViewModel(repo)
        vm.onEmailChanged("niepoprawny")
        vm.signIn()
        assertNotNull(vm.uiState.value.errorMessage)
        assertFalse(called)

        vm.onEmailChanged("dom@example.com")
        vm.signIn() // empty password
        assertNotNull(vm.uiState.value.errorMessage)
        assertFalse(called)

        vm.onPasswordChanged("tajne123")
        vm.signIn()
        advanceUntilIdle()

        assertTrue(called)
        assertNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("", vm.uiState.value.password)
    }

    @Test
    fun `maps invalid credentials and network errors to Polish messages`() = runTest(testDispatcher) {
        var nextError: Throwable = IllegalStateException("Invalid login credentials")
        val repo = object : AuthRepository {
            override val authState: Flow<AuthState> = MutableStateFlow(AuthState.Unauthenticated)
            override suspend fun signIn(email: String, password: String): Result<Unit> =
                Result.failure(nextError)
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
        }

        val vm = LoginViewModel(repo)
        vm.onEmailChanged("dom@example.com")
        vm.onPasswordChanged("zlehaslo")
        vm.signIn()
        advanceUntilIdle()
        assertEquals("Nieprawidłowy e-mail lub hasło.", vm.uiState.value.errorMessage)

        nextError = IllegalStateException("Network timeout while connecting")
        vm.signIn()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage.orEmpty().contains("Brak połączenia"))
    }
}
