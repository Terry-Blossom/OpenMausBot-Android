package com.openmausbot.companion.update

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before

class AppUpdateCheckerTest {

    private fun checker(
        current: String = "0.11.30",
        fetch: suspend (String) -> String = { ReleaseFixtures.latestJson },
    ): AppUpdateChecker = AppUpdateChecker(currentVersion = current, fetchText = fetch)

    @Test
    fun `the endpoint and headers are the ones GitHub documents`() {
        assertEquals("Terry-Blossom", GitHubReleaseApi.OWNER)
        assertEquals("OpenMausBot-Android", GitHubReleaseApi.REPO)
        assertEquals(
            "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/latest",
            GitHubReleaseApi.LATEST_RELEASE_URL,
        )
        assertEquals("application/vnd.github+json", GitHubReleaseApi.ACCEPT)
        assertEquals("OpenMausBot-Android", GitHubReleaseApi.USER_AGENT)
    }

    @Test
    fun `check asks the injectable fetcher for the latest release url`() = runBlocking {
        var requested: String? = null
        val checker = checker(fetch = { url ->
            requested = url
            ReleaseFixtures.latestJson
        })

        checker.check()

        assertEquals(GitHubReleaseApi.LATEST_RELEASE_URL, requested)
    }

    @Test
    fun `a newer release is available with its parsed assets`() = runBlocking {
        val result = checker(current = "0.11.30").check()

        val available = assertIs<UpdateCheckResult.UpdateAvailable>(result)
        assertEquals("0.11.30", available.current)
        assertEquals("v0.11.31", available.release.tagName)
        assertEquals(
            "OpenMausBot-Android-0.11.31.apk",
            ReleaseAssets.selectApk(available.release)?.name,
        )
        assertEquals(
            "OpenMausBot-Android-0.11.31.apk.sha256",
            ReleaseAssets.selectChecksum(available.release)?.name,
        )
    }

    @Test
    fun `the same release is up to date`() = runBlocking {
        val result = checker(current = "v0.11.31").check()
        assertEquals(UpdateCheckResult.UpToDate("0.11.31"), result)
    }

    @Test
    fun `an installed version newer than the latest release is up to date`() = runBlocking {
        val result = checker(current = "0.12.0").check()
        assertEquals(UpdateCheckResult.UpToDate("0.12.0"), result)
    }

    @Test
    fun `the numeric comparison ignores an installed preview suffix`() = runBlocking {
        val result = checker(current = "0.11.30-threads-preview").check()

        val available = assertIs<UpdateCheckResult.UpdateAvailable>(result)
        assertEquals("0.11.30-threads-preview", available.current)
        assertEquals("v0.11.31", available.release.tagName)
    }

    @Test
    fun `a release candidate of the installed core is not offered as an update`() = runBlocking {
        val body = ReleaseFixtures.releaseJson(
            tagName = "v0.11.31-rc.1",
            assets = listOf(ReleaseFixtures.apkAsset.copy(name = "OpenMausBot-Android-0.11.31-rc.1.apk")),
        )
        val result = checker(current = "0.11.31", fetch = { body }).check()

        assertEquals(UpdateCheckResult.UpToDate("0.11.31"), result)
    }

    @Test
    fun `a tag without the leading v still yields a version and a named apk`() = runBlocking {
        val body = ReleaseFixtures.releaseJson(
            tagName = "0.12.0",
            assets = listOf(ReleaseFixtures.apkAsset.copy(name = "OpenMausBot-Android-0.12.0.apk")),
        )
        val result = checker(current = "0.11.31", fetch = { body }).check()

        val available = assertIs<UpdateCheckResult.UpdateAvailable>(result)
        assertEquals("0.12.0", available.release.versionName)
        assertEquals(
            "OpenMausBot-Android-0.12.0.apk",
            ReleaseAssets.selectApk(available.release)?.name,
        )
    }

    @Test
    fun `malformed release JSON is a failure`() = runBlocking {
        for (body in listOf("<html>not json</html>", "", "{}", "{\"tag_name\": ")) {
            val result = checker(fetch = { body }).check()
            assertIs<UpdateCheckResult.Failure>(result, "body=$body")
        }
    }

    @Test
    fun `a tag that is not a version is a failure`() = runBlocking {
        val body = ReleaseFixtures.releaseJson(
            tagName = "nightly",
            assets = listOf(ReleaseFixtures.apkAsset),
        )
        val result = checker(fetch = { body }).check()

        val failure = assertIs<UpdateCheckResult.Failure>(result)
        assertTrue(failure.message.contains("nightly"), failure.message)
    }

    @Test
    fun `a newer release without an apk asset is a failure`() = runBlocking {
        val checksumOnly = ReleaseFixtures.releaseJson(
            tagName = "v0.11.31",
            assets = listOf(ReleaseFixtures.checksumAsset),
        )
        val noAssets = ReleaseFixtures.releaseJson(tagName = "v0.11.31")

        val fromChecksumOnly = assertIs<UpdateCheckResult.Failure>(
            checker(fetch = { checksumOnly }).check(),
        )
        assertTrue(fromChecksumOnly.message.contains("APK"), fromChecksumOnly.message)
        val fromEmpty = assertIs<UpdateCheckResult.Failure>(checker(fetch = { noAssets }).check())
        assertTrue(fromEmpty.message.contains("APK"), fromEmpty.message)
    }

    @Test
    fun `network failures become a failure result with the reason`() = runBlocking {
        val result = checker(fetch = { throw IOException("offline") }).check()

        val failure = assertIs<UpdateCheckResult.Failure>(result)
        assertTrue(failure.message.contains("offline"), failure.message)
        assertTrue(failure.message.contains("GitHub"), failure.message)
    }

    @Test
    fun `an HTTP error becomes a failure naming the status`() = runBlocking {
        val result = checker(fetch = { throw ReleaseFetchException(404) }).check()

        val failure = assertIs<UpdateCheckResult.Failure>(result)
        assertEquals("GitHub returned HTTP 404.", failure.message)
    }

    @Test
    fun `an unreadable installed version is a failure without touching the network`() = runBlocking {
        var fetched = 0
        val result = checker(current = "dev", fetch = {
            fetched += 1
            ReleaseFixtures.latestJson
        }).check()

        assertIs<UpdateCheckResult.Failure>(result)
        assertEquals(0, fetched)
    }

    @Test
    fun `cancellation is propagated instead of becoming a failure state`() = runBlocking {
        val checker = checker(fetch = { throw CancellationException("cancelled") })
        val caught = try {
            checker.check()
            null
        } catch (error: CancellationException) {
            error
        }
        assertEquals("cancelled", caught?.message)
    }
}

class GitHubReleaseApiTest {

    private lateinit var server: MockWebServer
    private val client = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `the default fetcher GETs with GitHub's Accept and User-Agent headers`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(ReleaseFixtures.latestJson))
        val url = server.url("/repos/Terry-Blossom/OpenMausBot-Android/releases/latest").toString()

        val body = GitHubReleaseApi.fetchText(client, url, validateUrl = { true })

        assertEquals(ReleaseFixtures.latestJson, body)
        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/repos/Terry-Blossom/OpenMausBot-Android/releases/latest", recorded.path)
        assertEquals("application/vnd.github+json", recorded.getHeader("Accept"))
        assertEquals("OpenMausBot-Android", recorded.getHeader("User-Agent"))
    }

    @Test
    fun `the asset fetcher asks for octet-stream and identifies the app`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(ReleaseFixtures.shaFileText))
        val url = server.url("/releases/download/v0.11.31/${ReleaseFixtures.SHA_NAME}").toString()

        val body = GitHubReleaseApi.fetchAssetText(client, url, validateUrl = { true })

        assertEquals(ReleaseFixtures.shaFileText, body)
        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("application/octet-stream", recorded.getHeader("Accept"))
        assertEquals("OpenMausBot-Android", recorded.getHeader("User-Agent"))
    }

    @Test
    fun `a non-2xx answer is a ReleaseFetchException carrying the status`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("{\"message\":\"Not Found\"}"))
        val url = server.url("/repos/Terry-Blossom/OpenMausBot-Android/releases/latest").toString()

        val error = try {
            GitHubReleaseApi.fetchText(client, url, validateUrl = { true })
            null
        } catch (expected: ReleaseFetchException) {
            expected
        }

        assertEquals(404, error?.statusCode)
    }

    @Test
    fun `the checker works end to end against an HTTP response`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(ReleaseFixtures.latestJson))
        val url = server.url("/repos/Terry-Blossom/OpenMausBot-Android/releases/latest").toString()
        val checker = AppUpdateChecker(
            currentVersion = "0.11.30",
            fetchText = { target -> GitHubReleaseApi.fetchText(client, target, validateUrl = { true }) },
            latestReleaseUrl = url,
        )

        val result = checker.check()

        val available = assertIs<UpdateCheckResult.UpdateAvailable>(result)
        assertEquals("v0.11.31", available.release.tagName)
    }

    @Test
    fun `asset url validator accepts trusted GitHub HTTPS hosts and rejects unsafe URLs`() {
        val allowed = listOf(
            "https://github.com/Terry-Blossom/OpenMausBot-Android/releases/download/v0.11.31/app.apk",
            "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/latest",
            "https://objects.githubusercontent.com/github-production-release-asset/123",
            "https://release-assets.githubusercontent.com/github-production-release-asset/123",
            "https://raw.githubusercontent.com/Terry-Blossom/OpenMausBot-Android/main/x",
            "https://github.com:443/Terry-Blossom/OpenMausBot-Android/releases/latest",
        )
        for (url in allowed) {
            assertTrue(GitHubReleaseApi.isTrustedGitHubAssetUrl(url), "expected allowed: $url")
        }

        val rejected = listOf(
            "",
            "http://github.com/Terry-Blossom/OpenMausBot-Android/releases/latest",
            "http://127.0.0.1:8080/releases/latest",
            "https://evil.example/app.apk",
            "https://evilgithub.com/app.apk",
            "https://github.com.evil.example/app.apk",
            "https://.github.com/app.apk",
            "https://a..github.com/app.apk",
            "https://-bad.github.com/app.apk",
            "https://user:pass@github.com/app.apk",
            "https://github.com@evil.example/app.apk",
            "https://github.com:8443/app.apk",
            "https://github.com:/app.apk",
            "https://evil.example\\@github.com/app.apk",
            "https://g\u0456thub.com/app.apk",
        )
        for (url in rejected) {
            assertFalse(GitHubReleaseApi.isTrustedGitHubAssetUrl(url), "expected rejected: $url")
        }
    }

    @Test
    fun `release page validator restricts links to github dot com and www dot github dot com`() {
        assertTrue(GitHubReleaseApi.isTrustedGitHubReleasePageUrl(ReleaseFixtures.HTML_URL))
        assertTrue(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("https://www.github.com/Terry-Blossom/OpenMausBot-Android/releases"))
        assertFalse(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("https://api.github.com/repos/x/y"))
        assertFalse(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("https://gist.github.com/x/y"))
        assertFalse(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("https://objects.githubusercontent.com/x"))
        assertFalse(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("http://github.com/Terry-Blossom/OpenMausBot-Android"))
        assertFalse(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("https://user@github.com/Terry-Blossom/OpenMausBot-Android"))
        assertFalse(GitHubReleaseApi.isTrustedGitHubReleasePageUrl("https://github.com:8443/Terry-Blossom/OpenMausBot-Android"))
    }

    @Test
    fun `default fetchText rejects http urls without contacting the server`() = runBlocking {
        val url = server.url("/repos/Terry-Blossom/OpenMausBot-Android/releases/latest").toString()
        val error = try {
            GitHubReleaseApi.fetchText(client, url)
            null
        } catch (expected: IOException) {
            expected
        }
        assertIs<IOException>(error)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `redirects to untrusted hosts or http scheme are blocked`() = runBlocking {
        val base = server.url("/").toString()
        val apiClient = GitHubReleaseApi.newHttpClient(validateUrl = { it.startsWith(base) })
        for (target in listOf("https://evil.example/payload", "http://github.com/payload")) {
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", target))
            val error = try {
                GitHubReleaseApi.fetchText(apiClient, server.url("/start").toString(), validateUrl = { it.startsWith(base) })
                null
            } catch (expected: IOException) {
                expected
            }
            assertIs<IOException>(error, "expected blocked redirect to $target")
        }
    }

    @Test
    fun `redirects within allowed urls succeed and too many redirects fail`() = runBlocking {
        val base = server.url("/").toString()
        val validator: UrlValidator = { it.startsWith(base) }
        val apiClient = GitHubReleaseApi.newHttpClient(validateUrl = validator)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/final"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        assertEquals("ok", GitHubReleaseApi.fetchText(apiClient, server.url("/start").toString(), validateUrl = validator))

        repeat(6) {
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/loop"))
        }
        val error = try {
            GitHubReleaseApi.fetchText(apiClient, server.url("/loop").toString(), validateUrl = validator)
            null
        } catch (expected: IOException) {
            expected
        }
        assertIs<IOException>(error)
        assertTrue(error.message.orEmpty().contains("redirect", ignoreCase = true))
    }

    @Test
    fun `executeWithTrustedRedirects blocks untrusted redirects even on a default OkHttpClient`(): Unit = runBlocking {
        val base = server.url("/").toString()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://evil.example/blocked"))
        val error = try {
            GitHubReleaseApi.fetchText(client, server.url("/start").toString(), validateUrl = { it.startsWith(base) })
            null
        } catch (expected: IOException) {
            expected
        }
        assertIs<IOException>(error)
    }
}
