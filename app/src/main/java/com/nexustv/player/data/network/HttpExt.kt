package com.nexustv.player.data.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Suspends until the call finishes; cancelling the coroutine cancels the HTTP call. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }

        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}

object NetworkErrors {
    fun describe(t: Throwable): String = when (t) {
        is UnknownHostException -> "No internet connection, or the server address could not be found"
        is SocketTimeoutException -> "The connection timed out"
        is ConnectException -> "Could not connect to the server"
        is SSLException -> "Secure connection failed"
        is InterruptedIOException -> "The request was interrupted"
        is IOException -> t.message?.takeIf { it.isNotBlank() } ?: "Network error"
        else -> t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
    }

    fun describeHttp(code: Int): String = when (code) {
        401, 403 -> "Access refused (HTTP $code) — may be geo-restricted or need a subscription"
        404 -> "Not found (HTTP 404)"
        410 -> "Removed by the provider (HTTP 410)"
        429 -> "Too many requests (HTTP 429)"
        in 500..599 -> "Server error (HTTP $code)"
        else -> "Unexpected response (HTTP $code)"
    }
}
