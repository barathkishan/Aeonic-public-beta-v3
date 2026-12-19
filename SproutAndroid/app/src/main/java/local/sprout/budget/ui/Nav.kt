package local.sprout.budget.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import local.sprout.budget.GridIcon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// How screens come and go, the way the iPhone app does it:
//  - pages push in from the right (the page underneath slides a third of the way left) and follow your finger back;
//  - rows you tap grow into what they open (iOS "zoom" transitions), and shrink back into the row when it closes;
//  - sheets are frosted glass: half height first where the iPhone uses a medium detent, swipe down to close;
//  - the month recap covers the whole screen.

enum class Kind { Push, Sheet, Cover }

val Screen.kind: Kind
    get() = when (this) {
        Screen.Settings, Screen.Guide, Screen.Banks, Screen.Friends, is Screen.Filtered, Screen.Reports, is Screen.ReportDetail,
        is Screen.Stores, Screen.Categories, Screen.Tax, Screen.FirebaseGuide -> Kind.Push
        is Screen.Recap -> Kind.Cover
        else -> Kind.Sheet
    }

/** Opens at half height first, like the iPhone's medium detent. */
val Screen.halfFirst get() = this is Screen.TxDetail || this is Screen.Password

class Entry(val screen: Screen, val kind: Kind, val tab: Int, val zoomKey: String?, var origin: Rect?, val host: Entry?) {
    val shown = Animatable(0f)          // 0 → 1 as it opens
    val back = Animatable(0f)           // how far the back gesture has gone, 0..1
    val drag = Animatable(0f)           // sheets: how far they're pulled down (px); negative = pulled up
    val detent = Animatable(if (screen.halfFirst) 0f else 1f)   // 0 = half height, 1 = full
    var closing by mutableStateOf(false)
}

val LocalEntry = compositionLocalOf<Entry?> { null }

/** Springs measured from the iPhone recording: pushes settle without bounce, zooms and sheets overshoot a touch. */
private val pushSpring: AnimationSpec<Float> = spring(1f, 300f)
private val zoomSpring: AnimationSpec<Float> = spring(0.8f, 280f)
private val sheetSpring: AnimationSpec<Float> = spring(0.86f, 260f)
private val closeSpring: AnimationSpec<Float> = spring(1f, 380f)

/** Remembers where a tappable row is, so what it opens can grow out of it. */
@Composable
fun Modifier.zoomSource(key: String): Modifier {
    val m = LocalModel.current
    return this.onGloballyPositioned { m.zoomRects[key] = it.boundsInRoot() }
}

@Composable
fun glassStyle(): HazeStyle {
    val p = pal
    return HazeStyle(backgroundColor = p.bg, tint = HazeTint(if (p.dark) Color(0xFF242426).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.7f)),
        blurRadius = 26.dp, noiseFactor = 0f)
}

/** iOS "interactive" glass: it swells a little and brightens while you press it. */
@Composable
fun Modifier.glassPress(source: MutableInteractionSource): Modifier {
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 1.06f else 1f, spring(0.6f, 500f), label = "glass")
    return this.graphicsLayer { scaleX = s; scaleY = s }
}

private class FrameShape(val clipH: Float, val radius: Float, val bottomRadius: Float = radius) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val h = min(size.height, clipH)
        return Outline.Rounded(RoundRect(0f, 0f, size.width, h, CornerRadius(radius), CornerRadius(radius), CornerRadius(bottomRadius), CornerRadius(bottomRadius)))
    }
}

/**
 * Everything on screen: the tabs (or the welcome screen), pages pushed on top of them, the tab bar, sheets, covers.
 * [base] draws the current tab; [tabBar] is drawn above pushed pages, as on iPhone, and under sheets.
 */
@Composable
fun Navigator(hz: HazeState, base: @Composable () -> Unit, showTabBar: Boolean) {
    val m = LocalModel.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val visible = m.stack.filter { it.kind != Kind.Push || it.host != null || it.tab == m.tab }
    val pushes = visible.filter { it.kind == Kind.Push && it.host == null }
    val sheets = visible.filter { it.kind != Kind.Push }

    // Each entry opens itself, and takes itself away when it's closed.
    m.stack.forEach { e ->
        key(e) {
            LaunchedEffect(e.closing) {
                if (!e.closing) {
                    e.shown.animateTo(1f, if (e.origin != null) zoomSpring else if (e.kind == Kind.Push) pushSpring else sheetSpring)
                } else {
                    e.zoomKey?.let { k -> m.zoomRects[k]?.let { e.origin = it } }
                    // Carry on from wherever the finger let go.
                    if (e.back.value > 0f) { e.shown.snapTo(e.shown.value * (1 - e.back.value)); e.back.snapTo(0f) }
                    if (e.kind != Kind.Push && e.drag.value > 1f && e.origin == null) launch { e.drag.animateTo(e.drag.value + 4000f, closeSpring) }
                    e.shown.animateTo(0f, if (e.origin != null) zoomSpring else closeSpring)
                    m.stack.remove(e)
                }
            }
        }
    }

    // Back: pages follow your finger; sheets close.
    val top = visible.lastOrNull { !it.closing }
    PredictiveBackHandler(enabled = top != null) { events ->
        val e = top ?: return@PredictiveBackHandler
        try {
            events.collect { ev -> e.back.snapTo(if (e.kind == Kind.Push) ev.progress else ev.progress * 0.35f) }
            m.dismiss(e)
        } catch (c: CancellationException) {
            scope.launch { e.back.animateTo(0f, pushSpring) }
            throw c
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val tabsHidden = pushes.isNotEmpty() && pushes.last().let { it.origin == null && it.shown.value * (1 - it.back.value) > 0.999f }
        // The tabs and pushed pages are what the glass blurs.
        Box(Modifier.fillMaxSize().nestedScroll(rememberTabBarScroll()).hazeSource(hz)) {
            Layer(covering = pushes.firstOrNull(), w = w, hidden = tabsHidden && pushes.size > 0, top = pushes.isEmpty() && sheets.none { !it.closing }) { base() }
            pushes.forEachIndexed { i, e ->
                key(e) {
                    val above = pushes.getOrNull(i + 1)
                    val hidden = above != null && above.origin == null && above.shown.value * (1 - above.back.value) > 0.999f
                    PushLayer(e, w, h, covering = above, hidden = hidden, top = i == pushes.lastIndex && sheets.none { !it.closing })
                }
            }
        }
        val sheetOpen = sheets.maxOfOrNull { it.shown.value * (1 - it.back.value) } ?: 0f
        if (showTabBar) TabBar(hz, Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = 1f - sheetOpen; translationY = sheetOpen * 40.dp.toPx() })
        sheets.forEach { e ->
            key(e) {
                val v = e.shown.value * (1 - e.back.value)
                // The page behind dims; tap it to close the sheet.
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = v }.background(Color.Black.copy(alpha = if (e.kind == Kind.Cover) 0f else 0.42f))
                    .then(if (e.kind == Kind.Sheet && !e.closing) Modifier.pointerInput(e) { detectTapOutside { m.dismiss(e) } } else Modifier))
                SheetLayer(e, visible.filter { it.host == e }, w, h, hz, top = e == sheets.lastOrNull { !it.closing })
            }
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapOutside(onTap: () -> Unit) = detectTapGestures { onTap() }

/** The tabs underneath pushed pages: they slide a third of the way left, as on iPhone. */
@Composable
private fun Layer(covering: Entry?, w: Float, hidden: Boolean, top: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        val v = covering?.let { it.shown.value * (1 - it.back.value) } ?: 0f
        val zoom = covering?.origin != null
        translationX = if (zoom) 0f else -0.3f * w * v
        alpha = if (hidden) 0f else 1f
    }.then(if (top) Modifier else Modifier.clearAndSetSemantics {})) {
        content()
        val v = covering?.let { it.shown.value * (1 - it.back.value) } ?: 0f
        if (v > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f * v)))
    }
}

@Composable
private fun PushLayer(e: Entry, w: Float, h: Float, covering: Entry?, hidden: Boolean, top: Boolean) {
    val density = LocalDensity.current
    val corner = with(density) { 36.dp.toPx() }
    Box(Modifier.fillMaxSize().graphicsLayer {
        val v = e.shown.value * (1 - e.back.value)
        val o = e.origin
        if (o != null) {
            // Zoom: grows out of the row you tapped, and shrinks back into it.
            val s = lerp(o.width / w, 1f, v)
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = s; scaleY = s
            translationX = lerp(o.left, 0f, v)
            translationY = lerp(o.top, 0f, v)
            shape = FrameShape(lerp(o.height / s, h, v), lerp(corner / s, if (e.back.value > 0f) corner else 0f, v))
            clip = true
            alpha = min(1f, 0.25f + v * 1.5f)
        } else {
            val above = covering?.let { it.shown.value * (1 - it.back.value) } ?: 0f
            translationX = w * (1 - v) - (if (covering?.origin == null) 0.3f * w * above else 0f)
            shadowElevation = if (v < 1f) 24.dp.toPx() * v else 0f
            shape = androidx.compose.ui.graphics.RectangleShape
        }
        if (hidden) alpha = 0f
    }.background(pal.bg).pointerInput(Unit) {}.then(if (top) Modifier else Modifier.clearAndSetSemantics {})) {
        CompositionLocalProvider(LocalEntry provides e) { Show(e.screen) }
        val above = covering?.let { it.shown.value * (1 - it.back.value) } ?: 0f
        if (above > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f * above)))
    }
}

/** A frosted sheet. Half height floats inside the screen's edges; full height reaches the sides. */
@Composable
private fun SheetLayer(e: Entry, hosted: List<Entry>, w: Float, h: Float, hz: HazeState, top: Boolean) {
    val m = LocalModel.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val insets = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val px = { d: androidx.compose.ui.unit.Dp -> with(density) { d.toPx() } }
    val cover = e.kind == Kind.Cover
    val fullTop = if (cover) 0f else px(insets) + px(10.dp)
    val halfTop = h * 0.47f
    val inset = px(8.dp)
    fun frame(): Rect {
        val d = e.detent.value
        val l = lerp(inset, 0f, d)
        return Rect(l, lerp(halfTop, fullTop, d), w - l, lerp(h - inset - px(navBottom) * 0f, h, d))
    }
    val half = e.screen.halfFirst
    // Pulling the sheet: down closes it (or goes to half height first), up goes to full height.
    fun settle(velocity: Float) {
        val d = e.drag.value
        scope.launch {
            when {
                d < -px(60.dp) || (velocity < -1200f && half && e.detent.value < 1f) -> {
                    launch { e.detent.animateTo(1f, sheetSpring) }; e.drag.animateTo(0f, sheetSpring)
                }
                d > px(120.dp) || velocity > 1500f -> {
                    if (half && e.detent.value > 0.5f && d < h * 0.45f && velocity < 3500f) {
                        launch { e.detent.animateTo(0f, sheetSpring) }; e.drag.animateTo(0f, sheetSpring)
                    } else m.dismiss(e)
                }
                else -> e.drag.animateTo(0f, sheetSpring)
            }
        }
    }
    fun pull(delta: Float): Float {
        val d = e.drag.value
        val next = if (d + delta < 0 && !(half && e.detent.value < 1f)) (d + delta) * 0.25f + d * 0.75f else d + delta   // rubber band at full height
        scope.launch { e.drag.snapTo(next.coerceAtLeast(-(halfTop - fullTop))) }
        return delta
    }
    val nested = remember(e) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (cover || source != NestedScrollSource.UserInput) return Offset.Zero
                val d = e.drag.value
                // Already pulled: the list waits until the sheet is back in place.
                return if ((d > 0 && available.y < 0) || (d < 0 && available.y > 0)) Offset(0f, pull(available.y)) else Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (cover || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                return Offset(0f, pull(available.y))
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (cover || e.drag.value == 0f) return Velocity.Zero
                settle(available.y); return available
            }
        }
    }
    val corner = px(if (cover) 0.dp else 40.dp)
    val glass = glassStyle()
    Box(Modifier.fillMaxSize().graphicsLayer {
        val v = e.shown.value * (1 - e.back.value)
        val f = frame()
        val o = e.origin
        transformOrigin = TransformOrigin(0f, 0f)
        if (o != null) {
            // Grows out of the row you tapped into its sheet.
            val s = lerp(o.width / f.width, 1f, v)
            scaleX = s; scaleY = s
            translationX = lerp(o.left, f.left, v)
            translationY = lerp(o.top, f.top, v) + max(0f, e.drag.value) + min(0f, e.drag.value) * 0f
            shape = FrameShape(lerp(o.height / s, f.height, v), lerp(px(24.dp) / s, corner, v))
            alpha = min(1f, 0.2f + v * 1.6f)
        } else {
            translationX = f.left
            translationY = f.top + (1 - v) * (h - f.top) + max(0f, e.drag.value)
            shape = FrameShape(f.height + 2000f, corner, if (e.detent.value > 0.5f || cover) 0f else corner)
        }
        // Pulled up from half height: grows towards full height.
        clip = true
    }.size(with(density) { (w).toDp() }, with(density) { h.toDp() })
        .nestedScroll(nested)
        .draggable(rememberDraggableState { pull(it) }, Orientation.Vertical, enabled = !cover && !e.closing, onDragStopped = { settle(it) })
        .then(if (top) Modifier else Modifier.clearAndSetSemantics {})) {
        // Up-pulls at half height move the top edge, so the sheet keeps its bottom on the screen edge.
        val upPull = min(0f, e.drag.value)
        val f = frame()
        Box(Modifier.width(with(density) { f.width.toDp() }).height(with(density) { (f.height - upPull).toDp() }).graphicsLayer { translationY = upPull }
            .then(if (cover) Modifier.background(Color.Black) else Modifier.hazeEffect(hz, glass).border(glassEdge(), FrameShape(f.height - upPull + 2000f, corner, if (e.detent.value > 0.5f) 0f else corner)))) {
            CompositionLocalProvider(LocalEntry provides e, LocalPalette provides sheetPalette(pal, cover)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp))) {
                    SheetStack(e, hosted, f.width)
                }
                if (half && !cover) Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(36.dp, 5.dp).clip(CircleShape).background(pal.text.copy(alpha = 0.3f)))
            }
        }
    }
}

/** The sheet's own page, and pages pushed inside it, which slide across within the sheet. */
@Composable
private fun SheetStack(root: Entry, hosted: List<Entry>, w: Float) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        val v = hosted.firstOrNull()?.let { it.shown.value * (1 - it.back.value) } ?: 0f
        translationX = -0.3f * w * v
    }) {
        Show(root.screen)
        val v = hosted.firstOrNull()?.let { it.shown.value * (1 - it.back.value) } ?: 0f
        if (v > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f * v)))
    }
    hosted.forEachIndexed { i, e ->
        key(e) {
            val above = hosted.getOrNull(i + 1)
            Box(Modifier.fillMaxSize().graphicsLayer {
                val v = e.shown.value * (1 - e.back.value)
                val a = above?.let { it.shown.value * (1 - it.back.value) } ?: 0f
                translationX = w * (1 - v) - 0.3f * w * a
            }.background(pal.sheetBase).pointerInput(Unit) {}) {
                CompositionLocalProvider(LocalEntry provides e) { Show(e.screen) }
            }
        }
    }
}

object TabIcons {
    val list = Icons.AutoMirrored.Filled.ReceiptLong
    val chart = Icons.Filled.Leaderboard
    val pie = Icons.Filled.PieChart
    val cash = Icons.Filled.Payments
}

// ---- The tab bar: Liquid Glass, with a selection that slides, shrinking to one button while you scroll down ----

@Composable
fun TabBar(hz: HazeState, modifier: Modifier) {
    val m = LocalModel.current
    val tabs = listOf("Overview" to GridIcon, "Payments" to TabIcons.list, "Insights" to TabIcons.chart, "Budget" to TabIcons.pie, "Cash" to TabIcons.cash)
    val mini by animateFloatAsState(if (m.tabBarMini) 1f else 0f, spring(0.82f, 320f), label = "mini")
    val glass = glassStyle()
    BoxWithConstraints(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 8.dp)) {
        val full = maxWidth
        val barW = lerp(full, 64.dp, mini)
        val itemW = (full - 10.dp) / tabs.size
        val pill by animateDpAsState(itemW * m.tab, spring(0.72f, 420f), label = "pill")
        Box(Modifier.width(barW).height(lerp(70.dp, 64.dp, mini)).shadow(16.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black).clip(CircleShape)
            .hazeEffect(hz, glass).border(glassEdge(), CircleShape)) {
            if (mini < 1f) Box(Modifier.fillMaxSize().padding(5.dp).graphicsLayer { alpha = 1f - mini }) {
                // The selection: a darker lens that slides to the tab you pick.
                Box(Modifier.offset(x = pill).width(itemW).fillMaxHeight().clip(CircleShape)
                    .background(if (pal.dark) Color.Black.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.07f)))
                Row(Modifier.fillMaxSize()) {
                    tabs.forEachIndexed { i, (label, icon) -> TabItem(label, icon, i == m.tab, Modifier.weight(1f)) { m.selectTab(i) } }
                }
            }
            if (mini > 0f) {
                val (label, icon) = tabs[m.tab]
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = mini }.clickable(onClickLabel = "Show tabs") { m.tabBarMini = false }, Alignment.Center) {
                    Icon(icon, label, Modifier.size(28.dp), tint = pal.accent)
                }
            }
        }
    }
}

@Composable
private fun TabItem(label: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val tint = if (on) pal.accent else pal.text
    Column(modifier.fillMaxHeight().clip(CircleShape).glassPress(source)
        .clickable(source, null, role = Role.Tab, onClick = onClick).semantics { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(26.dp), tint = tint)
        Spacer(Modifier.height(3.dp))
        T(label, size = 11.5.sp, weight = FontWeight.SemiBold, color = tint, lines = 1)
    }
}

/** Watches scrolling under the tabs: down shrinks the tab bar to one button, up brings it back. */
@Composable
fun rememberTabBarScroll(): NestedScrollConnection {
    val m = LocalModel.current
    return remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (consumed.y < -8f) m.tabBarMini = true
                    else if (consumed.y > 8f || available.y > 8f) m.tabBarMini = false
                }
                return Offset.Zero
            }
        }
    }
}

/** Inside a sheet: no solid page colour (the glass shows through) and see-through cards, like iOS 26. */
fun sheetPalette(p: Palette, cover: Boolean): Palette = if (cover) p else p.forSheet()

/** A top edge that softly blurs what scrolls under it (iOS 26's scroll edge effect). */
@Composable
fun Modifier.edgeBlur(hz: HazeState): Modifier = this.hazeEffect(hz, glassStyle()) {
    progressive = HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f)
    backgroundColor = Color.Transparent
}
