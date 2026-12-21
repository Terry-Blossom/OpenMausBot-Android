package com.openmausbot.companion.update

import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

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

/** Validates an update URL before opening a network request or browser intent. */
typealias UrlValidator = (String) -> Boolean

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
    private const val MAX_REDIRECTS = 5

    private val TRUSTED_ASSET_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "api.github.com",
        "release-assets.githubusercontent.com",
    )
    private val TRUSTED_RELEASE_PAGE_HOSTS = setOf(
        "github.com",
        "www.github.com",
    )
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    fun newHttpClient(validateUrl: UrlValidator = ::isTrustedGitHubAssetUrl): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(trustedRedirectInterceptor(validateUrl))
            .build()

    internal fun isTrustedGitHubAssetUrl(rawUrl: String): Boolean {
        val httpUrl = parseStrictHttpsUrl(rawUrl) ?: return false
        val host = httpUrl.host.lowercase(Locale.ROOT)
        return isValidDnsHost(host) && (
            host in TRUSTED_ASSET_HOSTS ||
                host.endsWith(".githubusercontent.com") ||
                host.endsWith(".github.com")
            )
    }

    internal fun isTrustedGitHubReleasePageUrl(rawUrl: String): Boolean =
        validatedReleasePageUrl(rawUrl) != null

    internal fun validatedReleasePageUrl(rawUrl: String): String? {
        val httpUrl = parseStrictHttpsUrl(rawUrl) ?: return null
        val host = httpUrl.host.lowercase(Locale.ROOT)
        return if (isValidDnsHost(host) && host in TRUSTED_RELEASE_PAGE_HOSTS) {
            httpUrl.toString()
        } else {
            null
        }
    }

    private fun parseStrictHttpsUrl(rawUrl: String): HttpUrl? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        if ('\\' in trimmed || trimmed.any { it.isISOControl() || it.isWhitespace() }) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.rawUserInfo != null) return null
        if (uri.port != -1 && uri.port != 443) return null
        val rawAuthority = uri.rawAuthority ?: return null
        if ('@' in rawAuthority || rawAuthority.endsWith(':')) return null
        val uriHost = uri.host ?: return null
        val httpUrl = trimmed.toHttpUrlOrNull() ?: return null
        if (!httpUrl.isHttps) return null
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) return null
        if (httpUrl.port != 443) return null
        if (!httpUrl.host.equals(uriHost, ignoreCase = true)) return null
        return httpUrl
    }

    private fun isValidDnsHost(host: String): Boolean =
        host.isNotEmpty() &&
            !host.startsWith('.') &&
            !host.endsWith('.') &&
            !host.contains("..") &&
            host.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' } &&
            host.split('.').all { it.isNotEmpty() && !it.startsWith('-') && !it.endsWith('-') }

    internal fun trustedRedirectInterceptor(
        validateUrl: UrlValidator = ::isTrustedGitHubAssetUrl,
    ): Interceptor = Interceptor { chain ->
        followRedirects(
            initialRequest = chain.request(),
            validateUrl = validateUrl,
            execute = chain::proceed,
        )
    }

    internal fun executeWithTrustedRedirects(
        client: OkHttpClient,
        initialRequest: Request,
        validateUrl: UrlValidator = ::isTrustedGitHubAssetUrl,
    ): Response {
        val safeClient = if (client.followRedirects || client.followSslRedirects) {
            client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        } else {
            client
        }
        return followRedirects(
            initialRequest = initialRequest,
            validateUrl = validateUrl,
            execute = { req -> safeClient.newCall(req).execute() },
        )
    }

    private fun followRedirects(
        initialRequest: Request,
        validateUrl: UrlValidator,
        execute: (Request) -> Response,
    ): Response {
        if (!validateUrl(initialRequest.url.toString())) {
            throw IOException("Blocked untrusted update URL.")
        }
        var request = initialRequest
        var redirects = 0
        while (true) {
            val response = execute(request)
            if (response.code !in REDIRECT_CODES) return response
            val location = response.header("Location")?.trim()
            if (location.isNullOrEmpty()) return response
            val nextUrl = request.url.resolve(location)
            response.close()
            if (nextUrl == null) {
                throw IOException("Invalid redirect URL while fetching update.")
            }
            redirects += 1
            if (redirects > MAX_REDIRECTS) {
                throw IOException("Too many redirects while fetching update.")
            }
            if (!validateUrl(nextUrl.toString())) {
                throw IOException("Blocked redirect to untrusted update URL.")
            }
            request = request.newBuilder().url(nextUrl).build()
        }
    }

    /**
     * GETs [url] with the API headers GitHub asks for and returns the body.
     * Non-2xx answers throw [ReleaseFetchException]; transport failures surface
     * as [IOException] from OkHttp. Runs on [Dispatchers.IO].
     */
    suspend fun fetchText(
        client: OkHttpClient,
        url: String,
        validateUrl: UrlValidator = ::isTrustedGitHubAssetUrl,
    ): String = fetch(client, url, ACCEPT, validateUrl)

    /**
     * GETs a release asset's text (the `.sha256` sidecar) — the download host
     * wants a generic Accept rather than the API's JSON media type.
     */
    suspend fun fetchAssetText(
        client: OkHttpClient,
        url: String,
        validateUrl: UrlValidator = ::isTrustedGitHubAssetUrl,
    ): String = fetch(client, url, ASSET_ACCEPT, validateUrl)

    private suspend fun fetch(
        client: OkHttpClient,
        url: String,
        accept: String,
        validateUrl: UrlValidator,
    ): String = withContext(Dispatchers.IO) {
        if (!validateUrl(url)) {
            throw IOException("Blocked untrusted update URL.")
        }
        val request = Request.Builder()
            .url(url.trim())
            .header("Accept", accept)
            .header("User-Agent", USER_AGENT)
            .build()
        executeWithTrustedRedirects(client, request, validateUrl).use { response ->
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
