package com.instareader.next

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.screens.AboutScreen
import com.instareader.next.ui.screens.AiProvidersScreen
import com.instareader.next.ui.screens.HomeScreen
import com.instareader.next.ui.screens.PreferencesScreen
import com.instareader.next.ui.screens.ReaderScreen
import com.instareader.next.ui.screens.RootImportDialogsHost
import com.instareader.next.ui.screens.TtsVoiceSettingsScreen
import com.instareader.next.ui.screens.TutorialScreen
import com.instareader.next.ui.strings.ArabicAppStrings
import com.instareader.next.ui.strings.EnglishAppStrings
import com.instareader.next.ui.strings.LocalAppStrings
import com.instareader.next.ui.theme.InstaReaderTheme

class MainActivity : ComponentActivity() {

    private val viewModel: InstaReaderViewModel by viewModels()

    @Volatile
    private var isReaderRouteActive: Boolean = false

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            viewModel.handleIncomingIntent(intent)
        }

        setContent {
            val prefs by viewModel.preferences.collectAsState()
            val readerState by viewModel.readerState.collectAsState()
            val isArabic = prefs.appLanguage == "ar"
            val strings = if (isArabic) ArabicAppStrings else EnglishAppStrings
            val direction = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

            LaunchedEffect(readerState.isPlaying) {
                if (readerState.isPlaying) {
                    requestNotificationPermissionIfNeeded()
                }
            }

            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides direction
            ) {
                InstaReaderTheme(darkTheme = prefs.darkTheme) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    isReaderRouteActive = backStackEntry?.destination?.route == Routes.READER

                    fun navigateSingleTop(route: String) {
                        navController.navigate(route) { launchSingleTop = true }
                    }

                    LaunchedEffect(readerState.navigateToReaderEvent) {
                        if (readerState.navigateToReaderEvent != null) {
                            viewModel.consumeReaderNavigation()
                            if (navController.currentDestination?.route != Routes.READER) {
                                navigateSingleTop(Routes.READER)
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME
                    ) {
                        composable(Routes.HOME) {
                            HomeScreen(
                                viewModel = viewModel,
                                onOpenReader = { navigateSingleTop(Routes.READER) },
                                onOpenPreferences = { navigateSingleTop(Routes.PREFERENCES) },
                                onOpenTtsSettings = { navigateSingleTop(Routes.ttsSettingsRoute(null)) },
                                onOpenOcrSettings = { navigateSingleTop(Routes.OCR_SETTINGS) },
                                onOpenTutorial = { navigateSingleTop(Routes.TUTORIAL) },
                                onOpenAbout = { navigateSingleTop(Routes.ABOUT) }
                            )
                        }
                        composable(Routes.READER) {
                            ReaderScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenTtsSettings = { bookLang ->
                                    navigateSingleTop(Routes.ttsSettingsRoute(bookLang))
                                },
                                onOpenPreferences = { navigateSingleTop(Routes.PREFERENCES) }
                            )
                        }
                        composable(Routes.PREFERENCES) {
                            PreferencesScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(
                            route = "${Routes.TTS_SETTINGS}?lang={lang}",
                            arguments = listOf(
                                navArgument("lang") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            val langArg = entry.arguments?.getString("lang")
                            TtsVoiceSettingsScreen(
                                viewModel = viewModel,
                                initialLanguageCode = langArg,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.OCR_SETTINGS) {
                            AiProvidersScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.TUTORIAL) {
                            TutorialScreen(onBack = { navController.popBackStack() })
                        }
                        composable(Routes.ABOUT) {
                            AboutScreen(
                                onShareApp = { viewModel.shareAppDownloadLink() },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    RootImportDialogsHost(
                        viewModel = viewModel,
                        onOpenOcrSettings = { navigateSingleTop(Routes.OCR_SETTINGS) }
                    )
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (viewModel.preferences.value.volumeKeySeek &&
            isReaderRouteActive &&
            event.action == KeyEvent.ACTION_DOWN &&
            event.repeatCount == 0
        ) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    viewModel.stepForwardChunk()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    viewModel.stepBackwardChunk()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private object Routes {
        const val HOME = "home"
        const val READER = "reader"
        const val PREFERENCES = "preferences"
        const val TTS_SETTINGS = "tts_settings"
        const val OCR_SETTINGS = "ocr_settings"
        const val TUTORIAL = "tutorial"
        const val ABOUT = "about"

        fun ttsSettingsRoute(langCode: String?): String =
            if (langCode.isNullOrBlank()) TTS_SETTINGS else "$TTS_SETTINGS?lang=$langCode"
    }
}
