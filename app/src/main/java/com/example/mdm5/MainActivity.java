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
import android.graphics.drawable.Drawable;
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
import java.io.OutputStream;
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
    private static final String ADMIN_PIN = "1234";

    private DevicePolicyManager dpm;
    private ComponentName adminComponent;
    private String deviceId;
    private Handler handler = new Handler();

    private FrameLayout masterContainer;
    private LinearLayout homeLayout;
    private TextView topBarTv;
    private GridLayout iconGrid;
    private LinearLayout dockBar;

    private LinearLayout browserOverlay;
    private EditText urlInput;
    private WebView webView;

    private LinearLayout lockOverlay;
    private TextView lockTitleTv;
    private TextView lockDescTv;

    private boolean isManualLocked = false;
    private String singleAppPkg = "";
    private String lastAppsCsv = "";

    private static final List<String> BLOCKED_KEYWORDS = Arrays.asList(
        "youtube.com", "youtu.be", "twitter.com", "x.com", "instagram.com",
        "tiktok.com", "nicovideo.jp", "twitch.tv", "game", "manga", "2ch", "5ch"
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);

        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        adminComponent = new ComponentName(this, MyDeviceAdminReceiver.class);
        deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);

        if (dpm.isAdminActive(adminComponent)) {
            dpm.setCameraDisabled(adminComponent, false);
        }

        buildFullIpadExperience();
        uploadInstalledAppsList();
        loadAllowedApps("com.android.camera2,com.android.camera,com.android.calculator2,com.android.gallery3d");
        registerDevice();
        startPolling();
    }

    private void buildFullIpadExperience() {
        masterContainer = new FrameLayout(this);

        homeLayout = new LinearLayout(this);
        homeLayout.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable wallpaper = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#0F172A"), Color.parseColor("#1D4ED8"), Color.parseColor("#60A5FA")});
        homeLayout.setBackground(wallpaper);

        topBarTv = new TextView(this);
        topBarTv.setTextColor(Color.WHITE);
        topBarTv.setTextSize(12);
        topBarTv.setTypeface(null, Typeface.BOLD);
        topBarTv.setPadding(28, 10, 28, 10);
        topBarTv.setBackgroundColor(Color.parseColor("#44000000"));
        homeLayout.addView(topBarTv);

        ScrollView scrollView = new ScrollView(this);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f);
        scrollView.setLayoutParams(scrollParams);

        iconGrid = new GridLayout(this);
        iconGrid.setColumnCount(5);
        iconGrid.setPadding(40, 32, 40, 20);
        scrollView.addView(iconGrid);
        homeLayout.addView(scrollView);

        TextView supervisedNotice = new TextView(this);
        supervisedNotice.setText("このタブレットは 〇〇教育委員会 によって監視・管理されています（24:00〜5:00利用制限）");
        supervisedNotice.setTextColor(Color.parseColor("#E2E8F0"));
        supervisedNotice.setTextSize(11);
        supervisedNotice.setGravity(Gravity.CENTER);
        supervisedNotice.setPadding(0, 4, 0, 10);
        homeLayout.addView(supervisedNotice);

        dockBar = new LinearLayout(this);
        dockBar.setOrientation(LinearLayout.HORIZONTAL);
        dockBar.setGravity(Gravity.CENTER);
        dockBar.setPadding(24, 14, 24, 14);
        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(Color.parseColor("#55FFFFFF"));
        dockBg.setCornerRadius(36f);
        dockBar.setBackground(dockBg);
        LinearLayout.LayoutParams dockParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dockParams.gravity = Gravity.CENTER_HORIZONTAL;
        dockParams.setMargins(0, 0, 0, 20);
        dockBar.setLayoutParams(dockParams);

        addDockButton("🌐", "学習ブラウザ", v -> openSchoolBrowser("https://google.co.jp"));
        addDockButton("📷", "カメラ", v -> launchCameraApp());
        addDockButton("⚙️", "設定(管理者)", v -> promptAdminSettings());

        homeLayout.addView(dockBar);
        masterContainer.addView(homeLayout);

        browserOverlay = new LinearLayout(this);
        browserOverlay.setOrientation(LinearLayout.VERTICAL);
        browserOverlay.setBackgroundColor(Color.WHITE);
        browserOverlay.setVisibility(View.GONE);

        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(Color.parseColor("#F1F5F9"));
        navBar.setPadding(16, 12, 16, 12);

        Button closeBrowserBtn = new Button(this);
        closeBrowserBtn.setText("🏠 ホームへ");
        closeBrowserBtn.setOnClickListener(v -> browserOverlay.setVisibility(View.GONE));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setText("https://google.co.jp");
        LinearLayout.LayoutParams urlParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        urlInput.setLayoutParams(urlParams);

        Button goBtn = new Button(this);
        goBtn.setText("移動");
        goBtn.setOnClickListener(v -> {
            String u = urlInput.getText().toString().trim();
            if (!u.startsWith("http")) u = "https://" + u;
            loadFilteredUrl(u);
        });

        navBar.addView(closeBrowserBtn);
        navBar.addView(urlInput);
        navBar.addView(goBtn);
        browserOverlay.addView(navBar);

        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (isUrlBlocked(url)) {
                    showBlockedPage(url);
                    return true;
                }
                urlInput.setText(url);
                return false;
            }
        });
        browserOverlay.addView(webView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        masterContainer.addView(browserOverlay);

        lockOverlay = new LinearLayout(this);
        lockOverlay.setOrientation(LinearLayout.VERTICAL);
        lockOverlay.setGravity(Gravity.CENTER);
        lockOverlay.setBackgroundColor(Color.parseColor("#F8FAFC"));
        lockOverlay.setPadding(60, 60, 60, 60);
        lockOverlay.setVisibility(View.GONE);

        TextView lockIcon = new TextView(this);
        lockIcon.setText("🔒");
        lockIcon.setTextSize(56);
        lockIcon.setGravity(Gravity.CENTER);
        lockOverlay.addView(lockIcon);

        lockTitleTv = new TextView(this);
        lockTitleTv.setTextSize(24);
        lockTitleTv.setTypeface(null, Typeface.BOLD);
        lockTitleTv.setTextColor(Color.parseColor("#0F172A"));
        lockTitleTv.setGravity(Gravity.CENTER);
        lockTitleTv.setPadding(0, 24, 0, 16);
        lockOverlay.addView(lockTitleTv);

        lockDescTv = new TextView(this);
        lockDescTv.setTextSize(15);
        lockDescTv.setTextColor(Color.parseColor("#475569"));
        lockDescTv.setGravity(Gravity.CENTER);
        lockOverlay.addView(lockDescTv);

        masterContainer.addView(lockOverlay);
        setContentView(masterContainer);
    }

    private void addDockButton(String emoji, String title, View.OnClickListener listener) {
        LinearLayout btnLayout = new LinearLayout(this);
        btnLayout.setOrientation(LinearLayout.VERTICAL);
        btnLayout.setGravity(Gravity.CENTER);
        btnLayout.setPadding(24, 6, 24, 6);

        TextView iconTv = new TextView(this);
        iconTv.setText(emoji);
        iconTv.setTextSize(28);
        iconTv.setGravity(Gravity.CENTER);

        TextView labelTv = new TextView(this);
        labelTv.setText(title);
        labelTv.setTextColor(Color.WHITE);
        labelTv.setTextSize(11);
        labelTv.setTypeface(null, Typeface.BOLD);
        labelTv.setGravity(Gravity.CENTER);

        btnLayout.addView(iconTv);
        btnLayout.addView(labelTv);
