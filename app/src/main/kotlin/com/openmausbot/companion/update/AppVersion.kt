package com.openmausbot.companion.update

/**
 * The numeric part of an app version, read the way releases are tagged:
 * `vMAJOR.MINOR.PATCH` with an optional pre-release/build suffix.
 *
 * The app's own `versionName` can carry a suffix too — the preview flavour ends
 * in `-threads-preview` — so the suffix is kept but never blocks an update to a
 * newer numeric core. A pre-release of the same core ranks *below* the final
 * release (`0.11.31-rc.1 < 0.11.31`), which is the usual semver ordering and
 * keeps a release candidate from being offered to someone already on it.
 */
data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<AppVersion> {
    val core: String get() = "$major.$minor.$patch"

    val isPreRelease: Boolean get() = preRelease != null

    override fun compareTo(other: AppVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            // A final release outranks any pre-release of the same core.
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }

    /** `0.11.31` or `0.11.31-beta.1` — never with the leading `v`. */
    fun display(): String = if (preRelease == null) core else "$core-$preRelease"

    override fun toString(): String = display()

    companion object {
        private val PATTERN = Regex(
            "^[vV]?(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$",
        )

        /**
         * Parses `MAJOR.MINOR.PATCH`, optionally prefixed with `v`/`V` and
         * optionally followed by `-pre-release` and `+build` metadata.
         * Returns null for anything else; nothing is guessed.
         */
        fun parse(raw: String): AppVersion? {
            val match = PATTERN.matchEntire(raw.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            val preRelease = match.groupValues[4].takeIf { it.isNotEmpty() }
            return AppVersion(major, minor, patch, preRelease)
        }
    }
}
