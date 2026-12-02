package com.nexustv.player.data.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.GZIPInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cancellation-aware OkHttp call. Cancelling the coroutine cancels the HTTP call. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}

/** Wraps the stream in a GZIP decoder only when it actually starts with the gzip magic bytes. */
fun InputStream.maybeGunzip(): InputStream {
    val pb = PushbackInputStream(this, 2)
    val b1 = pb.read()
    val b2 = pb.read()
    if (b2 != -1) pb.unread(b2)
    if (b1 != -1) pb.unread(b1)
    return if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(pb) else pb
}
