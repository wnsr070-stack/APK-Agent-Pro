package com.example.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class IpcTargetDescriptor(
    val packageName: String,
    val processName: String,
    val targetId: String,
    val regionId: String,
    val protocolVersion: Int,
    val debuggable: Boolean,
    val canRead: Boolean,
    val canWrite: Boolean
)

/** IPC client for the separately installed, signature-protected synthetic test target. */
class AndroidMemoryTargetIpcClient(
    private val context: Context,
    private val expectedPackageName: String = TARGET_PACKAGE,
    private val expectedProcessName: String = TARGET_PROCESS_NAME,
    private val expectedTargetId: String = TARGET_ID,
    private val expectedRegionId: String = TARGET_REGION_ID
) {
    companion object {
        const val TARGET_PACKAGE = "com.aistudio.apkagentpro.memorytarget"
        const val TARGET_ID = "apk-agent-pro-memory-target-v1"
        const val TARGET_PROCESS_NAME = TARGET_PACKAGE
        const val TARGET_REGION_ID = "synthetic-state-v1"
        const val ACTION = "com.aistudio.apkagentpro.memorytarget.BIND_MEMORY_TEST"
        const val PERMISSION = "com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT"
        const val MSG_DESCRIBE = 1
        const val MSG_READ = 2
        const val MSG_WRITE = 3
        const val MSG_LIST = 4
        const val MSG_RESPONSE = 100
    }

    // java.lang.Object exposes JVM monitor wait/notifyAll used by this Binder connection gate.
    private val lock = java.lang.Object()
    private var remote: Messenger? = null
    private var bound = false
    private val callbackThread = HandlerThread("memory-target-ipc").apply { start() }
    private val callbackHandler = Handler(callbackThread.looper)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: android.os.IBinder) {
            synchronized(lock) { remote = Messenger(service); lock.notifyAll() }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            synchronized(lock) { remote = null; lock.notifyAll() }
        }
    }

    fun connect(timeoutMs: Long = 5000): IpcTargetDescriptor? {
        val intent = Intent(ACTION).setComponent(ComponentName(TARGET_PACKAGE,
            "com.aistudio.apkagentpro.memorytarget.MemoryTestService"))
        val accepted = context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        if (!accepted) {
            val pm = context.packageManager
            val resolved = runCatching {
                pm.resolveService(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                    ?.serviceInfo?.let { "${it.packageName}/${it.name}; exported=${it.exported}; enabled=${it.enabled}; permission=${it.permission}" }
            }.getOrNull() ?: "unresolved"
            val installed = runCatching {
                pm.getPackageInfo(TARGET_PACKAGE, 0).packageName
            }.getOrNull() ?: "not-installed"
            val permission = context.checkSelfPermission(PERMISSION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            throw IllegalStateException(
                "BIND_SERVICE_RETURNED_FALSE; target=$installed; resolved=$resolved; signaturePermissionGranted=$permission"
            )
        }
        synchronized(lock) {
            bound = true
            val deadline = System.currentTimeMillis() + timeoutMs
            while (remote == null && System.currentTimeMillis() < deadline) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining > 0) lock.wait(remaining)
            }
        }
        val result = request(MSG_DESCRIBE) ?: run { disconnect(); return null }
        val descriptor = IpcTargetDescriptor(
            result.getString("package").orEmpty(), result.getString("processName").orEmpty(),
            result.getString("targetId").orEmpty(), result.getString("regionId").orEmpty(),
            result.getInt("protocol"), result.getBoolean("debuggable"),
            result.getBoolean("read"), result.getBoolean("write")
        )
        if (descriptor.packageName != expectedPackageName || descriptor.processName != expectedProcessName ||
            descriptor.targetId != expectedTargetId || descriptor.regionId != expectedRegionId ||
            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead || !descriptor.canWrite) {
            disconnect()
            return null
        }
        return descriptor
    }

    fun listValues(): List<String> =
        request(MSG_LIST)?.getStringArrayList("ids")?.toList().orEmpty()

    fun read(id: String): String? {
        val data = Bundle().apply { putString("id", id) }
        return request(MSG_READ, data)?.getString("value")
    }

    fun write(id: String, value: String): Boolean {
        val data = Bundle().apply { putString("id", id); putString("value", value) }
        return request(MSG_WRITE, data)?.getBoolean("success") == true
    }

    fun disconnect() {
        synchronized(lock) {
            if (bound) runCatching { context.unbindService(serviceConnection) }
            bound = false
            remote = null
        }
        callbackThread.quitSafely()
    }

    private fun request(what: Int, data: Bundle = Bundle()): Bundle? {
        val target = synchronized(lock) { remote } ?: return null
        val latch = CountDownLatch(1)
        val response = AtomicReference<Bundle?>()
        val reply = Messenger(Handler(callbackThread.looper) { message ->
            if (message.what == MSG_RESPONSE) response.set(message.data)
            latch.countDown()
            true
        })
        return try {
            target.send(Message.obtain(null, what).apply { this.data = data; replyTo = reply })
            if (!latch.await(5, TimeUnit.SECONDS)) null else response.get()?.takeIf { it.getBoolean("success") }
        } catch (_: RemoteException) { null }
    }
}
