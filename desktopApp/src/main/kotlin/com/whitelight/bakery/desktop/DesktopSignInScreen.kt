package com.whitelight.bakery.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.desktop.lamp.LAMP_START_STAGE
import com.whitelight.bakery.desktop.lamp.LampDemoStep
import com.whitelight.bakery.desktop.lamp.LampErrorText
import com.whitelight.bakery.desktop.lamp.LampFieldLabel
import com.whitelight.bakery.desktop.lamp.LampConicHalo
import com.whitelight.bakery.desktop.lamp.LampFooterPill
import com.whitelight.bakery.desktop.lamp.LampGlassCard
import com.whitelight.bakery.desktop.lamp.LampLoginDemo
import com.whitelight.bakery.desktop.lamp.LampNoticePill
import com.whitelight.bakery.desktop.lamp.LampPasswordStrengthMeter
import com.whitelight.bakery.desktop.lamp.LampPasswordToggle
import com.whitelight.bakery.desktop.lamp.LampPrimaryButton
import com.whitelight.bakery.desktop.lamp.LampRememberRow
import com.whitelight.bakery.desktop.lamp.LampRoom
import com.whitelight.bakery.desktop.lamp.LampRoomBackdrop
import com.whitelight.bakery.desktop.lamp.LampScriptedDemo
import com.whitelight.bakery.desktop.lamp.LampTabs
import com.whitelight.bakery.desktop.lamp.LampTextField
import com.whitelight.bakery.desktop.lamp.PullCordLamp
import com.whitelight.bakery.desktop.lamp.RememberedSignIn
import com.whitelight.bakery.desktop.lamp.WhitelightLampEmblem
import com.whitelight.bakery.desktop.lamp.loginLampAccent
import com.whitelight.bakery.desktop.lamp.loginLampBeamColor
import com.whitelight.bakery.desktop.lamp.loginLampBeamDirection
import com.whitelight.bakery.desktop.lamp.lampBreathe
import com.whitelight.bakery.desktop.lamp.lampFloat
import com.whitelight.bakery.desktop.lamp.nextLampStage
import com.whitelight.bakery.desktop.lamp.rememberLampFloatPhase
import com.whitelight.bakery.desktop.lamp.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Owner sign-in as a dark room lit by a pull-cord desk lamp.
 *
 * Pulling the cord cycles blue, white, amber, cyan, pink and green before
 * switching the lamp off; that one accent drives the lamp glow, the cone, the
 * card accent, the tabs and the primary button. Login / Sign Up, forgot
 * password, password visibility and Remember me keep using the existing
 * [DesktopAppState] Supabase auth calls unchanged.
 */
@Composable
fun DesktopSignInScreen(
    state: DesktopAppState,
    onLampStageChanged: (Int) -> Unit = {},
    onSignedIn: () -> Unit = {},
    onSignInStarted: () -> Unit = {},
    onSignInFinished: () -> Unit = {},
    hideHeroEmblem: Boolean = false,
    onEmblemBoundsChanged: (Rect) -> Unit = {},
) {
    var registerMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(RememberedSignIn.email()) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    var stage by remember { mutableStateOf(LAMP_START_STAGE) }
    val cordPull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val accent = loginLampAccent(stage)
    val lit = stage >= 0

    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val pageScrollState = rememberScrollState()

    val reducedMotion = rememberReducedMotion()
    val floatPhase = rememberLampFloatPhase()
    var nameFocused by remember { mutableStateOf(false) }
    var emailFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }
    val submitInteraction = remember { MutableInteractionSource() }
    val submitPressed by submitInteraction.collectIsPressedAsState()
    val shake = remember { Animatable(0f) }
    val reveal = remember { Animatable(if (lit) 1f else 0f) }
    val busyOrError = busy || error != null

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

    LaunchedEffect(error, reducedMotion) {
        if (error != null && !reducedMotion) {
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
        error = null
        notice = null
        password = ""
        passwordVisible = false
        if (!toRegister) fullName = ""
    }

    fun attemptSignIn() {
        if (email.isBlank() || password.isBlank()) {
            error = "Enter your email and password to continue."
            return
        }
        busy = true
        error = null
        notice = null
        onSignInStarted()
        state.signIn(email.trim(), password) { message ->
            onSignInFinished()
            busy = false
            error = message
            if (message == null) {
                // "Remember me" only remembers the address on this machine.
                if (rememberMe) RememberedSignIn.remember(email) else RememberedSignIn.forget()
                onSignedIn()
            }
        }
    }

    fun attemptRegister() {
        when {
            fullName.isBlank() || email.isBlank() || password.isBlank() -> {
                error = "Enter your full name, email and password to create an account."
                return
            }
            password.length < 6 -> {
                error = "Choose a password with at least 6 characters."
                return
            }
        }
        busy = true
        error = null
        notice = null
        state.registerStaff(fullName.trim(), email.trim(), password) { message ->
            busy = false
            error = message
            if (message == null) {
                notice = "Account created in pending approval. No email confirmation is needed; " +
                    "the owner approves it in Users."
                password = ""
                passwordVisible = false
            }
        }
    }

    // Scripted cursor / auto-typing demo: off unless a debug flag is set.
    LampScriptedDemo(
        enabled = LampLoginDemo.isEnabled(System.getProperty("whitelight.lampDemo") == "true"),
    ) { step ->
        when (step) {
            LampDemoStep.PullCord -> pullCord()
            is LampDemoStep.TypeEmail -> {
                switchMode(false)
                email = step.text
            }
            is LampDemoStep.TypePassword -> {
                val demoPassword = step.text
                password = demoPassword
            }
            LampDemoStep.ShowSignUp -> switchMode(true)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(LampRoom.Background),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Keep the full login (hero, card and footer pill) above the fold on
        // standard 720p/768p Windows desktops while retaining roomy spacing on
        // taller windows.
        val shortViewport = maxHeight < 840.dp
        val pageTopPadding = if (shortViewport) 6.dp else 14.dp
        val pageBottomPadding = if (shortViewport) 10.dp else 20.dp
        // Lamp-off welcome: scale the lamp illustration and the bakery emblem
        // up (~1.6x) so the dark starfield screen feels properly balanced on a
        // desktop display. The lit login keeps the compact hero so the form
        // stays above the fold, and the transition animates between the two.
        val lampOffScale = if (maxWidth < 520.dp) 1.25f else 1.6f
        val heroScale = if (lit) 1f else lampOffScale
        val heroTransition = tween<Dp>(durationMillis = if (reducedMotion) 0 else 320)
        val heroHeight by animateDpAsState(
            targetValue = (if (shortViewport) 120.dp else 170.dp) * heroScale,
            animationSpec = heroTransition,
            label = "login-hero-height",
        )
        val heroLampWidth by animateDpAsState(
            targetValue = (if (shortViewport) 100.dp else 132.dp) * heroScale,
            animationSpec = heroTransition,
            label = "login-hero-lamp-width",
        )
        val heroLampHeight by animateDpAsState(
            targetValue = (if (shortViewport) 118.dp else 160.dp) * heroScale,
            animationSpec = heroTransition,
            label = "login-hero-lamp-height",
        )
        val heroHaloSize by animateDpAsState(
            targetValue = (if (shortViewport) 120.dp else 154.dp) * heroScale,
            animationSpec = heroTransition,
            label = "login-hero-halo-size",
        )
        val heroEmblemSize by animateDpAsState(
            targetValue = (if (shortViewport) 108.dp else 140.dp) * heroScale,
            animationSpec = heroTransition,
            label = "login-hero-emblem-size",
        )
        // The lamp-off hero needs a wider column so the enlarged lamp and logo
        // sit side by side without squeezing; the lit card keeps its 430dp cap.
        val appWidth by animateDpAsState(
            targetValue = minOf(maxWidth, if (lit) 430.dp else 580.dp),
            animationSpec = heroTransition,
            label = "login-column-width",
        )
        val cardTopPadding = if (shortViewport) 4.dp else 8.dp
        val footerSpacing = if (shortViewport) 8.dp else 16.dp
        val formSpacing = if (shortViewport) 8.dp else 12.dp
        val fieldLabelSpacing = if (shortViewport) 5.dp else 6.dp
        val cardVerticalPadding = if (shortViewport) 12.dp else 20.dp
        val hintSpacing = if (shortViewport) 14.dp else 20.dp

        // Measured heights of the lit card/footer block and the blackout hint
        // let the whole login stack (lamp, emblem, auth card, footer pill) stay
        // vertically centered on every standard desktop window size. The top
        // offset animates when the stack height changes, so lighting the lamp
        // glides into place instead of jumping.
        var litBlockHeightPx by remember { mutableStateOf(0) }
        var hintBlockHeightPx by remember { mutableStateOf(0) }
        val density = LocalDensity.current
        val litBlockHeight = with(density) { litBlockHeightPx.toDp() }
        val hintBlockHeight = with(density) { hintBlockHeightPx.toDp() }
        val stackHeight = heroHeight + if (lit) litBlockHeight else hintBlockHeight
        val stackMeasured = if (lit) litBlockHeightPx > 0 else hintBlockHeightPx > 0
        val centeredTop = ((maxHeight - pageTopPadding - pageBottomPadding - stackHeight) / 2)
            .let { if (it.value.isFinite()) it.coerceAtLeast(0.dp) else 0.dp }
        val animatedTop by animateDpAsState(
            targetValue = centeredTop,
            animationSpec = if (reducedMotion || !stackMeasured) {
                tween(durationMillis = 0)
            } else {
                tween(durationMillis = 600, easing = FastOutSlowInEasing)
            },
            label = "login-vertical-center",
        )

        // The room spans the whole window so the starfield and lamp wash never
        // end in a rectangular strip behind the narrower login card.
        LampRoomBackdrop(
            accent = accent,
            lit = lit,
            reveal = reveal.value,
            modifier = Modifier.matchParentSize(),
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
        Spacer(Modifier.height(formSpacing))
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
        Spacer(Modifier.height(formSpacing))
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
        Spacer(Modifier.height(formSpacing))
        LampTabs(
            registerMode = registerMode,
            accent = accent,
            onSelectLogin = { switchMode(false) },
            onSelectSignUp = { switchMode(true) },
        )
        Spacer(Modifier.height(formSpacing))

        if (!state.hasConfig) {
            Text(
                text = "Supabase configuration was not found. Set SUPABASE_URL and SUPABASE_ANON_KEY " +
                    "and restart the app.",
                style = MaterialTheme.typography.bodySmall,
                color = LampRoom.Foreground,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LampRoom.Field, RoundedCornerShape(10.dp))
                    .padding(12.dp),
            )
            Spacer(Modifier.height(formSpacing))
        }

        // Sign Up reveals the Name field with a short vertical toggle.
        AnimatedVisibility(
            visible = registerMode,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                LampFieldLabel("Name")
                Spacer(Modifier.height(fieldLabelSpacing))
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
                Spacer(Modifier.height(formSpacing))
            }
        }

        LampFieldLabel("Email")
        Spacer(Modifier.height(fieldLabelSpacing))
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
        Spacer(Modifier.height(formSpacing))

        LampFieldLabel("Password")
        Spacer(Modifier.height(fieldLabelSpacing))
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
        Spacer(Modifier.height(formSpacing))

        if (registerMode) {
            LampPasswordStrengthMeter(
                password = password,
                accent = accent,
            )
            Spacer(Modifier.height(formSpacing))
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
            Spacer(Modifier.height(formSpacing))
        }

        if (error != null) {
            LampErrorText(error)
            Spacer(Modifier.height(fieldLabelSpacing))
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
            Spacer(Modifier.height(formSpacing))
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
        Spacer(Modifier.height(formSpacing))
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
                    .padding(horizontal = 16.dp, vertical = cardVerticalPadding),
                content = formContent,
            )
        }
    }

    Box(
        modifier = Modifier
            .width(appWidth)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(pageScrollState)
                .padding(horizontal = 14.dp)
                .padding(top = pageTopPadding, bottom = pageBottomPadding)
                // Reads animatedTop in the layer phase so the centering glide
                // never recomposes the login form per frame.
                .graphicsLayer {
                    translationY = animatedTop.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // .top: lamp on the left, halo-ringed emblem on the right.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight),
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
                            .width(heroLampWidth)
                            .height(heroLampHeight),
                    )
                    Box(
                        modifier = Modifier
                            .size(heroHaloSize)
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
                                .size(heroEmblemSize)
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = cardTopPadding)
                        .onSizeChanged { litBlockHeightPx = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    card(
                        Modifier
                            .fillMaxWidth()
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
                    Spacer(Modifier.height(footerSpacing))
                    LampFooterPill(accent = accent)
                }
            } else {
                Box(
                    modifier = Modifier.onSizeChanged { hintBlockHeightPx = it.height },
                ) {
                    Text(
                        text = "Pull the cord to light up",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = LampRoom.Foreground.copy(alpha = 0.6f),
                        modifier = Modifier
                            .padding(top = hintSpacing)
                            .lampBreathe(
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

@Composable
fun DesktopConfigMissingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        DesktopSurfaceCard(modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(32.dp)) {
                DesktopStatusPill("Configuration", DesktopStatusTone.WARNING)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Configuration missing",
                    style = MaterialTheme.typography.headlineMedium,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Supabase configuration was not found. Set SUPABASE_URL and SUPABASE_ANON_KEY " +
                        "as JVM properties (-Dwhitelight.supabaseUrl / -Dwhitelight.supabaseAnonKey), " +
                        "environment variables, or in whitelight.properties / .env next to the app " +
                        "or in the WhitelightBakery config folder, then restart. Use the publishable " +
                        "anon key only; never a service_role key.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = DesktopMuted,
                )
            }
        }
    }
}
