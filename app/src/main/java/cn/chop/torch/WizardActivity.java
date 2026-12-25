package cn.chop.torch;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Permission setup wizard: notification, battery unrestricted,
 * autostart/background, lock in recents, optional Root keep-alive.
 * Steps that Android can verify show real status; OEM-only steps
 * (autostart, recents lock) are confirmed manually.
 */
public class WizardActivity extends Activity {

    private static final int INK = Color.rgb(17, 20, 24);
    private static final int SUB = Color.rgb(105, 110, 118);
    private static final int GREEN = Color.rgb(10, 132, 255);

    private SharedPreferences prefs;
    private TextView notifyStatus, batteryStatus, tileStatus;
    private TextView progressView;

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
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

    private LinearLayout.LayoutParams lp(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(top);
        p.bottomMargin = dp(bottom);
        return p;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("chop", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(236, 238, 241));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(30));
        scroll.addView(root);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 20, INK, false);
        back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(Color.WHITE, 22));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        back.setOnClickListener(v -> finish());
        topRow.addView(back);
        TextView titleView = text("权限申请向导", 24, INK, true);
        titleView.setPadding(dp(14), 0, 0, 0);
        topRow.addView(titleView);
        root.addView(topRow);

        TextView intro = text("完成下面几步，息屏监听更稳定。",
                14, SUB, false);
        intro.setLineSpacing(0, 1.35f);
        root.addView(intro, lp(14, 0));

        progressView = text("", 14, GREEN, true);
        root.addView(progressView, lp(12, 0));

        notifyStatus = stepCard(root, "1", "通知权限",
                "允许常驻通知，保活监听。",
                "申请通知权限", v -> requestNotify());
        batteryStatus = stepCard(root, "2", "电池不受限",
                "电池设为不受限，避免息屏冻结。",
                "去设置", v -> requestBattery());
        tileStatus = stepCard(root, "3", "发送到控制中心",
                "把开关送到下拉控制中心。",
                "发送开关", v -> Torch.requestAddTile(this));

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        Button skip = new Button(this);
        skip.setText("跳过");
        skip.setAllCaps(false);
        skip.setTextColor(INK);
        skip.setBackground(rounded(Color.WHITE, 26));
        skip.setPadding(dp(22), dp(13), dp(22), dp(13));
        skip.setOnClickListener(v -> finishWizard());
        bottomRow.addView(skip, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button done = new Button(this);
        done.setText("完成");
        done.setAllCaps(false);
        done.setTextColor(Color.WHITE);
        done.setBackground(rounded(INK, 26));
        done.setPadding(dp(22), dp(13), dp(22), dp(13));
        done.setOnClickListener(v -> finishWizard());
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        doneLp.leftMargin = dp(12);
        bottomRow.addView(done, doneLp);
        root.addView(bottomRow, lp(24, 0));

                // Status-bar adaptation: pad below the system status bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int statusTop = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), statusTop + dp(12),
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        setContentView(scroll);
    }

    private TextView stepCard(LinearLayout parent, String num, String title, String desc,
                              String buttonText, View.OnClickListener listener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(Color.WHITE, 24));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = text(num, 14, Color.WHITE, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(rounded(GREEN, 16));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        badgeLp.rightMargin = dp(12);
        titleRow.addView(badge, badgeLp);
        titleRow.addView(text(title, 17, INK, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView status = text("待设置", 13, SUB, false);
        titleRow.addView(status);
        card.addView(titleRow);

        TextView descView = text(desc, 14, SUB, false);
        descView.setLineSpacing(0, 1.35f);
        card.addView(descView, lp(10, 0));

        Button btn = new Button(this);
        btn.setText(buttonText);
        btn.setAllCaps(false);
        btn.setTextColor(INK);
        btn.setBackground(rounded(Color.rgb(238, 239, 241), 22));
        btn.setPadding(dp(18), dp(10), dp(18), dp(10));
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = dp(12);
        card.addView(btn, btnLp);

        parent.addView(card, lp(14, 0));
        return status;
    }

    private void addManualConfirm(LinearLayout parent, String label, String key) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(GREEN);
        btn.setBackground(rounded(Color.WHITE, 22));
        btn.setPadding(dp(18), dp(10), dp(18), dp(10));
        btn.setOnClickListener(v -> {
            prefs.edit().putBoolean(key, true).apply();
            refresh();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        p.leftMargin = dp(18);
        parent.addView(btn, p);
    }

    private void requestNotify() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "通知权限已允许", Toast.LENGTH_SHORT).show();
            return;
        }
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private void requestBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            openAppSettings();
        }
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {}
    }

    private void rootKeepAlive() {
        new Thread(() -> {
            String pkg = getPackageName();
            String cmd = "cmd deviceidle whitelist +" + pkg
                    + "; appops set " + pkg + " RUN_IN_BACKGROUND allow"
                    + "; appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow"
                    + "; appops set " + pkg + " START_FOREGROUND allow; echo DONE";
            String result;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                p.waitFor();
                boolean ok = sb.toString().contains("DONE");
                if (ok) prefs.edit().putBoolean("wizardRoot", true).apply();
                result = ok ? "Root 保活已应用" : "Root 保活未生效";
            } catch (Exception e) {
                result = "没有 Root 权限或被拒绝，已跳过";
                prefs.edit().putBoolean("wizardRoot", true).apply();
            }
            String msg = result;
            runOnUiThread(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                refresh();
            });
        }).start();
    }

    private void setStatus(TextView view, boolean done) {
        view.setText(done ? "已完成 ✓" : "待设置");
        view.setTextColor(done ? GREEN : SUB);
    }

    private void refresh() {
        boolean notify = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        boolean tile = prefs.getBoolean("wizardTile", false);
        setStatus(notifyStatus, notify);
        setStatus(batteryStatus, battery);
        setStatus(tileStatus, tile);
        int done = (notify ? 1 : 0) + (battery ? 1 : 0) + (tile ? 1 : 0);
        progressView.setText("已完成 " + done + " / 3 步"
                + (done >= 3 ? "，可以开始切切了" : ""));
    }

    private void finishWizard() {
        prefs.edit().putBoolean("wizardDone", true).apply();
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }
}
