package cn.chop.torch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences p = context.getSharedPreferences("chop", Context.MODE_PRIVATE);
        p.edit().putBoolean("torchOn", false).apply();
        if (p.getBoolean("enabled", false) && p.getBoolean("boot", true)) {
            ChopService.start(context);
        }
    }
}
