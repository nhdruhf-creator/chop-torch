package cn.chop.torch;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Settings page entered from the gear, ColorOS 17 grouped-card style. */
public class SettingsActivity extends Activity {

    private static final int INK = Color.rgb(17, 20, 24);
    private static final int SUB = Color.rgb(105, 110, 118);
    private static final int PAGE_BG = Color.rgb(236, 238, 241);

    private SharedPreferences prefs;
    private TextView statusView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            ChopDetector d = ChopService.detectorRef;
            if (d != null) d.decayPeaks();
            handler.postDelayed(this, 900);
        }
    };


    /** ColorOS 17 style switch: green when on, grey when off. */
    static void tintSwitch(Switch s) {
        float d = s.getResources().getDisplayMetrics().density;
        // Custom track/thumb: stock Switch applies alpha to the tint,
        // which washed the ColorOS green out to pale mint.
        android.graphics.drawable.StateListDrawable track =
                new android.graphics.drawable.StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked},
                switchTrack(Color.rgb(10, 132, 255), d));
        track.addState(new int[]{},
                switchTrack(Color.rgb(203, 208, 216), d));
        android.graphics.drawable.GradientDrawable thumb =
                new android.graphics.drawable.GradientDrawable();
        thumb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        thumb.setStroke((int) (1 * d), Color.rgb(150, 156, 166));
        thumb.setSize((int) (26 * d), (int) (26 * d));
        s.setTrackDrawable(track);
        s.setThumbDrawable(thumb);
        s.setSwitchMinWidth((int) (56 * d));
        s.setThumbTextPadding(0);
    }

    private static android.graphics.drawable.GradientDrawable switchTrack(int color, float d) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(14 * d);
        g.setSize((int) (52 * d), (int) (28 * d));
        return g;
    }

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
        scroll.setBackgroundColor(PAGE_BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(30));
        scroll.addView(root);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 20, INK, false);
        back.setGravity(android.view.Gravity.CENTER);
        back.setBackground(rounded(Color.WHITE, 22));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        back.setOnClickListener(v -> finish());
        topRow.addView(back);
        TextView titleView = text("设置", 24, INK, true);
        titleView.setPadding(dp(14), 0, 0, 0);
        topRow.addView(titleView);
        root.addView(topRow, lp(0, 18));

        buildSettings(root);
                // Status-bar adaptation: pad below the system status bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int statusTop = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), statusTop + dp(10),
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        setContentView(scroll);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(Color.WHITE, 24));
        c.setPadding(dp(18), dp(6), dp(18), dp(6));
        return c;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(Color.rgb(238, 239, 241));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(0.7f));
        p.leftMargin = dp(46);
        v.setLayoutParams(p);
        return v;
    }

    private void buildSettings(LinearLayout panel) {
        // Master toggle first, then status, then the rest: settings page
        // is pure settings, no phone illustration.
        LinearLayout masterCard = card();
        masterCard.addView(switchRow(R.drawable.ic_set_master, "使用切切开手电",
                "切动两次开关手电", "enabled", false));
        panel.addView(masterCard);

        // Status card.
        panel.addView(text("状态", 14, SUB, false), lp(22, 8));
        LinearLayout statusCard = card();
        statusView = text("", 14, Color.rgb(40, 44, 50), false);
        statusView.setLineSpacing(0, 1.4f);
        statusView.setPadding(0, dp(10), 0, dp(10));
        statusCard.addView(statusView);
        panel.addView(statusCard);

        // Sensitivity card.
        panel.addView(text("灵敏度", 14, SUB, false), lp(22, 8));
        LinearLayout sensCard = card();
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(0, dp(12), 0, dp(6));
        String[] names = {"防误触", "标准", "灵敏"};
        Button[] segBtns = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(names[i]);
            b.setAllCaps(false);
            b.setOnClickListener(v -> {
                prefs.edit().putInt("sensitivity", idx).apply();
                paintSeg(segBtns);
            });
            segBtns[i] = b;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) p.leftMargin = dp(8);
            seg.addView(b, p);
        }
        paintSeg(segBtns);
        sensCard.addView(seg);
        TextView sensHint = text("误触多选防误触，切不动选灵敏。",
                13, SUB, false);
        sensHint.setPadding(0, dp(4), 0, dp(12));
        sensCard.addView(sensHint);
        panel.addView(sensCard);

        // Toggle group, ColorOS settings style.
        panel.addView(text("手势", 14, SUB, false), lp(22, 8));
        LinearLayout group = card();
        group.addView(switchRow(R.drawable.ic_set_vibrate, "震动反馈",
                "触发时震动", "vibrate", true));
        group.addView(divider());
        group.addView(switchRow(R.drawable.ic_set_pocket, "口袋防误触",
                "息屏贴近时不触发", "pocket", true));
        group.addView(divider());
        group.addView(switchRow(R.drawable.ic_set_screen, "仅息屏触发",
                "亮屏时不触发", "screenOffOnly", false));
        group.addView(divider());
        group.addView(switchRow(R.drawable.ic_set_boot, "开机自动开启",
                "重启后自动恢复", "boot", true));
        group.addView(divider());
        group.addView(switchRow(R.drawable.ic_set_notify, "常驻通知",
                "关后折叠在通知栏底部", "notify", true));
        group.addView(divider());
        group.addView(switchRow(R.drawable.ic_set_learn, "自学习",
                "按你的手感自动调阈值", "learning", true));
        group.addView(divider());
        group.addView(switchRow(R.drawable.ic_set_sleep, "息屏智能休眠",
                "静止时休眠，拿起唤醒", "smartSleep", true));
        panel.addView(group);

        // Action card: double-chop action + torch auto-off.
        panel.addView(text("动作", 14, SUB, false), lp(22, 8));
        LinearLayout actionCard = card();
        actionCard.addView(segRow("双切动作", new String[]{"手电筒", "相机"},
                prefs.getInt("chopAction", 0),
                idx -> prefs.edit().putInt("chopAction", idx).apply()));
        actionCard.addView(divider());
        int[] autoOffValues = {0, 1, 3, 5};
        int autoOffSel = 0;
        for (int i = 0; i < autoOffValues.length; i++) {
            if (autoOffValues[i] == prefs.getInt("autoOffMin", 0)) autoOffSel = i;
        }
        actionCard.addView(segRow("手电自动关闭", new String[]{"关闭", "1分钟", "3分钟", "5分钟"},
                autoOffSel,
                idx -> prefs.edit().putInt("autoOffMin", autoOffValues[idx]).apply()));
        panel.addView(actionCard);

        // Desktop dynamic icon hint.
        panel.addView(text("桌面动态图标", 14, SUB, false), lp(22, 8));
        LinearLayout widgetCard = card();
        TextView widgetHint = text("桌面图标随手电状态变亮/变暗。",
                13, Color.rgb(60, 64, 70), false);
        widgetHint.setLineSpacing(0, 1.35f);
        widgetHint.setPadding(0, dp(12), 0, dp(12));
        widgetCard.addView(widgetHint);
        panel.addView(widgetCard);

        // Keep-alive submenu entry.
        LinearLayout keepCard = card();
        keepCard.addView(actionRow("ColorOS 保活", v ->
                startActivity(new Intent(this, KeepAliveActivity.class))));
        panel.addView(keepCard, lp(22, 0));

        TextView footer = text("切切开手电 1.0.1 · github.com/nhdruhf-creator/chop-torch",
                12, Color.rgb(120, 130, 145), false);
        footer.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/nhdruhf-creator/chop-torch")));
            } catch (Exception ignored) {
            }
        });
        panel.addView(footer, lp(26, 0));
    }

    private View actionRow(String title, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        row.addView(text(title, 16, INK, false),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(text("›", 20, Color.rgb(190, 194, 200), false));
        row.setOnClickListener(listener);
        return row;
    }

    private void paintSeg(Button[] btns) {
        int sel = prefs.getInt("sensitivity", 1);
        for (int i = 0; i < btns.length; i++) {
            btns[i].setBackground(rounded(i == sel ? INK : Color.rgb(238, 239, 241), 14));
            btns[i].setTextColor(i == sel ? Color.WHITE : Color.rgb(40, 44, 50));
        }
    }

    private View segRow(String title, String[] names, int selected,
                        java.util.function.IntConsumer onPick) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(11), 0, dp(11));
        col.addView(text(title, 16, INK, false));
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(0, dp(9), 0, 0);
        Button[] btns = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(names[i]);
            b.setAllCaps(false);
            b.setOnClickListener(v -> {
                onPick.accept(idx);
                paintSeg(btns, idx);
            });
            btns[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            seg.addView(b, lp);
        }
        paintSeg(btns, selected);
        col.addView(seg);
        return col;
    }

    private void paintSeg(Button[] btns, int sel) {
        for (int i = 0; i < btns.length; i++) {
            btns[i].setBackground(rounded(i == sel ? INK : Color.rgb(238, 239, 241), 14));
            btns[i].setTextColor(i == sel ? Color.WHITE : Color.rgb(40, 44, 50));
        }
    }

    private View switchRow(int iconRes, String title, String desc,
                           String key, boolean def) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));

        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        iconLp.rightMargin = dp(14);
        row.addView(icon, iconLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(title, 16, INK, false));
        col.addView(text(desc, 13, SUB, false));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch s = new Switch(this);
        tintSwitch(s);
        s.setChecked(prefs.getBoolean(key, def));
        s.setOnCheckedChangeListener((b, checked) -> {
            if ("enabled".equals(key)) {
                setMasterEnabled(checked);
            } else {
                prefs.edit().putBoolean(key, checked).apply();
            }
        });
        row.addView(s);
        return row;
    }

    private void setMasterEnabled(boolean enabled) {
        prefs.edit().putBoolean("enabled", enabled).apply();
        if (enabled) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
            ChopService.start(this);
            Toast.makeText(this, "已开启，握紧手机切动两次试试", Toast.LENGTH_SHORT).show();
        } else {
            ChopService.stop(this);
            Toast.makeText(this, "已关闭", Toast.LENGTH_SHORT).show();
        }
        ChopTileService.requestRefresh(this);
        refreshStatus();
    }

    private void showCrashLog() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "crash.txt");
            if (!f.exists()) {
                android.widget.Toast.makeText(this, "无崩溃记录",
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            String log = new String(java.nio.file.Files.readAllBytes(f.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            android.widget.ScrollView scroll = new android.widget.ScrollView(this);
            TextView tv = text(log, 12, INK, false);
            tv.setPadding(dp(20), dp(12), dp(20), dp(12));
            scroll.addView(tv);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("崩溃日志")
                    .setView(scroll)
                    .setPositiveButton("知道了", null)
                    .setNeutralButton("清除", (d, w) -> {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    })
                    .show();
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "读取失败",
                    android.widget.Toast.LENGTH_SHORT).show();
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
            String[] cmds = {
                    "cmd deviceidle whitelist +" + pkg,
                    "appops set " + pkg + " RUN_IN_BACKGROUND allow",
                    "appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow",
                    "appops set " + pkg + " START_FOREGROUND allow",
            };
            String result;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                        String.join("; ", cmds) + "; echo DONE"});
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                p.waitFor();
                result = sb.toString().contains("DONE")
                        ? "Root 保活已应用（电池白名单+后台运行）"
                        : "Root 保活未生效：" + sb;
            } catch (Exception e) {
                result = "没有 Root 权限或被拒绝：" + e.getMessage();
            }
            String msg = result;
            runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void refreshStatus() {
        boolean torchOn = prefs.getBoolean("torchOn", false);
        if (statusView == null) return;
        ChopDetector d = ChopService.detectorRef;
        StringBuilder sb = new StringBuilder();
        sb.append(ChopService.running ? "运行中" : "未运行");
        if (!ChopService.modeDesc.isEmpty()) {
            sb.append(" · ").append(ChopService.modeDesc);
        }
        sb.append("\n手电筒：").append(torchOn ? "开" : "关");
        if (d != null && d.learning && d.learnedSamples >= 3) {
            sb.append(String.format(" · 自学习阈值 %.1f", d.accelThreshold()));
        }
        sb.append("\n最近事件：").append(ChopService.lastEvent);
        statusView.setText(sb.toString());
    }


    /** Which low-power wake-up trigger sensors this phone exposes. */
    private String wakeTriggerDesc() {
        SensorManager sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sm == null) return "未知";
        StringBuilder sb = new StringBuilder();
        int[][] types = {
                {Sensor.TYPE_SIGNIFICANT_MOTION, 0},
                {25, 1}, // TYPE_PICK_UP_GESTURE (hidden constant)
                {22, 2}, // TYPE_TILT_DETECTOR (hidden constant)
                {23, 3}, // TYPE_WAKE_GESTURE (hidden constant)
        };
        String[] names = {"显著运动", "拿起手势", "倾斜检测", "唤醒手势"};
        for (int[] t : types) {
            if (sm.getDefaultSensor(t[0], true) != null) {
                if (sb.length() > 0) sb.append("、");
                sb.append(names[t[1]]);
            }
        }
        return sb.length() == 0 ? "无" : sb.toString();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }
}
