package com.mitahv.mobile.model

import okhttp3.HttpUrl

data class HvNavigation(
    val routes: List<HvRoute>,
    val stamina: HvStamina?,
    val messages: List<String> = emptyList(),
    val wallet: HvWallet,
)

/** 某一世界的钱包。永久区使用 Credits、Hath 和 GP，异世界使用独立的 Credits。 */
data class HvWallet(val world: HvWorld, val credits: Long? = null, val hath: Long? = null, val gp: Long? = null) {
    init {
        require(world == HvWorld.Persistent || hath == null && gp == null)
    }

    /** 当前世界的币种及最近观测到的余额，按钱包中的显示顺序排列。 */
    val balances: List<Pair<String, Long?>>
        get() = when (world) {
            HvWorld.Persistent -> listOf("Credits" to credits, "Hath" to hath, "GP" to gp)
            HvWorld.Isekai -> listOf("Credits" to credits)
        }

    /**
     * 用同一账号、站点和世界的新观测更新相应币种，包括已降至零的余额。
     * @param observed [HvWallet]，后收到的同世界页面提供的金额。
     * @return [HvWallet]，合并后的各币种最近观测值。
     * Callers: MainActivity.kt:ObeliskApp；HentaiVerseClient.kt:HentaiVerseClient.fetchWallet。
     */
    fun merge(observed: HvWallet): HvWallet {
        require(observed.world == world)
        return copy(credits = observed.credits ?: credits, hath = observed.hath ?: hath, gp = observed.gp ?: gp)
    }
}

data class HvStamina(
    val value: String,
    val description: String,
    val recovery: HvStaminaRecovery?,
)

data class HvStaminaRecovery(
    val actionUrl: HttpUrl,
    val fields: List<Pair<String, String>>,
)
