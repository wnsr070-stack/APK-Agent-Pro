package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ResourceDoctorEngineTest {
    private fun createApk(includeTable: Boolean): File {
        val file = File.createTempFile("resource-doctor-test-", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("res/drawable/icon.png"))
            zip.write(byteArrayOf(4, 5, 6))
            zip.closeEntry()
            if (includeTable) {
                zip.putNextEntry(ZipEntry("resources.arsc"))
                val table = ByteArray(12)
                table[0] = 2
                table[2] = 12
                table[4] = 12
                zip.write(table)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test fun reportsMissingResourceTableWithoutCrashing() {
        val apk = createApk(includeTable = false)
        try {
            val report = ResourceDoctorEngine().inspectApk(apk)
            assertFalse(report.tableFound)
            assertEquals(1, report.resourceFileCount)
            assertTrue(report.errors.single().contains("resources.arsc"))
        } finally { apk.delete() }
    }

    @Test fun readsResourceTableAndResourceDirectoryInventory() {
        val apk = createApk(includeTable = true)
        try {
            val report = ResourceDoctorEngine().inspectApk(apk)
            assertTrue(report.tableFound)
            assertEquals(1, report.resourceFileCount)
            assertTrue(report.resourceDirectories.containsKey("res/drawable"))
            assertEquals(0, report.table?.packages?.size)
            assertTrue(report.warnings.isNotEmpty())
        } finally { apk.delete() }
    }
}
