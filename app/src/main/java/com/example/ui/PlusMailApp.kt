package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.ui.screens.EmailDetailScreen
import com.example.ui.screens.GeneratorScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.SettingsScreen

const val ROUTE_GENERATOR = "generator"
const val ROUTE_INBOX = "inbox"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_DETAIL = "email/{uid}"

private data class TopLevelTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TOP_TABS = listOf(
    TopLevelTab(
        route = ROUTE_GENERATOR,
        labelRes = R.string.tab_aliases,
        selectedIcon = AppIcons.AlternateEmail,
        unselectedIcon = AppIcons.AlternateEmail
    ),
    TopLevelTab(
        route = ROUTE_INBOX,
        labelRes = R.string.tab_inbox,
        selectedIcon = AppIcons.Inbox,
        unselectedIcon = AppIcons.Inbox
    ),
    TopLevelTab(
        route = ROUTE_SETTINGS,
        labelRes = R.string.tab_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusMailApp(
    viewModel: PlusMailViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val generatorState by viewModel.generatorUiState.collectAsStateWithLifecycle()
    val inboxState by viewModel.inboxUiState.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsUiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun copyToClipboard(text: String, label: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.notifyCopied(label)
    }

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isTopLevel = currentRoute in listOf(ROUTE_GENERATOR, ROUTE_INBOX, ROUTE_SETTINGS)
    val screenTitle = when (currentRoute) {
        ROUTE_GENERATOR -> stringResource(R.string.title_generator)
        ROUTE_INBOX -> stringResource(R.string.title_inbox)
        ROUTE_SETTINGS -> stringResource(R.string.title_settings)
        else -> stringResource(R.string.app_name)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (isTopLevel) {
                    TopAppBar(
                        title = {
                            Text(
                                text = screenTitle,
                                style = MaterialTheme.typography.headlineSmall
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                }
            },
            bottomBar = {
                if (isTopLevel && !useRail) {
                    NavigationBar {
                        TOP_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadCount = if (tab.route == ROUTE_INBOX) inboxState.unreadBadgeCount else 0
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevel && useRail) {
                    NavigationRail {
                        TOP_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadCount = if (tab.route == ROUTE_INBOX) inboxState.unreadBadgeCount else 0
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_GENERATOR,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_GENERATOR) {
                        GeneratorScreen(
                            state = generatorState,
                            onBaseEmailChanged = viewModel::onBaseEmailInputChanged,
                            onStyleSelected = viewModel::onStyleSelected,
                            onCustomTagChanged = viewModel::onCustomTagChanged,
                            onNoteChanged = viewModel::onNoteChanged,
                            onSearchChanged = viewModel::onSearchQueryChanged,
                            onGenerateClick = {
                                viewModel.generatePlusAlias { generated ->
                                    copyToClipboard(generated, generated)
                                }
                            },
                            onBatchGenerateClick = { count ->
                                viewModel.generateBatch(count = count) { batch ->
                                    copyToClipboard(batch.joinToString("\n"), "$count aliases")
                                }
                            },
                            onCopyEmail = { email -> copyToClipboard(email, email) },
                            onCopyOtp = { otp -> copyToClipboard(otp, "OTP $otp") },
                            onOpenAliasInbox = { aliasEmail ->
                                viewModel.setAliasFilter(aliasEmail)
                                navigateTopTab(ROUTE_INBOX)
                            },
                            onTogglePin = viewModel::toggleAliasPinned,
                            onEditAliasNote = viewModel::updateAliasNote,
                            onDeleteAlias = viewModel::deleteAlias,
                            onOpenSetup = { navigateTopTab(ROUTE_SETTINGS) }
                        )
                    }

                    composable(ROUTE_INBOX) {
                        InboxScreen(
                            state = inboxState,
                            onSyncClick = { viewModel.syncInbox(silent = false) },
                            onToggleLiveWatch = viewModel::toggleLiveWatch,
                            onFilterModeSelected = viewModel::setInboxFilterMode,
                            onSearchChanged = viewModel::onInboxSearchChanged,
                            onClearAliasFilter = { viewModel.setAliasFilter(null) },
                            onMarkAllRead = viewModel::markAllEmailsRead,
                            onEmailClick = { uid ->
                                navController.navigate("email/$uid")
                            },
                            onCopyOtp = { otp -> copyToClipboard(otp, "OTP $otp") },
                            onOpenSetup = { navigateTopTab(ROUTE_SETTINGS) }
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            state = settingsState,
                            onBaseEmailChanged = { viewModel.onSettingsFieldChanged(baseEmail = it) },
                            onAppPasswordChanged = { viewModel.onSettingsFieldChanged(appPassword = it) },
                            onImapHostChanged = { viewModel.onSettingsFieldChanged(imapHost = it) },
                            onImapPortChanged = { viewModel.onSettingsFieldChanged(imapPort = it) },
                            onIncludeSpamChanged = { viewModel.onSettingsFieldChanged(includeSpamFolder = it) },
                            onAutoSyncSecondsChanged = { viewModel.onSettingsFieldChanged(autoSyncSeconds = it) },
                            onSaveClick = viewModel::saveAccountSettings,
                            onTestConnectionClick = viewModel::testImapConnection,
                            onClearCacheClick = viewModel::clearCachedEmails
                        )
                    }

                    composable(
                        route = ROUTE_DETAIL,
                        arguments = listOf(navArgument("uid") { type = NavType.LongType })
                    ) { entry ->
                        val uid = entry.arguments?.getLong("uid") ?: -1L
                        val email by viewModel.observeEmail(uid).collectAsStateWithLifecycle(initialValue = null)
                        EmailDetailScreen(
                            email = email,
                            onBack = { navController.popBackStack() },
                            onMarkRead = viewModel::markEmailRead,
                            onDeleteEmail = viewModel::deleteEmail,
                            onCopyOtp = { otp -> copyToClipboard(otp, "OTP $otp") },
                            onCopyAlias = { alias -> copyToClipboard(alias, alias) },
                            onCopyBody = { body -> copyToClipboard(body, "message text") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: TopLevelTab,
    selected: Boolean,
    unreadCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                }
            }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(tab.labelRes)
            )
        }
    } else {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(tab.labelRes)
        )
    }
}
