package n7.kcalai.feature.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import n7.kcalai.model.Tilt

/**
 * Наклон телефона потоком — для блика на плёнке блюда. Платформа даёт его из датчика силы тяжести через
 * общий [n7.kcalai.model.TiltFilter]; пустой поток — датчика нет, и блик просто стоит.
 */
val LocalTilt = staticCompositionLocalOf<Flow<Tilt>> { emptyFlow() }

/** Наклон, пока экран на глазах: в фоне датчик не слушается. */
@Composable
internal fun rememberTilt(): State<Tilt> = LocalTilt.current.collectAsStateWithLifecycle(Tilt.FLAT)
