package dev.carlospeter.phoneuse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp

enum class Page(val title: String, val summary: String = "") {
    HOME("PhoneUse"),
    SETUP("Setup and status", "Every permission, allowed or not, with a button to fix it"),
    FREE("Free models"),
    FLOW("Model flow"),
    LOCAL("Models on this phone"),
    HISTORY("Tasks"),
    SETTINGS("Settings"),
    TASK("Task"),
    PROVIDERS("Models and providers", "Providers, keys, free models, flow, limits"),
    PERMISSIONS("Permissions", "What the agent may do, and when it asks"),
    DEVICE("Device control", "Screen control"),
    FILES("Files and storage", "File access, search, duplicates, trash, ADB"),
    DISPLAY("Display mode", "Real screen or virtual display"),
    BACKGROUND("Background", "Notifications and battery"),
    ABOUT("About and updates", "Version, licences, releases"),
    ADVANCED("Advanced", "Theme and stored data")
}

private val tabs = listOf(Page.HOME, Page.HISTORY, Page.SETTINGS)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneUseUi(app: PhoneUseApp, requested: MutableState<Page?>) {
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    val dark = when (ui.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as android.app.Activity).window
        WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
    PhoneUseTheme(dark) {
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        var from by rememberSaveable { mutableStateOf(Page.HOME) }
        var taskId by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(requested.value) { requested.value?.let { page = it; requested.value = null } }
        fun go(next: Page) { if (page in tabs) from = page; page = next }
        fun back() { page = if (page in tabs) Page.HOME else if (from == page) Page.HOME else from }

        if (!ui.onboarded) {
            Surface(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalGo provides { }) {
                    Onboarding(app) { next -> app.settings.ui { it.copy(onboarded = true) }; if (next != null) page = next }
                }
            }
            return@PhoneUseTheme
        }
        BackHandler(page != Page.HOME) { back() }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(page.title) },
                    navigationIcon = { if (page !in tabs) IconButton({ back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            },
            bottomBar = {
                if (page in tabs) NavigationBar {
                    val icons = listOf(Icons.Filled.Home, Icons.AutoMirrored.Filled.List, Icons.Filled.Settings)
                    listOf("Chat", "Tasks", "Settings").forEachIndexed { i, label ->
                        NavigationBarItem(page == tabs[i], { page = tabs[i] }, { Icon(icons[i], null) }, label = { Text(label) })
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                CompositionLocalProvider(LocalGo provides ::go) { Crossfade(page, label = "page") { shown ->
                    val open: (String) -> Unit = { taskId = it; go(Page.TASK) }
                    when (shown) {
                        Page.HOME -> Chat(app, open, ::go)
                        Page.HISTORY -> History(app, open)
                        Page.TASK -> TaskDetail(app, taskId, ::back, ::go)
                        Page.SETTINGS -> SettingsHub(::go)
                        Page.SETUP -> SetupScreen(app)
                        Page.FREE -> FreeModelsScreen(app)
                        Page.FLOW -> FlowEditor(app)
                        Page.LOCAL -> LocalModelsScreen(app)
                        Page.PROVIDERS -> Providers(app)
                        Page.PERMISSIONS -> Permissions(app)
                        Page.DEVICE -> DeviceControl(app)
                        Page.FILES -> FilesScreen(app)
                        Page.DISPLAY -> DisplayMode(app)
                        Page.BACKGROUND -> Background()
                        Page.ABOUT -> About(app)
                        Page.ADVANCED -> Advanced(app)
                    }
                } }
            }
        }
    }
}
