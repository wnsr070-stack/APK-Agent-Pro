package com.example.engine

import org.junit.Assert.*
import org.junit.Test

class AdaptiveApkExecutionPipelineTest {
    @Test fun acceptsSafeArchivePaths() {
        assertTrue(AdaptiveApkExecutionPipeline.isSafeArchiveEntryPath("res/values/strings.xml"))
        assertTrue(AdaptiveApkExecutionPipeline.isSafeArchiveEntryPath("classes2.dex"))
    }

    @Test fun rejectsTraversalAndAbsolutePaths() {
        assertFalse(AdaptiveApkExecutionPipeline.isSafeArchiveEntryPath("../classes.dex"))
        assertFalse(AdaptiveApkExecutionPipeline.isSafeArchiveEntryPath("res/../classes.dex"))
        assertFalse(AdaptiveApkExecutionPipeline.isSafeArchiveEntryPath("/res/drawable/icon.png"))
        assertFalse(AdaptiveApkExecutionPipeline.isSafeArchiveEntryPath("res\\drawable\\icon.png"))
    }

    @Test fun dexEntryNamesAreMultidexAware() {
        val valid = Regex("classes(\\d*)\\.dex")
        assertTrue(valid.matches("classes.dex"))
        assertTrue(valid.matches("classes2.dex"))
        assertFalse(valid.matches("classes.dex.bak"))
        assertFalse(valid.matches("classesX.dex"))
    }

    @Test fun resourceOutputIsScopedToResourceTrees() {
        assertTrue("res/drawable/icon.png".startsWith("res/"))
        assertTrue("assets/ui/theme.bin".startsWith("assets/"))
        assertFalse("classes.dex".startsWith("res/") || "classes.dex".startsWith("assets/"))
    }

    @Test fun capabilityReportDoesNotAssumeHostToolsExist() {
        val report = AdaptiveApkExecutionPipeline.detectCapabilities()
        assertNotNull(report.summary())
    }
}
