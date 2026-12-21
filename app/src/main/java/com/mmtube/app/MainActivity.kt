package com.mmtube.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.mmtube.app.ui.FoldPosture
import com.mmtube.app.ui.MMTubeScreen
import com.mmtube.app.ui.MMTubeViewModel
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val viewModel: MMTubeViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val maxHz = requestMaxRefreshRate()
        viewModel.setRefreshRateHz(maxHz)
        handleShareIntent(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val density = resources.displayMetrics.density.coerceAtLeast(1f)
            val postureFlow = remember(this) {
                WindowInfoTracker.getOrCreate(this)
                    .windowLayoutInfo(this)
                    .map { info ->
                        val fold = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                        when {
                            fold != null &&
                                fold.state == FoldingFeature.State.HALF_OPENED &&
                                fold.orientation == FoldingFeature.Orientation.HORIZONTAL -> {
                                val hingeDp = (fold.bounds.height() / density).coerceAtLeast(16f)
                                FoldPosture.Tabletop(hingeDp)
                            }
                            fold != null &&
                                (fold.state == FoldingFeature.State.HALF_OPENED || fold.isSeparating) &&
                                fold.orientation == FoldingFeature.Orientation.VERTICAL -> {
                                val hingeDp = (fold.bounds.width() / density).coerceAtLeast(16f)
                                FoldPosture.Book(hingeDp)
                            }
                            else -> FoldPosture.Normal
                        }
                    }
            }
            val posture by postureFlow.collectAsState(initial = FoldPosture.Normal)

            MaterialTheme(colorScheme = darkColorScheme()) {
                MMTubeScreen(
                    viewModel = viewModel,
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    foldPosture = posture
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.retryPendingUpdateInstall()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun requestMaxRefreshRate(): Int {
        return runCatching {
            @Suppress("DEPRECATION")
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: windowManager.defaultDisplay
            } else {
                windowManager.defaultDisplay
            } ?: return 60

            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: currentMode

            val params: WindowManager.LayoutParams = window.attributes
            params.preferredDisplayModeId = bestMode.modeId
            window.attributes = params
            bestMode.refreshRate.roundToInt()
        }.getOrDefault(60)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                viewModel.checkLink(sharedText.trim())
            }
        }
    }
}
