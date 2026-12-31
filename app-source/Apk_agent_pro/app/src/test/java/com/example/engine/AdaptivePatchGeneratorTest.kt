package com.example.engine

import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class AdaptivePatchGeneratorTest {
    private val source = """{"feature":false,"label":"demo"}"""
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun request(
        path: String = "assets/config.json",
        intent: PatchIntent = PatchIntent.TEXT_RESOURCE,
        find: String = "\"feature\":false",
        replacement: String = "\"feature\":true",
        content: String = source,
        sourceHash: String = hash(content),
        occurrence: Int? = null
    ) = PatchGenerationRequest(
        packageName = "com.example.target",
        versionName = "2.4.1",
        intent = intent,
        userGoal = "Enable the requested feature",
        targetFilePath = path,
        sourceText = content,
        findText = find,
        replacementText = replacement,
        expectedSourceSha256 = sourceHash,
        occurrenceIndex = occurrence
    )

    private fun generate(value: PatchGenerationRequest) =
        AdaptivePatchGenerator.generate(value, "com.example.target", "2.4.1")

    @Test fun createsEvidenceBoundProposalWithoutApplyingIt() {
        val result = generate(request())
        assertEquals(PatchProposalStatus.READY, result.status)
        assertNotNull(result.patch)
        assertEquals(1, result.patch?.expectedOccurrences)
        assertEquals(0, result.patch?.selectedOccurrence)
        assertTrue(result.patch?.preview?.contains("\"feature\":true") == true)
    }

    @Test fun duplicateMatchesReturnContextInsteadOfSilentlyChangingTheWrongOne() {
        val duplicate = """{"speed":2,"preview":{"speed":2}}"""
        val result = generate(request(content = duplicate, find = "\"speed\":2", replacement = "\"speed\":4"))
        assertEquals(PatchProposalStatus.REJECTED, result.status)
        assertTrue(result.reason.contains("occurs 2 times"))
        val resolved = generate(request(content = duplicate, find = "\"speed\":2", replacement = "\"speed\":4", occurrence = 1))
        assertEquals(PatchProposalStatus.READY, resolved.status)
        assertTrue(resolved.patch!!.preview.contains("\"preview\":{\"speed\":4}"))
    }

    @Test fun rejectsStaleSourceHash() {
        assertEquals(PatchProposalStatus.REJECTED, generate(request(sourceHash = "0".repeat(64))).status)
    }

    @Test fun allowsSafeTextTargetsOutsideTheOldAssetsWhitelist() {
        assertEquals(PatchProposalStatus.READY, generate(request(path = "res/values/strings.xml")).status)
        assertEquals(PatchProposalStatus.REJECTED, generate(request(path = "../outside/config.json")).status)
    }

    @Test fun rejectsIdentityMismatchAndNoOp() {
        assertEquals(PatchProposalStatus.REJECTED,
            AdaptivePatchGenerator.generate(request(), "com.example.other", "2.4.1").status)
        assertEquals(PatchProposalStatus.REJECTED,
            generate(request(find = "feature", replacement = "feature")).status)
    }

    @Test fun protectedPurchaseAndLicenseControlsRemainOutsideThePatchPath() {
        val result = generate(request(intent = PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL))
        assertEquals(PatchProposalStatus.REJECTED, result.status)
    }
}
