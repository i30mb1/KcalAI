package n7.kcalai.ui

import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.Modifier

actual fun Modifier.ownsEdgeGesture(): Modifier = systemGestureExclusion()
