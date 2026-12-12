package com.v2ray.ang.ui.mobile.main.component

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.TartarusDiagnostics
import com.v2ray.ang.handler.TartarusFreeGate
import com.v2ray.ang.handler.TartarusFreeGate.FreeGateRegion
import com.v2ray.ang.handler.TartarusSoftEther
import com.v2ray.ang.handler.TartarusPanelSync
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel
import com.v2ray.ang.vm.PanelSyncState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Tartarus Portal (Design 3, the mockup Matin picked): a deep navy header
// with the white wordmark + shield only (the status line moved next to
// the connect button), a clean WHITE body with simple server rows
// (v2rayNG's Config screen style, ping at the far right of each row:
// green up to 230 ms, red above it), a round floating connect button like stock v2rayNG/PattNG
// (a grey-blue circle at the bottom-right, play triangle / stop square
// — NOT a big round button in the middle) with the connection status
// pill beside it, and a standard Android bottom navigation bar.
private val TartarusNavy = Color(0xFF1E2A4A)
private val TartarusInk = Color(0xFF1A1D21)
private val TartarusMuted = Color(0xFF6B7280)
private val TartarusDivider = Color(0xFFE5E7EB)
private val TartarusOrange = Color(0xFFC77414)
private val TartarusGreen = Color(0xFF1E9E4A)
private val TartarusFab = Color(0xFF7C8DA6)
private val TartarusSelectedBg = Color(0xFFFFF3D6)
private val TartarusSearchBg = Color(0xFFF3F4F6)
private val TartarusSectionBg = Color(0xFFF3F4F6)
private val TartarusAlert = Color(0xFFB3261E)
private val TartarusDotOff = Color(0xFF9AA3B2)

private const val TAB_SERVERS = 0
private const val TAB_FREEGATE = 1
private const val TAB_MASQUE = 2
private const val TAB_CUSTOM = 3
private const val TAB_SETTINGS = 4

/**
 * Tartarus Portal home (Design 3).
 *
 * - Servers: the panel-fetched premium servers (the admin panel is the
 *   source of truth; [MainViewModel.refreshPanelServers] fetches it on
 *   launch). The panel serves each server's exact proxy URI, imported
 *   verbatim — no conversion.
 * - FreeGate: the panel's free VPN Gate servers, grouped by country with
 *   search and region filters. Tapping a row SELECTS it as the SoftEther
 *   connect target; the floating button connects it (see
 *   [TartarusSoftEther]; the native SoftEther protocol, over HTTPS/TLS
 *   on 443, is the FreeGate engine now — OpenVPN stays in the build as
 *   a fallback until SoftEther is verified on Matin's phone).
 * - Masque: a placeholder for MASQUE/WARP (no registration or connect
 *   flow yet).
 * - Custom Configs: the manually-added servers (the default group, so
 *   servers added by hand before this change stay here), with the stock
 *   add/import flow.
 * - Settings: every PattNG settings screen, reused as-is.
 *
 * Connect (stock PattNG model): the small floating button always acts on
 * the globally selected server — the Xray server on the Servers/Custom
 * tabs, the FreeGate server on the FreeGate tab — and stops whichever
 * engine is running. Only one engine runs at a time (MainActivity stops
 * Xray before SoftEther starts, and SoftEther before Xray starts).
 * Tapping a server row SELECTS it (highlighted, becomes the connect
 * target); the pencil icon opens the stock profile editor; the share
 * icon copies the server link. The status pill next to the connect
 * button shows the live state: Xray status + selected server + ping,
 * or the SoftEther state while FreeGate is the active engine. Tapping
 * the pill checks the connection (pings the selected server). Each
 * Xray tab also has a Test action that runs the stock delay test and
 * shows the latency in ms (green up to 230 ms, red above it, at the
 * far right of each row). The FreeGate tab has its own Test action
 * that measures every free server's ping FROM THIS DEVICE (a TCP
 * connect to each server's own endpoint) — the panel's ping comes from
 * VPN Gate's feed and says nothing about latency from Matin's phone.
 *
 * This screen only reads [MainViewModel] state and dispatches the same
 * [MainAction]s the stock main screen uses; the VPN/core path is
 * untouched. The stock [MainScreen] is kept intact (hidden, not deleted)
 * and still backs the TV launcher through [TvMainActivity].
 */
@Composable
fun TartarusHomeScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val panelStateFlow = remember {
        mainViewModel.serverGroupState(TartarusPanelSync.PANEL_GROUP_ID)
    }
    val panelState by panelStateFlow.collectAsStateWithLifecycle()
    val customStateFlow = remember {
        mainViewModel.serverGroupState(AppConfig.DEFAULT_SUBSCRIPTION_ID)
    }
    val customState by customStateFlow.collectAsStateWithLifecycle()
    val freeServers by mainViewModel.freeServers.collectAsStateWithLifecycle()
    val freeServerDevicePing by mainViewModel.freeServerDevicePing.collectAsStateWithLifecycle()
    val panelSyncState by mainViewModel.panelSyncState.collectAsStateWithLifecycle()
    val panelStatus by mainViewModel.panelStatus.collectAsStateWithLifecycle()
    val softEtherState by mainViewModel.softEtherState.collectAsStateWithLifecycle()
    val selectedFreeServerId by mainViewModel.selectedFreeServerId.collectAsStateWithLifecycle()
    val displayText = mainViewModel.formatStatus(uiState.status)
    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_SERVERS) }

    // Panel tab visibility: when the panel hides the tab the user is
    // on, fall back to Servers (always visible).
    val showFreeGateTab = panelStatus.appConfig.showFreeGate
    val showMasqueTab = panelStatus.appConfig.showMasque
    LaunchedEffect(showFreeGateTab, showMasqueTab) {
        if ((selectedTab == TAB_FREEGATE && !showFreeGateTab) ||
            (selectedTab == TAB_MASQUE && !showMasqueTab)
        ) {
            selectedTab = TAB_SERVERS
        }
    }

    val isSoftEtherActive = softEtherState is TartarusSoftEther.SoftEtherState.Connecting ||
        softEtherState is TartarusSoftEther.SoftEtherState.Connected
    val isAnyRunning = uiState.isRunning || isSoftEtherActive

    // Status pill text (shown next to the connect button, not in the
    // header): the SoftEther state while FreeGate is the active engine,
    // otherwise the Xray status + selected server + ping.
    val selectedRow = (panelState.rows + customState.rows)
        .firstOrNull { it.guid == uiState.selectedGuid }
    val statusText = when (val se = softEtherState) {
        is TartarusSoftEther.SoftEtherState.Connecting ->
            // Show the live SoftEther stage (TLS_HANDSHAKE /
            // PROTOCOL_HANDSHAKE / AUTHENTICATING / SESSION_SETUP / …)
            // after the server name: when a connect sticks, the stage
            // says where it is stuck instead of a bare "Connecting…".
            // The initial "CONNECTING" detail is the same word, so it
            // is not repeated.
            stringResource(R.string.tartarus_softether_connecting, se.serverName) +
                if (se.detail != "CONNECTING") " · ${se.detail}" else ""
        is TartarusSoftEther.SoftEtherState.Connected ->
            stringResource(R.string.tartarus_softether_connected, se.serverName)
        is TartarusSoftEther.SoftEtherState.Failed ->
            // The failure reason (error:<stage>, timeout:<stage>,
            // start-failed, …) is the diagnostic Matin reports.
            stringResource(R.string.tartarus_softether_failed) + " · ${se.detail}"
        else -> {
            val ping = selectedRow?.testDelayMillis?.takeIf { it > 0 }?.let {
                stringResource(R.string.server_test_delay_value, it)
            }
            listOfNotNull(displayText, selectedRow?.remarks, ping).joinToString(" • ")
        }
    }

    // When the VPN connects and the last panel refresh failed, retry the
    // fetch: tartarus.cv is usually reachable direct, but a filtered
    // line may only reach it once the VPN is up. Keyed
    // only on isAnyRunning, so a failed retry does not loop — it runs
    // once per connect, and the user can still tap Refresh by hand.
    LaunchedEffect(isAnyRunning) {
        if (isAnyRunning && panelSyncState == PanelSyncState.Failed) {
            mainViewModel.refreshPanelServers()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Navy header: shield + wordmark only (the status line moved
        // next to the connect button, so the header stays clean and
        // the title is never clipped by the status bar).
        TartarusNavyHeader(onlineUsers = panelStatus.onlineUsers)

        // Panel announcement + update banners under the header.
        TartarusPanelBanners(appConfig = panelStatus.appConfig)

        // Tab content fills the space above the bottom navigation; the
        // floating connect button sits at its bottom-right corner.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (selectedTab) {
                TAB_FREEGATE -> TartarusFreeGateTab(
                    freeServers = freeServers,
                    selectedId = selectedFreeServerId,
                    panelSyncState = panelSyncState,
                    devicePing = freeServerDevicePing,
                    softEtherState = softEtherState,
                    onSelect = { id -> mainViewModel.selectFreeServer(id) },
                    onRefresh = { mainViewModel.refreshPanelServers() },
                    onTest = { mainViewModel.testAllFreeServers() }
                )
                TAB_MASQUE -> TartarusMasqueTab()
                TAB_CUSTOM -> TartarusCustomTab(
                    rows = customState.rows,
                    selectedGuid = uiState.selectedGuid,
                    onAction = onAction
                )
                TAB_SETTINGS -> TartarusSettingsTab(onNavigate = onNavigate)
                else -> TartarusServersTab(
                    rows = panelState.rows,
                    selectedGuid = uiState.selectedGuid,
                    panelSyncState = panelSyncState,
                    licenseStatus = panelStatus.license,
                    onAction = onAction,
                    onRefresh = { mainViewModel.refreshPanelServers() },
                    onActivateLicense = { code -> mainViewModel.activateLicense(code) },
                    onRemoveLicense = { mainViewModel.removeLicense() }
                )
            }

            // Bottom row: the status pill (connection state + server +
            // ping, Matin's call — it lives here, next to the connect
            // button, so the ping is visible and never truncated away
            // in the header) and the small floating connect button,
            // like stock v2rayNG: a rounded square at the bottom-right,
            // above the bottom navigation. It always acts on the
            // globally selected server — stopping whichever engine is
            // running first.
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TartarusStatusPill(
                    statusText = statusText,
                    isRunning = isAnyRunning,
                    onClick = {
                        // "Tap to check connection": ping the selected
                        // server. FreeGate servers get the device TCP
                        // ping; Xray servers get the stock delay test.
                        if (selectedTab == TAB_FREEGATE) {
                            selectedFreeServerId?.let { mainViewModel.testFreeServerPing(it) }
                        } else {
                            onAction(MainAction.TestCurrentServer)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                TartarusFab(
                    isRunning = isAnyRunning,
                    onClick = {
                        when {
                            isSoftEtherActive -> onAction(MainAction.ToggleFreeGate)
                            uiState.isRunning -> onAction(MainAction.ToggleService)
                            selectedTab == TAB_FREEGATE -> onAction(MainAction.ToggleFreeGate)
                            else -> onAction(MainAction.ToggleService)
                        }
                    }
                )
            }
        }

        // Android bottom navigation: Servers / FreeGate / Masque /
        // Custom / Settings. Switching to Servers/Custom also points
        // the selected group at that tab's servers (the Test action
        // tests the selected group's servers).
        TartarusBottomNav(
            selectedTab = selectedTab,
            showFreeGateTab = showFreeGateTab,
            showMasqueTab = showMasqueTab,
            onSelect = { tab ->
                selectedTab = tab
                when (tab) {
                    TAB_SERVERS -> onAction(MainAction.SelectGroup(TartarusPanelSync.PANEL_GROUP_ID))
                    TAB_CUSTOM -> onAction(MainAction.SelectGroup(AppConfig.DEFAULT_SUBSCRIPTION_ID))
                }
            }
        )
    }
}

/** The navy header: a white shield, the wordmark, and the credit line
 * under it. The status line used to live here; it moved next to the
 * connect button ([TartarusStatusPill]) so the header stays clean and
 * the title is never clipped by the status bar (see
 * `statusBarsPadding` above). The credit line is Matin's promise to
 * Patterniha, the PattNG creator: Tartarus Portal is never published
 * without citing its source, so the credit sits always-visible under
 * the title on every tab. */
@Composable
private fun TartarusNavyHeader(
    onlineUsers: Int = 0,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(TartarusNavy)
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_privacy_24dp),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name).uppercase(Locale.ROOT),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                maxLines = 1
            )
            Text(
                text = stringResource(R.string.tartarus_based_on),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp,
                maxLines = 1
            )
        }
        // Online-users count from the panel heartbeat, small at the
        // header's far side; hidden until the first count arrives.
        if (onlineUsers > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(TartarusGreen)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.tartarus_online_users, onlineUsers),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Panel banners under the header: the announcement Matin set in the
 * panel (plain text), and an update prompt when the panel's
 * latest_version is newer than this build — tapping it opens the
 * panel's update_url. Both hide themselves when unset.
 */
@Composable
private fun TartarusPanelBanners(appConfig: TartarusPanelSync.TartarusAppConfig) {
    val context = LocalContext.current
    if (appConfig.announcement.isNotBlank()) {
        Text(
            text = appConfig.announcement,
            color = TartarusInk,
            fontSize = 13.sp,
            modifier = Modifier
                .fillMaxWidth()
                .background(TartarusSelectedBg)
                .padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
    if (appConfig.update_url.isNotBlank() &&
        TartarusPanelSync.isNewerVersion(appConfig.latest_version, BuildConfig.VERSION_NAME)
    ) {
        Text(
            text = stringResource(
                R.string.tartarus_update_available,
                appConfig.latest_version
            ),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .background(TartarusOrange)
                .clickable {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(appConfig.update_url))
                        )
                    }
                }
                .padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
}

/**
 * The connection status next to the connect button (Matin's call): a
 * dark pill with the live state — dot + status + server + ping — so
 * the ping is visible and never truncated away in the header. Tapping
 * it checks the connection: it runs the ping test on the selected
 * server (the stock delay test for Xray servers, the device TCP ping
 * for a FreeGate server).
 */
@Composable
private fun TartarusStatusPill(
    statusText: String,
    isRunning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(TartarusNavy)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (isRunning) TartarusGreen else TartarusDotOff)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = statusText,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * The floating connect button: round, like stock v2rayNG (and the
 * reference fork Matin showed) — a grey-blue circle with a white play
 * triangle when disconnected and the stop square when connected.
 */
@Composable
private fun TartarusFab(
    isRunning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.size(64.dp),
        shape = CircleShape,
        containerColor = TartarusFab,
        contentColor = Color.White,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp)
    ) {
        Icon(
            painter = painterResource(
                if (isRunning) R.drawable.ic_stop_24dp else R.drawable.ic_play_24dp
            ),
            contentDescription = stringResource(
                if (isRunning) R.string.acc_stop else R.string.acc_start
            ),
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
    }
}

/** The Android bottom navigation bar with the five Tartarus tabs. */
@Composable
private fun TartarusBottomNav(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    showFreeGateTab: Boolean = true,
    showMasqueTab: Boolean = true,
    modifier: Modifier = Modifier
) {
    // Plain Row bottom nav (not Material3 NavigationBar): NavigationBarItem
    // does not resolve against this project's Material3 setup, so the five
    // tabs are plain weighted items with the same look.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        TartarusNavItem(
            tab = TAB_SERVERS,
            labelRes = R.string.tartarus_tab_servers,
            iconRes = R.drawable.ic_subscriptions_24dp,
            selectedTab = selectedTab,
            onSelect = onSelect
        )
        if (showFreeGateTab) {
            TartarusNavItem(
                tab = TAB_FREEGATE,
                labelRes = R.string.tartarus_tab_freegate,
                iconRes = R.drawable.ic_privacy_24dp,
                selectedTab = selectedTab,
                onSelect = onSelect
            )
        }
        if (showMasqueTab) {
            TartarusNavItem(
                tab = TAB_MASQUE,
                labelRes = R.string.tartarus_tab_masque,
                iconRes = R.drawable.ic_lock_24dp,
                selectedTab = selectedTab,
                onSelect = onSelect
            )
        }
        TartarusNavItem(
            tab = TAB_CUSTOM,
            labelRes = R.string.tartarus_tab_custom,
            iconRes = R.drawable.ic_edit_24dp,
            selectedTab = selectedTab,
            onSelect = onSelect
        )
        TartarusNavItem(
            tab = TAB_SETTINGS,
            labelRes = R.string.title_settings,
            iconRes = R.drawable.ic_settings_24dp,
            selectedTab = selectedTab,
            onSelect = onSelect
        )
    }
}

@Composable
private fun RowScope.TartarusNavItem(
    tab: Int,
    labelRes: Int,
    iconRes: Int,
    selectedTab: Int,
    onSelect: (Int) -> Unit
) {
    val selected = selectedTab == tab
    val color = if (selected) TartarusNavy else TartarusMuted
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .clickable { onSelect(tab) }
            .padding(vertical = 8.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = color
        )
        Text(
            text = stringResource(labelRes),
            fontSize = 12.sp,
            color = color
        )
    }
}

/**
 * Servers tab: the panel (premium) server list in white rows. Tapping a
 * row SELECTS that server (the connect target) — nothing more: premium
 * servers are private, so their address and protocol are never shown
 * and there is no edit or share button (sharing would leak the
 * config). Test runs the stock delay test on this tab's servers and
 * shows the latency in ms on each row.
 */
@Composable
private fun TartarusServersTab(
    rows: List<ServerRowUiModel>,
    selectedGuid: String?,
    panelSyncState: PanelSyncState,
    licenseStatus: TartarusPanelSync.LicenseStatus,
    onAction: (MainAction) -> Unit,
    onRefresh: () -> Unit,
    onActivateLicense: (String) -> Unit,
    onRemoveLicense: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tartarus_tab_servers),
                color = TartarusInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.tartarus_test),
                color = TartarusNavy,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { onAction(MainAction.TestAllServers) }
                    .padding(end = 16.dp)
            )
            if (panelSyncState == PanelSyncState.Refreshing) {
                Text(
                    text = stringResource(R.string.tartarus_panel_refreshing),
                    color = TartarusMuted,
                    fontSize = 12.sp
                )
            } else {
                Text(
                    text = stringResource(R.string.tartarus_refresh),
                    color = TartarusNavy,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onRefresh)
                )
            }
        }
        if (panelSyncState == PanelSyncState.Failed) {
            Text(
                text = stringResource(R.string.tartarus_panel_refresh_failed),
                color = TartarusAlert,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            )
        }

        // License card: without a valid code the panel serves only its
        // free-tier premium servers; entering a code unlocks the rest.
        TartarusLicenseCard(
            licenseStatus = licenseStatus,
            onActivateLicense = onActivateLicense,
            onRemoveLicense = onRemoveLicense
        )

        if (rows.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.tartarus_no_servers),
                    color = TartarusMuted,
                    fontSize = 15.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                // The floating button covers the bottom-right corner;
                // the padding lets the last row scroll above it.
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(rows, key = { it.guid }) { row ->
                    TartarusServerRow(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        onSelect = { guid -> onAction(MainAction.SelectServer(guid)) },
                        // Premium servers are private: no edit, no share.
                        isPrivate = true
                    )
                }
            }
        }
    }
}

/**
 * The Premium tab's license card. Invalid/no code: explains that only
 * the free servers are visible and offers a code field + Activate
 * (saving the code refreshes from the panel, whose verdict then shows
 * here). Valid: shows the license label/expiry and a remove action.
 */
@Composable
private fun TartarusLicenseCard(
    licenseStatus: TartarusPanelSync.LicenseStatus,
    onActivateLicense: (String) -> Unit,
    onRemoveLicense: () -> Unit
) {
    var code by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF9FAFB))
            .border(1.dp, TartarusDivider, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (licenseStatus.valid) {
            val label = licenseStatus.label?.takeIf { it.isNotBlank() }
            Text(
                text = if (label != null) {
                    stringResource(R.string.tartarus_license_active_named, label)
                } else {
                    stringResource(R.string.tartarus_license_active)
                },
                color = TartarusGreen,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            licenseStatus.expiresAt?.let { expiresAt ->
                val date = remember(expiresAt) {
                    SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(expiresAt))
                }
                Text(
                    text = stringResource(R.string.tartarus_license_expires, date),
                    color = TartarusMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Text(
                text = stringResource(R.string.tartarus_license_remove),
                color = TartarusAlert,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable(onClick = onRemoveLicense)
                    .padding(top = 8.dp)
            )
        } else {
            Text(
                text = stringResource(R.string.tartarus_license_locked_title),
                color = TartarusInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(R.string.tartarus_license_locked_hint),
                color = TartarusMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = code,
                    onValueChange = { code = it },
                    placeholder = {
                        Text(text = stringResource(R.string.tartarus_license_code_hint))
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = TartarusSearchBg,
                        unfocusedContainerColor = TartarusSearchBg,
                        disabledContainerColor = TartarusSearchBg,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = TartarusNavy
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.tartarus_license_activate),
                    color = if (code.isBlank()) TartarusMuted else TartarusNavy,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable(enabled = code.isNotBlank()) {
                            onActivateLicense(code)
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
            }
        }
    }
}

/**
 * FreeGate tab: the panel's free VPN Gate servers, categorized by
 * country (تفکیک سازی) with a search field and region filters. Each
 * country is a section (flag + country name + count), fastest server
 * first. Tapping a row SELECTS it as the OpenVPN connect target — the
 * rows never open an editor (free servers have nothing to edit).
 */
@Composable
private fun TartarusFreeGateTab(
    freeServers: List<TartarusPanelSync.FreeServer>,
    selectedId: String?,
    panelSyncState: PanelSyncState,
    devicePing: Map<String, Long>,
    softEtherState: TartarusSoftEther.SoftEtherState,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onTest: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    // -1 = all regions; otherwise the FreeGateRegion ordinal.
    var regionOrdinal by rememberSaveable { mutableIntStateOf(-1) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    val region = FreeGateRegion.entries.getOrNull(regionOrdinal)
    val groups = remember(freeServers, query, region) {
        TartarusFreeGate.groupFreeServers(freeServers, query, region)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(text = stringResource(R.string.tartarus_freegate_search)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search_24dp),
                    contentDescription = null,
                    tint = TartarusMuted
                )
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = TartarusSearchBg,
                unfocusedContainerColor = TartarusSearchBg,
                disabledContainerColor = TartarusSearchBg,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = TartarusNavy
            ),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TartarusChip(
                labelRes = R.string.tartarus_freegate_all,
                selected = region == null,
                onClick = { regionOrdinal = -1 }
            )
            FreeGateRegion.entries.forEach { entry ->
                TartarusChip(
                    labelRes = tartarusRegionLabelRes(entry),
                    selected = region == entry,
                    onClick = { regionOrdinal = entry.ordinal }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tartarus_tab_freegate),
                color = TartarusInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            // Test measures every FreeGate server's ping FROM THIS DEVICE
            // (a TCP connect to each server's own endpoint) — the panel's
            // ping comes from VPN Gate's feed and says nothing about
            // latency from Matin's phone.
            Text(
                text = stringResource(R.string.tartarus_test),
                color = TartarusNavy,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable(onClick = onTest)
                    .padding(end = 16.dp)
            )
            // Diagnostics opens the SoftEther log screen (build 26):
            // build 25 (full-duplex) did NOT fix the stall, so instead
            // of another blind fix Matin copies the module's own log
            // lines from here and sends them to Muse.
            Text(
                text = stringResource(R.string.tartarus_diagnostics),
                color = TartarusNavy,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable(onClick = { showDiagnostics = true })
                    .padding(end = 16.dp)
            )
            if (panelSyncState == PanelSyncState.Refreshing) {
                Text(
                    text = stringResource(R.string.tartarus_panel_refreshing),
                    color = TartarusMuted,
                    fontSize = 12.sp
                )
            } else {
                Text(
                    text = stringResource(R.string.tartarus_refresh),
                    color = TartarusNavy,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onRefresh)
                )
            }
        }
        if (panelSyncState == PanelSyncState.Failed) {
            Text(
                text = stringResource(R.string.tartarus_panel_refresh_failed),
                color = TartarusAlert,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            )
        }

        if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(
                        if (freeServers.isEmpty()) R.string.tartarus_no_servers
                        else R.string.tartarus_freegate_no_match
                    ),
                    color = TartarusMuted,
                    fontSize = 15.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                // The floating button covers the bottom-right corner;
                // the padding lets the last row scroll above it.
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                groups.forEach { group ->
                    stickyHeader(key = group.countryCode) {
                        TartarusCountryHeader(group = group)
                    }
                    items(group.servers, key = { it.id }) { server ->
                        TartarusFreeServerRow(
                            server = server,
                            isSelected = server.id == selectedId,
                            devicePingMs = devicePing[server.id],
                            onSelect = onSelect
                        )
                    }
                }
            }
        }
    }
    if (showDiagnostics) {
        TartarusDiagnosticsDialog(
            softEtherState = softEtherState,
            onClose = { showDiagnostics = false }
        )
    }
}

/**
 * SoftEther diagnostics dialog (build 26): shows the module's own log
 * lines plus the exact config this build uses, so Matin can copy the
 * whole text and send it to Muse. Build 25 (full-duplex) did NOT fix
 * the stall, so this is the diagnostic step, not another blind fix.
 * Collection runs on Dispatchers.IO (logcat is a subprocess read);
 * the dialog re-collects when the SoftEther state changes or Refresh
 * is tapped. Copy puts the text on the clipboard and toasts.
 */
@Composable
private fun TartarusDiagnosticsDialog(
    softEtherState: TartarusSoftEther.SoftEtherState,
    onClose: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var refreshKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(softEtherState, refreshKey) {
        text = withContext(Dispatchers.IO) {
            TartarusDiagnostics.collect(softEtherState)
        }
    }
    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.tartarus_diagnostics_title),
                color = TartarusInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TartarusSearchBg)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                Text(
                    text = text,
                    color = TartarusInk,
                    fontSize = 11.sp
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(text))
                        Toast.makeText(
                            context,
                            context.getString(R.string.tartarus_diagnostics_copied),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.tartarus_diagnostics_copy),
                        color = TartarusNavy,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(onClick = { refreshKey++ }) {
                    Text(
                        text = stringResource(R.string.tartarus_diagnostics_refresh),
                        color = TartarusNavy,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) {
                    Text(
                        text = stringResource(R.string.tartarus_diagnostics_close),
                        color = TartarusNavy,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun tartarusRegionLabelRes(region: FreeGateRegion): Int = when (region) {
    FreeGateRegion.EUROPE -> R.string.tartarus_region_europe
    FreeGateRegion.ASIA -> R.string.tartarus_region_asia
    FreeGateRegion.AMERICAS -> R.string.tartarus_region_americas
    FreeGateRegion.AFRICA -> R.string.tartarus_region_africa
    FreeGateRegion.OCEANIA -> R.string.tartarus_region_oceania
    FreeGateRegion.OTHER -> R.string.tartarus_region_other
}

@Composable
private fun TartarusChip(
    labelRes: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) TartarusNavy else Color.White)
            .border(
                1.dp,
                if (selected) TartarusNavy else TartarusDivider,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(labelRes),
            color = if (selected) Color.White else TartarusInk,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** One FreeGate country section header: flag + country name + count. */
@Composable
private fun TartarusCountryHeader(group: TartarusFreeGate.FreeGateCountryGroup) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TartarusSectionBg)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = TartarusFreeGate.countryFlagEmoji(group.countryCode),
            fontSize = 18.sp,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = group.country,
            color = TartarusInk,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = stringResource(R.string.tartarus_freegate_count, group.servers.size),
            color = TartarusMuted,
            fontSize = 13.sp
        )
    }
}

/**
 * Custom Configs tab: the manually-added servers (the default group).
 * The + button opens the stock add/import flow. Tapping a row SELECTS
 * that server, so it can be connected with the floating button. The
 * pencil icon opens the stock profile editor, so every PattNG
 * per-server option is available. Test runs the stock delay test on
 * this tab's servers.
 */
@Composable
private fun TartarusCustomTab(
    rows: List<ServerRowUiModel>,
    selectedGuid: String?,
    onAction: (MainAction) -> Unit
) {
    var showImportMenu by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tartarus_tab_custom),
                color = TartarusInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.tartarus_test),
                color = TartarusNavy,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { onAction(MainAction.TestAllServers) }
                    .padding(end = 16.dp)
            )
            Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                IconButton(onClick = { showImportMenu = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add_24dp),
                        contentDescription = stringResource(R.string.acc_add),
                        tint = TartarusNavy
                    )
                }
                DropdownMenu(
                    expanded = showImportMenu,
                    onDismissRequest = { showImportMenu = false }
                ) {
                    ImportMenuContent(
                        onAction = { action ->
                            showImportMenu = false
                            onAction(action)
                        }
                    )
                }
            }
        }

        if (rows.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.tartarus_no_servers),
                        color = TartarusMuted,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.tartarus_custom_empty_hint),
                        color = TartarusMuted,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                // The floating button covers the bottom-right corner;
                // the padding lets the last row scroll above it.
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(rows, key = { it.guid }) { row ->
                    TartarusServerRow(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        onSelect = { guid -> onAction(MainAction.SelectServer(guid)) },
                        onEdit = { guid, profile -> onAction(MainAction.EditServer(guid, profile)) },
                        onShare = { guid -> onAction(MainAction.ShareClipboard(guid)) }
                    )
                }
            }
        }
    }
}

/**
 * Settings tab: every PattNG settings screen, reused as-is through the
 * stock [MainDestination]s. Tapping a row opens that screen; nothing
 * here is rebuilt.
 */
@Composable
private fun TartarusSettingsTab(onNavigate: (MainDestination) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.title_settings),
            color = TartarusInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp)
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            items(drawerItems, key = { it.name }) { destination ->
                TartarusSettingsRow(
                    destination = destination,
                    onClick = { onNavigate(destination) }
                )
            }
        }
    }
}

@Composable
private fun TartarusSettingsRow(
    destination: MainDestination,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF9FAFB))
            .border(1.dp, TartarusDivider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(destination.iconRes),
                contentDescription = null,
                tint = TartarusNavy,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(destination.labelRes),
                color = TartarusInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "›",
                color = TartarusNavy,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Masque tab (placeholder): a short note only. The floating button is
 * the connect control now, so this tab must not show a second, no-op
 * connect button. WARP registration and the Masque connect flow are a
 * separate next step.
 */
@Composable
private fun TartarusMasqueTab() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.tartarus_masque_soon),
            color = TartarusMuted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
        )
    }
}

/**
 * A white server row (Servers / Custom tabs), in the mockup's style:
 * name, address, then the protocol in orange with the ping in green on
 * the right; share and edit icons on the right. Tapping the row SELECTS
 * the server (the connect target); the pencil opens the stock profile
 * editor; the share icon copies the server link. No delete button: the
 * stock flow deletes only after a confirm dialog, which this screen
 * does not build — and panel servers are managed by the panel anyway.
 */
/**
 * A server row: name, then the address/description and the protocol +
 * ping. Tapping SELECTS it as the connect target; the pencil icon opens
 * the stock profile editor; the share icon copies the server link.
 * The selected row is unmistakable: a warm gold background plus a gold
 * check at the far right.
 *
 * [isPrivate] is for the panel (premium) servers: the user picks one,
 * but the address and protocol are never shown and the row cannot be
 * edited or shared (sharing would leak the config). Custom servers
 * keep the full detail + edit + share.
 */
@Composable
private fun TartarusServerRow(
    row: ServerRowUiModel,
    isSelected: Boolean,
    onSelect: ((String) -> Unit)?,
    onEdit: ((String, ProfileItem) -> Unit)? = null,
    onShare: ((String) -> Unit)? = null,
    isPrivate: Boolean = false
) {
    val pingText = if (row.testDelayMillis == 0L) {
        ""
    } else {
        stringResource(R.string.server_test_delay_value, row.testDelayMillis)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) TartarusSelectedBg else Color.White)
            .then(
                if (onSelect != null) {
                    Modifier.clickable { onSelect(row.guid) }
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.remarks,
                    color = TartarusInk,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isPrivate && row.statistics.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = row.statistics,
                        color = TartarusMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (row.typeDescription.isNotBlank() || pingText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isPrivate) {
                            Text(
                                text = row.typeDescription,
                                color = TartarusOrange,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        if (pingText.isNotEmpty()) {
                            Text(
                                text = pingText,
                                // Matin's call: green up to 230 ms, red
                                // above it (no yellow — it reads badly).
                                color = if (row.testDelayMillis > 230) TartarusAlert else TartarusGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            if (!isPrivate && onShare != null) {
                IconButton(
                    onClick = { onShare(row.guid) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share_24dp),
                        contentDescription = stringResource(R.string.tartarus_share_server),
                        tint = TartarusMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (!isPrivate && onEdit != null) {
                IconButton(
                    onClick = { onEdit(row.guid, row.profile) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit_24dp),
                        contentDescription = stringResource(R.string.acc_edit),
                        tint = TartarusMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (isSelected) {
                Icon(
                    painter = painterResource(R.drawable.ic_fab_check),
                    // Decorative: the gold background already marks the
                    // selection, and the pill names the selected server.
                    contentDescription = null,
                    tint = TartarusOrange,
                    modifier = Modifier
                        .size(36.dp)
                        .padding(7.dp)
                )
            }
        }
        HorizontalDivider(color = TartarusDivider, thickness = 1.dp)
    }
}

/**
 * A free VPN Gate server row: flag, name, country • OpenVPN transport,
 * then the score in orange with the ping on the right. The ping is the
 * device-measured one when a test ran (green up to 230 ms, red above),
 * otherwise the panel's ping from VPN Gate's feed. Tapping SELECTS it
 * as the OpenVPN connect target; there is no editor.
 */
@Composable
private fun TartarusFreeServerRow(
    server: TartarusPanelSync.FreeServer,
    isSelected: Boolean,
    devicePingMs: Long?,
    onSelect: (String) -> Unit
) {
    // Device-measured ping wins over the panel ping: the panel's value
    // comes from VPN Gate's feed (their network), not Matin's phone.
    val pingMs = devicePingMs ?: server.ping?.toLong()
    val pingText = pingMs?.let {
        stringResource(R.string.server_test_delay_value, it)
    }.orEmpty()
    val scoreText = server.score?.let {
        stringResource(R.string.tartarus_freegate_score, it)
    }.orEmpty()
    val transport = listOfNotNull(
        "OpenVPN",
        server.proto?.takeIf { it.isNotBlank() }
    ).joinToString(" ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) TartarusSelectedBg else Color.White)
            .clickable { onSelect(server.id) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = TartarusFreeGate.countryFlagEmoji(server.countryCode),
                fontSize = 28.sp,
                modifier = Modifier.padding(end = 12.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.name,
                    color = TartarusInk,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        server.country.takeIf { it.isNotBlank() },
                        transport
                    ).joinToString(" • "),
                    color = TartarusMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (scoreText.isNotEmpty() || pingText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (scoreText.isNotEmpty()) {
                            Text(
                                text = scoreText,
                                color = TartarusOrange,
                                fontSize = 13.sp,
                                maxLines = 1,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (pingText.isNotEmpty()) {
                            Text(
                                text = pingText,
                                // Matin's call: green up to 230 ms, red
                                // above it (no yellow — it reads badly).
                                color = if ((pingMs ?: 0) > 230) TartarusAlert else TartarusGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            if (isSelected) {
                Icon(
                    painter = painterResource(R.drawable.ic_fab_check),
                    // Decorative: the gold background already marks the
                    // selection.
                    contentDescription = null,
                    tint = TartarusOrange,
                    modifier = Modifier
                        .size(36.dp)
                        .padding(7.dp)
                )
            }
        }
        HorizontalDivider(color = TartarusDivider, thickness = 1.dp)
    }
}
