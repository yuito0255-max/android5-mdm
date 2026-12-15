package com.example.mdm5;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {
    private static final String DB_URL = "https://my-mdm-db-c0a95-default-rtdb" + ".firebaseio.com";
    private DevicePolicyManager dpm;
    private ComponentName adminComponent;
    private String deviceId;
    private Handler handler = new Handler();
    private TextView tv;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tv = new TextView(this);
        tv.setTextSize(18);
        tv.setPadding(40, 40, 40, 40);
        setContentView(tv);

        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        adminComponent = new ComponentName(this, MyDeviceAdminReceiver.class);
        deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);

        updateStatusText("起動完了・待機中");
        registerDevice();
        startPolling();
    }

    private void updateStatusText(final String msg) {
        runOnUiThread(() -> {
            boolean active = dpm.isAdminActive(adminComponent);
            tv.setText("MDM Agent 稼働中\n\n"
                + "管理者権限: " + (active ? "✅ 有効" : "❌ 無効") + "\n"
                + "端末ID: " + deviceId + "\n"
                + "状態: " + msg);
        });
    }

    private void registerDevice() {
        new Thread(() -> {
            try {
                URL url = new URL(DB_URL + "/devices/" + deviceId + ".json");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PATCH");
                conn.setDoOutput(true);
                String json = "{\"model\":\"" + Build.MODEL + "\",\"status\":\"online\",\"command\":\"none\"}";
                OutputStream os = conn.getOutputStream();
                os.write(json.getBytes("UTF-8"));
                os.close();
                conn.getResponseCode();
            } catch (Exception e) {
                updateStatusText("通信エラー: " + e.getMessage());
            }
        }).start();
    }

    private void startPolling() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                checkCommand();
                handler.postDelayed(this, 3000);
            }
        }, 3000);
    }

    private void checkCommand() {
        new Thread(() -> {
            try {
                URL url = new URL(DB_URL + "/devices/" + deviceId + "/command.json");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                String res = br.readLine();
                if (res != null) {
                    String cmd = res.replace("\"", "").trim();
                    if ("lock".equals(cmd)) {
                        runOnUiThread(() -> {
                            // 1. Android標準の画面ロックを実行
                            if (dpm.isAdminActive(adminComponent)) {
                                dpm.lockNow();
                            }
                            // 2. 標準ロックが無効な端末向けに画面を強制ロック表示にする
                            tv.setBackgroundColor(Color.BLACK);
                            tv.setTextColor(Color.RED);
                            tv.setGravity(Gravity.CENTER);
                            tv.setText("🔒 管理者によりロックされました\n\n解除するには管理画面から unlock を送信してください");
                        });
                        resetCommand();
                    } else if ("unlock".equals(cmd)) {
                        runOnUiThread(() -> {
                            tv.setBackgroundColor(Color.WHITE);
                            tv.setTextColor(Color.BLACK);
                            tv.setGravity(Gravity.TOP | Gravity.LEFT);
                            updateStatusText("ロック解除済み");
                        });
                        resetCommand();
                    }
                }
            } catch (Exception e) {
                updateStatusText("監視エラー: " + e.getMessage());
            }
        }).start();
    }

    private void resetCommand() {
        new Thread(() -> {
            try {
                URL url = new URL(DB_URL + "/devices/" + deviceId + "/command.json");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PUT");
                conn.setDoOutput(true);
                conn.getOutputStream().write("\"none\"".getBytes("UTF-8"));
                conn.getResponseCode();
            } catch (Exception e) { e.printStackTrace(); }
        }).start();
    }
}
