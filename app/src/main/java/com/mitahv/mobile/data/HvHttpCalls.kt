package com.mitahv.mobile.data

import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import com.mitahv.mobile.model.HvSite
import java.util.concurrent.TimeUnit
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.RequestBody
import okio.BufferedSink

/** 标记有副作用的表单请求，禁止传输层重放。
 * @param body 原始表单正文。@return 仅可发送一次的正文。
 * Callers: HentaiVerseClient、GalleryAccountClient。
 */
internal fun oneShot(body: RequestBody) = object : RequestBody() {
    override fun contentType() = body.contentType()
    override fun contentLength() = body.contentLength()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
}

/** Keep cancellation attached until the body has been consumed and closed on OkHttp's worker. */
internal suspend fun <T> Call.awaitBody(read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val value = response.use {
                        if (!continuation.isActive) return
                        read(it)
                    }
                    continuation.resume(value)
                } catch (failure: Throwable) {
                    continuation.resumeWithException(failure)
                }
            }
        })
    }

/** Measures the selected site's HTTPS response time without loading the game or following redirects.
 * @receiver OkHttpClient with the current app transport. @param site HvSite chosen in settings.
 * @return Long milliseconds or -1 for a failed request. Callers: MainActivity.kt:ObeliskApp.
 */
internal suspend fun OkHttpClient.siteLatency(site: HvSite): Long {
    val client = newBuilder().cookieJar(CookieJar.NO_COOKIES).cache(null)
        .followRedirects(false).retryOnConnectionFailure(false).callTimeout(5, TimeUnit.SECONDS).build()
    val call = client.newCall(Request.Builder().url("https://${site.host}/").head().build())
    val start = System.nanoTime()
    return try {
        call.awaitBody { response ->
            if (response.code in 200..399) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start).coerceAtLeast(1L)
            else -1L
        }
    } catch (failure: IOException) {
        // Network failures are shown on the button. Coroutine cancellation propagates.
        -1L
    }
}
