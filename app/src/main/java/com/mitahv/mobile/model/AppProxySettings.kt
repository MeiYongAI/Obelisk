package com.mitahv.mobile.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal enum class ProxyType { HTTP, SOCKS5 }

/** 应用内的代理配置；凭据只适用于 HTTP 代理的 Basic 认证。 */
internal data class AppProxySettings(
    val enabled: Boolean = false,
    val type: ProxyType = ProxyType.HTTP,
    val host: String = "",
    val port: Int = 8080,
    val username: String = "",
    val password: String = "",
) {
    init {
        require((!enabled && host.isEmpty()) || validHost(host)) { "Invalid proxy host" }
        require(port in 1..65535) { "Invalid proxy port" }
        require(validCredentials(username, password)) { "Invalid proxy credentials" }
        require(type == ProxyType.HTTP || username.isEmpty()) { "SOCKS5 requires anonymous access" }
    }

    /** 传给网络层的规范主机名。IPv6 使用不带方括号的表示。 */
    val networkHost: String
        get() = requireNotNull(hostUrl(host)).host

    /**
     * 提供不含代理地址、账号或密码的诊断字符串。
     * 参数：无。返回：[String]，启用状态和协议。
     * Callers: JVM 字符串格式化接口。
     */
    override fun toString(): String = "AppProxySettings(enabled=$enabled, type=$type)"

    companion object {
        /**
         * 校验独立的域名、IPv4 或 IPv6 地址。
         * @param host [String]，输入框中的主机部分。
         * @return [Boolean]，该地址可用于代理连接时为真。
         * Callers: AppProxySettings.kt:AppProxySettings.init；ProxySettingsScreen.kt:ProxySettingsScreen。
         */
        fun validHost(host: String): Boolean {
            if (host.isBlank() || host.any { it.isWhitespace() || it.isISOControl() || it in "/\\?#@%" }) return false
            val canonical = hostUrl(host)?.host ?: return false
            if (':' in canonical) return true
            val labels = canonical.removeSuffix(".").split('.')
            if (canonical.length > 254 || labels.any { !domainLabel.matches(it) }) return false
            return !labels.all { label -> label.all(Char::isDigit) } ||
                labels.size == 4 && labels.all { it.length <= 3 && it.toInt() in 0..255 }
        }

        /**
         * 校验十进制 TCP 端口输入。
         * @param port [String]，端口输入框中的文本。
         * @return [Boolean]，端口在 1 到 65535 之间且只含十进制数字时为真。
         * Callers: ProxySettingsScreen.kt:ProxySettingsScreen。
         */
        fun validPort(port: String): Boolean =
            port.isNotEmpty() && port.all { it in '0'..'9' } && port.toIntOrNull() in 1..65535

        /**
         * 校验 Basic 认证的账号和密码，允许两者同时为空以使用无认证代理。
         * @param username [String]，HTTP 代理用户名。
         * @param password [String]，HTTP 代理密码。
         * @return [Boolean]，凭据可以编码为 Basic 认证字段时为真。
         * Callers: AppProxySettings.kt:AppProxySettings.init；ProxySettingsScreen.kt:ProxySettingsScreen。
         */
        fun validCredentials(username: String, password: String): Boolean =
            (username.isNotEmpty() || password.isEmpty()) && ':' !in username &&
                username.none(Char::isISOControl) && password.none(Char::isISOControl)

        /**
         * 用 OkHttp 的域名和 IPv6 解析器规范地址；仅接受主机字段。
         * @param host [String]，独立主机地址。
         * @return [okhttp3.HttpUrl] 或空值，提供规范的 host。
         * Callers: AppProxySettings.kt:validHost、networkHost。
         */
        private fun hostUrl(host: String): okhttp3.HttpUrl? {
            val authority = if (':' in host && !host.startsWith('[')) "[$host]" else host
            if (authority.startsWith('[') && !authority.endsWith(']')) return null
            return "http://$authority/".toHttpUrlOrNull()
        }

        private val domainLabel = Regex("""[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?""")
    }
}
