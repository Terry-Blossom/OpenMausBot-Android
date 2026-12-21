package com.openmausbot.companion.update

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkDownloaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val bytes = ByteArray(150_000) { (it * 7 % 251).toByte() }
    private val sha = Checksum.sha256Hex(bytes)

    private fun fake(bytes: ByteArray, totalBytes: Long = bytes.size.toLong()) =
        ApkDownloader(openStream = { ApkStream(totalBytes = totalBytes, input = ByteArrayInputStream(bytes)) })

    private fun destination(): File = File(temp.root, "updates/${ReleaseFixtures.APK_NAME}")

    @Test
    fun `a verified download is written atomically and reports the sha256`() = runBlocking {
        val destination = destination()
        val progress = mutableListOf<Pair<Long, Long>>()

        val outcome = fake(bytes).download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = sha.uppercase(),
            expectedSizeBytes = bytes.size.toLong(),
            onProgress = { read, total -> progress += read to total },
        )

        val success = assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(destination, success.file)
        assertEquals(sha, success.sha256)
        assertEquals(sha, Checksum.sha256Hex(destination))
        assertEquals(sha, Checksum.sha256Hex(success.file))
        assertTrue(bytes.contentEquals(destination.readBytes()))
        assertFalse(File(destination.parentFile, destination.name + ".part").exists())
        assertEquals(sha, Checksum.sha256Hex(bytes))
        assertTrue(progress.isNotEmpty())
        assertEquals(bytes.size.toLong(), progress.last().first)
        assertEquals(bytes.size.toLong(), progress.last().second)
    }

    @Test
    fun `a checksum mismatch deletes the partial file and leaves no apk behind`() = runBlocking {
        val destination = destination()

        val outcome = fake(bytes).download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = "0".repeat(64),
            expectedSizeBytes = bytes.size.toLong(),
        )

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.CHECKSUM_MISMATCH, failure.reason)
        assertFalse(destination.exists(), "a mismatched APK must never be left at the destination")
        assertTrue(destination.parentFile!!.listFiles().isNullOrEmpty(), "the .part file must be deleted")
    }

    @Test
    fun `without a published checksum the download fails closed without opening the stream`() = runBlocking {
        val destination = destination()
        var streamOpened = false
        val downloader = ApkDownloader(openStream = {
            streamOpened = true
            ApkStream(totalBytes = bytes.size.toLong(), input = ByteArrayInputStream(bytes))
        })

        val outcome = downloader.download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = null,
            expectedSizeBytes = bytes.size.toLong(),
        )

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.CHECKSUM_UNAVAILABLE, failure.reason)
        assertFalse(streamOpened)
        assertFalse(destination.exists())
    }

    @Test
    fun `a blank or malformed checksum fails closed without opening the stream`() = runBlocking {
        val destination = destination()
        var streamOpened = false
        val downloader = ApkDownloader(openStream = {
            streamOpened = true
            ApkStream(totalBytes = bytes.size.toLong(), input = ByteArrayInputStream(bytes))
        })

        for (badSha in listOf("", "   ", "not-a-sha256", "md5:d41d8cd98f00b204e9800998ecf8427e")) {
            val outcome = downloader.download(
                url = ReleaseFixtures.APK_URL,
                destination = destination,
                expectedSha256 = badSha,
                expectedSizeBytes = bytes.size.toLong(),
            )
            val failure = assertIs<DownloadOutcome.Failure>(outcome)
            assertEquals(DownloadFailureReason.CHECKSUM_UNAVAILABLE, failure.reason, "badSha=$badSha")
            assertFalse(streamOpened)
            assertFalse(destination.exists())
        }
    }

    @Test
    fun `an untrusted download url is refused before opening the stream or deleting existing files`() = runBlocking {
        val destination = destination()
        destination.parentFile!!.mkdirs()
        destination.writeText("keep-me")
        var streamOpened = false
        val downloader = ApkDownloader(openStream = {
            streamOpened = true
            ApkStream(totalBytes = bytes.size.toLong(), input = ByteArrayInputStream(bytes))
        })

        for (badUrl in listOf(
            "http://github.com/Terry-Blossom/OpenMausBot-Android/releases/download/v0.11.31/app.apk",
            "https://evil.example/app.apk",
        )) {
            val outcome = downloader.download(
                url = badUrl,
                destination = destination,
                expectedSha256 = sha,
                expectedSizeBytes = bytes.size.toLong(),
            )
            val failure = assertIs<DownloadOutcome.Failure>(outcome)
            assertEquals(DownloadFailureReason.NETWORK, failure.reason, "badUrl=$badUrl")
            assertFalse(streamOpened)
            assertEquals("keep-me", destination.readText())
        }
    }

    @Test
    fun `an existing apk with the same name is replaced`() = runBlocking {
        val destination = destination()
        destination.parentFile!!.mkdirs()
        destination.writeText("old download")

        val outcome = fake(bytes).download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = sha,
            expectedSizeBytes = bytes.size.toLong(),
        )

        assertIs<DownloadOutcome.Success>(outcome)
        assertTrue(bytes.contentEquals(destination.readBytes()))
    }

    @Test
    fun `stale files from earlier releases are removed`() = runBlocking {
        val directory = File(temp.root, "updates")
        directory.mkdirs()
        val olderApk = File(directory, "OpenMausBot-Android-0.11.30.apk").apply { writeText("older") }
        val stalePart = File(directory, "OpenMausBot-Android-0.11.29.apk.part").apply { writeText("partial") }
        val stray = File(directory, "something-else.bin").apply { writeText("stray") }
        val destination = destination()

        val outcome = fake(bytes).download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = sha,
            expectedSizeBytes = bytes.size.toLong(),
        )

        assertIs<DownloadOutcome.Success>(outcome)
        assertFalse(olderApk.exists())
        assertFalse(stalePart.exists())
        assertFalse(stray.exists())
        assertEquals(listOf(destination.name), directory.listFiles()!!.map { it.name })
    }

    @Test
    fun `an unable-to-open response is a network failure and leaves nothing behind`() = runBlocking {
        val destination = destination()
        val downloader = ApkDownloader(openStream = { throw IOException("boom") })

        val outcome = downloader.download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = sha,
            expectedSizeBytes = bytes.size.toLong(),
        )

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.NETWORK, failure.reason)
        assertTrue(failure.message.contains("boom"), failure.message)
        assertFalse(destination.exists())
        assertTrue(destination.parentFile!!.listFiles().isNullOrEmpty())
    }

    @Test
    fun `a stream that dies midway deletes the partial file`() = runBlocking {
        val destination = destination()
        var calls = 0
        val broken = object : InputStream() {
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (calls++ == 0) {
                    b.fill(7, off, off + minOf(len, 1024))
                    return 1024
                }
                throw IOException("connection reset")
            }
        }
        val downloader = ApkDownloader(
            openStream = { ApkStream(totalBytes = 5000, input = broken) },
        )

        val outcome = downloader.download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = sha,
            expectedSizeBytes = 5000,
        )

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.NETWORK, failure.reason)
        assertTrue(failure.message.contains("connection reset"), failure.message)
        assertFalse(destination.exists())
        assertTrue(destination.parentFile!!.listFiles().isNullOrEmpty())
    }

    @Test
    fun `progress is throttled, monotonic and ends at the full size`() = runBlocking {
        val big = ByteArray(600_000) { (it % 251).toByte() }
        val destination = destination()
        val progress = mutableListOf<Pair<Long, Long>>()

        val outcome = fake(big).download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = Checksum.sha256Hex(big),
            expectedSizeBytes = big.size.toLong(),
            onProgress = { read, total -> progress += read to total },
        )

        assertIs<DownloadOutcome.Success>(outcome)
        assertTrue(progress.size in 2..6, "throttled progress, got ${progress.size} callbacks")
        assertEquals(big.size.toLong(), progress.last().first)
        assertEquals(big.size.toLong(), progress.last().second)
        val reads = progress.map { it.first }
        assertEquals(reads.sorted(), reads, "progress must never go backwards")
        assertTrue(reads.toSet().size == reads.size, "progress must not repeat a byte count")
    }

    @Test
    fun `an unknown stream length falls back to the asset size for progress`() = runBlocking {
        val destination = destination()
        val progress = mutableListOf<Pair<Long, Long>>()

        val outcome = fake(bytes, totalBytes = -1L).download(
            url = ReleaseFixtures.APK_URL,
            destination = destination,
            expectedSha256 = sha,
            expectedSizeBytes = bytes.size.toLong(),
            onProgress = { read, total -> progress += read to total },
        )

        assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(bytes.size.toLong(), progress.last().first)
        assertEquals(bytes.size.toLong(), progress.last().second)
    }
}

class ApkDownloaderHttpTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val client = OkHttpClient()
    private val bytes = ByteArray(70_000) { (it * 13 % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun downloader() = ApkDownloader(
        openStream = { url -> openOkHttpApkStream(client, url, validateUrl = { true }) },
        validateUrl = { true },
    )

    @Test
    fun `okhttp streaming downloads and verifies a release asset`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(bytes)))
        val destination = File(temp.root, "updates/${ReleaseFixtures.APK_NAME}")

        val outcome = downloader().download(
            url = server.url("/download.apk").toString(),
            destination = destination,
            expectedSha256 = Checksum.sha256Hex(bytes),
            expectedSizeBytes = bytes.size.toLong(),
        )

        val success = assertIs<DownloadOutcome.Success>(outcome)
        assertTrue(bytes.contentEquals(success.file.readBytes()))
        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("OpenMausBot-Android", recorded.getHeader("User-Agent"))
    }

    @Test
    fun `an HTTP error from the asset host is a network failure`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("missing"))
        val destination = File(temp.root, "updates/${ReleaseFixtures.APK_NAME}")

        val outcome = downloader().download(
            url = server.url("/download.apk").toString(),
            destination = destination,
            expectedSha256 = Checksum.sha256Hex(bytes),
            expectedSizeBytes = bytes.size.toLong(),
        )

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.NETWORK, failure.reason)
        assertTrue(failure.message.contains("404"), failure.message)
        assertFalse(destination.exists())
        assertTrue(destination.parentFile!!.listFiles().isNullOrEmpty())
    }

    @Test
    fun `default okHttpDownloader rejects http url without contacting server`() = runBlocking {
        val destination = File(temp.root, "updates/${ReleaseFixtures.APK_NAME}")
        val outcome = okHttpDownloader(client).download(
            url = server.url("/download.apk").toString(),
            destination = destination,
            expectedSha256 = Checksum.sha256Hex(bytes),
            expectedSizeBytes = bytes.size.toLong(),
        )

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.NETWORK, failure.reason)
        assertEquals(0, server.requestCount)
        assertFalse(destination.exists())
    }

    @Test
    fun `openOkHttpApkStream blocks redirect to untrusted url`(): Unit = runBlocking {
        val base = server.url("/").toString()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://evil.example/app.apk"))
        val error = try {
            openOkHttpApkStream(client, server.url("/start.apk").toString()) { it.startsWith(base) }
            null
        } catch (expected: IOException) {
            expected
        }
        assertIs<IOException>(error)
    }
}
