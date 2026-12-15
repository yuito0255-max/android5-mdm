package com.example.mdm5;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView tv = new TextView(this);
        tv.setText("MDM Agent 稼働中...\nデバイス管理者権限を許可してください。");
        tv.setPadding(40, 40, 40, 40);
        setContentView(tv);

        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        adminComponent = new ComponentName(this, MyDeviceAdminReceiver.class);
        deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);

        if (!dpm.isAdminActive(adminComponent)) {
            Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent);
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "MDM管理のために権限を有効にしてください");
            startActivityForResult(intent, 1);
        }

        registerDevice();
        startPolling();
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
            } catch (Exception e) { e.printStackTrace(); }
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
                    String cmd = res.replace("\"", "");
                    if ("lock".equals(cmd) && dpm.isAdminActive(adminComponent)) {
                        dpm.lockNow();
                        resetCommand();
                    }
                }
            } catch (Exception e) { e.printStackTrace(); }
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
