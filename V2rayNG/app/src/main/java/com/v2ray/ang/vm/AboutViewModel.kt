package com.v2ray.ang.vm

import android.app.Application
import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.handler.TartarusPanelSync
import com.v2ray.ang.util.Utils

class AboutViewModel(application: Application) : BaseViewModel(application) {

    val versionText: String by lazy {
        val libVersion = CoreNativeManager.getLibVersion()
        "v${BuildConfig.VERSION_NAME} ($libVersion)"
    }

    val appIdText: String = BuildConfig.APPLICATION_ID

    fun openSourceCodeUrl(context: Context) {
        Utils.openUri(context, AppConfig.APP_URL)
    }

    fun openIssuesUrl(context: Context) {
        Utils.openUri(context, AppConfig.APP_ISSUES_URL)
    }

    /** PattNG: the Aether core's source, with its AGPL-3.0 notice, see AboutActivity. */
    fun openAetherCoreUrl(context: Context) {
        Utils.openUri(context, AppConfig.AETHER_URL)
    }

    fun openTelegramChannelUrl(context: Context) {
        // Tartarus Portal: the channel comes from the admin panel
        // (remote config); the hardcoded fallback is empty. Nothing
        // opens until Matin sets it in the panel.
        val url = TartarusPanelSync.cachedAppConfig().telegram_channel
            .ifBlank { AppConfig.TG_CHANNEL_URL }
        if (url.isNotBlank()) Utils.openUri(context, url)
    }

    fun openSupportUrl(context: Context) {
        // Tartarus Portal: support URL from the admin panel (remote
        // config), mirroring the Telegram channel. Nothing opens until
        // Matin sets it in the panel.
        val url = TartarusPanelSync.cachedAppConfig().support_url
        if (url.isNotBlank()) Utils.openUri(context, url)
    }

    fun openPrivacyPolicyUrl(context: Context) {
        Utils.openUri(context, AppConfig.APP_PRIVACY_POLICY)
    }
}
