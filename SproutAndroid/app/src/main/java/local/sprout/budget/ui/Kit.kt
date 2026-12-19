package local.sprout.budget.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import local.sprout.budget.AppModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import local.sprout.budget.data.Categorize
import local.sprout.budget.data.Day
import local.sprout.budget.data.Engine
import local.sprout.budget.data.round0
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// Sprout's look, taken from the iPhone app: black with dark grey cards, and colour where it means something.

class Palette(val dark: Boolean, val sheet: Boolean = false) {
    private fun c(light: Long, dark: Long) = Color(if (this.dark) dark else light)
    val bg = if (sheet) Color.Transparent else c(0xFFF2F2F7, 0xFF000000)
    /** Cards inside a glass sheet are see-through, so the glass shows; elsewhere they're solid. */
    val card = if (sheet) (if (dark) Color.White.copy(alpha = 0.075f) else Color.White.copy(alpha = 0.72f)) else c(0xFFFFFFFF, 0xFF1C1C1E)
    val raised = if (sheet) (if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.05f)) else c(0xFFF2F2F7, 0xFF2C2C2E)
    /** Behind a page pushed inside a sheet. */
    val sheetBase = c(0xFFF2F2F7, 0xFF1A1A1C)
    fun forSheet() = Palette(dark, true)
    val text = c(0xFF000000, 0xFFFFFFFF)
    val second = c(0xFF6A6A70, 0xFFA0A0A7)
    val faint = text.copy(alpha = 0.08f)
    val accent = c(0xFF1A9E3F, 0xFF30D158)
    val orange = c(0xFFEA580C, 0xFFFB923C)
    val violet = c(0xFF7C3AED, 0xFFA78BFA)
    val pink = c(0xFFDB2777, 0xFFF472B6)
    val amber = c(0xFFD97706, 0xFFFBBF24)
    val red = c(0xFFDC2626, 0xFFF87171)
    val sky = c(0xFF0284C7, 0xFF38BDF8)

    /** Colours for stores, in an order where neighbours stay easy to tell apart. */
    val slots = listOf(c(0xFF0A7AFF, 0xFF0A84FF), c(0xFFF58A00, 0xFFFF9F0A), c(0xFFD81E80, 0xFFF0379B), c(0xFF28B445, 0xFF32D74B),
        c(0xFF9A3FEB, 0xFFA34DFF), c(0xFF12A5B8, 0xFF2CC9D9), c(0xFFEBB800, 0xFFFFDE3B))

    fun style(category: String): Pair<Color, ImageVector> = Categorize.customInfo(category)?.let { hexColor(it.color) to categoryIcon(it.icon) } ?: when (category) {
        "housing" -> c(0xFF0A7AFF, 0xFF0A84FF) to Icons.Default.Home
        "groceries" -> c(0xFF28B445, 0xFF32D74B) to Icons.Default.ShoppingCart
        "drugstore" -> c(0xFFF58BBF, 0xFFFF9ECF) to Icons.Default.Sanitizer
        "transport" -> c(0xFF7585F2, 0xFFA3B1FF) to Icons.Default.Tram
        "uni" -> c(0xFFA0723A, 0xFFBD8E57) to Icons.Default.School
        "insurance" -> c(0xFF12A5B8, 0xFF2CC9D9) to Icons.Default.Shield
        "health" -> c(0xFFE5352C, 0xFFFF4B42) to Icons.Default.Favorite
        "phone" -> c(0xFF3CCDB4, 0xFF9CF5E0) to Icons.Default.PhoneAndroid
        "dining" -> c(0xFFF58A00, 0xFFFF9F0A) to Icons.Default.Restaurant
        "fun" -> c(0xFFEBB800, 0xFFFFDE3B) to Icons.Default.MusicNote
        "shopping" -> c(0xFFD81E80, 0xFFF0379B) to Icons.Default.ShoppingBag
        "subs" -> c(0xFF9A3FEB, 0xFFA34DFF) to Icons.Default.Repeat
        "savings" -> accent to Icons.Default.Eco
        "pending" -> c(0xFFABABB2, 0xFFC9C9CE) to Icons.Default.Schedule
        "cashout" -> Color.Gray to Icons.Default.Payments
        "friends" -> accent to Icons.Default.Group
        "income" -> accent to Icons.Default.SouthWest
        else -> Color.Gray to Icons.Default.GridView
    }
}

val BrandDark = Color(0xFF15803D)
val Brand = Color(0xFF22C55E)
val BrandLight = Color(0xFF4ADE80)

val LocalPalette = staticCompositionLocalOf { Palette(true) }
val LocalModel = staticCompositionLocalOf<AppModel> { error("no model") }
val pal: Palette @Composable get() = LocalPalette.current
val CardShape = RoundedCornerShape(24.dp)
val Ease = CubicBezierEasing(0.22f, 0.75f, 0.25f, 1f)

/**
 * Inter for text (the closest open font to Apple's SF Pro) and Nunito for amounts (like SF Rounded). The phone fetches
 * them through Google Play services; phones without it use their own font.
 */
object Fonts {
    var text: FontFamily = FontFamily.Default
        private set
    var money: FontFamily = FontFamily.Default
        private set
    private var ready = false

    fun init(c: Context) {
        if (ready) return
        ready = true
        val gms = "com.google.android.gms"
        // Play services has rotated its signing key, and the font check may look at any of its certificates: offer each one.
        val certs = runCatching {
            val pm = c.packageManager
            @Suppress("DEPRECATION")
            val legacy = pm.getPackageInfo(gms, PackageManager.GET_SIGNATURES).signatures.orEmpty().toList()
            val now = if (Build.VERSION.SDK_INT >= 28) pm.getPackageInfo(gms, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.let {
                it.apkContentsSigners.orEmpty().toList() + it.signingCertificateHistory.orEmpty().toList()
            }.orEmpty() else emptyList()
            (legacy + now).map { it.toByteArray() }.distinctBy { it.contentHashCode() }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return
        val provider = GoogleFont.Provider("com.google.android.gms.fonts", gms, certs.map { listOf(it) })
        fun family(name: String, vararg w: FontWeight) = FontFamily(w.map { Font(GoogleFont(name), provider, it) })
        text = family("Inter", FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
        money = family("Nunito", FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold)
    }
}

@Composable
fun SproutTheme(appearance: String, content: @Composable () -> Unit) {
    val dark = when (appearance) { "light" -> false; "system" -> isSystemInDarkTheme(); else -> true }
    val ctx = LocalContext.current
    remember { Fonts.init(ctx); true }
    val p = remember(dark) { Palette(dark) }
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = if (dark) Color.Black else Color.White, background = p.bg, onBackground = p.text, surface = p.bg, onSurface = p.text,
        surfaceVariant = p.raised, onSurfaceVariant = p.second, surfaceContainer = p.card, surfaceContainerHigh = p.card, surfaceContainerHighest = p.raised,
        surfaceContainerLow = p.card, secondaryContainer = p.accent.copy(alpha = 0.2f), onSecondaryContainer = p.accent, error = p.red, outline = p.second)
    CompositionLocalProvider(LocalPalette provides p) {
        val base = Typography()
        val f = Fonts.text
        val type = Typography(
            base.displayLarge.copy(fontFamily = f), base.displayMedium.copy(fontFamily = f), base.displaySmall.copy(fontFamily = f),
            base.headlineLarge.copy(fontFamily = f), base.headlineMedium.copy(fontFamily = f), base.headlineSmall.copy(fontFamily = f),
            base.titleLarge.copy(fontFamily = f), base.titleMedium.copy(fontFamily = f), base.titleSmall.copy(fontFamily = f),
            base.bodyLarge.copy(fontFamily = f, letterSpacing = 0.sp), base.bodyMedium.copy(fontFamily = f, letterSpacing = 0.sp), base.bodySmall.copy(fontFamily = f),
            base.labelLarge.copy(fontFamily = f), base.labelMedium.copy(fontFamily = f), base.labelSmall.copy(fontFamily = f),
        )
        MaterialTheme(colorScheme = scheme, typography = type) { CompositionLocalProvider(LocalContentColor provides p.text, content = content) }
    }
}

object Money {
    fun format(v: Double, whole: Boolean = false): String {
        val x = if (whole) round0(v) else round0(v * 100) / 100
        return (if (x < 0) "-" else "") + "€" + String.format(Locale.US, if (whole) "%,.0f" else "%,.2f", abs(x))
    }
}

object Dates {
    private fun f(p: String) = DateTimeFormatter.ofPattern(p, Locale.UK)
    private val short = f("d MMM"); private val long = f("EEEE d MMMM"); private val month = f("MMMM yyyy")
    private val abbr = DateTimeFormatter.ofPattern("MMM", Locale.US)    // "Sep", like the iPhone, not "Sept"
    fun short(s: String) = Day.date(s)?.format(short) ?: s
    fun long(s: String) = Day.date(s)?.let { it.format(long) + if (it.year == LocalDate.now().year) "" else " ${it.year}" } ?: s
    fun month(m: String): String = runCatching { YearMonth.parse(m).format(month) }.getOrDefault(m)
    fun abbr(m: String): String = runCatching { YearMonth.parse(m).format(abbr) }.getOrDefault(m)
}

/** Loads something from the engine, and again whenever the data or a key changes. */
@Composable
fun <T> rememberData(vararg keys: Any?, load: suspend Engine.() -> T): T? {
    val m = LocalModel.current
    return produceState<T?>(null, m.version, *keys) { value = m.engine(load) }.value
}

// ---- Text ----

@Composable
fun T(text: String, modifier: Modifier = Modifier, size: TextUnit = 15.sp, weight: FontWeight = FontWeight.Normal, color: Color = LocalContentColor.current,
      lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(text, modifier, color = color, fontSize = size, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = size * 1.3f,
        letterSpacing = if (size.value >= 20) (-0.02f * size.value).sp else (-0.01f * size.value).sp)

/** Big amounts and figures, in the rounded font. */
@Composable
fun Num(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, weight: FontWeight = FontWeight.ExtraBold) =
    Text(text, modifier, color = color, fontSize = size, fontWeight = weight, fontFamily = Fonts.money, maxLines = 1, softWrap = false,
        letterSpacing = (-0.01f * size.value).sp, style = TextStyle(fontFeatureSettings = "tnum"))

@Composable fun Small(text: String, modifier: Modifier = Modifier, color: Color = pal.second, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    T(text, modifier, 12.5.sp, color = color, lines = lines, align = align)

/** An amount that counts up when it appears, and on when it changes. */
@Composable
fun RollingMoney(value: Double, size: TextUnit, whole: Boolean = false, color: Color = LocalContentColor.current) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(value) { shown.animateTo(value.toFloat(), tween(800, easing = Ease)) }
    val text = if (shown.isRunning) Money.format(shown.value.toDouble(), whole) else Money.format(if (shown.value == value.toFloat()) value else 0.0, whole)
    val label = Money.format(value, whole)
    Num(text, size, Modifier.semantics { contentDescription = label }, color)
}

// ---- Building blocks ----

@Composable
fun SCard(title: String? = null, trailing: String? = null, modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(CardShape).background(pal.card).padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
            T(title, Modifier.weight(1f).semantics { heading() }, 17.sp, FontWeight.SemiBold)
            if (trailing != null) Small(trailing)
        }
        content()
    }
}

/** Anything tappable presses down a little. */
@Composable
fun Modifier.press(label: String? = null, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.97f else 1f, label = "press")
    return this.scale(s).clickable(source, ripple(), enabled, label, Role.Button, onClick)
}

@Composable
fun Meter(fraction: Double, tint: Color = pal.accent, height: Dp = 6.dp) {
    val f = remember { Animatable(0f) }
    LaunchedEffect(fraction) { f.animateTo(fraction.coerceIn(0.0, 1.0).toFloat(), tween(800, delayMillis = if (f.value == 0f) 100 else 0, easing = Ease)) }
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(pal.faint)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f.value).clip(CircleShape).background(tint))
    }
}

@Composable
fun TintIcon(icon: ImageVector, color: Color, size: Dp = 34.dp, round: Boolean = true) =
    Box(Modifier.size(size).clip(if (round) CircleShape else RoundedCornerShape(size * 0.3f)).background(color.copy(alpha = 0.16f)), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.54f), tint = color)
    }

@Composable fun CategoryIcon(category: String, size: Dp = 34.dp) = pal.style(category).let { (c, i) ->
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(c.copy(alpha = 0.16f)), Alignment.Center) {
        Icon(i, null, Modifier.size(size * 0.5f).bounceOnAppear(250).pulse(category == "pending"), tint = c)
    }
}

private val logos = LOGO_RULES.map { (p, res) -> Regex(p, RegexOption.IGNORE_CASE) to res }
private fun logo(store: String, raw: String): Int? = listOf(store, raw).filter { it.isNotEmpty() }
    .firstNotNullOfOrNull { text -> logos.firstOrNull { it.first.containsMatchIn(text) }?.second }

/** A store's logo, or its category's icon. */
@Composable
fun StoreMark(store: String, category: String, size: Dp = 36.dp, raw: String = "") {
    val res = remember(store, raw) { logo(store, raw) }
    if (res == null) CategoryIcon(category, size)
    else Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Color.White).padding(size * 0.12f)) {
        Image(painterResource(res), null, Modifier.fillMaxSize())
    }
}

@Composable
fun Pill(text: String, strong: Boolean = false) =
    Text(text, Modifier.clip(CircleShape).background(if (strong) pal.text else pal.faint).padding(horizontal = 8.dp, vertical = 3.dp),
        color = if (strong) pal.bg else pal.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)

@Composable
fun InkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(14.dp),
        ButtonDefaults.buttonColors(pal.text, pal.bg, pal.text.copy(alpha = 0.25f), pal.bg)) { T(text, size = 16.sp, weight = FontWeight.SemiBold) }

@Composable fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = pal.second)

@Composable fun Line(start: Dp = 0.dp) = HorizontalDivider(Modifier.padding(start = start), color = pal.faint)

/** A row with an icon, two lines of text and something on the right. */
@Composable
fun RowItem(title: String, sub: String? = null, modifier: Modifier = Modifier, icon: @Composable () -> Unit = {}, end: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        icon()
        Column(Modifier.weight(1f)) {
            T(title, weight = FontWeight.Medium, lines = 1)
            if (sub != null) Small(sub, lines = 2)
        }
        end()
    }

@Composable
fun Segmented(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    TickOnChange(selected)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(CircleShape).background(pal.raised).padding(3.dp)) {
        val each = maxWidth / options.size
        val at by animateDpAsState(each * options.indexOfFirst { it.first == selected }.coerceAtLeast(0), iosSpring(0.35f, 0.8f), label = "seg")
        Box(Modifier.offset(x = at).width(each).height(40.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(if (pal.dark) Color(0xFF636366) else Color.White))
        Row(Modifier.fillMaxWidth()) {
            options.forEach { (id, label) ->
                val on = id == selected
                Box(Modifier.weight(1f).height(40.dp).clip(CircleShape).clickable(role = Role.RadioButton) { onPick(id) }
                    .semantics { this.contentDescription = label + if (on) ", selected" else "" }, Alignment.Center) {
                    T(label, size = 14.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, lines = 1)
                }
            }
        }
    }
}

// ---- Forms ----

/** A titled group of rows, like a settings section. */
@Composable
fun Group(title: String? = null, footer: String? = null, error: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) T(title, Modifier.padding(start = 20.dp, bottom = 8.dp, top = 4.dp).semantics { heading() }, 17.sp, FontWeight.SemiBold, pal.second)
        val rows = remember { RowCounter() }
        CompositionLocalProvider(LocalRows provides rows) {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(pal.card).padding(vertical = 4.dp), content = content)
        }
        (error ?: footer)?.let { Small(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp), if (error != null) pal.red else pal.second) }
    }
}

/** Rows in a group are separated by thin lines that start where the text does, as in iOS lists. */
class RowCounter { var n = 0 }
val LocalRows = compositionLocalOf<RowCounter?> { null }

@Composable
fun Modifier.rowSeparator(inset: Dp = 16.dp): Modifier {
    val rows = LocalRows.current ?: return this
    val first = remember { rows.n++ == 0 }
    if (first) return this
    val line = pal.text.copy(alpha = if (pal.dark) 0.14f else 0.12f)
    return this.drawBehind { drawLine(line, Offset(inset.toPx(), 0f), Offset(size.width - 16.dp.toPx(), 0f), 0.7.dp.toPx()) }
}

@Composable
fun FormRow(label: String, value: String? = null, icon: ImageVector? = null, color: Color = LocalContentColor.current, chevron: Boolean = false,
            enabled: Boolean = true, onClick: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().rowSeparator(if (icon != null) 49.dp else 16.dp).let { if (onClick != null) it.clickable(enabled, role = Role.Button, onClick = onClick) else it }
        .heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val c = if (enabled) color else pal.second
        if (icon != null) Icon(icon, null, Modifier.size(21.dp), tint = if (color == LocalContentColor.current) pal.accent else c)
        T(label, Modifier.weight(1f), 16.sp, color = c)
        if (value != null) T(value, size = 15.sp, color = pal.second, lines = 2, align = TextAlign.End, modifier = Modifier.widthIn(max = 200.dp))
        end()
        if (chevron) Chevron()
    }

@Composable
fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) =
    FormRow(label, onClick = { onChange(!on) }) { IosSwitch(on) }

/** A switch drawn like the iPhone's: a green track and a round white knob. */
@Composable
fun IosSwitch(on: Boolean) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(0.75f, 600f), label = "switch")
    val track = androidx.compose.ui.graphics.lerp(if (pal.dark) Color(0xFF39393D) else Color(0xFFE9E9EA), pal.accent, x)
    Box(Modifier.size(51.dp, 31.dp).clip(CircleShape).background(track).padding(2.dp)) {
        Box(Modifier.offset(x = (20 * x).dp).size(27.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, number: Boolean = false, end: Boolean = false, size: TextUnit = 16.sp, enabled: Boolean = true) =
    BasicTextField(value, onChange, modifier.semantics { contentDescription = hint }, enabled = enabled, singleLine = true, cursorBrush = SolidColor(pal.accent),
        textStyle = TextStyle(pal.text, size, textAlign = if (end) TextAlign.End else TextAlign.Start),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
        decorationBox = { inner ->
            Box(contentAlignment = if (end) Alignment.CenterEnd else Alignment.CenterStart) {
                if (value.isEmpty()) T(hint, size = size, color = pal.second, lines = 1)
                inner()
            }
        })

@Composable
fun TextRow(value: String, onChange: (String) -> Unit, hint: String) =
    Box(Modifier.fillMaxWidth().rowSeparator().heightIn(min = 50.dp).padding(horizontal = 16.dp), Alignment.CenterStart) { Field(value, onChange, hint, Modifier.fillMaxWidth().padding(vertical = 14.dp)) }

@Composable
fun AmountRow(label: String, value: String, onChange: (String) -> Unit) =
    FormRow(label) { T("€", size = 16.sp, color = pal.second); Field(value, onChange, "0.00", Modifier.width(90.dp).padding(vertical = 8.dp), number = true, end = true) }

/** A row that opens a menu of choices. */
@Composable
fun PickRow(label: String, options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FormRow(label, onClick = { open = true }) {
            T(options.firstOrNull { it.first == selected }?.second ?: "Choose", size = 16.sp, color = pal.accent, lines = 1, modifier = Modifier.widthIn(max = 210.dp))
            Icon(Icons.Default.UnfoldMore, null, Modifier.size(18.dp), tint = pal.accent)
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(22.dp), containerColor = if (pal.dark) Color(0xFF2A2A2D) else Color(0xFFF7F7F9),
            shadowElevation = 18.dp, border = glassEdge()) {
            options.forEach { (id, name) ->
                DropdownMenuItem({ T(name, size = 16.sp) }, { open = false; onPick(id) },
                    leadingIcon = { Box(Modifier.size(18.dp)) { if (id == selected) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = pal.text) } })
            }
        }
    }
}

@Composable
fun StepRow(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) = FormRow(label) {
    val view = androidx.compose.ui.platform.LocalView.current
    Row(Modifier.height(36.dp).clip(CircleShape).background(pal.raised), verticalAlignment = Alignment.CenterVertically) {
        listOf(Triple(Icons.Default.Remove, "Fewer", value > range.first), Triple(Icons.Default.Add, "More", value < range.last)).forEachIndexed { i, (icon, name, ok) ->
            if (i == 1) Box(Modifier.width(1.dp).height(18.dp).background(pal.text.copy(alpha = 0.2f)))
            Box(Modifier.width(50.dp).fillMaxHeight().clickable(ok, role = Role.Button, onClickLabel = name) { Haptic.light(view); onChange(value + if (i == 0) -1 else 1) }, Alignment.Center) {
                Icon(icon, name, Modifier.size(20.dp), tint = if (ok) pal.text else pal.second.copy(alpha = 0.5f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRow(date: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FormRow("Date", Dates.long(date), onClick = { open = true })
    if (open) {
        val ms = 86_400_000L
        val today = LocalDate.now().toEpochDay() * ms
        val st = rememberDatePickerState((Day.date(date) ?: LocalDate.now()).toEpochDay() * ms, selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
        })
        DatePickerDialog({ open = false }, { TextButton({ st.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / ms).toString()) }; open = false }) { Text("Done") } }) { DatePicker(st) }
    }
}

@Composable
fun Confirm(title: String, text: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) =
    AlertDialog(onClose, { TextButton({ onClose(); onYes() }) { Text(yes, color = pal.red, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClose) { Text("Cancel", color = pal.accent) } }, shape = RoundedCornerShape(32.dp),
        containerColor = if (pal.dark) Color(0xFF2A2A2D) else Color(0xFFF7F7F9), title = { Text(title, fontWeight = FontWeight.SemiBold) }, text = { Text(text) })

val spendingChoices get() = Categorize.choices.filter { Categorize.isSpending(it.id) }.map { it.id to it.label }
val allChoices get() = Categorize.choices.map { it.id to it.label }

// ---- Pages ----

/** The frosted look of the iPhone's toolbar buttons and tab bar. */
@Composable fun glass() = if (pal.dark) Color(0xFF2C2C2E).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f)
/** Liquid Glass catches the light along its top edge and fades towards the bottom. */
@Composable fun glassEdge() = BorderStroke(0.9.dp, Brush.verticalGradient(
    if (pal.dark) listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.12f))
    else listOf(Color.White, Color.Black.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.08f))))

/** A round toolbar button, like iOS 26's. */
@Composable
fun GlassIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(Modifier.size(46.dp).glassPress(source).clip(CircleShape).background(glass()).border(glassEdge(), CircleShape)
        .clickable(source, ripple(), role = Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = pal.text) }
}

/**
 * A scrolling page, laid out like the iPhone app: tabs open with a big title that shrinks into the bar as you scroll;
 * pages opened on top have a round back button and their title in the middle of the bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, refresh: Boolean = false, state: LazyListState = rememberLazyListState(), large: Boolean = onBack == null,
         action: (@Composable RowScope.() -> Unit)? = null, content: LazyListScope.() -> Unit) {
    val m = LocalModel.current
    val entry = LocalEntry.current
    val inSheet = entry != null && (entry.kind == Kind.Sheet || entry.host != null)
    val sheetRoot = entry?.kind == Kind.Sheet && entry.screen.let { true }
    // The tab bar floats over tabs and pages pushed from them, so they need room at the bottom.
    val underTabBar = entry == null || (entry.kind == Kind.Push && entry.host == null)
    val big = large && !inSheet
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 4 } }
    // The bar's small title appears once the big one has gone under the bar, never both at once.
    val titleGone = with(LocalDensity.current) { 40.dp.toPx() }
    val smallTitle by remember { derivedStateOf { !big || state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > titleGone } }
    val bar = if (inSheet) 64.dp else 60.dp
    val top = if (inSheet) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pageHz = remember { HazeState() }
    val pull = rememberPullToRefreshState()
    val started = remember { android.os.SystemClock.uptimeMillis() }
    Box(Modifier.fillMaxSize().background(pal.bg).then(if (inSheet) Modifier else Modifier.imePadding())) {
        val list = @Composable {
            CompositionLocalProvider(LocalPageStart provides started) {
                LazyColumn(Modifier.fillMaxSize().hazeSource(pageHz).graphicsLayer { translationY = if (refresh) pull.distanceFraction.coerceIn(0f, 1.5f) * 64.dp.toPx() else 0f },
                    state, PaddingValues(16.dp, top + bar + 4.dp, 16.dp, if (underTabBar) 128.dp else 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (big) item(key = "title") {
                        // Fades as it slides under the bar, as on iPhone.
                        T(title, Modifier.padding(start = 4.dp, bottom = 2.dp).semantics { heading() }.graphicsLayer {
                            alpha = if (state.firstVisibleItemIndex > 0) 0f else (1f - state.firstVisibleItemScrollOffset / titleGone).coerceIn(0f, 1f)
                        }, 34.sp, FontWeight.Bold, lines = 1)
                    }
                    MotionScope(this).content()
                    if (!underTabBar) item { Spacer(Modifier.navigationBarsPadding().imePadding()) }
                }
            }
        }
        // Pull to refresh the iPhone way: the page moves down and the spinner's spokes appear one by one.
        if (refresh) PullToRefreshBox(m.syncing, { m.pullToRefresh() }, Modifier.fillMaxSize(), pull, indicator = {
            val f = pull.distanceFraction
            if (f > 0f || m.syncing) Box(Modifier.align(Alignment.TopCenter).padding(top = top + bar + 8.dp).alpha(if (m.syncing) 1f else f.coerceIn(0f, 1f))) {
                IosSpinner(progress = if (m.syncing) 1f else f, spinning = m.syncing || f >= 1f)
            }
        }) { list() } else list()
        // The bar: clear at the top, then what scrolls under it softly blurs (iOS 26's scroll edge effect).
        val fade by animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
        if (fade > 0f) Box(Modifier.fillMaxWidth().height(top + bar + 24.dp).alpha(fade).edgeBlur(pageHz))
        Box(Modifier.fillMaxWidth().height(top + bar).padding(top = top)) {
            val titleAlpha by animateFloatAsState(if (smallTitle) 1f else 0f, label = "title")
            T(title, Modifier.align(Alignment.Center).padding(horizontal = 104.dp).alpha(titleAlpha), 17.sp, FontWeight.SemiBold, lines = 1)
            if (onBack != null) Box(Modifier.align(Alignment.CenterStart).padding(start = 12.dp)) {
                if (sheetRoot) GlassText("Cancel", onBack) else GlassIcon(Icons.AutoMirrored.Filled.ArrowBackIos, "Back", onBack)
            }
            if (action != null) {
                val source = remember { MutableInteractionSource() }
                Row(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).heightIn(min = 46.dp).glassPress(source).clip(CircleShape).background(glass()).border(glassEdge(), CircleShape)
                    .padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, content = action)
            }
        }
    }
}

/** A text button in its own glass capsule, like the iPhone's Cancel. */
@Composable
fun GlassText(text: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(Modifier.heightIn(min = 46.dp).glassPress(source).clip(CircleShape).background(glass()).border(glassEdge(), CircleShape)
        .clickable(source, ripple(), role = Role.Button, onClick = onClick).padding(horizontal = 18.dp), Alignment.Center) {
        T(text, size = 17.sp, weight = FontWeight.Medium, color = pal.accent)
    }
}

/** A text button in the bar ("Save", "Add"), in the glass capsule. */
@Composable fun SaveAction(text: String, enabled: Boolean, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = 44.dp).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), Alignment.Center) {
        T(text, size = 17.sp, weight = FontWeight.SemiBold, color = if (enabled) pal.accent else pal.second)
    }

/** An icon button in the bar's glass capsule. */
@Composable fun BarIcon(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = pal.text)
    }

fun fadeDown(c: Color) = Brush.verticalGradient(listOf(c.copy(alpha = 0.28f), c.copy(alpha = 0f)))
