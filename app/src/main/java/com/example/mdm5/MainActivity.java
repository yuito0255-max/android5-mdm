package com.example.mdm5;

import android.app.Activity;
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
import java.util.Calendar;

public class MainActivity extends Activity {
    private static final String DB_URL = "https://my-mdm-db-c0a95-default-rtdb" + ".firebaseio.com";
    private DevicePolicyManager dpm;
    private ComponentName adminComponent;
    private String deviceId;
    private Handler handler = new Handler();
    private TextView statusTv;
    private LinearLayout appListLayout;
    private LinearLayout rootLayout;
    private boolean isManualLocked = false; // 管理画面からの手動ロック状態

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.parseColor("#F5F7FA"));
        rootLayout.setPadding(30, 30, 30, 30);

        statusTv = new TextView(this);
        statusTv.setTextSize(16);
        statusTv.setTextColor(Color.BLACK);
        statusTv.setPadding(0, 0, 0, 20);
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
        loadAllowedApps("com.android.calculator2,com.android.browser"); // 初期許可アプリ例
        registerDevice();
        startPolling();
    }

    // 時刻によるタブレット利用制限判定（0:00〜5:00は使用不可）
    private void updatePolicyAndUI() {
        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY); // 0〜23時
        boolean isNightRestricted = (hour >= 0 && hour < 5);

        if (isManualLocked || isNightRestricted) {
            // ロック画面を表示
            rootLayout.setBackgroundColor(Color.BLACK);
            statusTv.setTextColor(Color.RED);
            statusTv.setGravity(Gravity.CENTER);
            if (isNightRestricted && !isManualLocked) {
                statusTv.setText("\n\n🌙 夜間利用制限中\n\n24:00〜5:00の間はタブレットを使用できません\n（5:00になると自動で解除されます）");
            } else {
                statusTv.setText("\n\n🔒 管理者によりロックされています\n\n現在この端末は使用できません");
            }
            appListLayout.setVisibility(View.GONE);
        } else {
            // 通常利用画面を表示
            rootLayout.setBackgroundColor(Color.parseColor("#F5F7FA"));
            statusTv.setTextColor(Color.BLACK);
            statusTv.setGravity(Gravity.LEFT);
            appListLayout.setVisibility(View.VISIBLE);
            statusTv.setText("🏫 学習用端末 管理モード\n"
                + "管理者権限: " + (dpm.isAdminActive(adminComponent) ? "✅ 有効" : "❌ 無効") + "\n"
                + "カメラ利用: 📷 常に許可\n"
                + "利用可能時間: 5:00〜24:00 (24:00〜5:00は自動ロック)\n"
                + "----------------------------------------");
        }
    }

    // 許可されたアプリだけをボタンとして表示
    private void loadAllowedApps(String allowedPackagesCsv) {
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
                    btn.setText("📱 " + appName);
                    btn.setTextSize(16);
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
                URL url = new URL(DB_URL + "/devices/" + deviceId + "/command.json");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                String res = br.readLine();
                if (res != null) {
                    String cmd = res.replace("\"", "").trim();
                    if ("lock".equals(cmd)) {
                        isManualLocked = true;
                        runOnUiThread(() -> updatePolicyAndUI());
                        resetCommand();
                    } else if ("unlock".equals(cmd)) {
                        isManualLocked = false;
                        runOnUiThread(() -> updatePolicyAndUI());
                        resetCommand();
                    }
                }

                URL appUrl = new URL(DB_URL + "/devices/" + deviceId + "/allowed_apps.json");
                HttpURLConnection appConn = (HttpURLConnection) appUrl.openConnection();
                BufferedReader appBr = new BufferedReader(new InputStreamReader(appConn.getInputStream()));
                String appRes = appBr.readLine();
                if (appRes != null && !"null".equals(appRes)) {
                    loadAllowedApps(appRes.replace("\"", ""));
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

    @Override
    public void onBackPressed() {
        // 戻るボタンでアプリを閉じられないようにする
    }
}
