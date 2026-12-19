package local.sprout.budget

import android.Manifest
import android.content.Intent
import android.graphics.Color as AColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.delay
import local.sprout.budget.data.Day
import local.sprout.budget.ui.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring

/** Four rounded squares, filled: the iPhone's Overview tab icon. */
val GridIcon = androidx.compose.ui.graphics.vector.ImageVector.Builder("grid", 24.dp, 24.dp, 24f, 24f).apply {
    listOf(3f to 3f, 13f to 3f, 3f to 13f, 13f to 13f).forEach { (x, y) ->
        addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(
            "M${x + 2},$y h4 a2,2 0 0 1 2,2 v4 a2,2 0 0 1 -2,2 h-4 a2,2 0 0 1 -2,-2 v-4 a2,2 0 0 1 2,-2 z").toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.Black))
    }
}.build()

class MainActivity : FragmentActivity() {
    companion object {
        const val RECAP = "local.sprout.RECAP"
        const val LOG_CASH = "local.sprout.LOG_CASH"
    }

    private val model: AppModel by viewModels()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var prompting = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Hide your numbers in the app switcher.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false) else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (state == null) handle(intent)
        scheduleBackgroundWork(this)
        setContent {
            val dark = when (model.appearance) { "light" -> false; "system" -> isSystemInDarkTheme(); else -> true }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            CompositionLocalProvider(LocalModel provides model) { SproutTheme(model.appearance) { Root() } }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        if (!model.isSetUp) return
        when (i?.action) {
            LOG_CASH -> model.open(Screen.QuickCash)
            RECAP -> model.open(Screen.Recap(Day.lastMonth()))
        }
    }

    override fun onStart() {
        super.onStart()
        model.skipNextLock = false
        model.cameBack()
        model.opened()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !model.skipNextLock && !prompting) model.wentAway()
        // Locks whenever you leave, except for a file picker or the PIN screen Sprout opened itself.
        if (!isChangingConfigurations && !model.skipNextLock && !prompting && Prefs.on(this, Prefs.LOCK)) model.locked = true
    }

    fun unlock() {
        if (prompting) return
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        val can = BiometricManager.from(this).canAuthenticate(allowed)
        // A phone without any screen lock has nothing to check against.
        if (can == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED || can == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) {
            val km = getSystemService(android.app.KeyguardManager::class.java)
            if (!km.isDeviceSecure) { model.locked = false; return }
        }
        prompting = true
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { prompting = false; model.locked = false }
            override fun onAuthenticationError(code: Int, text: CharSequence) { prompting = false }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Sprout").setAllowedAuthenticators(allowed).build())
    }

    @Composable
    private fun Root() {
        val m = model
        var splash by remember { mutableStateOf(true) }
        var splashGone by remember { mutableStateOf(false) }
        val hz = remember { HazeState() }
        // As the launch animation lifts away, the app settles in from slightly smaller, like the iPhone's.
        val settle by animateFloatAsState(if (splash) 0f else 1f, spring(0.9f, 160f), label = "settle")
        Box(Modifier.fillMaxSize().background(pal.bg)) {
            Box(Modifier.fillMaxSize().graphicsLayer { val s = 0.96f + 0.04f * settle; scaleX = s; scaleY = s; alpha = settle }) {
                Navigator(hz, showTabBar = m.isSetUp, base = {
                    if (!m.isSetUp) WelcomeScreen() else {
                        LaunchedEffect(m.locked) {
                            if (!m.locked && Build.VERSION.SDK_INT >= 33 && !Notify.allowed(this@MainActivity)) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        key(m.freshStart) {
                            when (m.tab) { 0 -> OverviewTab(); 1 -> TransactionsTab(); 2 -> InsightsTab(); 3 -> BudgetTab(); else -> CashTab() }
                        }
                    }
                })
            }
            BackHandler(m.isSetUp && m.tab != 0 && m.stack.none { !it.closing && (it.kind != Kind.Push || it.tab == m.tab) }) { m.selectTab(0) }
            m.pendingRestore?.let { p ->
                AlertDialog({ m.pendingRestore = null }, { TextButton({ m.pendingRestore = null; m.restore(p.data) }) { Text(if (p.keep) "Replace with saved data" else "Replace with backup", color = pal.red) } },
                    dismissButton = { TextButton({ m.pendingRestore = null; if (p.keep) m.keepMine() }) { Text(if (p.keep) "Keep this phone's data" else "Cancel") } },
                    title = { Text(if (p.keep) "Replace what's on this phone with your saved data?" else "Replace everything on this phone with this backup?") }, text = { Text(p.text) })
            }
            Confetti(m.celebrations)
            if (m.isSetUp) Toast(hz, Modifier.align(Alignment.BottomCenter))
            if (!splashGone) Splash(onReveal = { splash = false }, onGone = { splashGone = true })
        }
        // Its own window, so it also covers menus and dialogs.
        if (m.isSetUp && m.locked && !splash) Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Column(Modifier.fillMaxSize().background(pal.bg), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                SproutLogo(72.dp)
                T("Sprout is locked", size = 20.sp, weight = FontWeight.SemiBold)
                InkButton("Unlock") { unlock() }
            }
            LaunchedEffect(Unit) { delay(150); unlock() }
        }
    }

    /** A short message in a glass capsule: rises from the bottom, grows into place, and leaves after 4 seconds. */
    @Composable
    private fun Toast(hz: HazeState, modifier: Modifier) {
        val m = model
        var shown by remember { mutableStateOf<String?>(null) }
        val v = remember { Animatable(0f) }
        LaunchedEffect(m.message) {
            val text = m.message
            if (text != null) {
                if (shown != null && shown != text) v.animateTo(0f, spring(1f, 600f))
                shown = text
                v.animateTo(1f, spring(0.86f, 260f))
                delay(4000)
                if (m.message == text) m.message = null
            } else if (shown != null) {
                v.animateTo(0f, spring(1f, 300f)); shown = null
            }
        }
        val text = shown ?: return
        Box(modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 96.dp).graphicsLayer {
            alpha = v.value.coerceIn(0f, 1f); val s = 0.85f + 0.15f * v.value; scaleX = s; scaleY = s; translationY = (1 - v.value) * 60.dp.toPx()
        }.clip(CircleShape).hazeEffect(hz, glassStyle()).border(glassEdge(), CircleShape).padding(20.dp, 13.dp)) {
            T(text, weight = FontWeight.Medium, size = 15.sp, align = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
