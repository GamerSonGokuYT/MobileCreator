package app.mcreatormobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import app.mcreatormobile.MobileCreatorApp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.mcreatormobile.ui.home.HomeScreen
import app.mcreatormobile.ui.plugins.PluginsScreen
import app.mcreatormobile.ui.settings.SettingsScreen
import app.mcreatormobile.ui.setup.SetupScreen
import app.mcreatormobile.ui.workspace.NewWorkspaceScreen
import app.mcreatormobile.ui.workspace.WorkspaceScreen

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    // First launch (or any time setup is not verified complete): the setup screen comes first.
    val container = (LocalContext.current.applicationContext as MobileCreatorApp).container
    val start = if (container.runtimeLayout.setupComplete.isFile) "home" else "firstsetup"
    NavHost(navController = nav, startDestination = start) {
        composable("firstsetup") {
            SetupScreen(firstRun = true, onBack = null, onDone = { nav.navigate("home") { popUpTo("firstsetup") { inclusive = true } } })
        }
        composable("home") {
            HomeScreen(
                onNew = { nav.navigate("new") },
                onOpen = { id -> nav.navigate("workspace/$id") },
                onSettings = { nav.navigate("settings") },
                onSetup = { nav.navigate("setup") },
                onPlugins = { nav.navigate("plugins") },
            )
        }
        composable("new") {
            NewWorkspaceScreen(
                onBack = { nav.popBackStack() },
                onCreated = { id ->
                    nav.navigate("workspace/$id") { popUpTo("new") { inclusive = true } }
                },
            )
        }
        composable("workspace/{id}") { WorkspaceScreen(onBack = { nav.popBackStack() }) }
        composable("plugins") { PluginsScreen(onBack = { nav.popBackStack() }) }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("setup") { SetupScreen(firstRun = false, onDone = {}, onBack = { nav.popBackStack() }) }
    }
}
