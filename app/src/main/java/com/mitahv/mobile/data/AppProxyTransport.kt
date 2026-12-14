package com.mitahv.mobile.data

import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType
import java.net.InetSocketAddress
import java.net.Proxy
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.OkHttpClient

/**
 * 将应用代理应用到原生传输。HTTP 凭据只在所选代理发出 Basic 质询后发送。
 * @receiver [OkHttpClient]，包含应用原有传输策略的基础客户端。
 * @param settings [AppProxySettings]，已校验的代理配置。
 * @return [OkHttpClient]，采用所选代理的客户端，关闭应用代理时沿用基础客户端。
 * Callers: MainActivity.kt:ObeliskApp、
 * BattleMonsterDatabase.kt:BattleMonsterDatabase.download、AppProxyTransportTest。
 */
internal fun OkHttpClient.withAppProxy(settings: AppProxySettings): OkHttpClient {
    if (!settings.enabled) return this
    val type = if (settings.type == ProxyType.HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS
    val address = InetSocketAddress.createUnresolved(settings.networkHost, settings.port)
    val proxy = Proxy(type, address)
    val authenticator = if (settings.username.isEmpty()) Authenticator.NONE else Authenticator { route, response ->
        val basic = response.challenges().firstOrNull { it.scheme.equals("Basic", ignoreCase = true) }
        if (route?.proxy != proxy || basic == null || response.request.header("Proxy-Authorization") != null) null
        else response.request.newBuilder().header("Proxy-Authorization",
            Credentials.basic(settings.username, settings.password, basic.charset)).build()
    }
    return newBuilder().proxy(proxy).proxyAuthenticator(authenticator).build()
}
