package com.nooralhakami.docreader.core.update

/**
 * Semantic version (MAJOR.MINOR.PATCH) with safe parsing and natural ordering.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val SEMVER_REGEX = Regex("""^v?(\d+)(?:\.(\d+))?(?:\.(\d+))?(?:[-+].*)?$""")

        fun parse(raw: String?): SemanticVersion? {
            if (raw.isNullOrBlank()) return null
            val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val patch = match.groupValues[3].toIntOrNull() ?: 0
            return SemanticVersion(major, minor, patch)
        }
    }
}

/**
 * Parsed representation of `update.json` hosted alongside the download site/repository.
 *
 * Compatible with both canonical keys (`downloadUrl`, `minSupportedVersion`, `releaseNotesAr`)
 * and legacy keys (`apkUrl`, `minSupportedVersionCode`, `releaseNotes`).
 */
data class UpdateManifest(
    val latestVersion: String,
    val latestVersionCode: Int,
    val minSupportedVersion: String,
    val minSupportedVersionCode: Int,
    val downloadUrl: String,
    val downloadPageUrl: String,
    val sha256: String,
    val releaseNotesAr: String,
    val releaseNotesEn: String,
    val forceUpdate: Boolean,
    val publishedAt: String,
)

enum class ForcedUpdateReason {
    BELOW_MIN_SUPPORTED,
    FORCE_FLAG,
}

sealed class UpdateDecision {
    /** Privacy-first default: user has not opted into update checks. */
    data object DisabledByPrivacyDefault : UpdateDecision()

    /** Installed version is equal to or newer than the manifest's latest version. */
    data class UpToDate(val currentVersion: String) : UpdateDecision()

    /** A newer release exists and is optional (user can dismiss / choose "Later"). */
    data class OptionalUpdate(val manifest: UpdateManifest) : UpdateDecision()

    /**
     * An update is marked required either because the installed version is below
     * `minSupportedVersion`/`minSupportedVersionCode` OR because `forceUpdate == true`
     * on a newer release. Never updates silently.
     */
    data class ForcedUpdate(
        val manifest: UpdateManifest,
        val reason: ForcedUpdateReason,
    ) : UpdateDecision()
}

/**
 * Evaluates optional vs forced update decisions purely deterministically.
 */
object UpdatePolicyEvaluator {

    fun evaluate(
        currentVersion: String,
        currentVersionCode: Int,
        manifest: UpdateManifest,
        optInEnabled: Boolean,
    ): UpdateDecision {
        if (!optInEnabled) return UpdateDecision.DisabledByPrivacyDefault

        val currentSemver = SemanticVersion.parse(currentVersion)
            ?: return UpdateDecision.UpToDate(currentVersion)
        val latestSemver = SemanticVersion.parse(manifest.latestVersion)
        val minSemver = SemanticVersion.parse(manifest.minSupportedVersion)

        val belowMinSemver = minSemver != null && currentSemver < minSemver
        val belowMinCode = manifest.minSupportedVersionCode > 0 &&
            currentVersionCode < manifest.minSupportedVersionCode

        if (belowMinSemver || belowMinCode) {
            return UpdateDecision.ForcedUpdate(manifest, ForcedUpdateReason.BELOW_MIN_SUPPORTED)
        }

        val hasNewerSemver = latestSemver != null && latestSemver > currentSemver
        val hasNewerCode = manifest.latestVersionCode > currentVersionCode
        val isNewer = hasNewerSemver || (latestSemver == currentSemver && hasNewerCode) ||
            (latestSemver == null && hasNewerCode)

        if (!isNewer) return UpdateDecision.UpToDate(currentVersion)

        return if (manifest.forceUpdate) {
            UpdateDecision.ForcedUpdate(manifest, ForcedUpdateReason.FORCE_FLAG)
        } else {
            UpdateDecision.OptionalUpdate(manifest)
        }
    }
}

/**
 * Minimal zero-dependency JSON parser for `update.json` so `:core` stays tiny and
 * works identically on JVM tests and Android without adding Gson/Moshi/kotlinx-serialization.
 */
object UpdateManifestParser {

    fun parse(json: String): Result<UpdateManifest> {
        val trimmed = json.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return Result.failure(IllegalArgumentException("update.json must be a JSON object"))
        }

        return try {
            val map = parseFlatObject(trimmed)
            val latestVersion = stringField(map, "latestVersion")
                ?: return Result.failure(IllegalArgumentException("Missing required field: latestVersion"))
            if (SemanticVersion.parse(latestVersion) == null) {
                return Result.failure(IllegalArgumentException("Invalid semver in latestVersion: $latestVersion"))
            }

            val latestCode = intField(map, "latestVersionCode") ?: 0
            val minSupportedVersion = stringField(map, "minSupportedVersion") ?: "1.0.0"
            val minSupportedCode = intField(map, "minSupportedVersionCode") ?: 1
            val downloadUrl = stringField(map, "downloadUrl")
                ?: stringField(map, "apkUrl")
                ?: return Result.failure(IllegalArgumentException("Missing required field: downloadUrl"))
            val downloadPageUrl = stringField(map, "downloadPageUrl")
                ?: "https://nooralhakami.github.io/doc-reader-android/"
            val sha256 = stringField(map, "sha256").orEmpty()
            val notesFallback = stringField(map, "releaseNotes").orEmpty()
            val notesAr = stringField(map, "releaseNotesAr") ?: notesFallback
            val notesEn = stringField(map, "releaseNotesEn") ?: notesFallback
            val forceUpdate = boolField(map, "forceUpdate") ?: false
            val publishedAt = stringField(map, "publishedAt").orEmpty()

            Result.success(
                UpdateManifest(
                    latestVersion = latestVersion,
                    latestVersionCode = latestCode,
                    minSupportedVersion = minSupportedVersion,
                    minSupportedVersionCode = minSupportedCode,
                    downloadUrl = downloadUrl,
                    downloadPageUrl = downloadPageUrl,
                    sha256 = sha256,
                    releaseNotesAr = notesAr,
                    releaseNotesEn = notesEn,
                    forceUpdate = forceUpdate,
                    publishedAt = publishedAt,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun stringField(map: Map<String, String>, key: String): String? {
        val raw = map[key] ?: return null
        return if (raw == "null") null else raw
    }

    private fun intField(map: Map<String, String>, key: String): Int? =
        map[key]?.toIntOrNull()

    private fun boolField(map: Map<String, String>, key: String): Boolean? =
        when (map[key]?.lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }

    private fun parseFlatObject(src: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var i = 1
        val n = src.length - 1

        fun skipWs() {
            while (i < n && src[i].isWhitespace()) i++
        }

        fun readQuotedString(): String {
            if (i >= n || src[i] != '"') throw IllegalArgumentException("Expected '\"' at index $i")
            i++
            val sb = StringBuilder()
            while (i < n) {
                val c = src[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= n) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > n) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(i, i + 4)
                                sb.append(hex.toInt(16).toChar())
                                i += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        fun readToken(): String {
            val start = i
            while (i < n && src[i] != ',' && src[i] != '}' && !src[i].isWhitespace()) i++
            return src.substring(start, i)
        }

        fun skipNestedValue() {
            val opener = src[i]
            val closer = if (opener == '{') '}' else ']'
            var depth = 0
            while (i < n) {
                val c = src[i]
                if (c == '"') {
                    readQuotedString()
                    continue
                }
                if (c == opener) depth++
                if (c == closer) {
                    depth--
                    i++
                    if (depth == 0) return
                    continue
                }
                i++
            }
            throw IllegalArgumentException("Unterminated nested value")
        }

        while (i < n) {
            skipWs()
            if (i >= n) break
            if (src[i] == ',') {
                i++
                continue
            }
            val key = readQuotedString()
            skipWs()
            if (i >= n || src[i] != ':') throw IllegalArgumentException("Expected ':' after key '$key'")
            i++
            skipWs()
            if (i >= n) throw IllegalArgumentException("Unexpected end after ':'")
            val value = when (src[i]) {
                '"' -> readQuotedString()
                '{', '[' -> {
                    skipNestedValue()
                    continue
                }
                else -> readToken()
            }
            result[key] = value
        }
        return result
    }
}
