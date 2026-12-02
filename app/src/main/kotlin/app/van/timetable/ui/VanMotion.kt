// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.van.timetable.ui.navigation.VanRoute

// Immutable destination identity: outgoing content must not read the new route.
internal data class VanDestination(
    val route: VanRoute,
    val scheduleId: String?,
    val importKey: String,
    val depth: Int,
) {
    val key: String get() = "${route.key}:${scheduleId.orEmpty()}:$importKey"
}

// Keep lookahead/shared-bound scopes off the dense timetable's scroll path.
internal val LocalDetailVisibility = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
internal fun Modifier.detailEntrance(): Modifier {
    val visibility = LocalDetailVisibility.current ?: return this
    return with(visibility) {
        animateEnterExit(
            enter = scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.94f),
            exit = scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.97f),
        )
    }
}

