package com.instareader.next

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.screens.AboutScreen
import com.instareader.next.ui.screens.HomeScreen
import com.instareader.next.ui.screens.OcrSettingsScreen
import com.instareader.next.ui.screens.PreferencesScreen
import com.instareader.next.ui.screens.ReaderScreen
import com.instareader.next.ui.screens.TtsVoiceSettingsScreen
import com.instareader.next.ui.screens.TutorialScreen
import com.instareader.next.ui.strings.ArabicAppStrings
import com.instareader.next.ui.strings.EnglishAppStrings
import com.instareader.next.ui.strings.LocalAppStrings
import com.instareader.next.ui.theme.InstaReaderTheme

class MainActivity : ComponentActivity() {

    private val viewModel: InstaReaderViewModel by viewModels()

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
            val showMissingOcrAlert by viewModel.showMissingOcrAlert.collectAsState()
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

                    LaunchedEffect(readerState.navigateToReaderEvent) {
                        if (readerState.navigateToReaderEvent != null) {
                            viewModel.consumeReaderNavigation()
                            if (navController.currentDestination?.route != Routes.READER) {
                                navController.navigate(Routes.READER) {
                                    launchSingleTop = true
                                }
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
                                onOpenReader = { navController.navigate(Routes.READER) },
                                onOpenPreferences = { navController.navigate(Routes.PREFERENCES) },
                                onOpenTtsSettings = { navController.navigate(Routes.TTS_SETTINGS) },
                                onOpenOcrSettings = { navController.navigate(Routes.OCR_SETTINGS) },
                                onOpenTutorial = { navController.navigate(Routes.TUTORIAL) },
                                onOpenAbout = { navController.navigate(Routes.ABOUT) }
                            )
                        }
                        composable(Routes.READER) {
                            ReaderScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenTtsSettings = { navController.navigate(Routes.TTS_SETTINGS) },
                                onOpenPreferences = { navController.navigate(Routes.PREFERENCES) }
                            )
                        }
                        composable(Routes.PREFERENCES) {
                            PreferencesScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.TTS_SETTINGS) {
                            TtsVoiceSettingsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.OCR_SETTINGS) {
                            OcrSettingsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.TUTORIAL) {
                            TutorialScreen(onBack = { navController.popBackStack() })
                        }
                        composable(Routes.ABOUT) {
                            AboutScreen(onBack = { navController.popBackStack() })
                        }
                    }

                    if (showMissingOcrAlert) {
                        AlertDialog(
                            onDismissRequest = { viewModel.dismissMissingOcrAlert() },
                            title = { Text(strings.ocrSettings) },
                            text = { Text(strings.ocrKeyMissingNotice) },
                            confirmButton = {
                                TextButton(onClick = {
                                    viewModel.dismissMissingOcrAlert()
                                    navController.navigate(Routes.OCR_SETTINGS)
                                }) { Text(strings.configureOcrNow) }
                            },
                            dismissButton = {
                                TextButton(onClick = { viewModel.dismissMissingOcrAlert() }) {
                                    Text(strings.close)
                                }
                            }
                        )
                    }
                }
            }
        }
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
    }
}
