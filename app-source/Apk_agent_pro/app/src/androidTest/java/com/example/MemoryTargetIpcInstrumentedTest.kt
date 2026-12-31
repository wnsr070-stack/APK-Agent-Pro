package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.engine.AndroidMemoryTargetIpcClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryTargetIpcInstrumentedTest {
    @Test fun rejectsMismatchedTargetAndRegionIdentity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wrongTarget = AndroidMemoryTargetIpcClient(context, expectedTargetId = "wrong-target")
        try { assertNull("Wrong target identity must be rejected", wrongTarget.connect()) }
        finally { wrongTarget.disconnect() }

        val wrongRegion = AndroidMemoryTargetIpcClient(context, expectedRegionId = "wrong-region")
        try { assertNull("Wrong region identity must be rejected", wrongRegion.connect()) }
        finally { wrongRegion.disconnect() }
    }

    @Test fun readsWritesAndAuditsNamedValuesAcrossSeparateAppProcess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = AndroidMemoryTargetIpcClient(context)
        val pm = context.packageManager
        val component = android.content.ComponentName(
            AndroidMemoryTargetIpcClient.TARGET_PACKAGE,
            "com.aistudio.apkagentpro.memorytarget.MemoryTestService"
        )
        val targetInfo = pm.getPackageInfo(
            AndroidMemoryTargetIpcClient.TARGET_PACKAGE,
            android.content.pm.PackageManager.GET_SERVICES or android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val serviceInfo = pm.getServiceInfo(component, 0)
        assertTrue("Target service must be enabled", serviceInfo.enabled)
        assertTrue("Target service must be exported for the test client", serviceInfo.exported)
        assertEquals(AndroidMemoryTargetIpcClient.PERMISSION, serviceInfo.permission)
        assertEquals(
            "Signature permission must be granted to the APK Agent Pro test package",
            android.content.pm.PackageManager.PERMISSION_GRANTED,
            pm.checkPermission(AndroidMemoryTargetIpcClient.PERMISSION, context.packageName)
        )
        assertEquals(AndroidMemoryTargetIpcClient.TARGET_PACKAGE, targetInfo.packageName)
        try {
            val descriptor = client.connect()
            assertNotNull("Separate test target service must bind", descriptor)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PACKAGE, descriptor!!.packageName)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PROCESS_NAME, descriptor.processName)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_ID, descriptor.targetId)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_REGION_ID, descriptor.regionId)
            assertTrue(client.listValues().contains("player.hp"))
            assertEquals("100", client.read("player.hp"))
            assertTrue(client.write("player.hp", "777"))
            assertEquals("777", client.read("player.hp"))
            assertFalse(client.write("arbitrary.address", "1"))
            assertFalse(client.write("debug.feature_flag", "2"))
            assertFalse(client.write("player.hp", "NaN"))
            assertFalse(client.write("movement.speed", "Infinity"))
            assertEquals("777", client.read("player.hp"))
            assertEquals("12.500000", client.read("movement.speed"))
        } finally {
            client.disconnect()
        }
        assertNull("Disconnected IPC client must not read", client.read("player.hp"))
    }
}
