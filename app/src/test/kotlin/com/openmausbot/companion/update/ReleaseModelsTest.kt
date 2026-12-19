package com.openmausbot.companion.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException

class ReleaseParserTest {

    @Test
    fun `reads the fields an in-app update needs from GitHub's latest release payload`() {
        val release = ReleaseParser.parse(ReleaseFixtures.latestJson)

        assertEquals("v0.11.31", release.tagName)
        assertEquals("OpenMausBot Android v0.11.31", release.name)
        assertEquals(ReleaseFixtures.HTML_URL, release.htmlUrl)
        assertEquals(ReleaseFixtures.PUBLISHED_AT, release.publishedAt)
        assertEquals("0.11.31", release.versionName)
        assertEquals(AppVersion(0, 11, 31), release.version)

        assertEquals(2, release.assets.size)
        assertEquals(
            ReleaseAsset(
                name = "OpenMausBot-Android-0.11.31.apk",
                browserDownloadUrl = ReleaseFixtures.APK_URL,
                size = 26_749_453L,
                digest = "sha256:${ReleaseFixtures.APK_SHA256}",
            ),
            release.assets[0],
        )
        assertEquals(
            ReleaseAsset(
                name = "OpenMausBot-Android-0.11.31.apk.sha256",
                browserDownloadUrl = ReleaseFixtures.SHA_URL,
                size = 98L,
                digest = "sha256:${ReleaseFixtures.SHA_FILE_SHA256}",
            ),
            release.assets[1],
        )
    }

    @Test
    fun `a release without a name falls back to its tag`() {
        val json = ReleaseFixtures.releaseJson(tagName = "v0.12.0", name = null)
        val release = ReleaseParser.parse(json)

        assertEquals("v0.12.0", release.tagName)
        assertEquals("v0.12.0", release.name)
        assertTrue(release.assets.isEmpty())
    }

    @Test
    fun `a tag without the leading v keeps its version`() {
        val release = ReleaseParser.parse(ReleaseFixtures.releaseJson(tagName = "0.12.0"))
        assertEquals("0.12.0", release.versionName)
        assertEquals(AppVersion(0, 12, 0), release.version)
    }

    @Test
    fun `malformed JSON is rejected`() {
        assertFailsWith<SerializationException> { ReleaseParser.parse("") }
        assertFailsWith<SerializationException> { ReleaseParser.parse("<html>not json</html>") }
        assertFailsWith<SerializationException> { ReleaseParser.parse("{\"tag_name\": ") }
        assertFailsWith<SerializationException> { ReleaseParser.parse("[]") }
        // The one field an update cannot do without.
        assertFailsWith<SerializationException> { ReleaseParser.parse("{\"name\":\"no tag\"}") }
    }

    @Test
    fun `a blank tag is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            ReleaseParser.parse("{\"tag_name\":\"   \"}")
        }
    }
}

class ReleaseAssetsTest {

    @Test
    fun `the exact release-workflow APK name is preferred over any other apk`() {
        val debugApk = ReleaseAsset("OpenMausBot-Android-0.11.31-debug.apk", "https://example.test/debug.apk")
        val release = ReleaseFixtures.release(
            assets = listOf(debugApk, ReleaseFixtures.apkAsset, ReleaseFixtures.checksumAsset),
        )

        assertEquals(ReleaseFixtures.apkAsset, ReleaseAssets.selectApk(release))
        assertEquals(ReleaseFixtures.checksumAsset, ReleaseAssets.selectChecksum(release))
    }

    @Test
    fun `any apk asset is the fallback when the exact name is absent`() {
        val renamed = ReleaseAsset(
            name = "OpenMausBot-Android-universal.apk",
            browserDownloadUrl = "https://example.test/universal.apk",
        )
        val release = ReleaseFixtures.release(assets = listOf(ReleaseFixtures.checksumAsset, renamed))

        assertEquals(renamed, ReleaseAssets.selectApk(release))
        assertNull(ReleaseAssets.selectChecksum(release), "a checksum must match the APK that was picked")

        val withSidecar = ReleaseFixtures.release(
            assets = listOf(
                renamed,
                ReleaseAsset("${renamed.name}.sha256", "https://example.test/universal.apk.sha256"),
                ReleaseFixtures.checksumAsset,
            ),
        )
        assertEquals(
            "OpenMausBot-Android-universal.apk.sha256",
            ReleaseAssets.selectChecksum(withSidecar)?.name,
        )
    }

    @Test
    fun `the checksum sidecar never counts as the apk and the sha256 sidecar is exact`() {
        val onlyChecksum = ReleaseFixtures.release(assets = listOf(ReleaseFixtures.checksumAsset))
        assertNull(ReleaseAssets.selectApk(onlyChecksum))
        assertNull(ReleaseAssets.selectChecksum(onlyChecksum))

        val release = ReleaseFixtures.release()
        assertEquals(
            "OpenMausBot-Android-0.11.31.apk.sha256",
            ReleaseAssets.selectChecksum(release)?.name,
        )
        assertNull(ReleaseAssets.selectChecksum(release, apk = null))
    }

    @Test
    fun `assets without a download url are not usable`() {
        val broken = ReleaseFixtures.apkAsset.copy(browserDownloadUrl = "   ")
        val fallback = ReleaseAsset("OpenMausBot-Android-fallback.apk", "https://example.test/fallback.apk")
        val release = ReleaseFixtures.release(assets = listOf(broken, fallback))

        assertEquals(fallback, ReleaseAssets.selectApk(release))
    }

    @Test
    fun `expected asset name follows the tag without its v`() {
        assertEquals("OpenMausBot-Android-0.11.31.apk", ReleaseAssets.expectedApkName("0.11.31"))
    }
}

class ChecksumTest {

    @Test
    fun `the first 64-hex token of a sha256sum line is the checksum`() {
        assertEquals(ReleaseFixtures.APK_SHA256, Checksum.parseSha256File(ReleaseFixtures.shaFileText))
        assertEquals(ReleaseFixtures.APK_SHA256, Checksum.parseSha256File("${ReleaseFixtures.APK_SHA256}  file.apk"))
        // sha256sum's binary-mode marker and upper-case output are both fine.
        assertEquals(ReleaseFixtures.APK_SHA256, Checksum.parseSha256File("${ReleaseFixtures.APK_SHA256} *file.apk"))
        assertEquals(
            ReleaseFixtures.APK_SHA256,
            Checksum.parseSha256File("${ReleaseFixtures.APK_SHA256.uppercase()}  file.apk\n"),
        )
        // Two lines: the first checksum wins.
        val second = "c".repeat(64)
        assertEquals(
            ReleaseFixtures.APK_SHA256,
            Checksum.parseSha256File("${ReleaseFixtures.APK_SHA256}  a.apk\n$second  b.apk\n"),
        )
    }

    @Test
    fun `text without a standalone 64-hex token has no checksum`() {
        for (raw in listOf(
            "",
            "   ",
            "not a checksum",
            "a".repeat(63),
            "a".repeat(65),
            "g".repeat(64),
            "sha256:short",
            "<html>404</html>",
        )) {
            assertNull(Checksum.parseSha256File(raw), "expected no checksum from \"$raw\"")
        }
    }

    @Test
    fun `github asset digests are accepted only when they are sha256`() {
        assertEquals(
            ReleaseFixtures.APK_SHA256,
            Checksum.parseDigest("sha256:${ReleaseFixtures.APK_SHA256}"),
        )
        assertEquals(
            ReleaseFixtures.APK_SHA256,
            Checksum.parseDigest("SHA256:${ReleaseFixtures.APK_SHA256.uppercase()}"),
        )
        assertEquals(
            ReleaseFixtures.APK_SHA256,
            Checksum.parseDigest("  ${ReleaseFixtures.APK_SHA256}  "),
        )
        assertNull(Checksum.parseDigest(null))
        assertNull(Checksum.parseDigest(""))
        assertNull(Checksum.parseDigest("   "))
        assertNull(Checksum.parseDigest("sha512:${"a".repeat(128)}"))
        assertNull(Checksum.parseDigest("md5:${"a".repeat(32)}"))
        assertNull(Checksum.parseDigest("sha256:abc"))
        assertNull(Checksum.parseDigest("sha256:${"a".repeat(65)}"))
    }

    @Test
    fun `sha256 matches the known vectors and compares case-insensitively`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Checksum.sha256Hex("abc".toByteArray()),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Checksum.sha256Hex(ByteArray(0)),
        )
        val actual = Checksum.sha256Hex("downloaded apk bytes".toByteArray())
        assertTrue(Checksum.matches(actual.uppercase(), actual))
        assertFalse(Checksum.matches("0".repeat(64), actual))
        assertFalse(Checksum.matches(null, actual))
        assertFalse(Checksum.matches(actual.dropLast(1), actual))
    }

    @Test
    fun `the file hash streams the same digest as the byte hash`() {
        val file = kotlin.io.path.createTempFile(prefix = "sha-", suffix = ".bin").toFile()
        try {
            val bytes = ByteArray(300_000) { (it * 31 % 251).toByte() }
            file.writeBytes(bytes)
            assertEquals(Checksum.sha256Hex(bytes), Checksum.sha256Hex(file))
            assertNotNull(Checksum.sha256Hex(file))
        } finally {
            file.delete()
        }
    }
}
