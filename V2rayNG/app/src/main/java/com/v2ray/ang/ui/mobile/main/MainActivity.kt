package com.v2ray.ang.ui.mobile.main

import android.content.Intent
import android.content.res.Configuration
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.PermissionType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.TartarusOpenVpn
import com.v2ray.ang.handler.TartarusPanelSync
import com.v2ray.ang.handler.TartarusSoftEther
import com.v2ray.ang.ui.mobile.AboutActivity
import com.v2ray.ang.ui.mobile.BackupActivity
import com.v2ray.ang.ui.mobile.CheckUpdateActivity
import com.v2ray.ang.ui.mobile.LogcatActivity
import com.v2ray.ang.ui.mobile.PerAppProxyActivity
import com.v2ray.ang.ui.mobile.RoutingSettingActivity
import com.v2ray.ang.ui.mobile.SettingsActivity
import com.v2ray.ang.ui.mobile.SubSettingActivity
import com.v2ray.ang.ui.mobile.UserAssetActivity
import com.v2ray.ang.ui.mobile.base.HelperBaseComponentActivity
import com.v2ray.ang.ui.mobile.main.component.MainDestination
import com.v2ray.ang.ui.mobile.main.component.TartarusHomeScreen
import com.v2ray.ang.ui.mobile.server.ProfileEditorResult
import com.v2ray.ang.ui.mobile.server.ServerAetherActivity
import com.v2ray.ang.ui.mobile.server.ServerCustomConfigActivity
import com.v2ray.ang.ui.mobile.server.ServerGroupActivity
import com.v2ray.ang.ui.mobile.server.ServerHttpActivity
import com.v2ray.ang.ui.mobile.server.ServerHysteria2Activity
import com.v2ray.ang.ui.mobile.server.ServerMasqueActivity
import com.v2ray.ang.ui.mobile.server.ServerProxyChainActivity
import com.v2ray.ang.ui.mobile.server.ServerShadowsocksActivity
import com.v2ray.ang.ui.mobile.server.ServerSocksActivity
import com.v2ray.ang.ui.mobile.server.ServerTrojanActivity
import com.v2ray.ang.ui.mobile.server.ServerVlessActivity
import com.v2ray.ang.ui.mobile.server.ServerVmessActivity
import com.v2ray.ang.ui.mobile.server.ServerWireguardActivity
import com.v2ray.ang.ui.tv.main.TvMainActivity
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import com.v2ray.ang.vm.MainViewModel
import vn.unlimit.softether.SoftEtherVpnService

open class MainActivity : HelperBaseComponentActivity() {

    /** PattNG: whether this screen hands over to the TV screen, see [televisionDestination]. */
    private var forwardingToTv = false

    /**
     * PattNG: the TV screen, when the phone's main screen opens on a TV, as from the notification, after an import or
     * from the scanner shortcut (upstream opens it from the TV launcher alone), with the intent's extras, so that an
     * import's refresh (EXTRA_REFRESH_AFTER_IMPORT) reaches it too; null on other devices, and for [TvMainActivity].
     */
    private fun televisionDestination(): Intent? {
        if (this is TvMainActivity) return null
        val isTelevision = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
        return if (isTelevision) Intent(this, TvMainActivity::class.java).putExtras(intent) else null
    }

    protected val mainViewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application)
    }

    private val requestVpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) startV2Ray()
        }

    // Tartarus Portal: the VPN-permission request for the FreeGate
    // (SoftEther) engine — separate from the Xray one above, so each
    // engine resumes its own start after the user grants permission.
    private val requestVpnPermissionForFreeGate =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) startFreeGateVpn()
        }

    private val profileEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val action = data.getStringExtra(ProfileEditorResult.EXTRA_ACTION)
                ?: return@registerForActivityResult
            if (action != ProfileEditorResult.ACTION_SAVED &&
                action != ProfileEditorResult.ACTION_DELETED
            ) return@registerForActivityResult
            val restartService = data.getBooleanExtra(
                ProfileEditorResult.EXTRA_RESTART_SERVICE, false
            )
            val selectedProfileSaved = action == ProfileEditorResult.ACTION_SAVED &&
                    data.getStringExtra(ProfileEditorResult.EXTRA_GUID) == mainViewModel.uiState.value.selectedGuid
            mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService || selectedProfileSaved) LauncherManager.restartService(this)
        }

    private val settingsActivityLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val restartService = SettingsChangeManager.consumeRestartService()
            val refreshGroups = SettingsChangeManager.consumeSetupGroupTab()
            mainViewModel.refreshUiSettings()
            if (refreshGroups) mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService) LauncherManager.restartService(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val destination = televisionDestination()
        forwardingToTv = destination != null
        super.onCreate(savedInstanceState)
        if (destination != null) {
            startActivity(destination)
            finish()
            return
        }
        mainViewModel.onAction(MainAction.Initialize)

        checkAndRequestPermission(PermissionType.POST_NOTIFICATIONS) {}
    }

    override fun onStart() {
        super.onStart()
        // The service can have gone away while the screen was not shown, without a word if its process died.
        mainViewModel.onAction(MainAction.RefreshServiceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppConfig.EXTRA_REFRESH_AFTER_IMPORT, false)) {
            mainViewModel.onAction(MainAction.RefreshGroups)
        }
    }

    @Composable
    override fun ScreenContent() {
        if (forwardingToTv) return
        BackHandler { moveTaskToBack(false) }
        MainContent(mainViewModel, ::handleMainAction, ::navigateTo)
    }

    @Composable
    protected open fun MainContent(
        mainViewModel: MainViewModel,
        onAction: (MainAction) -> Unit,
        onNavigate: (MainDestination) -> Unit
    ) {
        // Tartarus Portal: the Design 3 home (navy header + white server
        // list, a small floating connect button like stock v2rayNG, and an
        // Android bottom navigation bar for Servers / FreeGate / Masque /
        // Custom / Settings). The stock MainScreen is kept intact (hidden,
        // not deleted); the TV launcher still uses it through
        // TvMainActivity's own MainContent override. onNavigate opens the
        // stock settings screens from the Settings tab.
        TartarusHomeScreen(mainViewModel, onAction, onNavigate)
    }

    private fun handleMainAction(action: MainAction) {
        when (action) {
            MainAction.ToggleService -> handleFabAction()
            MainAction.ToggleFreeGate -> handleFreeGateToggle()
            MainAction.TestCurrentServer -> handleLayoutTestClick()
            MainAction.ImportQRcode -> importQRcode()
            MainAction.ImportConfigLocal -> importConfigLocal()
            is MainAction.ImportManually -> importManually(action.type)
            MainAction.RestartService -> LauncherManager.restartServiceOrStart(this, ::requestServiceStart)
            MainAction.LocateSelectedServer -> mainViewModel.triggerLocateSelectedServer()
            MainAction.Exit -> {
                LauncherManager.stopService(this)
                finishAndRemoveTask()
            }

            is MainAction.SelectServer -> setSelectServer(action.guid)
            is MainAction.EditServer -> editServer(action.guid, action.profile)
            is MainAction.CopyDonationAddress -> copyDonationAddress(action.address)
            MainAction.OpenAuthorTelegram -> Utils.openUri(this, AppConfig.AUTHOR_TELEGRAM_URL)
            else -> mainViewModel.onAction(action)
        }
    }

    /** PattNG: puts a donation address on the clipboard just as the Donate dialog shows it. */
    private fun copyDonationAddress(address: String) {
        Utils.setClipboard(this, address)
        toastSuccess(R.string.toast_success)
    }

    private fun navigateTo(destination: MainDestination) {
        val intent = when (destination) {
            MainDestination.Subscriptions -> Intent(this, SubSettingActivity::class.java)
            MainDestination.PerAppProxy -> Intent(this, PerAppProxyActivity::class.java)
            MainDestination.Routing -> Intent(this, RoutingSettingActivity::class.java)
            MainDestination.UserAssets -> Intent(this, UserAssetActivity::class.java)
            MainDestination.Settings -> Intent(this, SettingsActivity::class.java)
            MainDestination.Logcat -> Intent(this, LogcatActivity::class.java)
            MainDestination.CheckUpdate -> Intent(this, CheckUpdateActivity::class.java)
            MainDestination.BackupRestore -> Intent(this, BackupActivity::class.java)
            MainDestination.About -> Intent(this, AboutActivity::class.java)
            MainDestination.TelegramChannel -> {
                // Tartarus Portal: the channel comes from the admin
                // panel (remote config) so Matin can change it without
                // an app update; the hardcoded fallback is empty (see
                // AppConfig.TG_CHANNEL_URL). Nothing opens until he
                // sets it in the panel.
                val url = TartarusPanelSync.cachedAppConfig().telegram_channel
                    .ifBlank { AppConfig.TG_CHANNEL_URL }
                if (url.isNotBlank()) Utils.openUri(this, url)
                return
            }
            MainDestination.Support -> {
                // Tartarus Portal: support URL from the admin panel
                // (remote config); nothing opens until Matin sets it.
                val url = TartarusPanelSync.cachedAppConfig().support_url
                if (url.isNotBlank()) Utils.openUri(this, url)
                return
            }
        }
        settingsActivityLauncher.launch(intent)
    }

    private fun handleFabAction() {
        if (mainViewModel.uiState.value.isRunning) {
            LauncherManager.stopService(this)
            // A service whose process died takes no stop and answers nothing; asking for its state right
            // after lets that silence show the screen as stopped instead of leaving it connected.
            mainViewModel.onAction(MainAction.RefreshServiceState)
        } else {
            // One engine at a time: an Xray start must stop SoftEther
            // and OpenVPN first, or the tunnels would fight over the TUN.
            if (TartarusSoftEther.isRunning) TartarusSoftEther.disconnect(this)
            if (TartarusOpenVpn.isRunning) TartarusOpenVpn.disconnect(this)
            requestServiceStart()
        }
    }

    /**
     * Tartarus Portal: toggles the FreeGate (SoftEther) engine. When it
     * is running, disconnects. Otherwise connects the selected FreeGate
     * server — stopping Xray (and OpenVPN, the fallback engine) first
     * (one engine at a time) and asking for the VPN permission when
     * Android has not granted it yet. The selected server is read from
     * the ViewModel here (not kept in a field), so a recreation during
     * the permission dialog loses nothing.
     */
    private fun handleFreeGateToggle() {
        if (TartarusSoftEther.isRunning) {
            TartarusSoftEther.disconnect(this)
            return
        }
        val server = selectedFreeGateServer() ?: run {
            toast(R.string.title_file_chooser)
            return
        }
        if (!TartarusSoftEther.isEngineAvailable) {
            toast(R.string.tartarus_softether_not_installed)
            return
        }
        // One engine at a time: stop Xray before SoftEther takes the
        // TUN, and stop OpenVPN too if the fallback is running.
        if (mainViewModel.uiState.value.isRunning) {
            LauncherManager.stopService(this)
            mainViewModel.onAction(MainAction.RefreshServiceState)
        }
        if (TartarusOpenVpn.isRunning) TartarusOpenVpn.disconnect(this)
        val intent = VpnService.prepare(this)
        if (intent == null) startFreeGateVpn() else requestVpnPermissionForFreeGate.launch(intent)
    }

    private fun startFreeGateVpn() {
        val server = selectedFreeGateServer() ?: return
        // The SoftEther service opens this activity from its
        // notification; without it the module falls back to the
        // reference app's activity class, which does not exist here.
        SoftEtherVpnService.notificationTargetActivity = MainActivity::class.java
        TartarusSoftEther.connect(this, server)
    }

    /** The selected FreeGate server, or the first one when nothing is selected yet. */
    private fun selectedFreeGateServer(): TartarusPanelSync.FreeServer? {
        val selectedId = mainViewModel.selectedFreeServerId.value
        return mainViewModel.freeServers.value.firstOrNull { it.id == selectedId }
            ?: mainViewModel.freeServers.value.firstOrNull()
    }

    private fun requestServiceStart() {
        if (!SettingsManager.isVpnMode()) {
            startV2Ray()
            return
        }
        val intent = VpnService.prepare(this)
        if (intent == null) startV2Ray() else requestVpnPermission.launch(intent)
    }

    private fun handleLayoutTestClick() {
        if (mainViewModel.uiState.value.isRunning) {
            mainViewModel.testCurrentServerRealPing()
        }
    }

    private fun startV2Ray() {
        if (mainViewModel.uiState.value.selectedGuid.isNullOrEmpty()) {
            toast(R.string.title_file_chooser)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
        ) {
            checkAndRequestPermission(PermissionType.ACCESS_LOCAL_NETWORK) {}
        }
        LauncherManager.startService(this)
    }

    private fun importManually(createConfigType: Int) {
        val intent = when (createConfigType) {
            EConfigType.POLICYGROUP.value -> Intent(this, ServerGroupActivity::class.java)
            EConfigType.PROXYCHAIN.value -> Intent(this, ServerProxyChainActivity::class.java)
            EConfigType.VMESS.value -> Intent(this, ServerVmessActivity::class.java)
            EConfigType.VLESS.value -> Intent(this, ServerVlessActivity::class.java)
            EConfigType.SHADOWSOCKS.value -> Intent(this, ServerShadowsocksActivity::class.java)
            EConfigType.SOCKS.value -> Intent(this, ServerSocksActivity::class.java)
            EConfigType.HTTP.value -> Intent(this, ServerHttpActivity::class.java)
            EConfigType.TROJAN.value -> Intent(this, ServerTrojanActivity::class.java)
            EConfigType.WIREGUARD.value -> Intent(this, ServerWireguardActivity::class.java)
            EConfigType.HYSTERIA2.value -> Intent(this, ServerHysteria2Activity::class.java)
            EConfigType.MASQUE.value -> Intent(this, ServerMasqueActivity::class.java)
            EConfigType.AETHER.value -> Intent(this, ServerAetherActivity::class.java)
            else -> Intent(this, ServerHttpActivity::class.java).apply {
                putExtra("createConfigType", createConfigType)
            }
        }.apply {
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun importQRcode() {
        launchQRCodeScanner { scanResult ->
            if (scanResult != null) {
                mainViewModel.onAction(MainAction.ImportBatchConfig(scanResult))
            }
        }
    }

    private fun importConfigLocal() {
        launchFileChooser { uri ->
            if (uri == null) return@launchFileChooser
            try {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    mainViewModel.onAction(MainAction.ImportBatchConfig(reader.readText()))
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to read content from URI", e)
            }
        }
    }

    private fun editServer(guid: String, profile: ProfileItem) {
        val activityClass = when (profile.configType) {
            EConfigType.CUSTOM, EConfigType.CUSTOM_OUTBOUND -> ServerCustomConfigActivity::class.java
            EConfigType.POLICYGROUP -> ServerGroupActivity::class.java
            EConfigType.PROXYCHAIN -> ServerProxyChainActivity::class.java
            EConfigType.VMESS -> ServerVmessActivity::class.java
            EConfigType.VLESS -> ServerVlessActivity::class.java
            EConfigType.SHADOWSOCKS -> ServerShadowsocksActivity::class.java
            EConfigType.SOCKS -> ServerSocksActivity::class.java
            EConfigType.HTTP -> ServerHttpActivity::class.java
            EConfigType.TROJAN -> ServerTrojanActivity::class.java
            EConfigType.WIREGUARD -> ServerWireguardActivity::class.java
            EConfigType.HYSTERIA2 -> ServerHysteria2Activity::class.java
            EConfigType.MASQUE -> ServerMasqueActivity::class.java
            EConfigType.AETHER -> ServerAetherActivity::class.java
            else -> ServerHttpActivity::class.java
        }
        val intent = Intent(this, activityClass).apply {
            putExtra("guid", guid)
            putExtra("isRunning", mainViewModel.uiState.value.isRunning)
            putExtra("createConfigType", profile.configType.value)
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun setSelectServer(guid: String) {
        val selected = mainViewModel.uiState.value.selectedGuid
        if (guid != selected) {
            mainViewModel.updateSelectedGuid(guid)
            LauncherManager.restartService(this)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            moveTaskToBack(false)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
