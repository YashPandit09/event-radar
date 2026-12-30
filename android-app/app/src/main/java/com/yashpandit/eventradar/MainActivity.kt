package com.yashpandit.eventradar

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.data.Discovery
import com.yashpandit.eventradar.reminders.ApplicationDates
import com.yashpandit.eventradar.ui.components.MyWeek
import com.yashpandit.eventradar.diagnostics.CrashLogger
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.reminders.ReminderScheduler
import com.yashpandit.eventradar.ui.RadarViewModel
import com.yashpandit.eventradar.ui.calendar.CalendarScreen
import com.yashpandit.eventradar.ui.components.BannerMessage
import com.yashpandit.eventradar.ui.components.EmptyStateCard
import com.yashpandit.eventradar.ui.components.EnableWindowBlurBehind
import com.yashpandit.eventradar.ui.components.FoldSendButton
import com.yashpandit.eventradar.ui.components.FrostedGlassBar
import com.yashpandit.eventradar.ui.components.ProvideDeviceTilt
import com.yashpandit.eventradar.ui.components.RadarBottomBar
import com.yashpandit.eventradar.ui.components.RadarIcons
import com.yashpandit.eventradar.ui.components.RadarNavItem
import com.yashpandit.eventradar.ui.components.RadarSplash
import com.yashpandit.eventradar.ui.components.formatDisplayDate
import com.yashpandit.eventradar.ui.components.glassBackdropSource
import com.yashpandit.eventradar.ui.components.neutralAmbientBackground
import com.yashpandit.eventradar.ui.components.rememberFrostedSheetColor
import com.yashpandit.eventradar.ui.components.rememberGlassBackdrop
import com.yashpandit.eventradar.ui.events.EventsScreen
import com.yashpandit.eventradar.ui.internships.InternshipsScreen
import com.yashpandit.eventradar.ui.search.SearchScreen
import com.yashpandit.eventradar.ui.sheets.EventDetailSheetContent
import com.yashpandit.eventradar.ui.sheets.InternshipDetailSheetContent
import com.yashpandit.eventradar.ui.sheets.ItemReminder
import com.yashpandit.eventradar.ui.theme.EventRadarTheme
import com.yashpandit.eventradar.ui.theme.RadarRadii
import com.yashpandit.eventradar.ui.theme.ThemeMode
import com.yashpandit.eventradar.ui.tools.ShareInboxDialog
import com.yashpandit.eventradar.ui.tools.ToolsSheetContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneOffset

private fun openInBrowser(context: Context, raw: String) {
    val url = raw.trim()
    if (!RadarLogic.isWebLink(url)) return
    val uri = Uri.parse(url)
    // Prefer the user's web browser directly so broken App Link WebViews (e.g. Unstop's
    // invisible onsite popup overlay) are bypassed cleanly.
    val browserProbe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
    }
    val browserPkg = runCatching {
        val resolved = context.packageManager.resolveActivity(browserProbe, PackageManager.MATCH_DEFAULT_ONLY)
        resolved?.activityInfo?.packageName?.takeIf { it != "android" && it != context.packageName }
    }.getOrNull()
    val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        if (browserPkg != null) setPackage(browserPkg)
    }
    runCatching { context.startActivity(viewIntent) }.onFailure {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
}

private fun shareItem(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share via")) }
}

private fun addEventToCalendar(context: Context, evUi: EventUi) {
    val ev = evUi.item
    val start = evUi.startDate ?: return
    val end = (evUi.endDate ?: start).plusDays(1)
    // Android Calendar stores all-day boundaries at midnight UTC.
    val zone = ZoneOffset.UTC
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, ev.name)
        putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.atStartOfDay(zone).toInstant().toEpochMilli())
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.atStartOfDay(zone).toInstant().toEpochMilli())
        putExtra(CalendarContract.Events.EVENT_LOCATION, RadarLogic.cleanMapsDestination(ev.venue, ev.city))
        putExtra(CalendarContract.Events.DESCRIPTION, "${ev.description}\n\nLink: ${ev.officialLink}")
    }
    runCatching { context.startActivity(intent) }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

class MainActivity : ComponentActivity() {
    private val viewModel: RadarViewModel by viewModels()
    private var sharedLinkState = mutableStateOf<Pair<String, String>?>(null)
    private var deepLinkState = mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(applicationContext)
        ReminderScheduler.ensureChannel(applicationContext)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        } else {
            savedInstanceState.getString("pendingKind")?.let {
                deepLinkState.value = it to savedInstanceState.getString("pendingId").orEmpty()
            }
            savedInstanceState.getString("pendingUrl")?.let {
                sharedLinkState.value = it to savedInstanceState.getString("pendingTitle").orEmpty()
            }
        }

        setContent {
            val state by viewModel.state.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (state.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val lightIcons = !state.splashDone || effectiveDark
            val view = LocalView.current
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !lightIcons
                controller.isAppearanceLightNavigationBars = !lightIcons
            }

            EventRadarTheme(darkTheme = effectiveDark) {
                ProvideDeviceTilt {
                    EventRadarShell(
                        vm = viewModel,
                        sharedIncoming = sharedLinkState.value,
                        onConsumeShare = { sharedLinkState.value = null },
                        deepLink = deepLinkState.value,
                        onConsumeDeepLink = { deepLinkState.value = null }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        deepLinkState.value?.let { (kind, id) ->
            outState.putString("pendingKind", kind)
            outState.putString("pendingId", id)
        }
        sharedLinkState.value?.let { (url, title) ->
            outState.putString("pendingUrl", url)
            outState.putString("pendingTitle", title)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val raw = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.take(16384)?.toString().orEmpty()
            val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.take(512)?.toString().orEmpty()
            val url = RadarLogic.extractFirstHttpsUrl(raw) ?: raw.trim()
            if (url.isNotBlank()) {
                deepLinkState.value = null
                sharedLinkState.value = url.take(8192) to subject
            }
            return
        }
        val openKind = intent?.getStringExtra(ReminderScheduler.EXTRA_OPEN_KIND).orEmpty()
        val openId = intent?.getStringExtra(ReminderScheduler.EXTRA_OPEN_ID).orEmpty()
        if (openKind in setOf("event", "internship", "week", "settings") && openId.length <= 512) {
            sharedLinkState.value = null
            deepLinkState.value = openKind to openId
        }
    }
}

@Composable
private fun ScoutMark(modifier: Modifier) {
    Image(
        painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = modifier.clip(RoundedCornerShape(28))
            .background(colorResource(R.color.radar_ink))
            .graphicsLayer {
                scaleX = 1.36f
                scaleY = 1.36f
            }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventRadarShell(
    vm: RadarViewModel,
    sharedIncoming: Pair<String, String>?,
    onConsumeShare: () -> Unit,
    deepLink: Pair<String, String>?,
    onConsumeDeepLink: () -> Unit
) {
    val state by vm.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabState = rememberSaveableStateHolder()
    var activeEventId by rememberSaveable(state.signedIn) { mutableStateOf<String?>(null) }
    var activeInternshipId by rememberSaveable(state.signedIn) { mutableStateOf<String?>(null) }
    var showWeek by rememberSaveable(state.signedIn) { mutableStateOf(false) }
    var showToolsSheet by rememberSaveable(state.signedIn) { mutableStateOf(false) }
    var notifPrompted by rememberSaveable { mutableStateOf(false) }

    val eventsListState = rememberLazyListState()
    val internshipsListState = rememberLazyListState()
    val searchListState = rememberLazyListState()

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onNotificationAccessChanged()
    }
    fun maybeRequestNotifPerm(force: Boolean = false) {
        if ((!force && (notifPrompted || !state.remindersEnabled)) || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPrompted = true
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(state.signedIn) {
        if (state.signedIn) {
            vm.refreshReminderDiagnostics()
        }
    }

    fun toggleItemReminder(key: String, enabled: Boolean) {
        if (enabled) maybeRequestNotifPerm()
        vm.setItemReminder(key, enabled)
    }

    LaunchedEffect(showToolsSheet) {
        if (showToolsSheet) vm.refreshReminderDiagnostics()
    }

    DisposableEffect(vm, state.signedIn) {
        if (!state.signedIn) return@DisposableEffect onDispose { }
        val stop = ReminderScheduler.observeSchedule(ctx, vm::refreshSchedule)
        onDispose { stop() }
    }

    // A notification replaces the current sheet, even when the app is already open.
    fun dismissPanels() {
        activeEventId = null
        activeInternshipId = null
        showWeek = false
        showToolsSheet = false
    }
    LaunchedEffect(sharedIncoming) {
        if (sharedIncoming != null) dismissPanels()
    }
    LaunchedEffect(deepLink, state.signedIn, state.isInitialLoading, state.isRefreshing, state.events, state.internships) {
        val (kind, id) = deepLink ?: return@LaunchedEffect
        if (!state.signedIn) return@LaunchedEffect
        val missing = when (kind) {
            "event" -> state.events.none { it.item.eventId == id }
            "internship" -> state.internships.none { it.item.internshipId == id }
            else -> false
        }
        if (missing && (state.isInitialLoading || state.isRefreshing)) return@LaunchedEffect
        dismissPanels()
        if (missing) {
            vm.showToast("This item is no longer in your feed")
        } else when (kind) {
            "event" -> {
                selectedTab = 0
                activeEventId = id
            }
            "internship" -> {
                selectedTab = 1
                activeInternshipId = id
            }
            "week" -> showWeek = true
            "settings" -> showToolsSheet = true
        }
        onConsumeDeepLink()
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, state.signedIn) {
        if (!state.signedIn) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.onNotificationAccessChanged()
            while (true) {
                vm.refreshIfStale()
                delay(5 * 60_000L)
            }
        }
    }

    // Flush offline queue immediately when validated internet returns while app is open.
    DisposableEffect(state.signedIn) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (state.signedIn && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    vm.refreshIfStale(networkRestored = true)
                }
            }
        }
        if (state.signedIn) runCatching { cm.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }

    LaunchedEffect(state.toastMsg) {
        state.toastMsg?.let { msg ->
            snackbar.showSnackbar(msg, duration = SnackbarDuration.Short)
            vm.clearToast()
        }
    }
    LaunchedEffect(state.undoEvent) {
        state.undoEvent?.let { (ev, newSt) ->
            val res = snackbar.showSnackbar("${ev.name.take(26)} → $newSt", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (res == SnackbarResult.ActionPerformed) vm.updateEventStatus(ev.copy(myStatus = newSt), ev.myStatus, ev.skipReason)
            vm.clearUndo()
        }
    }
    LaunchedEffect(state.undoInternship) {
        state.undoInternship?.let { (item, newSt) ->
            val res = snackbar.showSnackbar("${item.company.take(22)} → $newSt", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (res == SnackbarResult.ActionPerformed) vm.updateInternshipStatus(item.copy(myStatus = newSt), item.myStatus, item.skipReason)
            vm.clearUndo()
        }
    }

    if (!state.isConfigured) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            EmptyStateCard(
                "Supabase Not Configured",
                "Add supabase.url and supabase.anonKey to android-app/local.properties and rebuild.",
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        if (!state.signedIn) {
            SignInScreen(
                initialEmail = vm.savedEmail,
                initialRemember = vm.rememberDevice,
                errorMsg = state.errorMsg,
                loading = state.signingIn,
                onSignIn = vm::signInAsync
            )
        } else {
            val upcomingCount = remember(state.events) { state.events.count(Discovery::upcoming) }
            val openInternCount = remember(state.internships) { state.internships.count(Discovery::open) }
            val subtitle = when (selectedTab) {
                0 -> "$upcomingCount upcoming · ${state.events.size} total"
                1 -> "$openInternCount open · ${state.internships.size} total"
                2 -> "Deadline calendar"
                else -> "Search opportunities"
            }

            val density = LocalDensity.current
            val backdrop = rememberGlassBackdrop()
            var headerHeightDp by remember { mutableStateOf(104.dp) }
            val pullState = rememberPullToRefreshState()

            val scoutOverdue = (state.scoutDaysAgo ?: 0L) > 8L
            val navItems = remember {
                listOf(
                    RadarNavItem("Events", RadarIcons.Ticket),
                    RadarNavItem("Interns", RadarIcons.Briefcase),
                    RadarNavItem("Calendar", Icons.Default.DateRange),
                    RadarNavItem("Search", Icons.Default.Search)
                )
            }

            Box(modifier = Modifier.fillMaxSize()) {
                // Full-bleed scrolling backdrop recorded once for both frosted Header & BottomBar
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .glassBackdropSource(backdrop)
                        .neutralAmbientBackground()
                ) {
                    PullToRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = vm::refreshAll,
                        state = pullState,
                        indicator = {
                            PullToRefreshDefaults.Indicator(
                                state = pullState,
                                isRefreshing = state.isRefreshing,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = headerHeightDp + 6.dp)
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        tabState.SaveableStateProvider(selectedTab) {
                            when (selectedTab) {
                                0 -> EventsScreen(
                                    events = state.events,
                                    seen = state.seen, onWeek = { showWeek = true },
                                    isInitialLoading = state.isInitialLoading,
                                    listState = eventsListState,
                                    topPadding = headerHeightDp,
                                    onRetry = vm::refreshAll,
                                    onOpenDetail = { activeEventId = it.item.eventId },
                                    onSwipeInterested = { maybeRequestNotifPerm(); vm.updateEventStatus(it.item, "Interested", showUndo = true) },
                                    onSwipeSkipped = { vm.updateEventStatus(it.item, "Skipped", showUndo = true) }
                                )
                                1 -> InternshipsScreen(
                                    internships = state.internships,
                                    seen = state.seen, onWeek = { showWeek = true },
                                    isInitialLoading = state.isInitialLoading,
                                    listState = internshipsListState,
                                    topPadding = headerHeightDp,
                                    onRetry = vm::refreshAll,
                                    onOpenDetail = { activeInternshipId = it.item.internshipId },
                                    onSwipeSaved = { maybeRequestNotifPerm(); vm.updateInternshipStatus(it.item, "Saved", showUndo = true) },
                                    onSwipeSkipped = { vm.updateInternshipStatus(it.item, "Skipped", showUndo = true) }
                                )
                                2 -> CalendarScreen(
                                    applications = state.applications,
                                    events = state.events,
                                    internships = state.internships,
                                    topPadding = headerHeightDp,
                                    onOpenEvent = { activeEventId = it.item.eventId },
                                    onOpenInternship = { activeInternshipId = it.item.internshipId }
                                )
                                3 -> SearchScreen(
                                    events = state.events,
                                    internships = state.internships,
                                    listState = searchListState,
                                    topPadding = headerHeightDp,
                                    onOpenEvent = { activeEventId = it.item.eventId },
                                    onOpenInternship = { activeInternshipId = it.item.internshipId },
                                    onSwipeEventRight = { maybeRequestNotifPerm(); vm.updateEventStatus(it.item, "Interested", showUndo = true) },
                                    onSwipeEventLeft = { vm.updateEventStatus(it.item, "Skipped", showUndo = true) },
                                    onSwipeInternshipRight = { maybeRequestNotifPerm(); vm.updateInternshipStatus(it.item, "Saved", showUndo = true) },
                                    onSwipeInternshipLeft = { vm.updateInternshipStatus(it.item, "Skipped", showUndo = true) }
                                )
                            }
                        }
                    }
                }

                // Real 24dp frosted glass Header overlaid above scrolling content
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .onSizeChanged { sz ->
                            headerHeightDp = with(density) { sz.height.toDp() }
                        }
                ) {
                    FrostedGlassBar(
                        backdrop = backdrop,
                        shape = RectangleShape,
                        bottomDividerOnly = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ScoutMark(Modifier.size(38.dp))
                                    Column {
                                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                                            color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showToolsSheet = true },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (scoutOverdue) Badge(containerColor = colors.tertiary)
                                        }
                                    ) {
                                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = colors.onSurface)
                                    }
                                }
                                IconButton(
                                    onClick = vm::refreshAll,
                                    enabled = !state.isRefreshing,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = colors.onSurface)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                    }
                    state.scoutDaysAgo?.takeIf { it > 8L }?.let { days ->
                        BannerMessage(
                            text = "Last scouted $days days ago — check scheduled task",
                            icon = RadarIcons.Clock,
                            containerColor = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                            trailing = "Settings",
                            onClick = { showToolsSheet = true },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        )
                    }
                    if (state.pendingSyncCount > 0) {
                        BannerMessage(
                            text = "${state.pendingSyncCount} offline update(s) queued",
                            icon = RadarIcons.CloudOff,
                            containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onSurface,
                            trailing = "Sync",
                            onClick = { vm.flushQueueAndSync() },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        )
                    }
                    state.errorMsg?.let { msg ->
                        BannerMessage(
                            text = msg,
                            icon = RadarIcons.Alert,
                            containerColor = colors.errorContainer,
                            contentColor = colors.onErrorContainer,
                            trailing = "Dismiss",
                            onClick = { vm.clearError() },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        )
                    }
                }

                // Snackbar positioned cleanly above floating glass bottom bar
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 92.dp)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RadarRadii.Button,
                        containerColor = colors.inverseSurface,
                        contentColor = colors.inverseOnSurface,
                        actionColor = colors.inversePrimary
                    )
                }

                // Real 24dp frosted glass floating pill bottom navigation bar
                RadarBottomBar(
                    items = navItems,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                    backdrop = backdrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }

            val activeEventUi = remember(state.events, activeEventId) { activeEventId?.let { id -> state.events.find { it.item.eventId == id } } }
            val activeInternshipUi = remember(state.internships, activeInternshipId) { activeInternshipId?.let { id -> state.internships.find { it.item.internshipId == id } } }

            val sheetContainerColor = rememberFrostedSheetColor(colors.surfaceContainerLow)

            if (showWeek) {
                ModalBottomSheet(
                    onDismissRequest = { showWeek = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    shape = RadarRadii.SheetTop,
                    containerColor = colors.surface,
                    contentColor = colors.onSurface,
                    modifier = Modifier.statusBarsPadding()
                ) {
                    MyWeek(state,
                        event = { showWeek = false; activeEventId = it },
                        role = { showWeek = false; activeInternshipId = it },
                        seen = vm::markSeen)
                }
            }

            key("event", activeEventId) {
                val evUi = activeEventUi
                if (evUi != null) ModalBottomSheet(
                    onDismissRequest = { activeEventId = null },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    shape = RadarRadii.SheetTop,
                    containerColor = sheetContainerColor,
                    scrimColor = colors.scrim.copy(alpha = 0.42f),
                    dragHandle = { EnableWindowBlurBehind(); BottomSheetDefaults.DragHandle(color = colors.outline) },
                    contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
                    modifier = Modifier.statusBarsPadding().padding(top = 12.dp)
                ) {
                    EventDetailSheetContent(
                        evUi = evUi,
                        conflicts = Discovery.conflicts(evUi, state.events),
                        onNotes = { vm.updateEventStatus(evUi.item, evUi.item.myStatus, evUi.item.skipReason, notes = it) },
                        reminder = { ItemReminder(it, state, ::toggleItemReminder) },
                        onOpenLink = { openInBrowser(ctx, evUi.item.officialLink) },
                        onCopyLink = { copyText(ctx, "Event link", evUi.item.officialLink); vm.showToast("Link copied") },
                        onShare = {
                            val shareMsg = buildString {
                                append(evUi.item.name)
                                if (evUi.item.startDate.isNotBlank()) append("\nDate: ${formatDisplayDate(evUi.item.startDate)}")
                                if (evUi.item.city.isNotBlank()) append(" · ${evUi.item.city}")
                                if (evUi.item.fees.isNotBlank()) append("\nFees: ${evUi.item.fees}")
                                if (evUi.item.deadline.isNotBlank() && !evUi.item.deadline.equals("Unconfirmed", true)) {
                                    append("\nDeadline: ${formatDisplayDate(evUi.item.deadline)}")
                                }
                                if (evUi.item.officialLink.isNotBlank()) append("\n${evUi.item.officialLink}")
                            }
                            shareItem(ctx, evUi.item.name, shareMsg)
                        },
                        onDirections = { openInBrowser(ctx, evUi.mapsDirectionsUrl) },
                        onAddToCalendar = { addEventToCalendar(ctx, evUi) },
                        onCopyOpeningLine = { copyText(ctx, "Opening line", evUi.item.openingLine); vm.showToast("Opening line copied") },
                        onSelectStatus = { st, reason ->
                            if (st == "Interested") maybeRequestNotifPerm()
                            vm.updateEventStatus(evUi.item, st, reason)
                            if (reason.isNotBlank()) vm.submitFeedback("Skipped event: ${evUi.item.name}", reason = reason, itemRef = evUi.item.eventId)
                        },
                        onAddConnection = { connection ->
                            if (connection.followUpDate.isNotBlank()) maybeRequestNotifPerm()
                            vm.addConnectionAsync(connection)
                        }
                    )
                }
            }

            key("role", activeInternshipId) {
                val intUi = activeInternshipUi
                if (intUi != null) ModalBottomSheet(
                    onDismissRequest = { activeInternshipId = null },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    shape = RadarRadii.SheetTop,
                    containerColor = sheetContainerColor,
                    scrimColor = colors.scrim.copy(alpha = 0.42f),
                    dragHandle = { EnableWindowBlurBehind(); BottomSheetDefaults.DragHandle(color = colors.outline) },
                    contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
                    modifier = Modifier.statusBarsPadding().padding(top = 12.dp)
                ) {
                    InternshipDetailSheetContent(
                        intUi = intUi,
                        dates = state.applications[intUi.item.internshipId] ?: ApplicationDates(),
                        onDates = {
                            if (it.followUp != null) maybeRequestNotifPerm()
                            vm.saveDates(intUi.item.internshipId, it)
                        },
                        onNotes = { vm.updateInternshipStatus(intUi.item, intUi.item.myStatus, intUi.item.skipReason, notes = it) },
                        reminder = { ItemReminder(it, state, ::toggleItemReminder) },
                        onApply = { openInBrowser(ctx, intUi.item.applyLink) },
                        onCopyLink = { copyText(ctx, "Apply link", intUi.item.applyLink); vm.showToast("Link copied") },
                        onShare = {
                            val shareMsg = buildString {
                                append("${intUi.item.role} @ ${intUi.item.company}")
                                if (intUi.item.workMode.isNotBlank()) append("\n${intUi.item.workMode}")
                                if (intUi.item.location.isNotBlank()) append(" · ${intUi.item.location}")
                                if (intUi.item.stipend.isNotBlank()) append("\nStipend: ${intUi.item.stipend}")
                                if (intUi.item.deadline.isNotBlank() && !intUi.item.deadline.equals("Unconfirmed", true)) {
                                    append("\nDeadline: ${formatDisplayDate(intUi.item.deadline)}")
                                }
                                if (intUi.item.applyLink.isNotBlank()) append("\n${intUi.item.applyLink}")
                            }
                            shareItem(ctx, "${intUi.item.role} @ ${intUi.item.company}", shareMsg)
                        },
                        onDirections = { intUi.mapsDirectionsUrl?.let { openInBrowser(ctx, it) } },
                        onCopyPitch = { copyText(ctx, "Pitch angle", intUi.item.pitchAngle); vm.showToast("Pitch angle copied") },
                        onSelectStatus = { st, reason ->
                            if (st == "Saved") maybeRequestNotifPerm()
                            vm.updateInternshipStatus(intUi.item, st, reason)
                            if (reason.isNotBlank()) vm.submitFeedback("Skipped internship: ${intUi.item.company} - ${intUi.item.role}", reason = reason, itemRef = intUi.item.internshipId)
                        }
                    )
                }
            }

            if (showToolsSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showToolsSheet = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    shape = RadarRadii.SheetTop,
                    containerColor = sheetContainerColor,
                    scrimColor = colors.scrim.copy(alpha = 0.42f),
                    dragHandle = { EnableWindowBlurBehind(); BottomSheetDefaults.DragHandle(color = colors.outline) },
                    contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
                    modifier = Modifier.statusBarsPadding().padding(top = 12.dp)
                ) {
                    ToolsSheetContent(
                        themeMode = state.themeMode,
                        onSetThemeMode = vm::setThemeMode,
                        scoutRun = state.scoutRun,
                        scoutDaysAgo = state.scoutDaysAgo,
                        rules = state.rules, lastSync = state.lastSync, onRules = vm::setRules,
                        connections = state.connections,
                        remindersEnabled = state.remindersEnabled,
                        notificationDiagnostics = state.notificationDiagnostics,
                        scheduledReminders = state.scheduledReminders,
                        onToggleReminders = { enable ->
                            if (enable) maybeRequestNotifPerm(force = true)
                            vm.setRemindersEnabled(enable)
                        },
                        onRequestNotifPermission = {
                            val diag = ReminderScheduler.getDiagnostics(ctx)
                            if (!diag.runtimePermGranted && !notifPrompted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                maybeRequestNotifPerm(force = true)
                            } else {
                                ReminderScheduler.openNotificationSettings(ctx)
                            }
                        },
                        onOpenNotificationSettings = { ReminderScheduler.openNotificationSettings(ctx) },
                        onOpenExactAlarmSettings = { ReminderScheduler.openExactAlarmSettings(ctx) },
                        onSendTestNotification = vm::sendTestNotificationNow,
                        onScheduleTestReminder = vm::scheduleTestReminderInOneMinute,
                        onSubmitFeedback = { vm.submitFeedbackAsync(it) },
                        onOpenBatterySettings = { ReminderScheduler.openBatterySettings(ctx) },
                        onShareCrashLog = { CrashLogger.shareLog(ctx) },
                        onAddManualInboxLink = { url, note -> vm.submitInboxLinkAsync(url, "", note) },
                        pendingCount = state.pendingSyncCount,
                        onSignOut = {
                            showToolsSheet = false
                            vm.signOut()
                        }
                    )
                }
            }

            if (sharedIncoming != null) key(sharedIncoming) {
                ShareInboxDialog(
                    initialUrl = sharedIncoming.first,
                    initialTitle = sharedIncoming.second,
                    onDismiss = onConsumeShare,
                    onSave = { url, title, note -> vm.submitInboxLinkAsync(url, title, note) }
                )
            }
        }

        RadarSplash(
            visible = !state.splashDone,
            onFinished = vm::markSplashDone,
            durationMs = 2200L
        )
    }
}

@Composable
private fun SignInScreen(
    initialEmail: String,
    initialRemember: Boolean,
    errorMsg: String?,
    loading: Boolean,
    onSignIn: suspend (String, String, Boolean) -> Result<Unit>
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var email by remember { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var rememberDevice by remember { mutableStateOf(initialRemember) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outline,
        cursorColor = colors.tertiary,
        focusedLabelColor = colors.onSurface,
        unfocusedLabelColor = colors.onSurfaceVariant,
        focusedContainerColor = colors.surfaceContainerLow,
        unfocusedContainerColor = colors.surfaceContainerLow
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .neutralAmbientBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            ScoutMark(Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(
                "Personal feed for high-signal events & internships.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                singleLine = true,
                shape = RadarRadii.Button,
                colors = fieldColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                singleLine = true,
                shape = RadarRadii.Button,
                colors = fieldColors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    focusManager.clearFocus()
                    if (!loading && email.isNotBlank() && password.isNotBlank()) {
                        scope.launch { onSignIn(email, password, rememberDevice) }
                    }
                }),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RadarRadii.Chip)
                    .clickable { rememberDevice = !rememberDevice }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = rememberDevice,
                    onCheckedChange = { rememberDevice = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.primary,
                        checkmarkColor = colors.onPrimary,
                        uncheckedColor = colors.outline
                    )
                )
                Column {
                    Text("Remember this device", style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                    Text(
                        if (rememberDevice) "Encrypted with Android Keystore" else "Sign out automatically when closed",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            errorMsg?.let { msg ->
                Spacer(Modifier.height(8.dp))
                BannerMessage(
                    text = msg,
                    icon = RadarIcons.Alert,
                    containerColor = colors.errorContainer,
                    contentColor = colors.onErrorContainer
                )
            }
            Spacer(Modifier.height(16.dp))
            FoldSendButton(
                label = "Sign In",
                pendingLabel = "Signing in",
                successLabel = "Signed in",
                retryLabel = "Try again",
                background = colors.primary,
                contentColor = colors.onPrimary,
                borderColor = colors.primary,
                successColor = colors.onPrimary,
                errorColor = colors.error,
                enabled = !loading && email.isNotBlank() && password.isNotBlank(),
                onSend = {
                    focusManager.clearFocus()
                    onSignIn(email, password, rememberDevice)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
