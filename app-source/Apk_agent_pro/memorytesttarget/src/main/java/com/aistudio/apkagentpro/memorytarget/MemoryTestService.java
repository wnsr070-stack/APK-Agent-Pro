package com.aistudio.apkagentpro.memorytarget;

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
                            String processName = getApplicationInfo().processName;
                            response.putString("processName", processName == null || processName.isEmpty() ? getPackageName() : processName);
                            response.putString("regionId", "synthetic-state-v1");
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
