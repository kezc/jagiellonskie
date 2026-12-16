package com.wojtek.jagiellonskie

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wojtek.jagiellonskie.domain.model.AuthState
import com.wojtek.jagiellonskie.domain.model.UserAccount
import com.wojtek.jagiellonskie.feature.auth.LoginScreen
import com.wojtek.jagiellonskie.feature.recipes.RecipesScreen
import com.wojtek.jagiellonskie.feature.shopping.ShoppingListScreen
import com.wojtek.jagiellonskie.ui.icons.AppIcons
import com.wojtek.jagiellonskie.ui.theme.JagiellonskieTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.reload.DevelopmentEntryPoint

private enum class HomeTab(
    val labelPl: String,
    val icon: ImageVector,
) {
    SHOPPING("Zakupy", AppIcons.ShoppingCart),
    RECIPES("Przepisy", AppIcons.RecipeBook),
}

@Composable
@DevelopmentEntryPoint
fun App(
    graph: AppGraph = AppGraphHolder.instance,
) {
    JagiellonskieTheme {
        val authState by graph.authRepository.authState.collectAsState(initial = AuthState.Loading)

        when (val state = authState) {
            AuthState.Loading -> {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            AuthState.Unauthenticated -> {
                val loginViewModel = viewModel(key = "login") { graph.createLoginViewModel() }
                LoginScreen(viewModel = loginViewModel)
            }

            is AuthState.Authenticated -> {
                MainShell(
                    graph = graph,
                    user = state.user,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainShell(
    graph: AppGraph,
    user: UserAccount,
) {
    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.SHOPPING) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    val pwaUpdateAvailable = rememberPwaUpdateAvailable()
    val scope = rememberCoroutineScope()

    val shoppingViewModel = viewModel(key = "shopping-${user.id}") {
        graph.createShoppingListViewModel()
    }
    val recipesViewModel = viewModel(key = "recipes-${user.id}") {
        graph.createRecipesViewModel()
    }

    LaunchedEffect(user.id) {
        graph.shoppingRepository.startRealtimeSync()
        graph.recipeRepository.startRealtimeSync()
    }

    DisposableEffect(user.id) {
        onDispose {
            scope.launch {
                graph.shoppingRepository.stopRealtimeSync()
                graph.recipeRepository.stopRealtimeSync()
            }
        }
    }

    AppResumeEffect {
        scope.launch {
            graph.shoppingRepository.startRealtimeSync()
            graph.recipeRepository.startRealtimeSync()
            graph.shoppingRepository.refresh()
            graph.recipeRepository.refresh()
        }
    }

    val topTitle = when (selectedTab) {
        HomeTab.SHOPPING -> "Lista zakupów"
        HomeTab.RECIPES -> "Przepisy"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    HomeTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, contentDescription = tab.labelPl) },
                            label = { Text(tab.labelPl) },
                        )
                    }
                }
                Scaffold(
                    modifier = Modifier.weight(1f),
                    topBar = {
                        TopAppBar(
                            title = { Text(topTitle) },
                            actions = {
                                if (pwaUpdateAvailable) {
                                    TextButton(onClick = ::applyPwaUpdate) {
                                        Icon(AppIcons.Refresh, contentDescription = null)
                                        Text("Nowa wersja", modifier = Modifier.padding(start = 6.dp))
                                    }
                                }
                                IconButton(onClick = { showLogoutDialog = true }) {
                                    Icon(AppIcons.Logout, contentDescription = "Wyloguj")
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(modifier = Modifier.widthIn(max = 860.dp).fillMaxSize()) {
                            TabContent(
                                selectedTab = selectedTab,
                                shoppingViewModel = shoppingViewModel,
                                recipesViewModel = recipesViewModel,
                            )
                        }
                    }
                }
            }
        } else {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(topTitle) },
                        actions = {
                            if (pwaUpdateAvailable) {
                                TextButton(onClick = ::applyPwaUpdate) {
                                    Icon(AppIcons.Refresh, contentDescription = null)
                                    Text("Nowa wersja", modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                            IconButton(onClick = { showLogoutDialog = true }) {
                                Icon(AppIcons.Logout, contentDescription = "Wyloguj")
                            }
                        },
                    )
                },
                bottomBar = {
                    NavigationBar {
                        HomeTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.labelPl) },
                                label = { Text(tab.labelPl) },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    TabContent(
                        selectedTab = selectedTab,
                        shoppingViewModel = shoppingViewModel,
                        recipesViewModel = recipesViewModel,
                    )
                }
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Wylogować się?") },
            text = {
                val accountInfo = user.email.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                Text("Zostaniesz wylogowany z konta$accountInfo, a lokalny cache zostanie wyczyszczony.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        scope.launch {
                            graph.authRepository.signOut()
                        }
                    },
                ) {
                    Text("Wyloguj")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text("Anuluj")
                }
            },
        )
    }
}

@Composable
private fun TabContent(
    selectedTab: HomeTab,
    shoppingViewModel: com.wojtek.jagiellonskie.feature.shopping.ShoppingListViewModel,
    recipesViewModel: com.wojtek.jagiellonskie.feature.recipes.RecipesViewModel,
) {
    when (selectedTab) {
        HomeTab.SHOPPING -> ShoppingListScreen(viewModel = shoppingViewModel)
        HomeTab.RECIPES -> RecipesScreen(viewModel = recipesViewModel)
    }
}
