package com.example.mdm5;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.List;

public class SchoolHelper {
    public static final List BLOCKED_WORDS = Arrays.asList(
        "youtube", "youtu.be", "twitter", "x.com", "instagram",
        "tiktok", "nicovideo", "twitch", "game", "manga", "2ch", "5ch"
    );

    public static GradientDrawable makeWallpaper() {
        return new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{Color.parseColor("#0F172A"), Color.parseColor("#1D4ED8"), Color.parseColor("#60A5FA")}
        );
    }

    public static GradientDrawable makeDockBg() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor("#55FFFFFF"));
        d.setCornerRadius(36f);
        return d;
    }

    public static LinearLayout makeDockItem(Context ctx, String emoji, String title, View.OnClickListener l) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(24, 6, 24, 6);

        TextView icon = new TextView(ctx);
        icon.setText(emoji);
        icon.setTextSize(26);
        icon.setGravity(Gravity.CENTER);

        TextView label = new TextView(ctx);
        label.setText(title);
        label.setTextColor(Color.WHITE);
        label.setTextSize(11);
        label.setGravity(Gravity.CENTER);

        box.addView(icon);
        box.addView(label);
        box.setOnClickListener(l);
        return box;
    }

    public static void showPinDialog(final Context ctx, final String correctPin) {
        final EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("管理者パスコード (1234)");
        new AlertDialog.Builder(ctx)
            .setTitle("🔒 機能制限パスコード")
            .setMessage("設定を開くには学校管理者のパスコードを入力してください。")
            .setView(input)
            .setPositiveButton("解除", (d, w) -> {
                if (correctPin.equals(input.getText().toString())) {
                    ctx.startActivity(new Intent(Settings.ACTION_SETTINGS));
                } else {
                    Toast.makeText(ctx, "パスコードが違います", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("キャンセル", null)
            .show();
    }

    public static boolean isBlocked(String url) {
        String low = url.toLowerCase();
        for (Object w : BLOCKED_WORDS) {
            if (low.contains(w.toString())) return true;
        }
        return false;
    }
}
