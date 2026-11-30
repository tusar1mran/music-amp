package com.musicamp.poweramp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {

    private lateinit var controller: PowerampController
    private var displayManager: DisplayManager? = null
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = syncDisplayRefreshRate()
        override fun onDisplayRemoved(displayId: Int) = syncDisplayRefreshRate()
        override fun onDisplayChanged(displayId: Int) = syncDisplayRefreshRate()
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // Permission just changed: rescan so the library appears without restarting the app
        controller.scanMediaLibrary()
    }

    // RECORD_AUDIO is only used by the visualizer to read this app's own output (nothing is recorded)
    private val recordPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) controller.refreshVisualizer()
        else controller.showToast("Visualization", "Microphone permission is needed for the live spectrum")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawableResource(android.R.color.black)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false

        // The controller lives in the Application so playback survives the Activity being closed
        controller = (application as PowerampApp).controller
        controller.recordPermissionRequester = { recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        enableAdaptiveHighRefreshRate()
        requestAudioPermissionsIfNeeded()

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        controller.showEditTagsDialog -> controller.showEditTagsDialog = false
                        controller.showAudioInfoDialog -> controller.showAudioInfoDialog = false
                        controller.showInfoTagsSheet -> controller.showInfoTagsSheet = false
                        controller.showTrackActionDialog -> controller.showTrackActionDialog = false
                        controller.showSleepTimerDialog -> controller.showSleepTimerDialog = false
                        controller.showVisPresetList -> controller.showVisPresetList = false
                        controller.showVisModeMenu -> controller.showVisModeMenu = false
                        controller.showRepeatMenu -> controller.showRepeatMenu = false
                        controller.showShuffleMenu -> controller.showShuffleMenu = false
                        controller.showEqPresetSheet -> controller.showEqPresetSheet = false
                        controller.showReverbPresetSheet -> controller.showReverbPresetSheet = false
                        controller.showAddToPlaylistDialog -> controller.showAddToPlaylistDialog = false
                        controller.showAlbumArtDialog -> controller.showAlbumArtDialog = false
                        controller.showChangelogDialog -> controller.showChangelogDialog = false
                        controller.showHelpDialog -> controller.showHelpDialog = false
                        controller.showSettingsScreen -> controller.showSettingsScreen = false
                        controller.showMainMenuSheet -> controller.showMainMenuSheet = false
                        controller.showLyricsScreen -> controller.showLyricsScreen = false
                        controller.currentMainTab == MainNavTab.LIBRARY && controller.activeSubFilter != null -> {
                            controller.activeSubFilter = null
                        }
                        controller.currentMainTab == MainNavTab.LIBRARY && controller.activeLibraryCategory != null -> {
                            controller.activeLibraryCategory = null
                        }
                        controller.currentMainTab != MainNavTab.PLAYER -> {
                            controller.currentMainTab = MainNavTab.PLAYER
                        }
                        else -> finish()
                    }
                }
            }
        )

        setContent {
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            SideEffect { AppTheme.systemDark = systemDark }
            val dark = AppTheme.isDark
            val bg = PowerampBg
            // Navigation bar follows the theme; status bar stays transparent over the accent header
            val keepOn = controller.keepScreenOn
            // Dark status bar icons where a light theme puts a plain light background under the status bar
            val lightStatusBar = !dark && !controller.showSettingsScreen && when (controller.currentMainTab) {
                MainNavTab.EQUALIZER, MainNavTab.SEARCH -> true
                MainNavTab.LIBRARY -> controller.activeLibraryCategory != null // Home keeps its accent header
                MainNavTab.PLAYER -> false // album art / visualization sits under the status bar
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = lightStatusBar
                if (keepOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                window.navigationBarColor = bg.toArgb()
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !dark
            }
            MaterialTheme(
                colorScheme = if (dark) {
                    androidx.compose.material3.darkColorScheme(
                        background = bg, surface = PowerampSurface, primary = ThemeBerryPrimary, onPrimary = PowerampOnAccent,
                        onBackground = PowerampTextPrimary, onSurface = PowerampTextPrimary
                    )
                } else {
                    androidx.compose.material3.lightColorScheme(
                        background = bg, surface = PowerampSurface, primary = ThemeBerryPrimary, onPrimary = PowerampOnAccent,
                        onBackground = PowerampTextPrimary, onSurface = PowerampTextPrimary
                    )
                }
            ) {
                var showSplash by rememberSaveable { mutableStateOf(true) }
                Box(modifier = Modifier.fillMaxSize()) {
                    PowerampRootApp(controller = controller)
                    MusicAmpSplashOverlay(
                        visible = showSplash,
                        onFinished = { showSplash = false }
                    )
                }
            }
        }
    }

    private fun requestAudioPermissionsIfNeeded() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        // Android 13+: needed for the playback notification / lock-screen controls
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    private fun enableAdaptiveHighRefreshRate() {
        try {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            displayManager = dm
            dm?.registerDisplayListener(displayListener, null)

            val currentDisplay: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            if (currentDisplay != null) {
                val activeMode = currentDisplay.mode
                val bestMode = currentDisplay.supportedModes
                    .filter {
                        it.physicalWidth == activeMode.physicalWidth &&
                            it.physicalHeight == activeMode.physicalHeight
                    }
                    .maxByOrNull { it.refreshRate }
                if (bestMode != null && bestMode.refreshRate > activeMode.refreshRate + 0.5f) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = bestMode.modeId
                    window.attributes = lp
                }
            }
            syncDisplayRefreshRate()
        } catch (_: Exception) {
            controller.displayRefreshRateHz = 60f
        }
    }

    private fun syncDisplayRefreshRate() {
        try {
            val currentDisplay: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val hz = currentDisplay?.refreshRate ?: 60f
            controller.displayRefreshRateHz = hz.coerceIn(30f, 240f)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        // Don't keep a reference to a destroyed Activity inside the app-wide controller
        try {
            displayManager?.unregisterDisplayListener(displayListener)
        } catch (_: Exception) {
        }
        controller.recordPermissionRequester = null
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Direct Volume Control: volume keys drive the app's software volume, not the (pinned) system stream
        if (controller.dvcActive) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    controller.adjustDvcVolume(+1)
                    controller.flashVolumeOverlay()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    controller.adjustDvcVolume(-1)
                    controller.flashVolumeOverlay()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (controller.dvcActive &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onStop() {
        super.onStop()
        // Do NOT release the player here: music must keep playing in the background
        controller.onAppStopped()
    }
}

@Composable
fun PowerampRootApp(controller: PowerampController) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PowerampBg)
    ) {
        // Primary Content Screen with Poweramp's vertical expand/collapse & zoom-fade screen transitions
        AnimatedContent(
            targetState = Pair(controller.showLyricsScreen, controller.currentMainTab),
            transitionSpec = {
                val toPlayer = !targetState.first && targetState.second == MainNavTab.PLAYER
                val fromPlayer = !initialState.first && initialState.second == MainNavTab.PLAYER
                when {
                    toPlayer -> {
                        // Expanding from bottom Mini-player up into Full Player screen
                        (slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeIn(tween(240)) +
                            scaleIn(initialScale = 0.94f, animationSpec = tween(300)))
                            .togetherWith(
                                fadeOut(tween(200)) +
                                    scaleOut(targetScale = 0.96f, animationSpec = tween(240))
                            )
                    }
                    fromPlayer -> {
                        // Collapsing Full Player screen into Library / Equalizer / Search
                        (fadeIn(tween(240)) +
                            scaleIn(initialScale = 0.96f, animationSpec = tween(260)))
                            .togetherWith(
                                slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { it / 4 } +
                                    fadeOut(tween(200))
                            )
                    }
                    else -> {
                        (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240)))
                            .togetherWith(fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(200)))
                    }
                }
            },
            label = "mainScreenTransition"
        ) { (isLyrics, tab) ->
            if (isLyrics) {
                PowerampLyricsScreen(controller = controller)
            } else {
                when (tab) {
                    MainNavTab.PLAYER -> PowerampPlayerScreen(controller = controller)
                    MainNavTab.LIBRARY -> PowerampLibraryScreen(controller = controller)
                    MainNavTab.EQUALIZER -> PowerampEqualizerScreen(controller = controller)
                    MainNavTab.SEARCH -> PowerampSearchScreen(controller = controller)
                }
            }
        }

        // Full-screen Settings Screen Layer
        AnimatedVisibility(
            visible = controller.showSettingsScreen,
            enter = slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180))
        ) {
            PowerampSettingsOverlay(controller = controller)
        }

        // Animated Overlays, Bottom Sheets & Modals (Drawn on top of screens and settings)
        AnimatedVisibility(
            visible = controller.showMainMenuSheet,
            enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it / 2 } + fadeOut(tween(160))
        ) {
            PowerampMainMenuOverlay(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showTrackActionDialog,
            enter = scaleIn(initialScale = 0.88f, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.88f, animationSpec = tween(180)) + fadeOut(tween(150))
        ) {
            PowerampTrackMenuDialog(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showInfoTagsSheet,
            enter = slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160))
        ) {
            PowerampInfoTagsSheet(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showEditTagsDialog,
            enter = scaleIn(initialScale = 0.90f, animationSpec = tween(220)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.90f, animationSpec = tween(180)) + fadeOut(tween(150))
        ) {
            PowerampEditTagsDialog(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showSleepTimerDialog,
            enter = scaleIn(initialScale = 0.88f, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.88f, animationSpec = tween(180)) + fadeOut(tween(150))
        ) {
            PowerampSleepTimerDialog(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showEqPresetSheet,
            enter = scaleIn(initialScale = 0.90f, animationSpec = tween(230, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.90f, animationSpec = tween(180)) + fadeOut(tween(150))
        ) {
            PowerampEqPresetBottomSheet(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showReverbPresetSheet,
            enter = scaleIn(initialScale = 0.90f, animationSpec = tween(220)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.90f, animationSpec = tween(180)) + fadeOut(tween(150))
        ) {
            PowerampReverbPresetDialog(controller = controller)
        }
        AnimatedVisibility(
            visible = controller.showAddToPlaylistDialog,
            enter = scaleIn(initialScale = 0.90f, animationSpec = tween(220)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.90f, animationSpec = tween(180)) + fadeOut(tween(150))
        ) {
            PowerampPlaylistDialog(controller = controller)
        }
        if (controller.showAudioInfoDialog) {
            val info = controller.buildAudioInfo()
            val body = buildString {
                appendLine("Source: ${info.sourceFormat}")
                appendLine("Output: ${info.outputFormat}")
                appendLine("Engine: ${info.engineLabel}")
                appendLine("ReplayGain: %+.2f dB".format(info.replayGainDb))
                appendLine()
                appendLine("Fidelity Score: ${info.fidelityScore} / 100")
                appendLine("DSP Stages Active: ${info.dspStages.size}")
                if (info.dspStages.isNotEmpty()) {
                    appendLine("• " + info.dspStages.joinToString("\n• "))
                } else {
                    appendLine("• None (bypassed / clean path)")
                }
            }
            PowerampSimpleInfoDialog(
                title = "Audio Info",
                body = body.trimEnd(),
                onDismiss = { controller.showAudioInfoDialog = false }
            )
        }
        if (controller.showAlbumArtDialog) {
            // Real details of the cover MusicAmp would show for this track
            val artTrack = controller.actionTargetTrack ?: controller.currentTrack
            val art by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, artTrack?.id) {
                value = artTrack?.let { controller.loadArt(it) }
            }
            val body = when {
                artTrack == null -> "No track selected."
                art == null -> "No album art found for \"${artTrack.title}\".\n\n" +
                    "MusicAmp looks for art embedded in the file and for cover images in its folder" +
                    if (controller.autoDownloadAlbumArt) ", then downloads a cover when online." else ". Turn on Download Album Art in Settings > Album Art to search online."
                else -> "\"${artTrack.title}\"\n\nResolution: ${art!!.width}×${art!!.height}\n" +
                    "Preferred source: ${if (controller.preferEmbeddedArt) "embedded art" else "folder image"}"
            }
            PowerampSimpleInfoDialog(
                title = "Album Art",
                body = body,
                onDismiss = { controller.showAlbumArtDialog = false }
            )
        }
        if (controller.showChangelogDialog) {
            PowerampSimpleInfoDialog(
                title = "MusicAmp build-1013-uni",
                body = "• 10-Band Graphic & Parametric Equalizer with Preamp\n• Real-time Bass & Treble Tone Knobs\n• Stereo Expand, Balance, Tempo (0.5x - 2.0x) & Mono DSP\n• Full Reverb Engine (Damp, Filter, Fade, Pre-Delay, Pre-Delay Mix, Size, Mix)\n• Dynamic Scrolling Waveseek Bar & Centered-Spectrum / Milkdrop Visualization\n• 19 Library Categories, Bookmarks, Queue & Tag Editor",
                onDismiss = { controller.showChangelogDialog = false }
            )
        }
        if (controller.showHelpDialog) {
            PowerampSimpleInfoDialog(
                title = "MusicAmp Help & Gestures",
                body = "• Swipe left/right on Album Art or Mini-player to change track with slide animation\n• Drag across the Waveseek bars to scrub track position\n• Double-tap any Rotary Knob or EQ Slider to reset to 0.0\n• Long-press any track in Library or Search for the Track Context Menu",
                onDismiss = { controller.showHelpDialog = false }
            )
        }

        // Volume popup while Direct Volume Control owns the volume keys (Android shows nothing then)
        AnimatedVisibility(
            visible = controller.volumeOverlayVisible,
            enter = slideInVertically(tween(180)) { -it } + fadeIn(tween(150)),
            exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp)
        ) {
            PowerampVolumeOverlay(percent = controller.volumePercent)
        }

        // Poweramp Bottom Toast Notification Banner (`14_vis_panel.png`) with slide + fade animation
        AnimatedVisibility(
            visible = controller.toastTitle != null,
            enter = slideInVertically(tween(200)) { it / 2 } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 72.dp)
        ) {
            PowerampToastOverlay(
                title = controller.toastTitle ?: "",
                subtitle = controller.toastSubtitle
            )
        }
    }
}
