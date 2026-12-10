package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ai.MagicPromptRepository
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.network.RemoteVideoGenerationService
import com.example.data.prefs.ProxySettingsStore
import com.example.data.repository.FirestoreRepository
import com.example.ui.screens.CreateStudioScreen
import com.example.ui.screens.CreationsGalleryScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
    @Serializable
    data object Studio : AppRoute

    @Serializable
    data object Gallery : AppRoute

    @Serializable
    data object Profile : AppRoute

    @Serializable
    data class Player(val videoId: String) : AppRoute
}

private data class TopLevelTab(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelTabs = listOf(
    TopLevelTab(
        route = AppRoute.Studio,
        label = "Create",
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_create"
    ),
    TopLevelTab(
        route = AppRoute.Gallery,
        label = "Creations",
        selectedIcon = Icons.Rounded.VideoLibrary,
        unselectedIcon = Icons.Outlined.VideoLibrary,
        testTag = "nav_gallery"
    ),
    TopLevelTab(
        route = AppRoute.Profile,
        label = "Profile",
        selectedIcon = Icons.Rounded.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile"
    )
)

@Composable
fun ClipForgeApp(initialVideoId: String? = null) {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val uid = currentUser?.uid

    key(uid ?: "local_studio") {
        StudioShell(
            currentUserId = uid,
            initialVideoId = initialVideoId
        )
    }
}

@Composable
private fun StudioShell(
    currentUserId: String?,
    initialVideoId: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: ClipForgeViewModel = viewModel(
        key = currentUserId ?: "local_studio",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                ClipForgeViewModel(
                    firestoreRepo = FirestoreRepository(db),
                    magicPromptRepo = MagicPromptRepository(),
                    videoService = RemoteVideoGenerationService(),
                    proxySettingsStore = ProxySettingsStore(app),
                    appContext = app,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val videosState by viewModel.videosState.collectAsStateWithLifecycle()
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val proxySettings by viewModel.proxySettings.collectAsStateWithLifecycle()
    val proxyHealth by viewModel.proxyHealth.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isPlayerScreen = currentDestination?.hasRoute(AppRoute.Player::class) == true

    LaunchedEffect(initialVideoId) {
        if (!initialVideoId.isNullOrBlank()) {
            navController.navigate(AppRoute.Player(initialVideoId)) {
                launchSingleTop = true
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useNavigationRail && !isPlayerScreen) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        contentColor = TextPrimary,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        TopLevelTabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = NeonCyan,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = NeonViolet.copy(alpha = 0.22f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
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
                if (useNavigationRail && !isPlayerScreen) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        contentColor = TextPrimary,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        TopLevelTabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = NeonCyan,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = ObsidianSurfaceElevated,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .let { mod ->
                            if (isPlayerScreen) mod else mod.statusBarsPadding()
                        }
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = AppRoute.Studio
                    ) {
                        composable<AppRoute.Studio> {
                            CreateStudioScreen(
                                draft = studioState,
                                profileState = profileState,
                                videosState = videosState,
                                proxySettings = proxySettings,
                                onSelectMode = viewModel::selectMode,
                                onPromptChange = viewModel::updatePrompt,
                                onMagicEnhance = viewModel::magicEnhancePrompt,
                                onSelectStyle = viewModel::selectStylePreset,
                                onSelectAspectRatio = viewModel::selectAspectRatio,
                                onSelectDuration = viewModel::selectDuration,
                                onToggleNativeAudio = viewModel::toggleNativeAudio,
                                onReferenceImagePicked = viewModel::setReferenceImage,
                                onSubmitGenerate = viewModel::submitGeneration,
                                onOpenVideo = { creation ->
                                    navController.navigate(AppRoute.Player(creation.id))
                                },
                                onOpenProxySettings = {
                                    navController.navigate(AppRoute.Profile) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onClearBanner = viewModel::clearBannerAndError
                            )
                        }

                        composable<AppRoute.Gallery> {
                            CreationsGalleryScreen(
                                videosState = videosState,
                                onOpenVideo = { creation ->
                                    navController.navigate(AppRoute.Player(creation.id))
                                },
                                onRemixVideo = { creation ->
                                    viewModel.remixCreation(creation)
                                    navController.navigate(AppRoute.Studio) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                    }
                                },
                                onDeleteVideo = viewModel::deleteCreation,
                                onNavigateToCreate = {
                                    navController.navigate(AppRoute.Studio) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }

                        composable<AppRoute.Profile> {
                            ProfileScreen(
                                isSignedIn = currentUserId != null,
                                profileState = profileState,
                                proxySettings = proxySettings,
                                proxyHealth = proxyHealth,
                                onSelectProvider = viewModel::selectProvider,
                                onClaimBonusCredits = viewModel::claimBonusCredits,
                                onSaveProxyUrl = viewModel::updateProxyUrl,
                                onToggleNotifications = viewModel::updateNotificationsEnabled,
                                onSignOut = {
                                    signOutUser(credentialManager, scope)
                                }
                            )
                        }

                        composable<AppRoute.Player> { backStackEntry ->
                            val route = backStackEntry.toRoute<AppRoute.Player>()
                            val allVideos = (videosState as? UiState.Success)?.data.orEmpty()
                            val creation = allVideos.firstOrNull { it.id == route.videoId }

                            VideoPlayerScreen(
                                creation = creation,
                                exportState = exportState,
                                onBack = { navController.popBackStack() },
                                onDownloadGallery = viewModel::saveVideoToGallery,
                                onShare = viewModel::shareVideo,
                                onRemix = { item ->
                                    viewModel.remixCreation(item)
                                    navController.navigate(AppRoute.Studio) {
                                        popUpTo(navController.graph.findStartDestination().id)
                                        launchSingleTop = true
                                    }
                                },
                                onClearExportMessage = viewModel::clearExportMessage
                            )
                        }
                    }
                }
            }
        }
    }
}
