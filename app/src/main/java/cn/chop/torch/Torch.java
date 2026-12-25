package cn.chop.torch;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;

/** Torch control via CameraManager.setTorchMode (no camera session, no CAMERA permission). */
final class Torch {
    private final Context ctx;
    private final CameraManager cm;
    private String cameraId;
    volatile boolean on;
    volatile String lastError = "";

    private final CameraManager.TorchCallback callback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean enabled) {
            if (id.equals(cameraId)) {
                on = enabled;
                publishState(enabled);
            }
        }

        @Override
        public void onTorchModeUnavailable(String id) {
            if (id.equals(cameraId)) {
                on = false;
                publishState(false);
            }
        }
    };

    Torch(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        cameraId = findFlashCamera();
        on = ctx.getSharedPreferences("chop", Context.MODE_PRIVATE)
                .getBoolean("torchOn", false);
    }

    /** Keep the desktop dynamic icon in sync with the real torch state. */
    private void publishState(boolean enabled) {
        ctx.getSharedPreferences("chop", Context.MODE_PRIVATE)
                .edit().putBoolean("torchOn", enabled).apply();
        // Icon alias switching is slow; keep them
        // off the torch path so the light reacts immediately.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            updateLauncherIcon(enabled);
        }, 350);
    }

    /**
     * Dynamic launcher icon via activity-alias switching: IconOn carries
     * the lit ColorOS flashlight element, IconOff the dim one. Enable
     * the target first so there is never a moment with no launcher entry.
     */
    private void updateLauncherIcon(boolean on) {
        // Switching the launcher alias while our UI is foreground
        // destroys the running activity (back to desktop). Defer
        // until the app leaves the foreground.
        if (App.foreground) {
            new android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed(() -> updateLauncherIcon(on), 3000);
            return;
        }
        try {
            android.content.SharedPreferences prefs =
                    ctx.getSharedPreferences("chop", Context.MODE_PRIVATE);
            if (prefs.getBoolean("iconOn", false) == on) return;
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            android.content.ComponentName onComp =
                    new android.content.ComponentName(ctx, "cn.chop.torch.IconOn");
            android.content.ComponentName offComp =
                    new android.content.ComponentName(ctx, "cn.chop.torch.IconOff");
            int flags = android.content.pm.PackageManager.DONT_KILL_APP;
            pm.setComponentEnabledSetting(on ? onComp : offComp,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags);
            pm.setComponentEnabledSetting(on ? offComp : onComp,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags);
            prefs.edit().putBoolean("iconOn", on).apply();
        } catch (Exception ignored) {}
    }

    private String findFlashCamera() {
        if (cm == null) return null;
        try {
            String fallback = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash == null || !flash) continue;
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id;
                }
                if (fallback == null) fallback = id;
            }
            return fallback;
        } catch (CameraAccessException e) {
            lastError = "读取相机失败：" + e.getMessage();
            return null;
        }
    }

    void register() {
        if (cm != null) {
            try { cm.registerTorchCallback(callback, null); } catch (Exception ignored) {}
        }
    }

    void unregister() {
        if (cm != null) {
            try { cm.unregisterTorchCallback(callback); } catch (Exception ignored) {}
        }
    }

    /** Returns true if the command was accepted. */
    boolean set(boolean target) {
        if (cm == null || cameraId == null) {
            lastError = "没找到带闪光灯的相机";
            return false;
        }
        try {
            cm.setTorchMode(cameraId, target);
            on = target;
            lastError = "";
            publishState(target);
            return true;
        } catch (CameraAccessException | IllegalArgumentException e) {
            // Common case: camera app is using the camera.
            lastError = "开关手电失败（相机可能被占用）：" + e.getMessage();
            return false;
        }
    }

    boolean toggle() {
        return set(!on);
    }

    /** One-tap: ask the system to add our switch tile to control center. */
    static void requestAddTile(android.app.Activity activity) {
        try {
            android.app.StatusBarManager sbm =
                    (android.app.StatusBarManager) activity.getSystemService(
                            Context.STATUS_BAR_SERVICE);
            sbm.requestAddTileService(
                    new android.content.ComponentName(activity, ChopTileService.class),
                    "切切开手电",
                    android.graphics.drawable.Icon.createWithResource(
                            activity, R.drawable.ic_tile),
                    activity.getMainExecutor(),
                    result -> {
                        activity.getSharedPreferences("chop", Context.MODE_PRIVATE)
                                .edit().putBoolean("wizardTile", true).apply();
                        android.widget.Toast.makeText(activity,
                            result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                                    ? "开关已经在控制中心了"
                                    : "已发送到控制中心，下拉面板查看",
                            android.widget.Toast.LENGTH_LONG).show();
                    });
        } catch (Exception e) {
            android.widget.Toast.makeText(activity,
                    "请下拉控制中心 → 编辑 → 添加「切切开手电」",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
