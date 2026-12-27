package at.cip.galleryshare.data

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** One opt-in diagnostic session. Never yields a path or a copy authorization. */
class ContentComparison(
    private val settings: NextcloudSettings,
    private val metadata: RemotePhotoMetadata = RemotePhotoMetadata(),
    private val client: OkHttpClient = defaultClient
) {
    enum class Result {
        MATCH, DIFFERENT, DUPLICATE, MISSING, UNKNOWN_SIZE, LIMIT, DENIED, FAILED, CANCELLED
    }

    private var remaining = MAX_BYTES
    @Volatile private var cancelled = false
    @Volatile private var active: Call? = null

    fun cancel() {
        cancelled = true
        active?.cancel()
    }

    fun compare(name: String, localSize: Long?, localSha256: String): Result {
        if (cancelled) return Result.CANCELLED
        if (localSize == null || localSize <= 0) return Result.UNKNOWN_SIZE
        val roots = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
        if (roots.isEmpty()) return Result.FAILED
        val candidates = mutableListOf<String>()
        var found = false
        for (root in roots) {
            if (cancelled) return Result.CANCELLED
            val path = PhotoReadOnlyMatcher.candidate(root, name) ?: return Result.FAILED
            when (val response = metadata.probe(settings.server, settings.username, settings.appPassword, path, settings.userId)) {
                RemotePhotoMetadata.Result.Missing -> continue
                RemotePhotoMetadata.Result.Unauthorized -> return Result.DENIED
                is RemotePhotoMetadata.Result.Present -> {
                    found = true
                    if (response.size == null) return Result.UNKNOWN_SIZE
                    if (response.size == localSize) candidates.add(path)
                }
                else -> return Result.FAILED
            }
        }
        if (!found) return Result.MISSING
        if (candidates.isEmpty()) return Result.DIFFERENT
        if (localSize > remaining / candidates.size) return Result.LIMIT
        var matches = 0
        for (path in candidates) {
            if (cancelled) return Result.CANCELLED
            remaining -= localSize
            when (val result = readCandidate(path, localSize, localSha256)) {
                Result.MATCH -> matches++
                Result.DIFFERENT -> Unit
                else -> return result
            }
        }
        return when {
            cancelled -> Result.CANCELLED
            matches == 0 -> Result.DIFFERENT
            matches == 1 -> Result.MATCH
            else -> Result.DUPLICATE
        }
    }

    private fun readCandidate(path: String, size: Long, digest: String): Result {
        val target = davTarget(settings.server, settings.username, settings.appPassword, path, settings.userId)
            ?: return Result.FAILED
        return try {
            val request = Request.Builder().url(target.first).get()
                .header("Authorization", target.second)
                .header("Accept-Encoding", "identity")
                .header("Cache-Control", "no-store")
                .build()
            val call = client.newCall(request)
            active = call
            if (cancelled) return Result.CANCELLED
            call.execute().use { response ->
                if (response.code == 401 || response.code == 403) return Result.DENIED
                val body = response.body ?: return Result.FAILED
                if (response.code != 200 || body.contentLength() != size ||
                    response.header("Content-Range") != null ||
                    !response.header("Content-Encoding", "identity").equals("identity", true)) return Result.FAILED
                val actual = GalleryProbe.sha256(body.byteStream(), size) ?: return Result.FAILED
                if (actual == digest) Result.MATCH else Result.DIFFERENT
            }
        } catch (_: Exception) {
            if (cancelled) Result.CANCELLED else Result.FAILED
        } finally {
            active = null
        }
    }

    private companion object {
        const val MAX_BYTES = 64L * 1024 * 1024
        val defaultClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(45, TimeUnit.SECONDS).build()
    }
}
