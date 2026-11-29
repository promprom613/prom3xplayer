package org.akanework.gramophone.logic.utils

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import org.akanework.gramophone.logic.P3xArtCache

/**
 * Every cover request in the app (list, player, colors, mini player, queue) goes through here.
 * When a song has no cover of its own, the request is retried with a cover borrowed from another
 * song, so the picture, the blurred background and the accent colors all follow it.
 */
class P3xCoverInterceptor : Interceptor {
    private val songId = Regex("/song/(\\d+)")

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val result = chain.proceed()
        if (result !is ErrorResult) return result
        return try {
            val req = chain.request
            val raw = req.data
            // a borrowed cover that itself fails must not loop
            if (raw is java.io.File) return result
            val id = songId.find(raw.toString())?.groupValues?.get(1)?.toLongOrNull()
                ?: return result
            val f = P3xArtCache.randomFor(req.context, id) ?: return result
            chain.withRequest(req.newBuilder().data(f).build()).proceed()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            result
        }
    }
}
