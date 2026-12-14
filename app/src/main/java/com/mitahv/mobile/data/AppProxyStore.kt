package com.mitahv.mobile.data

import android.content.Context
import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType

/** 代理设置仅存储于应用私有的首选项，应用清单已禁用备份。 */
internal class AppProxyStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("obelisk_proxy", Context.MODE_PRIVATE)

    /**
     * 读取已保存的代理设置，首次使用时返回关闭状态。
     * 参数：无。返回：[AppProxySettings]，当前设备配置。
     * Callers: MainActivity.kt:ObeliskApp、
     * BattleMonsterDatabase.kt:BattleMonsterDatabase.download。
     */
    fun read(): AppProxySettings = AppProxySettings(
        enabled = preferences.getBoolean("enabled", false),
        type = ProxyType.valueOf(requireNotNull(preferences.getString("type", ProxyType.HTTP.name))),
        host = requireNotNull(preferences.getString("host", "")),
        port = preferences.getInt("port", 8080),
        username = requireNotNull(preferences.getString("username", "")),
        password = requireNotNull(preferences.getString("password", "")),
    )

    /**
     * 将整组配置作为一次编辑保存，更改协议时清除不再使用的凭据。
     * @param settings [AppProxySettings]，已通过构造校验的配置。
     * @return [Unit]，更新设备上的应用私有配置。
     * Callers: MainActivity.kt:ObeliskApp。
     */
    fun save(settings: AppProxySettings) {
        preferences.edit()
            .putBoolean("enabled", settings.enabled)
            .putString("type", settings.type.name)
            .putString("host", settings.host)
            .putInt("port", settings.port)
            .putString("username", settings.username.takeIf(String::isNotEmpty))
            .putString("password", settings.password.takeIf(String::isNotEmpty))
            .apply()
    }
}
