package com.nooralhakami.docreader.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyEvaluatorTest {

    private fun sampleManifest(
        latestVersion: String = "1.1.0",
        latestCode: Int = 2,
        minVersion: String = "1.0.0",
        minCode: Int = 1,
        force: Boolean = false,
    ) = UpdateManifest(
        latestVersion = latestVersion,
        latestVersionCode = latestCode,
        minSupportedVersion = minVersion,
        minSupportedVersionCode = minCode,
        downloadUrl = "https://github.com/nooralhakami/doc-reader-android/releases/download/v1.1.0/DocReader-1.1.0-release.apk",
        downloadPageUrl = "https://nooralhakami.github.io/doc-reader-android/",
        sha256 = "abc123",
        releaseNotesAr = "ملاحظات التحديث",
        releaseNotesEn = "Update notes",
        forceUpdate = force,
        publishedAt = "2027-01-15",
    )

    @Test
    fun disabledByDefaultWhenOptInIsOff() {
        val decision = UpdatePolicyEvaluator.evaluate(
            currentVersion = "1.0.0",
            currentVersionCode = 1,
            manifest = sampleManifest(force = true, minVersion = "2.0.0"),
            optInEnabled = false,
        )
        assertEquals(UpdateDecision.DisabledByPrivacyDefault, decision)
    }

    @Test
    fun returnsUpToDateWhenVersionsMatchOrLocalIsNewer() {
        val same = UpdatePolicyEvaluator.evaluate("1.1.0", 2, sampleManifest(), optInEnabled = true)
        assertTrue(same is UpdateDecision.UpToDate)
        val newer = UpdatePolicyEvaluator.evaluate("1.2.0", 3, sampleManifest(), optInEnabled = true)
        assertTrue(newer is UpdateDecision.UpToDate)
    }

    @Test
    fun returnsOptionalUpdateWhenNewerAndNotForced() {
        val decision = UpdatePolicyEvaluator.evaluate("1.0.0", 1, sampleManifest(force = false), optInEnabled = true)
        assertTrue(decision is UpdateDecision.OptionalUpdate)
        assertEquals("1.1.0", (decision as UpdateDecision.OptionalUpdate).manifest.latestVersion)
    }

    @Test
    fun returnsForcedUpdateWhenBelowMinSupportedVersion() {
        val decision = UpdatePolicyEvaluator.evaluate(
            currentVersion = "1.0.0",
            currentVersionCode = 1,
            manifest = sampleManifest(latestVersion = "2.0.0", latestCode = 5, minVersion = "1.5.0", minCode = 3),
            optInEnabled = true,
        )
        assertTrue(decision is UpdateDecision.ForcedUpdate)
        assertEquals(ForcedUpdateReason.BELOW_MIN_SUPPORTED, (decision as UpdateDecision.ForcedUpdate).reason)
    }

    @Test
    fun returnsForcedUpdateWhenForceFlagSetOnNewerRelease() {
        val decision = UpdatePolicyEvaluator.evaluate(
            currentVersion = "1.0.0",
            currentVersionCode = 1,
            manifest = sampleManifest(latestVersion = "1.1.0", latestCode = 2, minVersion = "1.0.0", minCode = 1, force = true),
            optInEnabled = true,
        )
        assertTrue(decision is UpdateDecision.ForcedUpdate)
        assertEquals(ForcedUpdateReason.FORCE_FLAG, (decision as UpdateDecision.ForcedUpdate).reason)
    }

    @Test
    fun parserAcceptsCanonicalAndLegacyKeysAndRejectsMalformedJson() {
        val canonical = """
            {
              "latestVersion": "1.2.0",
              "latestVersionCode": 3,
              "minSupportedVersion": "1.0.0",
              "minSupportedVersionCode": 1,
              "downloadUrl": "https://example.com/app.apk",
              "sha256": "deadbeef",
              "releaseNotesAr": "إصدار \"جديد\"",
              "forceUpdate": false,
              "nested": {"ignored": [1, 2, 3]}
            }
        """.trimIndent()
        val parsed = UpdateManifestParser.parse(canonical).getOrThrow()
        assertEquals("1.2.0", parsed.latestVersion)
        assertEquals(3, parsed.latestVersionCode)
        assertEquals("https://example.com/app.apk", parsed.downloadUrl)
        assertEquals("إصدار \"جديد\"", parsed.releaseNotesAr)

        val legacy = """
            {
              "latestVersion": "1.0.0",
              "latestVersionCode": 6,
              "minSupportedVersionCode": 1,
              "apkUrl": "https://example.com/legacy.apk",
              "releaseNotes": "legacy note",
              "forceUpdate": true
            }
        """.trimIndent()
        val parsedLegacy = UpdateManifestParser.parse(legacy).getOrThrow()
        assertEquals("https://example.com/legacy.apk", parsedLegacy.downloadUrl)
        assertEquals("legacy note", parsedLegacy.releaseNotesAr)
        assertTrue(parsedLegacy.forceUpdate)

        assertTrue(UpdateManifestParser.parse("not json").isFailure)
        assertTrue(UpdateManifestParser.parse("""{"latestVersion":"bad"}""").isFailure)
    }

    @Test
    fun semanticVersionComparisonWorks() {
        assertTrue(SemanticVersion.parse("1.0.0")!! < SemanticVersion.parse("1.0.1")!!)
        assertTrue(SemanticVersion.parse("1.9.0")!! < SemanticVersion.parse("1.10.0")!!)
        assertTrue(SemanticVersion.parse("v2.0.0-beta")!! > SemanticVersion.parse("1.99.99")!!)
    }
}
