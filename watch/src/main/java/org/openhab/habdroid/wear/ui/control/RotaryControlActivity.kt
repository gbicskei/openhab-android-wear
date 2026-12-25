package org.openhab.habdroid.wear.ui.control

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.ui.theme.WearOHTheme
import androidx.compose.ui.res.stringResource
import org.openhab.habdroid.wear.R
import org.openhab.habdroid.wear.util.asString

/**
 * Dedicated control screen for range/dimmer items.
 * Shows the current value centered with an arc progress indicator on the edge.
 * Bezel rotation adjusts the value with debounced command sending.
 */
@AndroidEntryPoint
class RotaryControlActivity : ComponentActivity() {
    private val viewModel: RotaryControlViewModel by viewModels()
    private lateinit var liveGate: ControlLiveGate

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        liveGate = ControlLiveGate(this)
        // SSE only while STARTED and not ambient (H25 B2)
        lifecycleScope.launch {
            liveGate.active.collect { viewModel.setLiveUpdates(it) }
        }
        setContent {
            WearOHTheme {
                RotaryControlScreen(viewModel)
            }
        }
    }
}

@Composable
fun RotaryControlScreen(
    viewModel: RotaryControlViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val focusRequester = remember { FocusRequester() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                viewModel.onRotate(event.verticalScrollPixels)
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
        contentAlignment = Alignment.Center
    ) {
        when {
            state.isLoading -> {
                Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurface)
            }

            state.error != null -> {
                Text(stringResource(R.string.control_error, state.error?.asString().orEmpty()), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }

            else -> {
                // Edge progress arc
                val progress = ((state.currentValue - state.min) / (state.max - state.min))
                    .coerceIn(0.0, 1.0).toFloat()

                EdgeProgressIndicator(progress = progress, progressColor = Color(state.themeColor))

                // Center content
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    // openHAB logo
                    ControlLogo()

                    // Item label
                    ControlLabel(text = state.label)

                    // Current value — large and centered
                    ControlValue(
                        text = state.displayValue,
                        highlighted = true,
                        highlightColor = Color(state.themeColor)
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

/**
 * Draws an arc progress indicator along the edge of the round screen.
 * Starts at the bottom and fills clockwise.
 */
@Composable
private fun EdgeProgressIndicator(
    progress: Float,
    trackColor: Color = ControlStyle.ARC_TRACK_COLOR,
    progressColor: Color = Color(ControlStyle.DEFAULT_THEME_COLOR)
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val strokeWidth = 8.dp.toPx()
        val padding = 4.dp.toPx()
        val arcSize = Size(
            size.width - padding * 2 - strokeWidth,
            size.height - padding * 2 - strokeWidth
        )
        val topLeft = Offset(padding + strokeWidth / 2, padding + strokeWidth / 2)

        // Track (full circle)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        // Progress arc (starts at bottom = 90°, sweeps clockwise)
        if (progress > 0f) {
            drawArc(
                color = progressColor,
                startAngle = 90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
    }
}
