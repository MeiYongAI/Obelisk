package com.mitahv.mobile

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.awaitBody
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request

internal const val PROJECT = "https://github.com/MeiYongAI/Obelisk"
private const val RELEASES = "https://api.github.com/repos/MeiYongAI/Obelisk/releases"
private val versionComponent = Regex("0|[1-9][0-9]{0,2}")

/** Encode a stable version as the Android build does, with one leading digit and three groups of three digits.
 * @param version String containing the plain major.minor.patch version name.
 * @return Int Android version code, or null for a noncanonical or out-of-range component.
 * Callers: newerVersion, releaseApk, verifyPackage, UpdateTest, UpdateInstallTest.
 */
internal fun releaseVersionCode(version: String): Int? {
    val parts = version.split('.')
    if (parts.size != 3 || parts.any { !versionComponent.matches(it) }) return null
    return parts.fold(1) { code, part -> code * 1000 + part.toInt() }
}

/** Compare the stable release tag to the installed version by numeric component.
 * @param candidate String GitHub tag with a lowercase v. @param current String installed version name.
 * @return Boolean? true if newer, null if either version is unsupported. Callers: AppUpdates.check, UpdateTest.
 */
internal fun newerVersion(candidate: String, current: String): Boolean? {
    if (!candidate.startsWith('v')) return null
    val next = releaseVersionCode(candidate.drop(1)) ?: return null
    val installed = releaseVersionCode(current) ?: return null
    return next > installed
}

/** Isolate public release traffic from game cookies and prohibit HTTPS downgrades.
 * @receiver OkHttpClient configured with the selected proxy. No parameters. @return OkHttpClient for GitHub only.
 * Callers: AppUpdates.check, AppUpdates.download.
 */
private fun OkHttpClient.forGitHub() = newBuilder().cookieJar(CookieJar.NO_COOKIES).followSslRedirects(false).build()

/** Shared state for foreground checks and the About page. */
internal class AppUpdates(context: Application) : AndroidViewModel(context) {
    private val preferences = AppPreferences(context)
    private var downloadJob: Job? = null
    var apk by mutableStateOf<ReleaseApk?>(null)
        private set
    var progress by mutableStateOf<Int?>(null)
        private set
    var verified by mutableStateOf<File?>(null)
        private set
    var error by mutableStateOf<Int?>(null)
        private set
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
     * @return Unit with the result available to the UI. Callers: ObeliskApp, UpdateInstallTest.
     */
    suspend fun check(client: OkHttpClient, manual: Boolean) {
        val now = System.currentTimeMillis()
        if (checking || prompt || !manual && (!automatic || now - preferences.lastUpdateCheck in 0L until 86_400_000L)) return
        checking = true
        result = null
        try {
            val github = client.forGitHub()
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
                            val asset = releaseApk(data.asJsonObject, tag)
                            if (asset != apk || verified?.isFile != true) verified = null
                            error = null
                            apk = asset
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

    /** Start a user-requested transfer and keep it across configuration changes.
     * @param client OkHttpClient using the selected proxy. @return Unit. Callers: UpdatePrompt, UpdateInstallTest.
     */
    fun download(client: OkHttpClient) {
        val asset = apk ?: return
        if (progress != null || verified != null) return
        val context = getApplication<Application>()
        val github = client.forGitHub()
        val call = github.newCall(Request.Builder().url(asset.url).build())
        progress = 0
        error = null
        downloadJob = viewModelScope.launch {
            try {
                verified = call.awaitBody { response ->
                    val body = response.body
                    if (response.code != 200 || body == null) throw IOException("HTTP ${response.code}")
                    val dir = File(context.cacheDir, "updates")
                    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create update directory")
                    val temp = File.createTempFile("download-", ".apk", dir)
                    try {
                        temp.outputStream().use { output ->
                            asset.copyVerified(body.byteStream(), output) { percent ->
                                launch { if (progress != null) progress = percent }
                            }
                        }
                        context.verifyPackage(temp, asset.version)
                        if (call.isCanceled()) throw IOException("Canceled")
                        val file = File(dir, "Obelisk.apk")
                        if (!temp.renameTo(file)) throw IOException("Cannot publish APK")
                        file
                    } finally {
                        if (temp.exists() && !temp.delete()) throw IOException("Cannot delete partial APK")
                    }
                }
            } catch (_: InvalidApk) {
                ensureActive()
                error = R.string.update_mismatch
            } catch (_: IOException) {
                ensureActive()
                error = R.string.update_download_failed
            } finally {
                progress = null
                downloadJob = null
            }
        }
    }

    /** Stop the HTTP call and discard partial content. No parameters. Returns Unit. Callers: UpdatePrompt, UpdateInstallTest. */
    fun cancelDownload() {
        downloadJob?.cancel()
    }

    /** Forget an evicted APK so it can be downloaded again. No parameters. Returns Unit. Callers: UpdatePrompt. */
    fun missingDownload() {
        verified = null
        error = R.string.update_download_failed
    }
}
