package local.sprout.budget.ui

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

// The small motions that make the iPhone app feel alive, rebuilt for Android with the same timings
// (Theme.swift's Motion: spring response 0.45 / damping 0.86; fills 0.8 s ease-out; quick 0.25 s).

/** iOS spring(response, dampingFraction) as a Compose spring. */
fun <T> iosSpring(response: Float = 0.45f, damping: Float = 0.86f) =
    spring<T>(dampingRatio = damping, stiffness = (2 * Math.PI / response).let { (it * it).toFloat() })

/** When the current page appeared. Cards that come into view later (scrolling) don't replay the entrance. */
val LocalPageStart = compositionLocalOf { 0L }

/** Cards rise and fade in as a screen appears, one after another (AppearEffect in Theme.swift). */
fun Modifier.appear(index: Int): Modifier = composed {
    val start = LocalPageStart.current
    val late = remember { SystemClock.uptimeMillis() - start > 700 }
    val v = remember { Animatable(if (late) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!late) { delay(min(index, 8) * 55L); v.animateTo(1f, iosSpring()) }
    }
    graphicsLayer {
        alpha = v.value.coerceIn(0f, 1f)
        translationY = (1 - v.value) * 26.dp.toPx()
        val s = 0.96f + 0.04f * v.value
        scaleX = s; scaleY = s
        transformOrigin = TransformOrigin(0.5f, 0f)
    }
}

/** Cards ease in as they scroll onto the screen: faded and a touch smaller until a little of them shows. */
fun Modifier.scrollFade(): Modifier = composed {
    val density = LocalDensity.current
    val screen = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() } + with(density) { 48.dp.toPx() }
    val full = with(density) { 110.dp.toPx() }
    val p = remember { mutableFloatStateOf(1f) }
    val h = remember { mutableFloatStateOf(1f) }
    this.onGloballyPositioned { c ->
        val top = c.positionInRoot().y
        val height = c.size.height.toFloat()
        val visible = min(top + height, screen) - max(top, 0f)
        p.floatValue = (visible / min(height, full)).coerceIn(0f, 1f)
        h.floatValue = max(height, 1f)
    }.graphicsLayer {
        val q = p.floatValue
        alpha = 0.35f + 0.65f * q
        val s = 1f - min(0.05f, 14f / h.floatValue) * (1f - q)
        scaleX = s; scaleY = s
    }
}

/**
 * Page content where every item gets the entrance and scroll motions, numbered in order, without each screen having to
 * ask for it (the iPhone app adds .appear(n).scrollFade() to each card by hand).
 */
class MotionScope(private val base: LazyListScope) : LazyListScope by base {
    private var n = 0
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        val i = n++
        base.item(key, contentType) { Box(Modifier.appear(i).scrollFade()) { content() } }
    }
    override fun items(count: Int, key: ((Int) -> Any)?, contentType: (Int) -> Any?, itemContent: @Composable LazyItemScope.(Int) -> Unit) {
        val first = n; n += min(count, 8)
        base.items(count, key, contentType) { k -> Box(Modifier.appear(first + k).scrollFade()) { itemContent(k) } }
    }
}

/** An icon bounces up once when it appears (SF Symbols' bounce effect). */
fun Modifier.bounceOnAppear(delayMs: Long = 150): Modifier = composed {
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs)
        v.animateTo(1f, keyframes { durationMillis = 520; 1f at 160; 0.35f at 300; 0.6f at 380 })
        v.animateTo(0f, spring(0.6f, 400f))
    }
    graphicsLayer { val s = 1f + 0.16f * v.value; scaleX = s; scaleY = s; translationY = -3.dp.toPx() * v.value }
}

/** Still on its way: a gentle, repeating pulse (the Pending icon). */
fun Modifier.pulse(on: Boolean): Modifier = composed {
    if (!on) return@composed this
    val a by rememberInfiniteTransition(label = "pulse").animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    graphicsLayer { alpha = a }
}

/** Text whose characters roll up (or down) when it changes, like iOS's numericText transition. */
@Composable
fun RollingText(text: String, countsDown: Boolean = false, content: @Composable (String) -> Unit) {
    AnimatedContent(text, transitionSpec = {
        val dir = if (countsDown) -1 else 1
        (slideInVertically(iosSpring()) { it * dir / 2 } + fadeIn(tween(180))) togetherWith
            (slideOutVertically(iosSpring()) { -it * dir / 2 } + fadeOut(tween(140))) using SizeTransform(clip = false)
    }, label = "roll") { content(it) }
}

/** The haptics the iPhone app plays (sensoryFeedback), on Android's closest equivalents. */
object Haptic {
    fun selection(v: View) = v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
    fun light(v: View) = v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    fun success(v: View) = v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    fun warning(v: View) = v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
}

/** Plays a selection tick whenever [value] changes (not on first show). */
@Composable
fun TickOnChange(value: Any?) {
    val view = LocalView.current
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(value) { if (first) first = false else Haptic.selection(view) }
}

/** The iPhone's spinner: twelve fading spokes going round. */
@Composable
fun IosSpinner(size: Dp = 26.dp, color: Color = pal.second, progress: Float = 1f, spinning: Boolean = true) {
    val t by rememberInfiniteTransition(label = "spin").animateFloat(0f, 12f, infiniteRepeatable(tween(1000, easing = { it })), label = "spin")
    Canvas(Modifier.size(size)) {
        val step = if (spinning) t.toInt() else 0
        val shown = (progress * 12).toInt().coerceIn(0, 12)
        for (i in 0 until 12) {
            if (i >= shown) continue
            val fade = if (spinning) ((i - step + 12) % 12) / 12f else 1f
            rotate(i * 30f) {
                drawLine(color.copy(alpha = 0.25f + 0.75f * (1 - fade).let { if (spinning) 1 - fade * 0.8f else 1f }.coerceIn(0f, 1f)),
                    Offset(this.size.width / 2, this.size.height * 0.08f), Offset(this.size.width / 2, this.size.height * 0.3f),
                    this.size.width * 0.09f, StrokeCap.Round)
            }
        }
    }
}

/** Bounces once each time [trigger] changes (the month arrows when you tap them). */
fun Modifier.bounceOn(trigger: Int): Modifier = composed {
    val v = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(trigger) {
        if (first) { first = false; return@LaunchedEffect }
        v.snapTo(0f); v.animateTo(1f, tween(120)); v.animateTo(0f, spring(0.45f, 500f))
    }
    graphicsLayer { val s = 1f + 0.25f * v.value; scaleX = s; scaleY = s }
}

/** Spins while [on] (the sync icon while Sprout talks to your bank). */
fun Modifier.spin(on: Boolean): Modifier = composed {
    if (!on) return@composed this
    val r by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = { it })), label = "spin")
    graphicsLayer { rotationZ = r }
}
