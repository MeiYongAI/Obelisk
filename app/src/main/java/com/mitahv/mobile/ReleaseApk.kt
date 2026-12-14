package com.mitahv.mobile

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.google.gson.JsonObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Public metadata for the single Android package of a calendar release. */
internal data class ReleaseApk(val version: String, val url: String, val size: Long, val sha256: String)
internal class InvalidApk : IOException()

/** Select the exact, digest-bearing APK belonging to this public release.
 * @param data JsonObject from the official latest release endpoint. @param tag String published tag.
 * @return ReleaseApk or null if automated installation is unavailable. Callers: AppUpdates.check, UpdateTest.
 */
internal fun releaseApk(data: JsonObject, tag: String): ReleaseApk? {
    if (!tag.matches(Regex("""v\d{4}\.\d{2}\.\d{2}"""))) return null
    val version = tag.drop(1)
    try {
        LocalDate.parse(version.replace('.', '-'))
    } catch (_: DateTimeParseException) {
        return null
    }
    val name = "Obelisk-$version.apk"
    val assets = data["assets"]?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val item = assets.mapNotNull { it.takeIf { it.isJsonObject }?.asJsonObject }
        .singleOrNull { it["name"]?.takeIf { n -> n.isJsonPrimitive }?.asString == name } ?: return null
    val url = "$PROJECT/releases/download/$tag/$name"
    if (item["browser_download_url"]?.takeIf { it.isJsonPrimitive }?.asString != url) return null
    val digest = item["digest"]?.takeIf { it.isJsonPrimitive }?.asString ?: return null
    if (!digest.matches(Regex("sha256:[0-9a-f]{64}"))) return null
    val size = item["size"]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asString?.toLongOrNull()
        ?.takeIf { it in 1..256L * 1024 * 1024 } ?: return null
    return ReleaseApk(version, url, size, digest.substringAfter(':'))
}

/** Stream the download with a hard length limit and report whole percentages below 100 until verified.
 * @param input InputStream from GitHub. @param output OutputStream of the private staging file.
 * @param progress Callback receiving Int percentages. @return Unit or throws InvalidApk for mismatched content.
 * Callers: AppUpdates.download, UpdateTest.
 */
internal fun ReleaseApk.copyVerified(input: InputStream, output: OutputStream, progress: (Int) -> Unit) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = 0
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        total += count
        if (total > size) throw InvalidApk()
        digest.update(buffer, 0, count)
        output.write(buffer, 0, count)
        val percent = (total * 100 / size).toInt().coerceAtMost(99)
        if (percent > last) {
            last = percent
            progress(percent)
        }
    }
    if (total != size || digest.digest().joinToString("") { "%02x".format(it) } != sha256) throw InvalidApk()
}

/** Read the actual package signers using the API appropriate for the device.
 * @receiver PackageInfo with signature flags. @return Set of Android signatures. Callers: verifyPackage.
 */
@Suppress("DEPRECATION")
private fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners?.toSet()
    else signatures?.toSet()

/** Check package identity, calendar version, upgrade direction and installed signing certificate.
 * @param apk File in private cache. @param version String tag without v.
 * @return Unit or throws InvalidApk before sharing a URI. Callers: AppUpdates.download, UpdateInstallTest.
 */
@Suppress("DEPRECATION")
internal fun Context.verifyPackage(apk: File, version: String) {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed = packageManager.getPackageInfo(packageName, flags)
    val candidate = packageManager.getPackageArchiveInfo(apk.path, flags) ?: throw InvalidApk()
    val signers = installed.signers()
    if (candidate.packageName != packageName || candidate.versionName != version ||
        candidate.versionCode != version.replace(".", "").toIntOrNull() || candidate.versionCode <= installed.versionCode ||
        signers.isNullOrEmpty() || candidate.signers() != signers) throw InvalidApk()
}

/** Grant the installer temporary read access to one verified APK.
 * @param apk File in the updates cache. @return Intent for the system installer.
 * Callers: AboutScreen.kt:UpdatePrompt, UpdateInstallTest.
 */
internal fun Context.installIntent(apk: File): Intent {
    val uri = FileProvider.getUriForFile(this, "$packageName.updates", apk)
    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
