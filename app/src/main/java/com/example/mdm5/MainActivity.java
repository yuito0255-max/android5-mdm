package com.example.mdm5;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String DB_URL = "https://my-mdm-db-c0a95-default-rtdb" + ".firebaseio.com";
    private DevicePolicyManager dpm;
    private ComponentName adminComponent;
    private String deviceId;
    private Handler handler = new Handler();
    private TextView statusTv;
    private LinearLayout appListLayout;
    private LinearLayout rootLayout;
    private boolean isManualLocked = false;
    private String lastAppsCsv = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.parseColor("#F1F5F9"));
        rootLayout.setPadding(36, 36, 36, 36);

        statusTv = new TextView(this);
        statusTv.setTextSize(16);
        statusTv.setTextColor(Color.parseColor("#1E293B"));
        statusTv.setPadding(0, 0, 0, 24);
        rootLayout.addView(statusTv);

        ScrollView scrollView = new ScrollView(this);
        appListLayout = new LinearLayout(this);
        appListLayout.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(appListLayout);
        rootLayout.addView(scrollView);

        setContentView(rootLayout);

        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        adminComponent = new ComponentName(this, MyDeviceAdminReceiver.class);
        deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);

        // カメラは常に許可
        if (dpm.isAdminActive(adminComponent)) {
            dpm.setCameraDisabled(adminComponent, false);
        }

        updatePolicyAndUI();
        loadAllowedApps("com.android.camera2,com.android.camera,com.android.calculator2,com.android.browser");
        registerDevice();
        startPolling();
    }

    private void updatePolicyAndUI() {
        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        boolean isNightRestricted = (hour >= 0 && hour < 5); // 24:00〜5:00は自動ロック
        boolean currentlyLocked = isManualLocked || isNightRestricted;

        if (currentlyLocked) {
            rootLayout.setBackgroundColor(Color.parseColor("#0F172A"));
            statusTv.setTextColor(Color.parseColor("#F87171"));
            statusTv.setGravity(Gravity.CENTER);
            if (isNightRestricted && !isManualLocked) {
                statusTv.setText("\n\n🌙 夜間利用制限中 (24:00〜5:00)\n\nこの時間帯はタブレットを使用できません。\n朝5:00になると自動的に解除されます。");
            } else {
                statusTv.setText("\n\n🔒 管理者によりロックされています\n\n先生の解除操作をお待ちください。");
            }
            appListLayout.setVisibility(View.GONE);
        } else {
            rootLayout.setBackgroundColor(Color.parseColor("#F1F5F9"));
            statusTv.setTextColor(Color.parseColor("#1E293B"));
            statusTv.setGravity(Gravity.LEFT);
            appListLayout.setVisibility(View.VISIBLE);
            statusTv.setText("🏫 School MDM 学習用ホーム\n"
                + "管理状態: " + (dpm.isAdminActive(adminComponent) ? "✅ 保護中" : "⚠️ 権限未許可") + "  |  📷 カメラ: 常時許可\n"
                + "利用可能時間: 5:00〜24:00 (24:00〜5:00 自動ロック)\n"
                + "━━━━━━━━━━━━━━━━━━━━");
        }
        reportHeartbeat(currentlyLocked ? "locked" : "normal");
    }

    private void loadAllowedApps(String allowedPackagesCsv) {
        if (allowedPackagesCsv.equals(lastAppsCsv)) return;
        lastAppsCsv = allowedPackagesCsv;

        runOnUiThread(() -> {
            appListLayout.removeAllViews();
            PackageManager pm = getPackageManager();
            String[] pkgs = allowedPackagesCsv.split(",");
            for (String pkg : pkgs) {
                pkg = pkg.trim();
                if (pkg.isEmpty()) continue;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    String appName = pm.getApplicationLabel(ai).toString();
                    Button btn = new Button(this);
                    btn.setText("📱  " + appName);
                    btn.setTextSize(17);
                    btn.setPadding(24, 24, 24, 24);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    params.setMargins(0, 0, 0, 16);
                    btn.setLayoutParams(params);

                    final String targetPkg = pkg;
                    btn.setOnClickListener(v -> {
                        Intent launch = pm.getLaunchIntentForPackage(targetPkg);
                        if (launch != null) startActivity(launch);
                    });
                    appListLayout.addView(btn);
                } catch (Exception ignored) {}
            }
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
            } catch (Exception e) { e.printStackTrace(); }
        }).start();
    }

    private void reportHeartbeat(String lockState) {
        new Thread(() -> {
            try {
                String now = new SimpleDateFormat("HH:mm:ss", Locale.JAPAN).format(new Date());
                URL url = new URL(DB_URL + "/devices/" + deviceId + ".json");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PATCH");
                conn.setDoOutput(true);
                String json = "{\"lock_state\":\"" + lockState + "\",\"last_seen\":\"" + now + "\"}";
                OutputStream os = conn.getOutputStream();
                os.write(json.getBytes("UTF-8"));
                os.close();
                conn.getResponseCode();
            } catch (Exception ignored) {}
        }).start();
    }

    private void startPolling() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                runOnUiThread(() -> updatePolicyAndUI());
                checkServerState();
                handler.postDelayed(this, 3000);
            }
        }, 3000);
    }

    private void checkServerState() {
        new Thread(() -> {
            try {
                // 1. コマンド確認
                String cmd = fetchJsonString(DB_URL + "/devices/" + deviceId + "/command.json");
                if (cmd != null) {
                    if ("lock".equals(cmd)) {
                        isManualLocked = true;
                        runOnUiThread(() -> updatePolicyAndUI());
                        putJsonString(DB_URL + "/devices/" + deviceId + "/command.json", "\"none\"");
                    } else if ("unlock".equals(cmd)) {
                        isManualLocked = false;
                        runOnUiThread(() -> updatePolicyAndUI());
                        putJsonString(DB_URL + "/devices/" + deviceId + "/command.json", "\"none\"");
                    } else if ("wipe".equals(cmd)) {
                        putJsonString(DB_URL + "/devices/" + deviceId + "/command.json", "\"none\"");
                        if (dpm.isAdminActive(adminComponent)) {
                            dpm.wipeData(0);
                        }
                    }
                }

                // 2. 許可アプリ確認
                String apps = fetchJsonString(DB_URL + "/devices/" + deviceId + "/allowed_apps.json");
                if (apps != null && !"null".equals(apps)) {
                    loadAllowedApps(apps);
                }

                // 3. メッセージ確認
                String msg = fetchJsonString(DB_URL + "/devices/" + deviceId + "/message.json");
                if (msg != null && !"null".equals(msg) && !msg.isEmpty()) {
                    putJsonString(DB_URL + "/devices/" + deviceId + "/message.json", "null");
                    runOnUiThread(() -> {
                        new AlertDialog.Builder(MainActivity.this)
                            .setTitle("📢 管理者からのメッセージ")
                            .setMessage(msg)
                            .setPositiveButton("確認", null)
                            .show();
                    });
                }
            } catch (Exception e) { e.printStackTrace(); }
        }).start();
    }

    private String fetchJsonString(String urlStr) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
