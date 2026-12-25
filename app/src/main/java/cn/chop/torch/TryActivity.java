package cn.chop.torch;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Guided try-it page, like the Motorola reference flow. */
public class TryActivity extends Activity {

    private static final int INK = Color.rgb(17, 20, 24);

    private SharedPreferences prefs;
    private PhoneView phoneView;
    private TextView hintView;
    private TextView countView;
    private int basePulses;
    private int baseTriggers;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 250);
        }
    };

    private android.graphics.drawable.GradientDrawable rounded(int color, float radiusDp) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("chop", MODE_PRIVATE);
        ChopDetector d = ChopService.detectorRef;
        basePulses = d == null ? 0 : d.pulseCount;
        baseTriggers = d == null ? 0 : d.triggerCount;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(244, 245, 248));
        root.setPadding(dp(24), dp(12), dp(24), dp(28));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 20, INK, false);
        back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(Color.WHITE, 22));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        back.setOnClickListener(v -> finish());
        topRow.addView(back);
        TextView titleView = text("试一试", 24, INK, true);
        titleView.setPadding(dp(14), 0, 0, 0);
        topRow.addView(titleView);
        root.addView(topRow);

        phoneView = new PhoneView(this);
        root.addView(phoneView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        hintView = text("", 20, INK, true);
        hintView.setGravity(Gravity.CENTER);
        root.addView(hintView);

        countView = text("", 15, Color.rgb(105, 110, 118), false);
        countView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        countLp.topMargin = dp(10);
        root.addView(countView, countLp);

        Button done = new Button(this);
        done.setText("完成");
        done.setAllCaps(false);
        done.setTextSize(16);
        done.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(INK);
        bg.setCornerRadius(dp(28));
        done.setBackground(bg);
        done.setPadding(dp(22), dp(14), dp(22), dp(14));
        done.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        doneLp.topMargin = dp(26);
        root.addView(done, doneLp);

                // Status-bar adaptation: pad below the system status bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int statusTop = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), statusTop + dp(12),
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        setContentView(root);
    }

    private void refresh() {
        boolean torchOn = prefs.getBoolean("torchOn", false);
        phoneView.setTorchOn(torchOn);
        ChopDetector d = ChopService.detectorRef;
        int pulses = d == null ? 0 : Math.max(0, d.pulseCount - basePulses);
        int triggers = d == null ? 0 : Math.max(0, d.triggerCount - baseTriggers);
        if (!ChopService.running) {
            hintView.setText("先打开「使用切切开手电」开关");
            countView.setText("返回主页打开开关后再来试");
        } else if (triggers > 0) {
            hintView.setText("成功！手电筒已" + (torchOn ? "开" : "关"));
            countView.setText("再切动两次可以" + (torchOn ? "关掉" : "打开") + "它");
        } else if (pulses == 1) {
            hintView.setText("识别到一次，再切一次");
            countView.setText("两次切动间隔不要太久");
        } else {
            hintView.setText("握紧手机，像切菜一样切动两次");
            countView.setText("手电筒当前：" + (torchOn ? "开" : "关"));
        }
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
