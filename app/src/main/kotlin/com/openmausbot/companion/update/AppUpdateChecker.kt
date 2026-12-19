package com.openmausbot.companion.update

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** What checking GitHub's latest release against the installed app produced. */
sealed interface UpdateCheckResult {
    data class UpToDate(val current: String) : UpdateCheckResult
    data class UpdateAvailable(val current: String, val release: AppRelease) : UpdateCheckResult
    data class Failure(val message: String) : UpdateCheckResult
}

/** GitHub answered with a non-2xx HTTP status. */
class ReleaseFetchException(
    val statusCode: Int,
    detail: String = "",
) : IOException(
    "GitHub returned HTTP $statusCode" + if (detail.isBlank()) "" else ": $detail",
)

/**
 * The one GitHub endpoint and the request headers it wants. [fetchText] is the
 * single place OkHttp is allowed in the update code: everything else takes a
 * `suspend (String) -> String` so unit tests never touch the network.
 */
object GitHubReleaseApi {
    const val OWNER = "Terry-Blossom"
    const val REPO = "OpenMausBot-Android"
    const val LATEST_RELEASE_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    const val ACCEPT = "application/vnd.github+json"
    const val ASSET_ACCEPT = "application/octet-stream"
    const val USER_AGENT = "OpenMausBot-Android"

    fun newHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * GETs [url] with the API headers GitHub asks for and returns the body.
     * Non-2xx answers throw [ReleaseFetchException]; transport failures surface
     * as [IOException] from OkHttp. Runs on [Dispatchers.IO].
     */
    suspend fun fetchText(client: OkHttpClient, url: String): String =
        fetch(client, url, ACCEPT)

    /**
     * GETs a release asset's text (the `.sha256` sidecar) — the download host
     * wants a generic Accept rather than the API's JSON media type.
     */
    suspend fun fetchAssetText(client: OkHttpClient, url: String): String =
        fetch(client, url, ASSET_ACCEPT)

    private suspend fun fetch(client: OkHttpClient, url: String, accept: String): String =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", accept)
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ReleaseFetchException(response.code, body.take(300))
                }
                body
            }
        }
}

/**
 * Compares the installed version with the newest GitHub release.
 *
 * [fetchText] is injectable: production passes [GitHubReleaseApi.fetchText],
 * tests pass a lambda returning fixture JSON (or throwing). [latestReleaseUrl]
 * is a parameter only so a local MockWebServer can stand in for GitHub.
 */
class AppUpdateChecker(
    private val currentVersion: String,
    private val fetchText: suspend (String) -> String,
    private val latestReleaseUrl: String = GitHubReleaseApi.LATEST_RELEASE_URL,
) {
    suspend fun check(): UpdateCheckResult {
        val current = AppVersion.parse(currentVersion)
            ?: return UpdateCheckResult.Failure(
                "Installed version \"$currentVersion\" is not a MAJOR.MINOR.PATCH version.",
            )

        val body = try {
            fetchText(latestReleaseUrl)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            return UpdateCheckResult.Failure(describeFetchFailure(error))
        }

        val release = try {
            ReleaseParser.parse(body)
        } catch (error: Exception) {
            return UpdateCheckResult.Failure("GitHub's latest release could not be read.")
        }

        val releaseVersion = release.version
            ?: return UpdateCheckResult.Failure("Release tag \"${release.tagName}\" is not a version.")

        if (releaseVersion <= current) {
            return UpdateCheckResult.UpToDate(current.display())
        }
        if (ReleaseAssets.selectApk(release) == null) {
            return UpdateCheckResult.Failure("Release ${release.tagName} has no APK asset to install.")
        }
        return UpdateCheckResult.UpdateAvailable(current.display(), release)
    }

    private fun describeFetchFailure(error: Throwable): String = when (error) {
        is ReleaseFetchException -> "GitHub returned HTTP ${error.statusCode}."
        else -> "Could not reach GitHub: ${error.message ?: error::class.simpleName ?: "unknown error"}"
    }
}
