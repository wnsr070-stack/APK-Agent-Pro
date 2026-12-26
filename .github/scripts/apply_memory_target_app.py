from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
settings = root / "settings.gradle.kts"
text = settings.read_text(encoding="utf-8")
# Do not depend on the exact formatting or argument list of the app include.
# Add the module as an explicit standalone include so Gradle always creates
# :memorytesttarget and its variant tasks.
if not any('include(' in line and '":memorytesttarget"' in line for line in text.splitlines()):
    settings.write_text(text.rstrip() + '\n\ninclude(":memorytesttarget")\n', encoding="utf-8")

# A dedicated, separately packaged Android application. It exposes only named,
# synthetic test variables over a signature-protected Messenger service.
module = root / "memorytesttarget"
(module / "src/main/java/com/aistudio/apkagentpro/memorytarget").mkdir(parents=True, exist_ok=True)
(module / "src/main").mkdir(parents=True, exist_ok=True)
(module / "build.gradle.kts").write_text('''plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.aistudio.apkagentpro.memorytarget"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.aistudio.apkagentpro.memorytarget"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
''', encoding="utf-8")
(module / "src/main/AndroidManifest.xml").write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <permission
        android:name="com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT"
        android:protectionLevel="signature" />
    <application android:allowBackup="false" android:label="APK Agent Memory Test Target">
        <service
            android:name=".MemoryTestService"
            android:exported="true"
            android:permission="com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT">
            <intent-filter>
                <action android:name="com.aistudio.apkagentpro.memorytarget.BIND_MEMORY_TEST" />
            </intent-filter>
        </service>
    </application>
</manifest>
''', encoding="utf-8")
(module / "src/main/java/com/aistudio/apkagentpro/memorytarget/MemoryTestService.java").write_text(r'''package com.aistudio.apkagentpro.memorytarget;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Separate-process test target. Only synthetic, named values are exposed. */
public final class MemoryTestService extends Service {
    public static final int MSG_DESCRIBE = 1;
    public static final int MSG_READ = 2;
    public static final int MSG_WRITE = 3;
    public static final int MSG_LIST = 4;
    public static final int MSG_RESPONSE = 100;
    private final Map<String, String> values = new LinkedHashMap<>();
    private Messenger messenger;

    @Override public void onCreate() {
        super.onCreate();
        values.put("player.hp", "100");
        values.put("wallet.coins", "2500");
        values.put("movement.speed", "12.500000");
        values.put("debug.feature_flag", "0");
        messenger = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override public void handleMessage(Message message) {
                Bundle response = new Bundle();
                try {
                    Bundle input = message.getData();
                    String id = input.getString("id", "");
                    switch (message.what) {
                        case MSG_DESCRIBE:
                            response.putString("package", getPackageName());
                            response.putString("targetId", "apk-agent-pro-memory-target-v1");
                            response.putInt("protocol", 1);
                            response.putBoolean("debuggable", (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0);
                            response.putBoolean("read", true);
                            response.putBoolean("write", true);
                            response.putBoolean("success", true);
                            break;
                        case MSG_LIST:
                            response.putStringArrayList("ids", new java.util.ArrayList<>(values.keySet()));
                            response.putBoolean("success", true);
                            break;
                        case MSG_READ:
                            if (values.containsKey(id)) {
                                response.putString("value", values.get(id));
                                response.putBoolean("success", true);
                            } else response.putString("error", "Variable is not allowlisted");
                            break;
                        case MSG_WRITE:
                            String value = input.getString("value", "");
                            if (!values.containsKey(id)) response.putString("error", "Variable is not allowlisted");
                            else if (!valid(id, value)) response.putString("error", "Invalid value");
                            else {
                                values.put(id, value);
                                response.putString("value", value);
                                response.putBoolean("success", true);
                            }
                            break;
                        default:
                            response.putString("error", "Unsupported operation");
                    }
                    Message reply = Message.obtain(null, MSG_RESPONSE);
                    reply.setData(response);
                    message.replyTo.send(reply);
                } catch (RemoteException ignored) { }
            }
        });
    }

    private boolean valid(String id, String value) {
        try {
            switch (id) {
                case "player.hp":
                case "wallet.coins":
                    Integer.parseInt(value); return true;
                case "movement.speed":
                    float speed = Float.parseFloat(value); return !Float.isNaN(speed) && !Float.isInfinite(speed);
                case "debug.feature_flag":
                    int flag = Integer.parseInt(value); return flag == 0 || flag == 1;
                default: return false;
            }
        } catch (NumberFormatException ex) { return false; }
    }

    @Override public IBinder onBind(Intent intent) { return messenger.getBinder(); }
}
''', encoding="utf-8")

# Signature permission must be declared by the client before it binds.
manifest = root / "app/src/main/AndroidManifest.xml"
m = manifest.read_text(encoding="utf-8")
permission = '<uses-permission android:name="com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT" />'
if permission not in m:
    m = m.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
                  '<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n    ' + permission, 1)
if '<queries>' not in m:
    m = m.replace(permission, permission + '\\n    <queries><package android:name="com.aistudio.apkagentpro.memorytarget" /></queries>', 1)
manifest.write_text(m, encoding="utf-8")

# Client IPC adapter uses an explicit component and request/reply Messenger channel.
client = root / "app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt"
client.parent.mkdir(parents=True, exist_ok=True)
client.write_text(r'''package com.example.engine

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
    val targetId: String,
    val protocolVersion: Int,
    val debuggable: Boolean,
    val canRead: Boolean,
    val canWrite: Boolean
)

/** IPC client for the separately installed, signature-protected synthetic test target. */
class AndroidMemoryTargetIpcClient(private val context: Context) {
    companion object {
        const val TARGET_PACKAGE = "com.aistudio.apkagentpro.memorytarget"
        const val TARGET_ID = "apk-agent-pro-memory-target-v1"
        const val ACTION = "com.aistudio.apkagentpro.memorytarget.BIND_MEMORY_TEST"
        const val PERMISSION = "com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT"
        const val MSG_DESCRIBE = 1
        const val MSG_READ = 2
        const val MSG_WRITE = 3
        const val MSG_LIST = 4
        const val MSG_RESPONSE = 100
    }

    private val lock = Any()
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
        if (!accepted) return null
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
            result.getString("package").orEmpty(), result.getString("targetId").orEmpty(),
            result.getInt("protocol"), result.getBoolean("debuggable"),
            result.getBoolean("read"), result.getBoolean("write")
        )
        if (descriptor.packageName != TARGET_PACKAGE || descriptor.targetId != TARGET_ID ||
            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead) {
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
''', encoding="utf-8")

# Instrumented test crosses the actual Android Binder process boundary.
test = root / "app/src/androidTest/java/com/example/MemoryTargetIpcInstrumentedTest.kt"
test.parent.mkdir(parents=True, exist_ok=True)
test.write_text(r'''package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.engine.AndroidMemoryTargetIpcClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryTargetIpcInstrumentedTest {
    @Test fun readsWritesAndAuditsNamedValuesAcrossSeparateAppProcess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = AndroidMemoryTargetIpcClient(context)
        try {
            val descriptor = client.connect()
            assertNotNull("Separate test target service must bind", descriptor)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PACKAGE, descriptor!!.packageName)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_ID, descriptor.targetId)
            assertTrue(client.listValues().contains("player.hp"))
            assertEquals("100", client.read("player.hp"))
            assertTrue(client.write("player.hp", "777"))
            assertEquals("777", client.read("player.hp"))
            assertFalse(client.write("arbitrary.address", "1"))
            assertFalse(client.write("debug.feature_flag", "2"))
            assertEquals("777", client.read("player.hp"))
        } finally {
            client.disconnect()
        }
        assertNull("Disconnected IPC client must not read", client.read("player.hp"))
    }
}
''', encoding="utf-8")

print("MEMORY_TARGET_APP_CREATED=true")
print("MEMORY_TARGET_PACKAGE=com.aistudio.apkagentpro.memorytarget")
print("MEMORY_TARGET_IPC=BINDER_MESSENGER")
print("MEMORY_TARGET_PERMISSION=SIGNATURE")
print("TEST_SCOPE=SYNTHETIC_NAMED_VALUES_ONLY")
, re.MULTILINE)
if not include_pattern.search(text):
    settings.write_text(text.rstrip() + '\\n\\ninclude(":memorytesttarget")\\n', encoding="utf-8")

# A dedicated, separately packaged Android application. It exposes only named,
# synthetic test variables over a signature-protected Messenger service.
module = root / "memorytesttarget"
(module / "src/main/java/com/aistudio/apkagentpro/memorytarget").mkdir(parents=True, exist_ok=True)
(module / "src/main").mkdir(parents=True, exist_ok=True)
(module / "build.gradle.kts").write_text('''plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.aistudio.apkagentpro.memorytarget"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.aistudio.apkagentpro.memorytarget"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
''', encoding="utf-8")
(module / "src/main/AndroidManifest.xml").write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <permission
        android:name="com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT"
        android:protectionLevel="signature" />
    <application android:allowBackup="false" android:label="APK Agent Memory Test Target">
        <service
            android:name=".MemoryTestService"
            android:exported="true"
            android:permission="com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT">
            <intent-filter>
                <action android:name="com.aistudio.apkagentpro.memorytarget.BIND_MEMORY_TEST" />
            </intent-filter>
        </service>
    </application>
</manifest>
''', encoding="utf-8")
(module / "src/main/java/com/aistudio/apkagentpro/memorytarget/MemoryTestService.java").write_text(r'''package com.aistudio.apkagentpro.memorytarget;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Separate-process test target. Only synthetic, named values are exposed. */
public final class MemoryTestService extends Service {
    public static final int MSG_DESCRIBE = 1;
    public static final int MSG_READ = 2;
    public static final int MSG_WRITE = 3;
    public static final int MSG_LIST = 4;
    public static final int MSG_RESPONSE = 100;
    private final Map<String, String> values = new LinkedHashMap<>();
    private Messenger messenger;

    @Override public void onCreate() {
        super.onCreate();
        values.put("player.hp", "100");
        values.put("wallet.coins", "2500");
        values.put("movement.speed", "12.500000");
        values.put("debug.feature_flag", "0");
        messenger = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override public void handleMessage(Message message) {
                Bundle response = new Bundle();
                try {
                    Bundle input = message.getData();
                    String id = input.getString("id", "");
                    switch (message.what) {
                        case MSG_DESCRIBE:
                            response.putString("package", getPackageName());
                            response.putString("targetId", "apk-agent-pro-memory-target-v1");
                            response.putInt("protocol", 1);
                            response.putBoolean("debuggable", (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0);
                            response.putBoolean("read", true);
                            response.putBoolean("write", true);
                            response.putBoolean("success", true);
                            break;
                        case MSG_LIST:
                            response.putStringArrayList("ids", new java.util.ArrayList<>(values.keySet()));
                            response.putBoolean("success", true);
                            break;
                        case MSG_READ:
                            if (values.containsKey(id)) {
                                response.putString("value", values.get(id));
                                response.putBoolean("success", true);
                            } else response.putString("error", "Variable is not allowlisted");
                            break;
                        case MSG_WRITE:
                            String value = input.getString("value", "");
                            if (!values.containsKey(id)) response.putString("error", "Variable is not allowlisted");
                            else if (!valid(id, value)) response.putString("error", "Invalid value");
                            else {
                                values.put(id, value);
                                response.putString("value", value);
                                response.putBoolean("success", true);
                            }
                            break;
                        default:
                            response.putString("error", "Unsupported operation");
                    }
                    Message reply = Message.obtain(null, MSG_RESPONSE);
                    reply.setData(response);
                    message.replyTo.send(reply);
                } catch (RemoteException ignored) { }
            }
        });
    }

    private boolean valid(String id, String value) {
        try {
            switch (id) {
                case "player.hp":
                case "wallet.coins":
                    Integer.parseInt(value); return true;
                case "movement.speed":
                    float speed = Float.parseFloat(value); return !Float.isNaN(speed) && !Float.isInfinite(speed);
                case "debug.feature_flag":
                    int flag = Integer.parseInt(value); return flag == 0 || flag == 1;
                default: return false;
            }
        } catch (NumberFormatException ex) { return false; }
    }

    @Override public IBinder onBind(Intent intent) { return messenger.getBinder(); }
}
''', encoding="utf-8")

# Signature permission must be declared by the client before it binds.
manifest = root / "app/src/main/AndroidManifest.xml"
m = manifest.read_text(encoding="utf-8")
permission = '<uses-permission android:name="com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT" />'
if permission not in m:
    m = m.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
                  '<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n    ' + permission, 1)
if '<queries>' not in m:
    m = m.replace(permission, permission + '\\n    <queries><package android:name="com.aistudio.apkagentpro.memorytarget" /></queries>', 1)
manifest.write_text(m, encoding="utf-8")

# Client IPC adapter uses an explicit component and request/reply Messenger channel.
client = root / "app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt"
client.parent.mkdir(parents=True, exist_ok=True)
client.write_text(r'''package com.example.engine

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
    val targetId: String,
    val protocolVersion: Int,
    val debuggable: Boolean,
    val canRead: Boolean,
    val canWrite: Boolean
)

/** IPC client for the separately installed, signature-protected synthetic test target. */
class AndroidMemoryTargetIpcClient(private val context: Context) {
    companion object {
        const val TARGET_PACKAGE = "com.aistudio.apkagentpro.memorytarget"
        const val TARGET_ID = "apk-agent-pro-memory-target-v1"
        const val ACTION = "com.aistudio.apkagentpro.memorytarget.BIND_MEMORY_TEST"
        const val PERMISSION = "com.aistudio.apkagentpro.memorytarget.permission.ACCESS_TEST_ENDPOINT"
        const val MSG_DESCRIBE = 1
        const val MSG_READ = 2
        const val MSG_WRITE = 3
        const val MSG_LIST = 4
        const val MSG_RESPONSE = 100
    }

    private val lock = Any()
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
        if (!accepted) return null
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
            result.getString("package").orEmpty(), result.getString("targetId").orEmpty(),
            result.getInt("protocol"), result.getBoolean("debuggable"),
            result.getBoolean("read"), result.getBoolean("write")
        )
        if (descriptor.packageName != TARGET_PACKAGE || descriptor.targetId != TARGET_ID ||
            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead) {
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
''', encoding="utf-8")

# Instrumented test crosses the actual Android Binder process boundary.
test = root / "app/src/androidTest/java/com/example/MemoryTargetIpcInstrumentedTest.kt"
test.parent.mkdir(parents=True, exist_ok=True)
test.write_text(r'''package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.engine.AndroidMemoryTargetIpcClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryTargetIpcInstrumentedTest {
    @Test fun readsWritesAndAuditsNamedValuesAcrossSeparateAppProcess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = AndroidMemoryTargetIpcClient(context)
        try {
            val descriptor = client.connect()
            assertNotNull("Separate test target service must bind", descriptor)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PACKAGE, descriptor!!.packageName)
            assertEquals(AndroidMemoryTargetIpcClient.TARGET_ID, descriptor.targetId)
            assertTrue(client.listValues().contains("player.hp"))
            assertEquals("100", client.read("player.hp"))
            assertTrue(client.write("player.hp", "777"))
            assertEquals("777", client.read("player.hp"))
            assertFalse(client.write("arbitrary.address", "1"))
            assertFalse(client.write("debug.feature_flag", "2"))
            assertEquals("777", client.read("player.hp"))
        } finally {
            client.disconnect()
        }
        assertNull("Disconnected IPC client must not read", client.read("player.hp"))
    }
}
''', encoding="utf-8")

print("MEMORY_TARGET_APP_CREATED=true")
print("MEMORY_TARGET_PACKAGE=com.aistudio.apkagentpro.memorytarget")
print("MEMORY_TARGET_IPC=BINDER_MESSENGER")
print("MEMORY_TARGET_PERMISSION=SIGNATURE")
print("TEST_SCOPE=SYNTHETIC_NAMED_VALUES_ONLY")
