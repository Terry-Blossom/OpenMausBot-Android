package com.openmausbot.companion.update

/**
 * Shared GitHub API fixtures for the update tests.
 *
 * [latestJson] mirrors the real `GET /repos/Terry-Blossom/OpenMausBot-Android/releases/latest`
 * payload: the same field names and types, with the fields the updater ignores
 * (author, uploader, body, tarball, ...) still present so `ignoreUnknownKeys`
 * is exercised too.
 */
internal object ReleaseFixtures {
    const val TAG = "v0.11.31"
    const val APK_NAME = "OpenMausBot-Android-0.11.31.apk"
    const val SHA_NAME = "OpenMausBot-Android-0.11.31.apk.sha256"
    const val APK_SHA256 = "6203d57d48066f40668b3e07f78e3526b9e7d0a0d3d548500f0ca6b4008bdc9b"
    val SHA_FILE_SHA256 = "b".repeat(64)
    const val APK_SIZE = 26_749_453L
    const val HTML_URL = "https://github.com/Terry-Blossom/OpenMausBot-Android/releases/tag/v0.11.31"
    val APK_URL =
        "https://github.com/Terry-Blossom/OpenMausBot-Android/releases/download/v0.11.31/$APK_NAME"
    val SHA_URL =
        "https://github.com/Terry-Blossom/OpenMausBot-Android/releases/download/v0.11.31/$SHA_NAME"
    const val PUBLISHED_AT = "2026-12-20T10:00:00Z"

    /** A real `sha256sum` output line: `{hex}  {filename}`. */
    val shaFileText: String = "$APK_SHA256  $APK_NAME\n"

    val apkAsset = ReleaseAsset(
        name = APK_NAME,
        browserDownloadUrl = APK_URL,
        size = APK_SIZE,
        digest = "sha256:$APK_SHA256",
    )

    val checksumAsset = ReleaseAsset(
        name = SHA_NAME,
        browserDownloadUrl = SHA_URL,
        size = 98,
        digest = "sha256:$SHA_FILE_SHA256",
    )

    val defaultAssets: List<ReleaseAsset> = listOf(apkAsset, checksumAsset)

    val latestJson: String = """
        {
          "url": "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/488133409",
          "assets_url": "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/488133409/assets",
          "upload_url": "https://uploads.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/488133409/assets{?name,label}",
          "html_url": "$HTML_URL",
          "id": 488133409,
          "author": {
            "login": "github-actions[bot]",
            "id": 41898282,
            "type": "Bot"
          },
          "node_id": "RE_kwDOWFcl284dGFMh",
          "tag_name": "$TAG",
          "target_commitish": "main",
          "name": "OpenMausBot Android $TAG",
          "draft": false,
          "immutable": false,
          "prerelease": false,
          "created_at": "2026-12-20T09:50:00Z",
          "updated_at": "2026-12-20T10:00:05Z",
          "published_at": "$PUBLISHED_AT",
          "assets": [
            {
              "url": "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/assets/901848279",
              "id": 901848279,
              "node_id": "RA_kwDOWFcl2841wRzX",
              "name": "$APK_NAME",
              "label": "",
              "uploader": {
                "login": "github-actions[bot]",
                "id": 41898282,
                "type": "Bot"
              },
              "content_type": "application/vnd.android.package-archive",
              "state": "uploaded",
              "size": $APK_SIZE,
              "digest": "sha256:$APK_SHA256",
              "download_count": 7,
              "created_at": "2026-12-20T10:00:01Z",
              "updated_at": "2026-12-20T10:00:02Z",
              "browser_download_url": "$APK_URL"
            },
            {
              "url": "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/assets/901848281",
              "id": 901848281,
              "node_id": "RA_kwDOWFcl2841wRzZ",
              "name": "$SHA_NAME",
              "label": "",
              "content_type": "application/octet-stream",
              "state": "uploaded",
              "size": 98,
              "digest": "sha256:$SHA_FILE_SHA256",
              "download_count": 3,
              "created_at": "2026-12-20T10:00:01Z",
              "updated_at": "2026-12-20T10:00:01Z",
              "browser_download_url": "$SHA_URL"
            }
          ],
          "tarball_url": "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/tarball/$TAG",
          "zipball_url": "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/zipball/$TAG",
          "body": "## 検証用チェックサム (SHA-256)\n\n```\n$APK_SHA256  $APK_NAME\n```"
        }
    """.trimIndent()

    fun release(
        tagName: String = TAG,
        assets: List<ReleaseAsset> = defaultAssets,
        htmlUrl: String = HTML_URL,
    ): AppRelease = AppRelease(
        tagName = tagName,
        name = "OpenMausBot Android $tagName",
        htmlUrl = htmlUrl,
        publishedAt = PUBLISHED_AT,
        assets = assets,
    )

    /** A minimal release JSON for tags/ assets other than the main fixture's. */
    fun releaseJson(
        tagName: String,
        name: String? = null,
        assets: List<ReleaseAsset> = emptyList(),
    ): String {
        val nameField = if (name == null) "null" else "\"$name\""
        val assetsJson = assets.joinToString(separator = ",") { asset ->
            """
            {
              "name": "${asset.name}",
              "size": ${asset.size},
              "browser_download_url": "${asset.browserDownloadUrl}"
              ${asset.digest?.let { ",\"digest\": \"$it\"" }.orEmpty()}
            }
            """.trimIndent()
        }
        return """
            {
              "tag_name": "$tagName",
              "name": $nameField,
              "html_url": "$HTML_URL",
              "published_at": "$PUBLISHED_AT",
              "assets": [$assetsJson]
            }
        """.trimIndent()
    }
}
