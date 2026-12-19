package com.openmausbot.companion.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One downloadable file attached to a GitHub release. */
data class ReleaseAsset(
    val name: String,
    val browserDownloadUrl: String,
    val size: Long = 0L,
    /** GitHub's own digest for the asset (`sha256:<hex>`), when the API supplies it. */
    val digest: String? = null,
)

/** A published GitHub release, narrowed to what an in-app update needs. */
data class AppRelease(
    val tagName: String,
    val name: String,
    val htmlUrl: String,
    val publishedAt: String?,
    val assets: List<ReleaseAsset>,
) {
    /** The version the tag names; null when the tag is not `vMAJOR.MINOR.PATCH`. */
    val version: AppVersion? get() = AppVersion.parse(tagName)

    /** The tag without its leading `v`: the string the release assets are named after. */
    val versionName: String get() = tagName.trim().removePrefix("v").removePrefix("V")
}

/**
 * The subset of GitHub's `GET /repos/{owner}/{repo}/releases/latest` payload
 * the updater reads. Everything else the API sends is ignored.
 */
@Serializable
internal data class GitHubReleasePayload(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GitHubAssetPayload> = emptyList(),
)

@Serializable
internal data class GitHubAssetPayload(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val size: Long = 0L,
    val digest: String? = null,
)

/** Reads the GitHub release JSON into [AppRelease]. */
object ReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * @throws kotlinx.serialization.SerializationException when [body] is not a
     *   release object, or [IllegalArgumentException] when its tag is blank.
     */
    fun parse(body: String): AppRelease {
        val payload = json.decodeFromString(GitHubReleasePayload.serializer(), body)
        val tagName = payload.tagName.trim()
        require(tagName.isNotEmpty()) { "Release has no tag name." }
        return AppRelease(
            tagName = tagName,
            name = payload.name?.trim()?.takeIf { it.isNotEmpty() } ?: tagName,
            htmlUrl = payload.htmlUrl?.trim().orEmpty(),
            publishedAt = payload.publishedAt,
            assets = payload.assets.map { asset ->
                ReleaseAsset(
                    name = asset.name,
                    browserDownloadUrl = asset.browserDownloadUrl,
                    size = asset.size,
                    digest = asset.digest,
                )
            },
        )
    }
}

/**
 * Which asset in a release is the installable APK, and which is its checksum.
 *
 * The release workflow uploads `OpenMausBot-Android-<version>.apk` and
 * `OpenMausBot-Android-<version>.apk.sha256`. The exact name is preferred so an
 * unrelated `.apk` attached to the release (a test build, a debug variant) is
 * never installed by mistake; any other `.apk` is the fallback for a release
 * that named its asset differently.
 */
object ReleaseAssets {
    fun expectedApkName(versionName: String): String = "OpenMausBot-Android-$versionName.apk"

    fun selectApk(release: AppRelease): ReleaseAsset? {
        val usable = release.assets.filter { it.name.isNotBlank() && it.browserDownloadUrl.isNotBlank() }
        val expected = expectedApkName(release.versionName)
        return usable.firstOrNull { it.name == expected }
            ?: usable.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
    }

    /** The `<apkName>.sha256` sidecar attached to the same release, when there is one. */
    fun selectChecksum(release: AppRelease, apk: ReleaseAsset? = selectApk(release)): ReleaseAsset? {
        if (apk == null) return null
        return release.assets.firstOrNull {
            it.name == "${apk.name}.sha256" && it.browserDownloadUrl.isNotBlank()
        }
    }
}
