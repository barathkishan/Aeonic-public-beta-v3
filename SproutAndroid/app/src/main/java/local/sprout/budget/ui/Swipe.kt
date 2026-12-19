package local.sprout.budget.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * A row you can swipe left to reveal a red button (iOS swipe actions), or long-press for a menu (iOS context menu).
 * Swiping all the way across does it straight away, like on iPhone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SwipeAction(label: String, enabled: Boolean = true, onAction: () -> Unit, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val view = LocalView.current
    val open = with(density) { 84.dp.toPx() }
    val x = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var menu by remember { mutableStateOf(false) }
    fun settle(v: Float) = scope.launch {
        when {
            x.value < -width * 0.6f -> { Haptic.light(view); x.animateTo(-width, iosSpring()); onAction(); x.snapTo(0f) }
            x.value < -open * 0.5f || v < -800f -> x.animateTo(-open, iosSpring())
            else -> x.animateTo(0f, iosSpring())
        }
    }
    Box(Modifier.fillMaxWidth().semantics { customActions = listOf(CustomAccessibilityAction(label) { onAction(); true }) }) {
        // The button behind the row.
        Box(Modifier.matchParentSize(), Alignment.CenterEnd) {
            Box(Modifier.fillMaxHeight().padding(vertical = 4.dp).width(with(density) { (-x.value).coerceAtLeast(0f).toDp() }).clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFFF453A)).combinedClickable(onClick = { scope.launch { x.animateTo(0f, iosSpring()) }; onAction() }), Alignment.Center) {
                if (-x.value > open * 0.4f) Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { translationX = x.value }
            .onSizeChanged { width = it.width.toFloat() }
            .draggable(rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d).coerceIn(-width, 0f)) } }, Orientation.Horizontal, onDragStopped = { settle(it) })
            .combinedClickable(onClick = { if (x.value != 0f) scope.launch { x.animateTo(0f, iosSpring()) } }, onLongClick = { Haptic.light(view); menu = true })) {
            content()
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(label, color = Color(0xFFFF453A)) }, { menu = false; onAction() }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF453A)) })
            }
        }
    }
}
