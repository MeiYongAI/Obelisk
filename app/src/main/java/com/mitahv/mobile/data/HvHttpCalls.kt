package com.mitahv.mobile.data

import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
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
