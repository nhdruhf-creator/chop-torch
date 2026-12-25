package cn.chop.torch;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** ColorOS keep-alive submenu. */
public class KeepAliveActivity extends Activity {

    private static final int INK = Color.rgb(17, 20, 24);
    private static final int SUB = Color.rgb(105, 110, 118);

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(Color.rgb(238, 240, 243));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.leftMargin = dp(2);
        v.setLayoutParams(lp);
        return v;
    }

    private View actionRow(String title, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(15), 0, dp(15));
        TextView t = text(title, 16, INK, false);
        row.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(text("›", 20, Color.rgb(190, 195, 202), false));
        row.setOnClickListener(listener);
        return row;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(236, 238, 241));
        root.setPadding(dp(16), dp(10), dp(16), dp(30));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int statusTop = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), statusTop + dp(10),
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 20, INK, false);
        back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(Color.WHITE, 22));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        back.setOnClickListener(v -> finish());
        topRow.addView(back);
        TextView title = text("ColorOS 保活", 24, INK, true);
        title.setPadding(dp(14), 0, 0, 0);
        topRow.addView(title);
        root.addView(topRow);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(Color.WHITE, 24));
        card.setPadding(dp(18), dp(6), dp(18), dp(6));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(22);
        card.setLayoutParams(cardLp);

        TextView hint = text("允许自启动、电池不受限、锁定后台，监听更稳定。",
                14, SUB, false);
        hint.setPadding(0, dp(12), 0, dp(8));
        card.addView(hint);
        card.addView(actionRow("电池设为不受限", v -> {
            try {
                startActivity(new Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                openAppSettings();
            }
        }));
        card.addView(divider());
        card.addView(actionRow("应用信息", v -> openAppSettings()));
        card.addView(divider());
        card.addView(actionRow("Root 保活（可选）", v -> rootKeepAlive()));
        card.addView(divider());
        card.addView(actionRow("日志", v -> showCrashLog()));
        card.addView(divider());
        card.addView(actionRow("系统通知设置", v -> {
            try {
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                startActivity(i);
            } catch (Exception e) {
                openAppSettings();
            }
        }));
        root.addView(card);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void showCrashLog() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "crash.txt");
            java.io.File chop = new java.io.File(getFilesDir(), "chop.log");
            StringBuilder sb = new StringBuilder();
            if (f.exists()) {
                sb.append("【崩溃】\n").append(new String(
                        java.nio.file.Files.readAllBytes(f.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8)).append("\n");
            }
            if (chop.exists()) {
                String all = new String(java.nio.file.Files.readAllBytes(chop.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                if (all.length() > 12000) all = all.substring(all.length() - 12000);
                sb.append("【切切判断】\n").append(all);
            }
            if (sb.length() == 0) {
                Toast.makeText(this, "无日志", Toast.LENGTH_SHORT).show();
                return;
            }
            String log = sb.toString();
            ScrollView scroll = new ScrollView(this);
            TextView tv = text(log, 12, INK, false);
            tv.setPadding(dp(20), dp(12), dp(20), dp(12));
            scroll.addView(tv);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("日志")
                    .setView(scroll)
                    .setPositiveButton("知道了", null)
                    .setNeutralButton("清除", (d, w) -> {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                        //noinspection ResultOfMethodCallIgnored
                        chop.delete();
                    })
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "读取失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void openAppSettings() {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
        startActivity(i);
    }

    private void rootKeepAlive() {
        new Thread(() -> {
            String result;
            try {
                String pkg = getPackageName();
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                        "cmd deviceidle whitelist +" + pkg
                                + "; cmd appops set " + pkg + " RUN_IN_BACKGROUND allow"
                                + "; cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow"});
                StringBuilder out = new StringBuilder();
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) out.append(line).append('\n');
                }
                int code = p.waitFor();
                result = code == 0 ? "Root 保活已设置" : "设置失败（" + code + "）";
            } catch (Exception e) {
                result = "没有 Root 权限";
            }
            String msg = result;
            runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
        }).start();
    }
}
