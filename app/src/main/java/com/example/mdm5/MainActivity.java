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
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String DB_URL = "https://my-mdm-db-c0a95-default-rtdb" + ".firebaseio.com";
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private String devId;
    private Handler handler = new Handler();

    private TextView topBar, lockTitle, lockDesc, blockText;
    private GridLayout grid;
    private LinearLayout browserBox, lockBox;
    private EditText urlBox;
    private WebView web;
    private boolean manualLock = false;
    private String singleApp = "", lastCsv = "";

    private static final List BLOCKED = Arrays.asList(
        "youtube", "youtu.be", "twitter", "x.com", "instagram",
        "tiktok", "nicovideo", "twitch", "game", "manga", "2ch", "5ch"
    );

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        admin = new ComponentName(this, MyDeviceAdminReceiver.class);
        devId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        if (dpm.isAdminActive(admin)) dpm.setCameraDisabled(admin, false);

        buildUI();
        uploadApps();
        renderApps("com.android.camera2,com.android.camera,com.android.calculator2,com.android.gallery3d");
        String q = String.valueOf((char) 34);
        patchDb("{" + q + "model" + q + ":" + q + Build.MODEL + q + "," + q + "status" + q + ":" + q + "online" + q + "," + q + "command" + q + ":" + q + "none" + q + "}");
        loop();
    }

    private void buildUI() {
        FrameLayout root = new FrameLayout(this);
        LinearLayout home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Color.parseColor("#0F172A"), Color.parseColor("#1D4ED8"), Color.parseColor("#60A5FA")}));

        topBar = new TextView(this);
        topBar.setTextColor(Color.WHITE);
        topBar.setTextSize(12);
        topBar.setPadding(24, 10, 24, 10);
        topBar.setBackgroundColor(Color.parseColor("#44000000"));
        home.addView(topBar);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        grid = new GridLayout(this);
        grid.setColumnCount(5);
        grid.setPadding(36, 28, 36, 16);
        sv.addView(grid);
        home.addView(sv);

        LinearLayout dock = new LinearLayout(this);
        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(Color.parseColor("#55FFFFFF"));
        dockBg.setCornerRadius(36f);
        dock.setBackground(dockBg);
        dock.setPadding(20, 12, 20, 12);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, -2);
        dp.gravity = Gravity.CENTER_HORIZONTAL;
        dp.setMargins(0, 0, 0, 18);
        dock.setLayoutParams(dp);

        dock.addView(makeDock("🌐", "学習ブラウザ", v -> { browserBox.setVisibility(View.VISIBLE); openUrl("https://google.co.jp"); }));
        dock.addView(makeDock("📷", "カメラ", v -> openCamera()));
        dock.addView(makeDock("⚙️", "設定(管理者)", v -> showPin()));
        home.addView(dock);
        root.addView(home);

        browserBox = new LinearLayout(this);
        browserBox.setOrientation(LinearLayout.VERTICAL);
        browserBox.setBackgroundColor(Color.WHITE);
        browserBox.setVisibility(View.GONE);

        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(Color.parseColor("#F1F5F9"));
        Button closeBtn = new Button(this);
        closeBtn.setText("🏠");
        closeBtn.setOnClickListener(v -> browserBox.setVisibility(View.GONE));
        urlBox = new EditText(this);
        urlBox.setSingleLine(true);
        urlBox.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        Button goBtn = new Button(this);
        goBtn.setText("移動");
        goBtn.setOnClickListener(v -> openUrl(urlBox.getText().toString()));
        nav.addView(closeBtn); nav.addView(urlBox); nav.addView(goBtn);
        browserBox.addView(nav);

        blockText = new TextView(this);
        blockText.setTextSize(18);
        blockText.setTextColor(Color.RED);
        blockText.setGravity(Gravity.CENTER);
        blockText.setPadding(40, 80, 40, 40);
        blockText.setVisibility(View.GONE);
        browserBox.addView(blockText);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (isBlocked(u)) { showBlock(u); return true; }
                urlBox.setText(u); return false;
            }
        });
        browserBox.addView(web, new LinearLayout.LayoutParams(-1, -1));
        root.addView(browserBox);

        lockBox = new LinearLayout(this);
        lockBox.setOrientation(LinearLayout.VERTICAL);
        lockBox.setGravity(Gravity.CENTER);
        lockBox.setBackgroundColor(Color.parseColor("#F8FAFC"));
        lockBox.setPadding(50, 50, 50, 50);
        lockBox.setVisibility(View.GONE);

        lockTitle = new TextView(this);
        lockTitle.setTextSize(22);
        lockTitle.setTypeface(null, Typeface.BOLD);
        lockTitle.setTextColor(Color.BLACK);
        lockTitle.setGravity(Gravity.CENTER);
        lockDesc = new TextView(this);
        lockDesc.setTextSize(15);
        lockDesc.setTextColor(Color.DKGRAY);
        lockDesc.setGravity(Gravity.CENTER);
        lockDesc.setPadding(0, 20, 0, 0);
        lockBox.addView(lockTitle);
        lockBox.addView(lockDesc);
        root.addView(lockBox);

        setContentView(root);
    }

    private LinearLayout makeDock(String emoji, String title, View.OnClickListener l) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(24, 6, 24, 6);
        TextView icon = new TextView(this);
        icon.setText(emoji); icon.setTextSize(26); icon.setGravity(Gravity.CENTER);
        TextView label = new TextView(this);
        label.setText(title); label.setTextColor(Color.WHITE); label.setTextSize(11); label.setGravity(Gravity.CENTER);
        box.addView(icon); box.addView(label);
        box.setOnClickListener(l);
        return box;
    }

    private void showPin() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("管理者パスコード (1234)");
        new AlertDialog.Builder(this)
            .setTitle("🔒 機能制限パスコード")
            .setMessage("設定を開くには学校管理者のパスコードを入力してください。")
            .setView(input)
            .setPositiveButton("解除", (d, w) -> {
                if ("1234".equals(input.getText().toString())) startActivity(new Intent(Settings.ACTION_SETTINGS));
                else Toast.makeText(this, "パスコードが違います", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("キャンセル", null).show();
    }

    private boolean isBlocked(String u) {
        String low = u.toLowerCase();
        for (Object w : BLOCKED) if (low.contains(w.toString())) return true;
        return false;
    }

    private void openUrl(String u) {
        if (!u.startsWith("http")) u = "https://" + u;
        urlBox.setText(u);
        if (isBlocked(u)) showBlock(u);
        else { blockText.setVisibility(View.GONE); web.setVisibility(View.VISIBLE); web.loadUrl(u); }
    }

    private void showBlock(String u) {
        web.setVisibility(View.GONE);
        blockText.setVisibility(View.VISIBLE);
        blockText.setText("🚫 アクセス制限\n\nこのサイトは学校のポリシーにより禁止されています。\n" + u);
    }

    private void openCamera() {
        PackageManager pm = getPackageManager();
        for (Object p : Arrays.asList("com.android.camera2", "com.android.camera")) {
            Intent i = pm.getLaunchIntentForPackage(p.toString());
            if (i != null) { startActivity(i); return; }
        }
        startActivity(new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE));
    }

    private void refresh() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String t = new SimpleDateFormat("M/d(E) HH:mm", Locale.JAPAN).format(new Date());
        boolean night = (h >= 0 && h < 5);
        boolean locked = manualLock || night;
        topBar.setText(t + "  |  🏫 監視対象iPad (カメラ常時許可 / 24:00〜5:00休止)");

ー
