package com.mitahv.mobile

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// 规则编辑器和游戏偏好按原文名称查图。实战以当前页面提供的编号为准。
internal val battleActionKeys = mapOf(
    "Fiery Blast" to "0130",
    "Inferno" to "0132",
    "Flames of Loki" to "m1130",
    "Freeze" to "0730",
    "Blizzard" to "0732",
    "Fimbulvetr" to "m1231",
    "Gale" to "0430",
    "Downburst" to "0930",
    "Storms of Njord" to "m1431",
    "Shockblast" to "0330",
    "Chained Lightning" to "0832",
    "Wrath of Thor" to "m1330",
    "Smite" to "1130",
    "Banishment" to "1132",
    "Paradise Lost" to "m1740",
    "Corruption" to "1230",
    "Disintegrate" to "1330",
    "Ragnarok" to "1332",
    "Cure" to "0530",
    "Regen" to "1030",
    "Protection" to "0532",
    "Haste" to "0533",
    "Shadow Veil" to "0633",
    "Absorb" to "1033",
    "Spark of Life" to "1133",
    "Spirit Shield" to "m4040",
    "Heartseeker" to "m4021",
    "Arcane Focus" to "m4020",
    "Drain" to "0133",
    "Weaken" to "0333",
    "Imperil" to "m_imperil",
    "Slow" to "0233",
    "Sleep" to "0433",
    "Confuse" to "0733",
    "Blind" to "0933",
    "Silence" to "0833",
    "Immobilize" to "m2082",
    "Flee" to "sflee",
    "Scan" to "sscan",
    "FUS RO DAH" to "sfus",
    "Orbital Friendship Cannon" to "sofc",
    "Great Cleave" to "scleave",
    "Rending Blow" to "srending",
    "Shatter Strike" to "sshatter",
    "Concussive Strike" to "sconcussive",
    "Full-Cure" to "0530",
)

// 来自工作区保存的战斗页面。动作和效果有各自独立的文件名空间。
private val localIcons = mapOf(
    "a/0133" to R.drawable.hv_a_0133,
    "a/0233" to R.drawable.hv_a_0233,
    "a/0333" to R.drawable.hv_a_0333,
    "a/0430" to R.drawable.hv_a_0430,
    "a/0433" to R.drawable.hv_a_0433,
    "a/0530" to R.drawable.hv_a_0530,
    "a/0532" to R.drawable.hv_a_0532,
    "a/0533" to R.drawable.hv_a_0533,
    "a/0633" to R.drawable.hv_a_0633,
    "a/0730" to R.drawable.hv_a_0730,
    "a/0732" to R.drawable.hv_a_0732,
    "a/0833" to R.drawable.hv_a_0833,
    "a/0930" to R.drawable.hv_a_0930,
    "a/1030" to R.drawable.hv_a_1030,
    "a/1033" to R.drawable.hv_a_1033,
    "a/1133" to R.drawable.hv_a_1133,
    "a/m1231" to R.drawable.hv_a_m1231,
    "a/m1431" to R.drawable.hv_a_m1431,
    "a/m4020" to R.drawable.hv_a_m4020,
    "a/m4040" to R.drawable.hv_a_m4040,
    "a/m_imperil" to R.drawable.hv_a_m_imperil,
    "a/sflee" to R.drawable.hv_a_sflee,
    "a/sfus" to R.drawable.hv_a_sfus,
    "e/arcanemeditation" to R.drawable.hv_e_arcanemeditation,
    "e/coalescemana" to R.drawable.hv_e_coalescemana,
    "e/coldslow" to R.drawable.hv_e_coldslow,
    "e/firedot" to R.drawable.hv_e_firedot,
    "e/flee" to R.drawable.hv_e_flee,
    "e/haste" to R.drawable.hv_e_haste,
    "e/healthpot" to R.drawable.hv_e_healthpot,
    "e/heartseeker" to R.drawable.hv_e_heartseeker,
    "e/imperil" to R.drawable.hv_e_imperil,
    "e/manapot" to R.drawable.hv_e_manapot,
    "e/protection" to R.drawable.hv_e_protection,
    "e/regen" to R.drawable.hv_e_regen,
    "e/riddlemaster" to R.drawable.hv_e_riddlemaster,
    "e/shadowveil" to R.drawable.hv_e_shadowveil,
    "e/sparklife" to R.drawable.hv_e_sparklife,
    "e/spiritpot" to R.drawable.hv_e_spiritpot,
    "e/spiritshield" to R.drawable.hv_e_spiritshield,
    "e/wpn_ap" to R.drawable.hv_e_wpn_ap,
)

internal val LocalBattleIcons = staticCompositionLocalOf<BattleIcons?> { null }

/** 按站点和世界共享已解码的战斗图片。[fetch] 为按相对路径读取图片的挂起函数。Callers: ObeliskApp。 */
internal class BattleIcons(private val fetch: suspend (String) -> ByteArray) {
    private val images = LruCache<String, ImageBitmap>(128)
    private val failures = LruCache<String, Long>(128)
    private val locks = Array(32) { Mutex() }
    private val downloads = Semaphore(2)

    /** 读取 [id]（String，目录和文件名），返回已缓存的 ImageBitmap 或 null。Callers: BattleIcon、load。 */
    fun cached(id: String): ImageBitmap? = images.get(id)

    /** 合并同图请求并限制并发。[id] 是 String 资源标识，返回 ImageBitmap 或 null（图片不可用）。Callers: BattleIcon。 */
    suspend fun load(id: String): ImageBitmap? = locks[id.hashCode() and 31].withLock {
        cached(id)?.let { return@withLock it }
        if ((failures.get(id) ?: 0L) > SystemClock.elapsedRealtime()) return@withLock null
        val bitmap = try {
            val data = downloads.withPermit { fetch("/y/$id.png") }
            withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                if (bounds.outWidth !in 1..128 || bounds.outHeight !in 1..128) null
                else BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()
            }
        } catch (error: IOException) {
            android.util.Log.w("BattleIcons", "$id unavailable: ${error.javaClass.simpleName}")
            null
        }
        if (bitmap == null) failures.put(id, SystemClock.elapsedRealtime() + 60_000)
        else images.put(id, bitmap)
        bitmap
    }
}

/** 显示原始图标，图片缺失时保留可辨认的首字和固定空间。
 * @param iconKey String? 页面提供的图片编号。@param name String 本地化名称。
 * @param modifier Modifier 图标边界。@param effect Boolean 是否为状态图片。
 * @return Unit。Callers: BattleActionArtwork、BattleEffectBadge、ActionTile、SettingsActionIcon。
 */
@Composable
internal fun BattleIcon(iconKey: String?, name: String, modifier: Modifier, effect: Boolean = false) {
    val id = iconKey?.let { if (effect) "e/$it" else "a/$it" }
    val local = localIcons[id]
    if (local != null) {
        Image(painterResource(local), null, modifier)
        return
    }
    val icons = LocalBattleIcons.current
    key(id, icons) {
        val image by produceState(if (id != null) icons?.cached(id) else null) {
            if (id != null && icons != null && value == null) value = icons.load(id)
        }
        val bitmap = image
        if (bitmap != null) Image(bitmap, null, modifier)
        else Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Text(name.take(1), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
