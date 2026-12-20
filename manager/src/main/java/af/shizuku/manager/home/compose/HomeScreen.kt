package af.shizuku.manager.home.compose

import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.utils.HapticUtils
import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import af.shizuku.manager.shiroikuma.TextButton // FORK
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    isEditMode: Boolean,
    isOneHanded: Boolean,
    isOneUi: Boolean = ShizukuSettings.isOneUiThemeEnabled(),
    isServerRunning: Boolean = false,
    onStopClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSettingsLongClick: () -> Unit,
    onHelpClick: () -> Unit,
    onDoneClick: () -> Unit,
    onRestoreHomeCards: () -> Unit,
    recyclerViewProvider: (Context, PaddingValues) -> RecyclerView,
) {
    val context = LocalContext.current
    val localView = LocalView.current

    // Upstream's rule for the page ground (r3424): AMOLED / AMOLED+ in a dark theme is true black,
    // with none of the animated tint underneath.
    val isDarkTheme = androidx.compose.foundation.isSystemInDarkTheme()
    val isNight =
        isDarkTheme ||
            (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    val isOled =
        isNight &&
            (
                af.shizuku.manager.app.ThemeHelper
                    .isBlackNightTheme(context) ||
                    ShizukuSettings.isAmoledPlusEnabled()
            )

    // ⛔ Fork: a FIXED header — not upstream's collapsing bar, and no scroll behaviour
    // (白い熊, 2026-09-05).
    //
    // Upstream's large collapsing title had never actually collapsed here, because an AndroidView
    // does not participate in Compose's nestedScroll. r2431's `604a394a` "fixed" that by driving
    // scrollBehavior.state.heightOffset straight from RecyclerView.onScrolled — symmetrically, on
    // every delta. The real exitUntilCollapsed connection deliberately refuses to expand while the
    // list is scrolled ("don't intercept if scrolling down"), and re-expands only once the content
    // is back at the top; the hand-rolled listener has none of that, so any downward drag anywhere
    // in the list grew the title back to full height and shoved the cards down the screen.
    //
    // A two-height title that animates while you read is what was objected to, so it is gone
    // rather than re-gated: the name sits top-left, one row, always. Restoring the large variant
    // means restoring the gating with it. By r3424 upstream had replaced LargeTopAppBar with a
    // hand-built Surface driven by the same scroll listener (and a centred title that slides to
    // the start); none of that is taken, for the same reason.
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isEditMode) {
                            stringResource(R.string.home_edit_mode_title)
                        } else {
                            stringResource(R.string.app_name)
                        },
                    )
                },
                actions = {
                    if (isEditMode) {
                        // Upstream r3424: restoring the default cards moved from the empty state
                        // into the edit-mode header.
                        IconButton(onClick = {
                            HapticUtils.tap(localView)
                            onRestoreHomeCards()
                        }) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_restore_24),
                                contentDescription = stringResource(id = R.string.home_restore_default),
                            )
                        }
                        TextButton(onClick = {
                            HapticUtils.success(localView)
                            onDoneClick()
                        }) {
                            Text(
                                text = stringResource(R.string.home_edit_mode_done),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        // Upstream r3590: Stop is an X here only if the user opted in
                        // (Experimental); otherwise it lives on the status card icon.
                        var stopInTopBar by remember { mutableStateOf(ShizukuSettings.isStopInTopBarEnabled()) }
                        DisposableEffect(context) {
                            val prefs = ShizukuSettings.getPreferences()
                            val listener =
                                android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                                    if (key == ShizukuSettings.Keys.KEY_STOP_IN_TOP_BAR) {
                                        stopInTopBar = ShizukuSettings.isStopInTopBarEnabled()
                                    }
                                }
                            prefs.registerOnSharedPreferenceChangeListener(listener)
                            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                        }
                        if (stopInTopBar && isServerRunning) {
                            IconButton(onClick = {
                                HapticUtils.tap(localView)
                                onStopClick()
                            }) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close_24),
                                    contentDescription = stringResource(id = R.string.action_stop),
                                )
                            }
                        }
                        // Fork: the cog takes a LONG-PRESS straight to the 白い熊 雫 UI page.
                        // An IconButton has no long-press, so the cog is a combinedClickable box.
                        // It is ALWAYS shown: upstream hides it when Settings is a tab of the
                        // floating navigation bar, which would take the long-press away with it.
                        Box(
                            modifier =
                                Modifier
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = LocalIndication.current,
                                        onClick = {
                                            HapticUtils.tap(localView)
                                            onSettingsClick()
                                        },
                                        onLongClick = onSettingsLongClick,
                                    ).padding(8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_settings_outline_24),
                                contentDescription = stringResource(id = R.string.settings_title),
                            )
                        }
                        IconButton(onClick = {
                            HapticUtils.tap(localView)
                            onHelpClick()
                        }) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_help_outline_24),
                                contentDescription = stringResource(id = R.string.settings_plus_learn_more),
                            )
                        }
                    }
                },
                // Fork: the container is OPAQUE. Upstream leaves it transparent so its gradient
                // shows through, which let the cards scroll visibly under the title. On this theme
                // the bar colour equals the page colour anyway, so an opaque ground costs nothing
                // and keeps the header a header.
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    ),
            )
        },
    ) { innerPadding ->
        // Samsung One UI one-handed mode: translate the entire content downward so the action
        // zone stays in the comfortable thumb area without scaling. Target is 38% screen height,
        // subtracting innerPadding.top so we don't double-pad with the TopAppBar.
        val screenHeightDp = LocalConfiguration.current.screenHeightDp
        val targetThumbTop = (screenHeightDp * 0.38f).dp
        val extraOneHanded = (targetThumbTop - innerPadding.calculateTopPadding()).coerceAtLeast(0.dp)
        val oneHandedOffset by animateDpAsState(
            targetValue = if (isOneHanded) extraOneHanded else 0.dp,
            animationSpec =
                if (ShizukuSettings.isExpressiveAnimationsEnabled()) {
                    spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMedium / ShizukuSettings.getAnimationDurationScale().coerceAtLeast(0.1f),
                    )
                } else {
                    snap()
                },
            label = "oneHandedOffset",
        )
        // Upstream r3424: the floating navigation bar sits over the list, so the last card needs
        // more room to scroll clear of it.
        val navClearance =
            if (ShizukuSettings.isFloatingNavBarEnabled()) {
                160.dp
            } else {
                72.dp
            }
        val adjustedPadding =
            PaddingValues(
                top = innerPadding.calculateTopPadding() + oneHandedOffset,
                bottom = innerPadding.calculateBottomPadding() + navClearance,
            )
        AnimatedGradientBackground(pureBlack = isOled) {
            if (isOneHanded && oneHandedOffset > 16.dp) {
                // Fork: the header is fixed, so there is no collapsedFraction to fade the pill by.
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(oneHandedOffset + innerPadding.calculateTopPadding())
                            .padding(top = innerPadding.calculateTopPadding() + 8.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                    shape =
                                        androidx.compose.foundation.shape
                                            .RoundedCornerShape(2.dp),
                                ),
                    )
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                // No scroll listener here: upstream's drives its collapsing bar, which the fixed
                // header does not have. The "no cards" state is upstream's own card in the list now
                // (HomeAdapter.ID_ALL_HIDDEN), so there is no separate empty composable either.
                AndroidView(
                    factory = { context ->
                        recyclerViewProvider(context, adjustedPadding).also { rv ->
                            (rv.parent as? android.view.ViewGroup)?.removeView(rv)
                        }
                    },
                    update = { view -> recyclerViewProvider(view.context, adjustedPadding) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
fun AnimatedGradientBackground(
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    // AMOLED / AMOLED+: the tint (3-8% primary/tertiary/secondary) is what kept the home page
    // from being true black. Keep it pure black there, no animation running.
    if (pureBlack) {
        Box(modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
            content()
        }
        return
    }
    val animationsEnabled = ShizukuSettings.isExpressiveAnimationsEnabled()
    val infiniteTransition = rememberInfiniteTransition(label = "gradientTransition")
    val alphaAnim =
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = if (animationsEnabled) 1f else 0f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(15000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "gradientAlpha",
        )

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val a = alphaAnim.value
                    val c1 = primaryColor.copy(alpha = 0.03f + 0.05f * a)
                    val c2 = tertiaryColor.copy(alpha = 0.03f + 0.05f * (1f - a))
                    val c3 = secondaryColor.copy(alpha = 0.03f)

                    drawRect(
                        brush =
                            Brush.sweepGradient(
                                colors = listOf(c1, c2, c3, c1),
                                center = Offset(size.width, size.height),
                            ),
                    )
                },
    ) {
        content()
    }
}
