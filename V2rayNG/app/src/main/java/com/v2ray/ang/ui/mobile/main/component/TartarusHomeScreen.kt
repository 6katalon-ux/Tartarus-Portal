package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.TartarusPanelSync
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel
import com.v2ray.ang.vm.PanelSyncState
import java.util.Locale

// Tartarus Portal (Design 1, "Hell Gate") palette: pure black, molten lava and gold.
private val TartarusGold = Color(0xFFD9A441)
private val TartarusGoldBright = Color(0xFFFFC46B)
private val TartarusLava = Color(0xFFFF6A00)
private val TartarusCardBg = Color(0xFF171310)
private val TartarusCardBorder = Color(0xFF6B4F1D)
private val TartarusMuted = Color(0xFF9C8F7A)
private val TartarusTitle = Color(0xFFF5E9D0)
private val TartarusBlack = Color(0xFF000000)
private val TartarusInnerBlack = Color(0xFF0B0908)
private val TartarusAlert = Color(0xFFD98A8A)

private const val TAB_SERVERS = 0
private const val TAB_FREEGATE = 1
private const val TAB_MASQUE = 2
private const val TAB_CUSTOM = 3
private const val TAB_SETTINGS = 4

/**
 * Tartarus Portal minimal home: the gold wordmark, a tab row (Servers / FreeGate / Masque /
 * Custom / Settings), the tab content, and a shared bottom connect section.
 *
 * - Servers: the panel-fetched premium servers (the admin panel is the source of truth;
 *   [MainViewModel.refreshPanelServers] fetches it on launch). The panel serves each
 *   server's exact proxy URI, imported verbatim — no conversion.
 * - FreeGate: the panel's free VPN Gate servers, list only (no OpenVPN engine yet, so its
 *   cards do not connect).
 * - Masque: a placeholder for MASQUE/WARP (no registration or connect flow yet).
 * - Custom Configs: the manually-added servers (the default group, so servers added by hand
 *   before this change stay here), with the stock add/import flow.
 * - Settings: every PattNG settings screen, reused as-is.
 *
 * Connect (stock PattNG model): the big lava-ring Connect button and the connection status
 * line live in a shared bottom section, visible on EVERY tab — pick a server in any tab
 * and connect with the bottom control, exactly like the stock main screen's bottom bar.
 * Tapping a server card SELECTS it (gold dot, becomes the connect target); the pencil
 * icon on the card opens the stock profile editor. The status line is tappable while
 * connected: it tests the current server, as in stock PattNG. Each server tab also has
 * a Test action that runs the stock delay test on that tab's servers and shows the
 * latency in ms on each card.
 *
 * This screen only reads [MainViewModel] state and dispatches the same [MainAction]s the
 * stock main screen uses; the VPN/core path is untouched. The stock [MainScreen] is kept
 * intact (hidden, not deleted) and still backs the TV launcher through [TvMainActivity].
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
    val panelSyncState by mainViewModel.panelSyncState.collectAsStateWithLifecycle()
    val displayText = mainViewModel.formatStatus(uiState.status)
    val isRunning = uiState.isRunning
    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_SERVERS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TartarusBlack)
            // The status line at the bottom was half cut off by the system
            // navigation bar on gesture-navigation phones; the nav-bar inset
            // keeps every line above it.
            .navigationBarsPadding()
    ) {
        // Gold wordmark.
        Text(
            text = stringResource(R.string.app_name).uppercase(Locale.ROOT),
            color = TartarusGold,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Serif,
            letterSpacing = 6.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp)
        )
        TartarusWordmarkDivider()

        // Tab row: Servers / FreeGate / Masque / Custom / Settings.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp)
        ) {
            TartarusTab(
                labelRes = R.string.tartarus_tab_servers,
                selected = selectedTab == TAB_SERVERS,
                onClick = {
                    selectedTab = TAB_SERVERS
                    // Manual adds target the selected group; point it at the
                    // panel group while this tab is showing.
                    onAction(MainAction.SelectGroup(TartarusPanelSync.PANEL_GROUP_ID))
                },
                modifier = Modifier.weight(1f)
            )
            TartarusTab(
                labelRes = R.string.tartarus_tab_freegate,
                selected = selectedTab == TAB_FREEGATE,
                onClick = { selectedTab = TAB_FREEGATE },
                modifier = Modifier.weight(1f)
            )
            TartarusTab(
                labelRes = R.string.tartarus_tab_masque,
                selected = selectedTab == TAB_MASQUE,
                onClick = { selectedTab = TAB_MASQUE },
                modifier = Modifier.weight(1f)
            )
            TartarusTab(
                labelRes = R.string.tartarus_tab_custom,
                selected = selectedTab == TAB_CUSTOM,
                onClick = {
                    selectedTab = TAB_CUSTOM
                    // Manual adds target the selected group; point it at the
                    // default group (the manually-added servers) here.
                    onAction(MainAction.SelectGroup(AppConfig.DEFAULT_SUBSCRIPTION_ID))
                },
                modifier = Modifier.weight(1f)
            )
            TartarusTab(
                labelRes = R.string.title_settings,
                selected = selectedTab == TAB_SETTINGS,
                onClick = { selectedTab = TAB_SETTINGS },
                modifier = Modifier.weight(1f)
            )
        }

        // Tab content fills the space above the shared bottom connect section.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (selectedTab) {
                TAB_FREEGATE -> TartarusFreeGateTab(freeServers = freeServers)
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
                    onAction = onAction,
                    onRefresh = { mainViewModel.refreshPanelServers() }
                )
            }
        }

        // Shared bottom connect section, visible on EVERY tab: the lava-ring
        // Connect/Disconnect button and the status line. The user picks a
        // server in any tab and connects here — the stock PattNG model, where
        // the bottom bar always acts on the globally selected server.
        TartarusBottomConnect(
            isRunning = isRunning,
            displayText = displayText,
            onToggle = { onAction(MainAction.ToggleService) },
            onTestCurrent = { onAction(MainAction.TestCurrentServer) }
        )
    }
}

/**
 * The shared bottom connect section: the big lava-ring Connect/Disconnect button, the
 * Connect/Disconnect label, and the connection status line. Tapping the status line
 * while connected tests the current server (stock PattNG: the bottom bar's track tap
 * is [MainAction.TestCurrentServer]).
 */
@Composable
private fun TartarusBottomConnect(
    isRunning: Boolean,
    displayText: String,
    onToggle: () -> Unit,
    onTestCurrent: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TartarusConnectButton(
            isRunning = isRunning,
            onClick = onToggle,
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(
            text = stringResource(
                if (isRunning) R.string.tartarus_disconnect else R.string.tartarus_connect
            ),
            color = TartarusGoldBright,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
        )
        TartarusStatusLine(
            displayText = displayText,
            isRunning = isRunning,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onTestCurrent)
                .padding(top = 12.dp, bottom = 18.dp)
        )
    }
}

@Composable
private fun TartarusTab(
    labelRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(labelRes),
            color = if (selected) TartarusGoldBright else TartarusMuted,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(2.dp)
                .background(if (selected) TartarusGold else Color.Transparent)
        )
    }
}

/** The thin gold rule under the wordmark, with a small bright centre, as in the mockup. */
@Composable
private fun TartarusWordmarkDivider() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(1.dp)
                .background(TartarusGold.copy(alpha = 0.6f))
        )
        Box(
            modifier = Modifier
                .padding(horizontal = 6.dp)
                .size(6.dp)
                .rotate(45f)
                .background(TartarusGoldBright)
        )
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(1.dp)
                .background(TartarusGold.copy(alpha = 0.6f))
        )
    }
}

/**
 * Servers tab: the panel server list. The Connect button and status line live in the
 * shared bottom section now. Tapping a card SELECTS that server (the connect target);
 * the pencil icon opens the stock profile editor. Test runs the stock delay test on
 * this tab's servers and shows the latency in ms on each card.
 */
@Composable
private fun TartarusServersTab(
    rows: List<ServerRowUiModel>,
    selectedGuid: String?,
    panelSyncState: PanelSyncState,
    onAction: (MainAction) -> Unit,
    onRefresh: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tartarus_servers),
                color = TartarusGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.tartarus_test),
                color = TartarusGold,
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
                    color = TartarusGold,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(rows, key = { it.guid }) { row ->
                    TartarusServerCard(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        onSelect = { guid -> onAction(MainAction.SelectServer(guid)) },
                        onEdit = { guid, profile -> onAction(MainAction.EditServer(guid, profile)) }
                    )
                }
            }
        }
    }
}

/**
 * FreeGate tab: the panel's free VPN Gate servers in the same dark-card style. The cards
 * are not clickable: the OpenVPN engine is a separate next step, so tapping a free server
 * must not start the Xray connect path.
 */
@Composable
private fun TartarusFreeGateTab(freeServers: List<TartarusPanelSync.FreeServer>) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.tartarus_servers),
            color = TartarusGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 3.sp,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp)
        )
        if (freeServers.isEmpty()) {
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(freeServers, key = { it.id }) { server ->
                    TartarusFreeServerCard(server = server)
                }
            }
        }
    }
}

/**
 * Custom Configs tab: the manually-added servers (the default group). The + button opens
 * the stock add/import flow. Tapping a card SELECTS that server, so it can be connected
 * with the shared bottom button — this is what was broken before (tap opened the
 * editor, so a Custom server could never be connected). The pencil icon on the card
 * opens the stock profile editor, so every PattNG per-server option is available.
 * Test runs the stock delay test on this tab's servers. This tab is separate from the
 * Servers tab, which shows only the panel-fetched servers.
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
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tartarus_tab_custom).uppercase(Locale.ROOT),
                color = TartarusGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.tartarus_test),
                color = TartarusGold,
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
                        tint = TartarusGoldBright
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(rows, key = { it.guid }) { row ->
                    TartarusServerCard(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        onSelect = { guid -> onAction(MainAction.SelectServer(guid)) },
                        onEdit = { guid, profile -> onAction(MainAction.EditServer(guid, profile)) }
                    )
                }
            }
        }
    }
}

/**
 * Settings tab: every PattNG settings screen, reused as-is through the stock
 * [MainDestination]s. Tapping a row opens that screen; nothing here is rebuilt.
 */
@Composable
private fun TartarusSettingsTab(onNavigate: (MainDestination) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.title_settings).uppercase(Locale.ROOT),
            color = TartarusGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 3.sp,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp)
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
            .background(TartarusCardBg)
            .border(1.dp, TartarusCardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(destination.iconRes),
                contentDescription = null,
                tint = TartarusGold,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(destination.labelRes),
                color = TartarusTitle,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "›",
                color = TartarusGold,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Masque tab (placeholder): a short note only. The shared bottom section is the
 * connect control now, so this tab must not show a second, no-op connect button.
 * WARP registration and the Masque connect flow are a separate next step.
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
 * The big circular Connect button: a molten-lava ring around a dark core, with a gold
 * flame for Connect and the stock stop glyph for Disconnect. The ring is a lava disc
 * behind a smaller dark disc (so the ring is an exact 16dp), with a bright inner edge
 * between the lava and the core and a soft lava halo outside; the sweep gradient uses
 * uneven colour stops so the ring reads as cracked, glowing lava rather than a flat
 * orange gradient. No animation: the polish is in the ring, the flame and the glow.
 */
@Composable
private fun TartarusConnectButton(
    isRunning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lavaRing = Brush.sweepGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFFFF8C1A),
            0.12f to Color(0xFFFF4500),
            0.28f to Color(0xFFFFC46B),
            0.45f to Color(0xFFB81F00),
            0.62f to Color(0xFFFF7A1A),
            0.80f to Color(0xFFFFD27A),
            1.00f to Color(0xFFFF8C1A)
        )
    )
    Box(
        modifier = modifier
            .size(268.dp)
            .background(
                brush = Brush.radialGradient(
                    listOf(
                        TartarusLava.copy(alpha = 0.35f),
                        TartarusLava.copy(alpha = 0.12f),
                        Color.Transparent
                    )
                ),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        // Lava disc (232dp); the dark core (200dp) centred on top leaves a 16dp ring.
        Box(
            modifier = Modifier
                .size(232.dp)
                .clip(CircleShape)
                .background(lavaRing)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .clip(CircleShape)
                    .background(TartarusInnerBlack)
                    // Bright inner edge between the lava and the dark core.
                    .border(2.dp, Color(0xFFFFB84D), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isRunning) {
                    Icon(
                        painter = painterResource(R.drawable.ic_stop_24dp),
                        contentDescription = stringResource(R.string.acc_stop),
                        tint = TartarusGoldBright,
                        modifier = Modifier.size(64.dp)
                    )
                } else {
                    // The gold flame artwork (untinted: it carries its own gold).
                    Image(
                        painter = painterResource(R.drawable.ic_tartarus_flame),
                        contentDescription = stringResource(R.string.acc_start),
                        modifier = Modifier.size(96.dp)
                    )
                }
            }
        }
    }
}

/**
 * A server card. Stock PattNG behaviour: tapping the card SELECTS the server (the
 * connect target); the pencil icon opens the stock profile editor. The latency from
 * the stock delay test shows on the second line when a test has run.
 */
@Composable
private fun TartarusServerCard(
    row: ServerRowUiModel,
    isSelected: Boolean,
    onSelect: ((String) -> Unit)?,
    onEdit: ((String, ProfileItem) -> Unit)? = null
) {
    val pingText = if (row.testDelayMillis == 0L) {
        ""
    } else {
        stringResource(R.string.server_test_delay_value, row.testDelayMillis)
    }
    // Second line, as in the mockup: location • type • ping.
    val detailLine = listOfNotNull(
        row.statistics.takeIf { it.isNotBlank() },
        row.typeDescription.takeIf { it.isNotBlank() },
        pingText.takeIf { it.isNotEmpty() }
    ).joinToString(" • ")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TartarusCardBg)
            .border(1.dp, TartarusCardBorder, RoundedCornerShape(12.dp))
            .then(
                if (onSelect != null) {
                    Modifier.clickable { onSelect(row.guid) }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colorPing)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = row.remarks,
                        color = TartarusTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (detailLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = detailLine,
                        color = TartarusMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onEdit != null) {
                IconButton(
                    onClick = { onEdit(row.guid, row.profile) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit_24dp),
                        contentDescription = stringResource(R.string.acc_edit),
                        tint = TartarusGold,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/** A free VPN Gate server card: name, country • Free Gate • ping, chevron; not clickable. */
@Composable
private fun TartarusFreeServerCard(server: TartarusPanelSync.FreeServer) {
    val pingText = server.ping?.let {
        stringResource(R.string.server_test_delay_value, it.toLong())
    }.orEmpty()
    val detailLine = listOfNotNull(
        server.country.takeIf { it.isNotBlank() },
        stringResource(R.string.tartarus_tab_freegate),
        pingText.takeIf { it.isNotEmpty() }
    ).joinToString(" • ")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TartarusCardBg)
            .border(1.dp, TartarusCardBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.name,
                    color = TartarusTitle,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (detailLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = detailLine,
                        color = TartarusMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "›",
                color = TartarusGold,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun TartarusStatusLine(
    displayText: String,
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isRunning) colorPing else Color(0xFF8A7F70))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = displayText,
            color = TartarusMuted,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
