package com.whitelight.bakery.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.graphics.graphicsLayer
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
        state.signIn(email.trim(), password) { error ->
            submitError = error
            busy = false
            if (error == null) {
                // "Remember me" only remembers the address on this device.
                if (rememberMe) RememberedSignIn.remember(context, email) else RememberedSignIn.forget(context)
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

    val formContent: @Composable ColumnScope.() -> Unit = {
        Text(
            text = if (registerMode) "Sign Up" else "WHITE LIGHT BAKERY",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
            ),
            color = LampRoom.Foreground,
            modifier = Modifier.lampFloat(floatPhase, 0.55f, 4f.dp, busyOrError),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .lampFloat(floatPhase, 0f, 3.5f.dp, busyOrError),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "STAFF ACCESS",
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 2.6.sp,
                color = accent,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(6.dp)
                    .background(accent, CircleShape),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (registerMode) {
                "Create an account to get started"
            } else {
                "Log in to continue to your account"
            },
            style = MaterialTheme.typography.bodySmall,
            color = LampRoom.Muted,
            modifier = Modifier.lampFloat(floatPhase, 1.0f, 3f.dp, busyOrError),
        )
        Spacer(Modifier.height(if (imeVisible) 8.dp else 14.dp))
        LampTabs(
            registerMode = registerMode,
            accent = accent,
            onSelectLogin = { switchMode(false) },
            onSelectSignUp = { switchMode(true) },
            modifier = Modifier.lampFloat(floatPhase, 1.35f, 2.2f.dp, busyOrError),
        )
        Spacer(Modifier.height(if (imeVisible) 8.dp else 14.dp))

        if (!state.hasConfig && !configNoticeDismissed) {
            Text(
                text = "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY when building the app.",
                style = MaterialTheme.typography.bodySmall,
                color = LampRoom.Foreground,
                modifier = Modifier
                    .fillMaxWidth()
                    .lampFloat(floatPhase, 1.55f, 2.0f.dp, busyOrError)
                    .background(LampRoom.Field, RoundedCornerShape(10.dp))
                    .clickable { configNoticeDismissed = true }
                    .padding(12.dp),
            )
            Spacer(Modifier.height(10.dp))
        }

        // Sign Up reveals the Name field with a short vertical toggle.
        AnimatedVisibility(
            visible = registerMode,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                LampFieldLabel(
                    "Name",
                    modifier = Modifier.lampFloat(floatPhase, 1.7f, 3f.dp, busyOrError),
                )
                Spacer(Modifier.height(6.dp))
                LampTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    placeholder = "Your name",
                    accent = accent,
                    modifier = Modifier
                        .onFocusChanged { nameFocused = it.isFocused }
                        .lampFloat(floatPhase, 2.0f, 2.2f.dp, busyOrError || nameFocused),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        LampFieldLabel(
            "Email",
            modifier = Modifier.lampFloat(floatPhase, 2.35f, 3f.dp, busyOrError),
        )
        Spacer(Modifier.height(6.dp))
        LampTextField(
            value = email,
            onValueChange = { email = it },
            placeholder = "Enter your email",
            accent = accent,
            modifier = Modifier
                .onFocusChanged { emailFocused = it.isFocused }
                .lampFloat(floatPhase, 2.65f, 2.2f.dp, busyOrError || emailFocused),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) },
            ),
        )
        Spacer(Modifier.height(10.dp))

        LampFieldLabel(
            text = "Password",
            modifier = Modifier.lampFloat(floatPhase, 3.0f, 3f.dp, busyOrError),
            trailing = {
                if (!registerMode) {
                    Text(
                        text = "Forgot?",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        modifier = Modifier.clickable {
                            val target = email.trim()
                            toast = if (target.isNotEmpty()) {
                                "Password reset for $target is handled by the owner."
                            } else {
                                "Enter your email, then ask the owner to reset your password."
                            }
                        },
                    )
                }
            },
        )
        Spacer(Modifier.height(6.dp))
        LampTextField(
            value = password,
            onValueChange = { password = it },
            placeholder = if (registerMode) "Create password" else "Enter password",
            accent = accent,
            modifier = Modifier
                .onFocusChanged { passwordFocused = it.isFocused }
                .lampFloat(floatPhase, 3.3f, 2.2f.dp, busyOrError || passwordFocused),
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
        )
        if (registerMode) {
            Spacer(Modifier.height(6.dp))
            LampPasswordStrengthMeter(
                password = password,
                accent = accent,
                modifier = Modifier.lampFloat(floatPhase, 3.62f, 2.0f.dp, busyOrError),
            )
        }

        if (!registerMode) {
            Spacer(Modifier.height(4.dp))
            LampRememberRow(
                checked = rememberMe,
                accent = accent,
                onCheckedChange = { rememberMe = it },
                modifier = Modifier.lampFloat(floatPhase, 3.85f, 2.0f.dp, busyOrError),
            )
        }

        LampErrorText(submitError)
        notice?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = LampRoom.Foreground,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LampRoom.Field, RoundedCornerShape(10.dp))
                    .padding(12.dp),
            )
        }

        Spacer(Modifier.height(6.dp))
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
            modifier = Modifier.lampFloat(
                floatPhase,
                4.55f,
                5f.dp,
                busyOrError || submitPressed,
            ),
            interactionSource = submitInteraction,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (registerMode) {
                "New accounts are reviewed by the owner"
            } else {
                "Authorized staff only"
            },
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 2.2.sp,
            color = LampRoom.Placeholder,
            modifier = Modifier
                .fillMaxWidth()
                .lampFloat(floatPhase, 5.0f, 2.6f.dp, busyOrError),
        )
        Spacer(Modifier.height(6.dp))
        LampNoticePill(text = toast, accent = accent)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LampRoom.Background)
            .imePadding(),
    ) {
        LampRoomBackdrop(
            accent = accent,
            lit = lit,
            reveal = reveal.value,
            modifier = Modifier.matchParentSize(),
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val wide = maxWidth >= 780.dp
            val compact = maxWidth < 600.dp
            val horizontalMargin = if (compact) 14.dp else 26.dp
            val verticalMargin = if (compact) 10.dp else 22.dp
            val footerReserve = if (wide && lit) 54.dp else 0.dp
            val maxContentHeight = (maxHeight - verticalMargin * 2 - footerReserve).coerceAtLeast(160.dp)
            val cardPadding = if (compact) 18.dp else 24.dp
            val cardWidth = if (wide) {
                minOf(400.dp, maxWidth * 0.46f)
            } else {
                (maxWidth - horizontalMargin * 2).coerceIn(0.dp, 440.dp)
            }
            val lampHeight = if (wide) {
                minOf(maxHeight * 0.44f, 380.dp)
            } else {
                minOf(maxHeight * 0.22f, 140.dp)
            }
            // Enlarged brand emblem: the WHITE LIGHT BAKERY mark is the hero of
            // the login room in both the wide and compact layouts.
            val emblemSize = if (wide) {
                minOf(maxHeight * 0.42f, 292.dp)
            } else {
                minOf(maxHeight * 0.27f, 160.dp)
            }

            val card: @Composable (Modifier) -> Unit = { cardModifier ->
                LampGlassCard(
                    accent = accent,
                    lit = lit,
                    modifier = cardModifier,
                ) {
                    Box {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .padding(horizontal = cardPadding, vertical = cardPadding),
                            content = formContent,
                        )
                        val progress = if (scrollState.maxValue > 0) {
                            scrollState.value.toFloat() / scrollState.maxValue
                        } else {
                            0f
                        }
                        VerticalScrollIndicator(
                            progress = progress,
                            viewportPx = with(density) { maxContentHeight.toPx() },
                            maxScrollPx = scrollState.maxValue,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight(),
                        )
                    }
                }
            }

            if (wide) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(44.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier.size(emblemSize),
                            contentAlignment = Alignment.Center,
                        ) {
                            LampConicHalo(
                                accent = accent,
                                lit = lit,
                                reveal = reveal.value,
                                modifier = Modifier.requiredSize(emblemSize * 1.38f),
                            )
                            WhitelightLampEmblem(
                                accent = accent,
                                lit = lit,
                                reveal = reveal.value,
                                modifier = Modifier.size(emblemSize),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        PullCordLamp(
                            accent = accent,
                            lit = lit,
                            pull = cordPull.value,
                            onPull = { pullCord() },
                            reveal = reveal.value,
                            direction = loginLampBeamDirection(stage),
                            beamColor = loginLampBeamColor(stage),
                            modifier = Modifier
                                .height(lampHeight)
                                .width(lampHeight * (180f / 268f)),
                        )
                        Spacer(Modifier.height(10.dp))
                        if (!lit) {
                            Text(
                                text = "Pull the cord to light up",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.2.sp,
                                color = LampRoom.Hint,
                            )
                        }
                    }
                    if (lit) {
                        card(
                            Modifier
                                .width(cardWidth)
                                .heightIn(max = maxContentHeight)
                                .graphicsLayer {
                                    val shakeValue = shake.value.takeIf { it.isFinite() } ?: 0f
                                    val revealValue = reveal.value
                                        .takeIf { it.isFinite() }
                                        ?.coerceIn(0f, 1f)
                                        ?: 0f
                                    translationX = shakeValue.coerceIn(-24f, 24f)
                                    alpha = revealValue
                                    translationY = (1f - revealValue) * 28.dp.toPx()
                                    val cardScale = (0.97f + 0.03f * revealValue).coerceIn(0.9f, 1f)
                                    scaleX = cardScale
                                    scaleY = cardScale
                                },
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(pageScrollState)
                        .padding(horizontal = horizontalMargin, vertical = verticalMargin),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                                .height(lampHeight)
                                .width(lampHeight * (180f / 268f)),
                        )
                        Box(
                            modifier = Modifier.size(emblemSize),
                            contentAlignment = Alignment.Center,
                        ) {
                            LampConicHalo(
                                accent = accent,
                                lit = lit,
                                reveal = reveal.value,
                                modifier = Modifier.requiredSize(emblemSize * 1.38f),
                            )
                            WhitelightLampEmblem(
                                accent = accent,
                                lit = lit,
                                reveal = reveal.value,
                                modifier = Modifier.size(emblemSize),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (lit) {
                        // The compact layout scrolls the whole page, which measures its
                        // children with unbounded height. Bound the card here so the
                        // inner verticalScroll always has a finite viewport constraint.
                        card(
                            Modifier
                                .width(cardWidth)
                                .heightIn(max = maxContentHeight)
                                .graphicsLayer {
                                    val shakeValue = shake.value.takeIf { it.isFinite() } ?: 0f
                                    val revealValue = reveal.value
                                        .takeIf { it.isFinite() }
                                        ?.coerceIn(0f, 1f)
                                        ?: 0f
                                    translationX = shakeValue.coerceIn(-24f, 24f)
                                    alpha = revealValue
                                    translationY = (1f - revealValue) * 28.dp.toPx()
                                    val cardScale = (0.97f + 0.03f * revealValue).coerceIn(0.9f, 1f)
                                    scaleX = cardScale
                                    scaleY = cardScale
                                },
                        )
                    } else {
                        Text(
                            text = "Pull the cord to light up",
                            style = MaterialTheme.typography.labelMedium,
                            letterSpacing = 1.4.sp,
                            color = LampRoom.Hint,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                    }
                    if (lit) {
                        Spacer(Modifier.height(8.dp))
                        LampFooterPill(
                            modifier = Modifier
                                .lampFloat(floatPhase, 5.2f, 4.5f.dp, busyOrError)
                                .lampBreathe(floatPhase, 5.2f, paused = busyOrError),
                        )
                    }
                }
            }
            if (wide && lit) {
                LampFooterPill(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .lampFloat(floatPhase, 5.2f, 4.5f.dp, busyOrError)
                        .lampBreathe(floatPhase, 5.2f, paused = busyOrError),
                )
            }
        }
    }
}
