package com.mitahv.mobile

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import com.google.gson.JsonParseException
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.awaitBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

internal const val PROJECT = "https://github.com/MeiYongAI/Obelisk"
private const val RELEASES = "https://api.github.com/repos/MeiYongAI/Obelisk/releases"
private val versionPattern = Regex("""[vV]?(\d+)\.(\d+)\.(\d+)(?:\+[\w.-]+)?""")

/** Compare stable release numbers component by component, ignoring build metadata.
 * @param candidate String GitHub tag. @param current String installed version name.
 * @return Boolean? true if newer, null if either version is unsupported. Callers: AppUpdates.check, UpdateTest.
 */
internal fun newerVersion(candidate: String, current: String): Boolean? {
    val versions = listOf(candidate, current).map { tag ->
        val parts = versionPattern.matchEntire(tag)?.groupValues ?: return null
        parts.drop(1).map { it.toIntOrNull() ?: return null }
    }
    for (i in 0..2) if (versions[0][i] != versions[1][i]) return versions[0][i] > versions[1][i]
    return false
}

/** Shared state for foreground checks and the About page. */
internal class AppUpdates(context: Context, private val preferences: AppPreferences) {
    val version = requireNotNull(context.packageManager.getPackageInfo(context.packageName, 0).versionName)
    var automatic by mutableStateOf(preferences.autoCheckUpdates)
        private set
    var checking by mutableStateOf(false)
        private set
    var result by mutableStateOf<Int?>(null)
        private set
    var available by mutableStateOf<String?>(null)
        private set
    var prompt by mutableStateOf(false)

    /** Change the persistent opt-in for daily checks.
     * @param enabled Boolean from the switch. @return Unit. Callers: AboutScreen.
     */
    fun changeAutomatic(enabled: Boolean) {
        automatic = enabled
        preferences.autoCheckUpdates = enabled
    }

    /** Check GitHub when requested or once per day on foreground entry. Never installs code.
     * @param client OkHttpClient with app proxy and no game cookies. @param manual Boolean bypassing the daily interval.
     * @return Unit with the result available to the UI. Callers: ObeliskApp, AboutScreen.
     */
    suspend fun check(client: OkHttpClient, manual: Boolean) {
        val now = System.currentTimeMillis()
        if (checking || !manual && (!automatic || now - preferences.lastUpdateCheck in 0L until 86_400_000L)) return
        checking = true
        result = null
        try {
            val github = client.newBuilder().cookieJar(okhttp3.CookieJar.NO_COOKIES).build()
            val request = Request.Builder().url("$RELEASES/latest").header("Accept", "application/vnd.github+json").build()
            val response = github.newCall(request).awaitBody { it.code to it.body?.string() }
            val status = if (response.first == 404) github.newCall(request.newBuilder().url("$RELEASES?per_page=1").build())
                .awaitBody { if (it.isSuccessful) 404 else if (it.code == 404) 410 else it.code } else response.first
            result = when (status) {
                403, 429 -> R.string.update_limited
                404 -> R.string.update_unpublished
                200 -> {
                    val data = JsonParser.parseString(response.second)
                    val name = if (data.isJsonObject) data.asJsonObject.get("tag_name") else null
                    val tag = name?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty()
                    when (newerVersion(tag, version)) {
                        null -> R.string.update_invalid
                        false -> R.string.update_current
                        true -> {
                            available = tag
                            prompt = manual || automatic
                            R.string.update_available
                        }
                    }
                }
                else -> R.string.update_failed
            }
            if (result == R.string.update_current || result == R.string.update_unpublished) available = null
        } catch (error: JsonParseException) {
            result = R.string.update_invalid
        } catch (error: IOException) {
            result = R.string.update_failed
        } finally {
            if (result != null) preferences.lastUpdateCheck = now
            checking = false
        }
    }
}
