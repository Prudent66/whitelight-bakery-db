package com.whitelight.bakery.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.BuildConfig
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.ui.lamp.LAMP_START_STAGE
import com.whitelight.bakery.ui.lamp.LampDemoStep
import com.whitelight.bakery.ui.lamp.LampErrorText
import com.whitelight.bakery.ui.lamp.LampFieldLabel
import com.whitelight.bakery.ui.lamp.LampConicHalo
import com.whitelight.bakery.ui.lamp.LampFooterPill
import com.whitelight.bakery.ui.lamp.LampGlassCard
import com.whitelight.bakery.ui.lamp.LampLoginDemo
import com.whitelight.bakery.ui.lamp.LampNoticePill
import com.whitelight.bakery.ui.lamp.LampPasswordStrengthMeter
import com.whitelight.bakery.ui.lamp.LampPasswordToggle
import com.whitelight.bakery.ui.lamp.LampPrimaryButton
import com.whitelight.bakery.ui.lamp.LampRememberRow
import com.whitelight.bakery.ui.lamp.LampRoom
import com.whitelight.bakery.ui.lamp.LampRoomBackdrop
import com.whitelight.bakery.ui.lamp.LampScriptedDemo
import com.whitelight.bakery.ui.lamp.LampTabs
import com.whitelight.bakery.ui.lamp.LampTextField
import com.whitelight.bakery.ui.lamp.PullCordLamp
import com.whitelight.bakery.ui.lamp.RememberedSignIn
import com.whitelight.bakery.ui.lamp.WhitelightLampEmblem
import com.whitelight.bakery.ui.lamp.loginLampAccent
import com.whitelight.bakery.ui.lamp.loginLampBeamColor
import com.whitelight.bakery.ui.lamp.loginLampBeamDirection
import com.whitelight.bakery.ui.lamp.lampBreathe
import com.whitelight.bakery.ui.lamp.lampFloat
import com.whitelight.bakery.ui.lamp.nextLampStage
import com.whitelight.bakery.ui.lamp.rememberLampFloatPhase
import com.whitelight.bakery.ui.lamp.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Staff sign-in as a dark room lit by a pull-cord desk lamp.
 *
 * Pulling the cord cycles blue, white, amber, cyan, pink and green before
 * switching the lamp off; that one accent then drives the lamp glow, the cone,
 * the card accent, the tabs and the primary button. Login / Sign Up, forgot
 * password, password visibility and Remember me all keep using the existing
 * [BakeryAppState] Supabase auth calls unchanged.
 *
 * Blackout behaviour: until the cord is pulled the room stays dark and only
 * the starfield, the dim brass emblem, the pull-cord lamp and its hint remain.
 * All non-lamp chrome (sign-in card, tabs, tag line) is hidden. Pulling the
 * cord eases the reveal over one second while the emblem, lamp glow and the
 * enlarged WHITE LIGHT BAKERY emblem brighten together.
 */
@Composable
fun SignInScreen(
    state: BakeryAppState,
    onLampStageChanged: (Int) -> Unit = {},
    onSignedIn: () -> Unit = {},
    onSignInStarted: () -> Unit = {},
    onSignInFinished: () -> Unit = {},
    hideHeroEmblem: Boolean = false,
    onEmblemBoundsChanged: (Rect) -> Unit = {},
) {
    val context = LocalContext.current
    var registerMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember(context) { mutableStateOf(RememberedSignIn.email(context)) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(true) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var configNoticeDismissed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    // Lamp state: which shade is on, and the spring progress of the cord.
    var stage by remember { mutableStateOf(LAMP_START_STAGE) }
    val cordPull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val accent = loginLampAccent(stage)
    val lit = stage >= 0

    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val pageScrollState = rememberScrollState()
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    val reducedMotion = rememberReducedMotion()
    val floatPhase = rememberLampFloatPhase()
    var nameFocused by remember { mutableStateOf(false) }
    var emailFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }
    val submitInteraction = remember { MutableInteractionSource() }
    val submitPressed by submitInteraction.collectIsPressedAsState()
    val shake = remember { Animatable(0f) }
    val reveal = remember { Animatable(if (lit) 1f else 0f) }
    val busyOrError = busy || submitError != null

    // The compact layout scrolls beneath the keyboard. When "Signing in..."
    // clears focus and the IME collapses, the viewport grows again; pin both
    // the page and card scroll positions to the top after the next frame so
    // the lamp/emblem and the top of the form are never left clipped.
    LaunchedEffect(imeVisible, busy) {
        if (busy || !imeVisible) {
            withFrameNanos { }
            pageScrollState.scrollTo(0)
            scrollState.scrollTo(0)
        }
    }

    LaunchedEffect(lit, reducedMotion) {
        val target = if (lit) 1f else 0f
        if (reducedMotion) {
            reveal.snapTo(target)
        } else {
            reveal.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            )
        }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2600)
            toast = null
        }
    }

    LaunchedEffect(submitError, reducedMotion) {
        if (submitError != null && !reducedMotion) {
            shake.snapTo(0f)
            shake.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 340
                    -6f at 45
                    6f at 95
                    -4f at 145
                    4f at 195
                    -2f at 245
                    0f at 295
                },
            )
        } else {
            shake.snapTo(0f)
        }
    }

    fun pullCord() {
        val next = nextLampStage(stage)
        stage = next
        onLampStageChanged(next)
        scope.launch {
            // Quick tug down, then a springy return — the prototype's animation.
            cordPull.animateTo(1f, tween(durationMillis = 110, easing = FastOutSlowInEasing))
            cordPull.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.28f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    fun switchMode(toRegister: Boolean) {
        registerMode = toRegister
        submitError = null
        notice = null
        password = ""
        if (!toRegister) fullName = ""
    }

    fun attemptSignIn() {
        if (email.isBlank() || password.isBlank()) {
            submitError = "Enter your email and password to continue."
            return
        }
        if (!state.hasConfig) {
            submitError = "Sign-in is not configured. Contact your administrator."
            return
        }
        focusManager.clearFocus()
        busy = true
        submitError = null
        onSignInStarted()
        state.signIn(email.trim(), password) { error ->
            onSignInFinished()
            submitError = error
            busy = false
            if (error == null) {
                // "Remember me" only remembers the address on this device.
                if (rememberMe) RememberedSignIn.remember(context, email) else RememberedSignIn.forget(context)
                onSignedIn()
            }
        }
    }

    fun attemptRegister() {
        if (fullName.isBlank() || email.isBlank() || password.isBlank()) {
            submitError = "Enter your full name, email and password to create an account."
            return
        }
        if (password.length < 6) {
            submitError = "Choose a password with at least 6 characters."
            return
        }
        if (!state.hasConfig) {
            submitError = "Registration is not configured. Contact your administrator."
            return
        }
        focusManager.clearFocus()
        busy = true
        submitError = null
        notice = null
        state.registerStaff(fullName.trim(), email.trim(), password) { error ->
            submitError = error
            busy = false
            if (error == null) {
                notice = "Account created in pending approval. No email confirmation is needed; " +
                    "the owner approves it in Users."
                password = ""
            }
        }
    }

    // Scripted cursor / auto-typing demo: off in app builds, debug preview only.
    LampScriptedDemo(enabled = LampLoginDemo.isEnabled(BuildConfig.DEBUG)) { step ->
        when (step) {
            LampDemoStep.PullCord -> pullCord()
            is LampDemoStep.TypeEmail -> {
                switchMode(false)
                email = step.text
            }
            is LampDemoStep.TypePassword -> {
                password = step.text
            }
            LampDemoStep.ShowSignUp -> switchMode(true)
        }
    }

    val heroShift by animateFloatAsState(
        targetValue = if (lit) 0f else 1f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 700, easing = FastOutSlowInEasing)
        },
        label = "lamp-hero-shift",
    )

    val formContent: @Composable ColumnScope.() -> Unit = {
        Text(
            text = if (registerMode) "Sign Up" else "WHITE LIGHT BAKERY",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                letterSpacing = 0.sp,
            ),
            color = LampRoom.Foreground,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "STAFF ACCESS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                ),
                color = accent,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(6.dp)
                    .background(accent, CircleShape),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (registerMode) {
                "Create an account to get started"
            } else {
                "Log in to continue to your account"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = LampRoom.Foreground.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        LampTabs(
            registerMode = registerMode,
            accent = accent,
            onSelectLogin = { switchMode(false) },
            onSelectSignUp = { switchMode(true) },
        )
        Spacer(Modifier.height(12.dp))

        if (!state.hasConfig && !configNoticeDismissed) {
            Text(
                text = "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY when building the app.",
                style = MaterialTheme.typography.bodySmall,
                color = LampRoom.Foreground,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LampRoom.Field, RoundedCornerShape(10.dp))
                    .clickable { configNoticeDismissed = true }
                    .padding(12.dp),
            )
            Spacer(Modifier.height(12.dp))
        }

        // Sign Up reveals the Name field with a short vertical toggle.
        AnimatedVisibility(
            visible = registerMode,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                LampFieldLabel("Name")
                Spacer(Modifier.height(6.dp))
                LampTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    placeholder = "Your name",
                    accent = accent,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        LampFieldLabel("Email")
        Spacer(Modifier.height(6.dp))
        LampTextField(
            value = email,
            onValueChange = { email = it },
            placeholder = "Enter your email",
            accent = accent,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) },
            ),
        )
        Spacer(Modifier.height(12.dp))

        LampFieldLabel("Password")
        Spacer(Modifier.height(6.dp))
        LampTextField(
            value = password,
            onValueChange = { password = it },
            placeholder = if (registerMode) "Create password" else "Enter password",
            accent = accent,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    focusManager.clearFocus()
                    if (registerMode) attemptRegister() else attemptSignIn()
                },
            ),
            trailing = {
                LampPasswordToggle(
                    visible = passwordVisible,
                    accent = accent,
                    onToggle = { passwordVisible = !passwordVisible },
                )
            },
            trailingDivider = true,
        )
        Spacer(Modifier.height(12.dp))

        if (registerMode) {
            LampPasswordStrengthMeter(
                password = password,
                accent = accent,
            )
            Spacer(Modifier.height(12.dp))
        } else {
            LampRememberRow(
                checked = rememberMe,
                accent = accent,
                onCheckedChange = { rememberMe = it },
                trailing = {
                    Text(
                        text = "Forgot?",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = accent,
                        modifier = Modifier
                            .clickable {
                                val target = email.trim()
                                toast = if (target.isNotEmpty()) {
                                    "Password reset for $target is handled by the owner."
                                } else {
                                    "Enter your email, then ask the owner to reset your password."
                                }
                            }
                            .padding(horizontal = 2.dp, vertical = 6.dp),
                    )
                },
            )
            Spacer(Modifier.height(12.dp))
        }

        if (submitError != null) {
            LampErrorText(submitError)
            Spacer(Modifier.height(6.dp))
        }
        notice?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = LampRoom.Foreground,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LampRoom.Field, RoundedCornerShape(10.dp))
                    .padding(12.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = accent,
                trackColor = LampRoom.Line,
            )
            Spacer(Modifier.height(8.dp))
        }
        LampPrimaryButton(
            text = when {
                busy && registerMode -> "Creating account..."
                busy -> "Signing in..."
                registerMode -> "Create Account"
                else -> "Log In"
            },
            accent = accent,
            enabled = !busy && state.hasConfig,
            onClick = { if (registerMode) attemptRegister() else attemptSignIn() },
            interactionSource = submitInteraction,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (registerMode) {
                "New accounts are reviewed by the owner"
            } else {
                "Authorized staff only"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = LampRoom.Foreground.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth(),
        )
        LampNoticePill(
            text = toast,
            accent = accent,
            modifier = Modifier.padding(top = 2.dp),
        )
    }

    val card: @Composable (Modifier) -> Unit = { cardModifier ->
        LampGlassCard(
            accent = accent,
            lit = lit,
            modifier = cardModifier,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                content = formContent,
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LampRoom.Background)
            .imePadding(),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val appWidth = minOf(maxWidth, 430.dp)
            val offShift = (maxHeight * 0.26f).let {
                if (it.value.isFinite()) it.coerceIn(0.dp, 4096.dp) else 0.dp
            }
            val hintTop = (maxHeight * 0.28f).let {
                if (it.value.isFinite()) it.coerceIn(0.dp, 4096.dp) else 0.dp
            }
            Box(
                modifier = Modifier
                    .width(appWidth)
                    .fillMaxHeight(),
            ) {
                LampRoomBackdrop(
                    accent = accent,
                    lit = lit,
                    reveal = reveal.value,
                    modifier = Modifier.matchParentSize(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(pageScrollState)
                        .padding(horizontal = 14.dp)
                        .padding(top = 14.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // .top: lamp on the left, halo-ringed emblem on the right.
                    // Blackout translates the whole hero down by 26vh.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .graphicsLayer {
                                val shift = if (heroShift.isFinite()) heroShift.coerceIn(0f, 1f) else 0f
                                translationY = shift * offShift.toPx()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PullCordLamp(
                                accent = accent,
                                lit = lit,
                                pull = cordPull.value,
                                onPull = { pullCord() },
                                reveal = reveal.value,
                                direction = loginLampBeamDirection(stage),
                                beamColor = loginLampBeamColor(stage),
                                modifier = Modifier
                                    .width(132.dp)
                                    .height(160.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(154.dp)
                                    .lampFloat(floatPhase, 0.3f, 4.dp, paused = false),
                                contentAlignment = Alignment.Center,
                            ) {
                                LampConicHalo(
                                    accent = accent,
                                    lit = lit,
                                    reveal = reveal.value,
                                    modifier = Modifier.matchParentSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(140.dp)
                                        .onGloballyPositioned {
                                            onEmblemBoundsChanged(it.boundsInRoot())
                                        }
                                        .graphicsLayer {
                                            alpha = if (hideHeroEmblem) 0f else 1f
                                        },
                                ) {
                                    WhitelightLampEmblem(
                                        accent = accent,
                                        lit = lit,
                                        reveal = reveal.value,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }

                    if (lit) {
                        card(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .graphicsLayer {
                                    val shakeValue = shake.value.takeIf { it.isFinite() }
                                        ?.coerceIn(-24f, 24f) ?: 0f
                                    val revealValue = reveal.value.takeIf { it.isFinite() }
                                        ?.coerceIn(0f, 1f) ?: 0f
                                    translationX = shakeValue
                                    alpha = revealValue
                                    translationY = (1f - revealValue) * 28.dp.toPx()
                                    val cardScale = (0.97f + 0.03f * revealValue).coerceIn(0.9f, 1f)
                                    scaleX = cardScale
                                    scaleY = cardScale
                                },
                        )
                        Spacer(Modifier.height(16.dp))
                        LampFooterPill(accent = accent)
                    } else {
                        Spacer(Modifier.height(hintTop))
                        Text(
                            text = "Pull the cord to light up",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            color = LampRoom.Foreground.copy(alpha = 0.6f),
                            modifier = Modifier.lampBreathe(
                                phase = floatPhase,
                                offset = 1.5f,
                                paused = false,
                                amount = 0.03f,
                            ),
                        )
                    }
                }
            }
        }
    }
}
