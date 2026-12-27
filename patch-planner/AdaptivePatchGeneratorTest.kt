package com.example.engine

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePatchGeneratorTest {
    private val source = """{"feature":false,"label":"demo"}"""
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun request(
        path: String = "assets/config.json",
        intent: PatchIntent = PatchIntent.TEXT_RESOURCE,
        authorized: Boolean = true,
        find: String = "\"feature\":false",
        replacement: String = "\"feature\":true",
        content: String = source,
        sourceHash: String = hash(content)
    ) = PatchGenerationRequest(
        packageName = "com.example.owned",
        versionName = "2.4.1",
        intent = intent,
        ownershipOrAuthorizationVerified = authorized,
        userGoal = "Enable the documented test feature",
        targetFilePath = path,
        sourceText = content,
        findText = find,
        replacementText = replacement,
        expectedSourceSha256 = sourceHash
    )

    private fun generate(value: PatchGenerationRequest) =
        AdaptivePatchGenerator.generate(value, "com.example.owned", "2.4.1")

    @Test fun createsEvidenceBoundProposalWithoutApplyingIt() {
        val result = generate(request())
        assertEquals(PatchProposalStatus.READY, result.status)
        assertNotNull(result.patch)
        assertEquals(1, result.patch?.expectedOccurrences)
        assertTrue(result.patch?.preview?.contains("\"feature\":true") == true)
        assertTrue(result.reason.contains("no files were changed"))
    }

    @Test fun rejectsAmbiguousAnchor() {
        val result = generate(request(content = """{"feature":false,"copy":"feature":false}"""))
        assertEquals(PatchProposalStatus.REJECTED, result.status)
        assertNull(result.patch)
    }

    @Test fun rejectsStaleSourceHash() {
        val result = generate(request(sourceHash = "0".repeat(64)))
        assertEquals(PatchProposalStatus.REJECTED, result.status)
    }

    @Test fun rejectsUnsafePathsAndUnsupportedFiles() {
        listOf("../assets/config.json", "assets/../../x.json", "assets/classes.dex", "res/xml/config.xml")
            .forEach { path ->
                assertEquals(PatchProposalStatus.REJECTED, generate(request(path = path)).status)
            }
    }

    @Test fun rejectsUnverifiedScopeAndIdentityMismatch() {
        assertEquals(PatchProposalStatus.REJECTED, generate(request(authorized = false)).status)
        val mismatch = AdaptivePatchGenerator.generate(request(), "com.example.other", "2.4.1")
        assertEquals(PatchProposalStatus.REJECTED, mismatch.status)
    }

    @Test fun protectedPurchaseAndLicenseControlsAreNotPatchGenerated() {
        val result = generate(request(intent = PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL))
        assertEquals(PatchProposalStatus.REJECTED, result.status)
        assertNull(result.patch)
        assertTrue(result.reason.contains("sandbox"))
    }

    @Test fun rejectsNoOpAndEmptyReplacement() {
        assertEquals(PatchProposalStatus.REJECTED,
            generate(request(find = "feature", replacement = "feature")).status)
        assertEquals(PatchProposalStatus.REJECTED,
            generate(request(replacement = "")).status)
    }
}
