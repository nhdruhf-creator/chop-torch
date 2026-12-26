package cn.chop.torch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * Always-on gesture listener. Prefers wake-up accelerometer/gyro so the
 * chop is still heard with the screen off without holding a wake lock;
 * falls back to the normal sensors plus a partial wake lock.
 */
public class ChopService extends Service implements SensorEventListener,
        SharedPreferences.OnSharedPreferenceChangeListener {

    static volatile boolean running;
    static volatile String sensorDesc = "未启动";
    static volatile String modeDesc = "";
    static volatile String lastEvent = "无";
    static volatile ChopDetector detectorRef;
    static volatile Torch torchRef;

    private SensorManager sm;
    private Sensor accel, gyro, proximity;
    private ChopDetector detector;
    private Torch torch;
    private long bootGraceUntil;
    private volatile boolean shuttingDown;
    private SharedPreferences prefs;
    private PowerManager.WakeLock wakeLock;
    private volatile boolean screenOn = true;
    private long lastPeakLogMs;
    private volatile boolean proximityNear;
    private BroadcastReceiver screenReceiver;
    private Sensor sigMotion;
    private volatile boolean sleeping;
    private volatile long lastMotionMs;
    private final android.os.Handler handler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable autoOffRunnable;
    private final TriggerEventListener sigListener = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent event) {
            wakeFromSleep("显著运动唤醒");
        }
    };

    static void start(Context ctx) {
        Intent i = new Intent(ctx, ChopService.class);
        ctx.startForegroundService(i);
    }

    static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, ChopService.class));
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        ChopLog.init(this);
        ChopLog.log("服务创建");
        prefs = getSharedPreferences("chop", MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        torch = new Torch(this);
        bootGraceUntil = System.currentTimeMillis() + 10000;
        torch.register();
        torchRef = torch;

        detector = new ChopDetector(new ChopDetector.Listener() {
            @Override
            public void onPulse(long peakTimeNs, float peakAccel, float peakGyro) {
                lastEvent = String.format("切动一次 峰值 %.1f m/s² · %.1f rad/s", peakAccel, peakGyro);
                ChopLog.log(lastEvent);
            }

            @Override
            public void onReject(String reason, float peakAccel, float peakGyro) {
                ChopLog.log(String.format("拦截 %s 峰值 %.1f · %.1f",
                        reason, peakAccel, peakGyro));
            }

            @Override
            public void onDoubleChop(long timeNs) {
                ChopLog.log("识别双切");
                prefs.edit()
                        .putFloat("learnedAccel", detector.learnedAccel)
                        .putFloat("learnedGyro", detector.learnedGyro)
                        .putInt("learnedSamples", detector.learnedSamples)
                        .apply();
                if (detector.learning) {
                    ChopLog.log(String.format(
                            "自学习 样本%d 典型峰值%.1f·%.1f 当前阈值%.1f·%.1f",
                            detector.learnedSamples, detector.learnedAccel,
                            detector.learnedGyro, detector.accelThreshold(),
                            detector.gyroThreshold()));
                }
                onChop();
            }
        });
        detector.setSensitivity(prefs.getInt("sensitivity", 1));
        detector.learning = prefs.getBoolean("learning", true);
        detector.restoreLearned(prefs.getFloat("learnedAccel", 0f),
                prefs.getFloat("learnedGyro", 0f),
                prefs.getInt("learnedSamples", 0));
        detectorRef = detector;

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        screenOn = pm == null || pm.isInteractive();
        screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                    screenOn = true;
                    ChopLog.log("亮屏");
                    if (sleeping) wakeFromSleep("亮屏唤醒");
                }
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                    screenOn = false;
                    ChopLog.log("息屏");
                    lastMotionMs = System.currentTimeMillis();
                }
                if (Intent.ACTION_SHUTDOWN.equals(i.getAction())
                        || "android.intent.action.REBOOT".equals(i.getAction())) {
                    shuttingDown = true;
                    ChopLog.log("关机/重启，停检测关手电");
                    if (torch != null && torch.on) torch.set(false);
                    if (sm != null) sm.unregisterListener(ChopService.this);
                }
                if (!sleeping) applySampling();
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SHUTDOWN);
        f.addAction("android.intent.action.REBOOT");
        registerReceiver(screenReceiver, f);

        startForegroundCompat();
        registerSensors();
        running = true;
        ChopLog.log("监听启动 传感器=" + sensorDesc + " 模式=" + modeDesc
                + " 灵敏度=" + prefs.getInt("sensitivity", 1));
    }

    private void startForegroundCompat() {
        // Notification switch: a foreground service must carry a
        // notification, so "off" means IMPORTANCE_MIN (no status-bar
        // icon, folded at the bottom of the shade, silent) rather than
        // truly gone. Fully hiding it is the system notification
        // setting's job; the service keeps running either way.
        boolean notify = prefs.getBoolean("notify", true);
        String channelId = notify ? "chop" : "chop_min";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(channelId) == null) {
            NotificationChannel ch = new NotificationChannel(channelId,
                    notify ? "切切开手电" : "切切开手电（静默）",
                    notify ? NotificationManager.IMPORTANCE_LOW
                            : NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("切动两次开关手电筒");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, ChopService.class).setAction("stop");
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("切切开手电已开启")
                .setContentText("握紧手机，切动两次开关手电筒")
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "关闭", stopPi).build())
                .setOngoing(true)
                .setShowWhen(false)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private Sensor pickWakeUp(int type) {
        Sensor s = sm.getDefaultSensor(type, true);
        if (s != null) return s;
        return sm.getDefaultSensor(type);
    }

    private void registerSensors() {
        accel = pickWakeUp(Sensor.TYPE_ACCELEROMETER);
        gyro = pickWakeUp(Sensor.TYPE_GYROSCOPE);
        // Non-wake-up proximity is enough for the pocket guard and saves power.
        proximity = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        sigMotion = sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION, true);
        lastMotionMs = System.currentTimeMillis();
        detector.setGyroAvailable(gyro != null);

        StringBuilder sb = new StringBuilder();
        if (accel != null) {
            sb.append(accel.isWakeUpSensor() ? "唤醒加速度计" : "普通加速度计");
            sb.append("(FIFO ").append(accel.getFifoMaxEventCount()).append(")");
        } else {
            sb.append("无加速度计");
        }
        if (gyro != null) {
            sb.append(gyro.isWakeUpSensor() ? " + 唤醒陀螺仪" : " + 普通陀螺仪");
        } else {
            sb.append(" + 无陀螺仪（仅加速度判断）");
        }
        sb.append(sigMotion != null ? " + 显著运动传感器" : " + 无显著运动传感器");
        sensorDesc = sb.toString();

        // Only hold the CPU awake if the accelerometer cannot wake it itself.
        if (accel == null || !accel.isWakeUpSensor()) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "chop:gesture");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
                sensorDesc += " + 唤醒锁（耗电较高）";
            }
        }
        applySampling();
    }

    private void acquireWakeLock() {
        if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
    }

    /** Screen off + still: drop sensors and wake lock, arm significant-motion. */
    private void enterSleep() {
        if (sleeping || sigMotion == null) return;
        sleeping = true;
        sm.unregisterListener(this, accel);
        sm.unregisterListener(this, gyro);
        if (proximity != null) sm.unregisterListener(this, proximity);
        boolean armed = sm.requestTriggerSensor(sigListener, sigMotion);
        if (!armed) {
            sleeping = false;
            applySampling();
            return;
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        modeDesc = "息屏智能休眠中（拿起唤醒）";
        lastEvent = "静止已休眠，显著运动唤醒监听";
    }

    private void wakeFromSleep(String why) {
        if (!sleeping) return;
        sleeping = false;
        if (sigMotion != null) sm.cancelTriggerSensor(sigListener, sigMotion);
        acquireWakeLock();
        lastMotionMs = System.currentTimeMillis();
        lastEvent = why + "，恢复监听";
        applySampling();
    }

    private void maybeSleep(float ax, float ay, float az) {
        float mag = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (Math.abs(mag - 9.81f) > 1.4f) {
            lastMotionMs = System.currentTimeMillis();
            return;
        }
        if (!screenOn && !sleeping && sigMotion != null
                && prefs.getBoolean("smartSleep", true)
                && System.currentTimeMillis() - lastMotionMs > 45_000L) {
            enterSleep();
        }
    }

    /**
     * Latency vs standby power tradeoff. Batching latency is how long
     * sensor events may sit in the FIFO before waking the AP: longer
     * batching = fewer AP wakeups = less standby drain, but the chop
     * is felt later. Default (fast): screen on 100 Hz / no batching,
     * screen off 50 Hz / 50 ms batching. Power-save mode: screen off
     * 25 Hz / 400 ms batching (AP wakes ~8x less often, response up
     * to ~0.4 s slower). Proximity only runs screen-off with the
     * pocket guard on.
     */
    private void applySampling() {
        if (sm == null || shuttingDown) return;
        if (accel != null) sm.unregisterListener(this, accel);
        if (gyro != null) sm.unregisterListener(this, gyro);
        if (proximity != null) sm.unregisterListener(this, proximity);

        boolean powerSave = prefs.getBoolean("smartSleep", false);
        int periodUs, latencyUs;
        if (screenOn) {
            // Power-save only applies screen-off; screen-on stays fast.
            periodUs = 10_000;
            latencyUs = 0;
            modeDesc = "亮屏极速 100Hz";
        } else if (powerSave) {
            periodUs = 40_000;
            latencyUs = 400_000;
            modeDesc = "息屏省电 25Hz·批处理400ms";
        } else {
            periodUs = 20_000;
            latencyUs = 50_000;
            modeDesc = "息屏 50Hz·批处理50ms";
        }
        if (accel != null) sm.registerListener(this, accel, periodUs, latencyUs);
        if (gyro != null) sm.registerListener(this, gyro, periodUs, latencyUs);
        if (proximity != null && !screenOn && prefs.getBoolean("pocket", true)) {
            sm.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL);
        } else {
            proximityNear = false;
        }
    }

    private void onChop() {
        if (prefs.getBoolean("screenOffOnly", false) && screenOn) {
            lastEvent = "识别到切切，但已设为仅息屏触发";
            ChopLog.log(lastEvent);
            return;
        }
        if (prefs.getBoolean("pocket", true) && !screenOn && proximityNear) {
            lastEvent = "识别到切切，但口袋防误触拦截（息屏且贴近）";
            ChopLog.log(lastEvent);
            return;
        }
        if (prefs.getInt("chopAction", 0) == 1) {
            openCamera();
            return;
        }
        boolean wasOn = torch.on;
        boolean ok = torch.toggle();
        if (ok && !wasOn) scheduleAutoOff();
        if (ok && wasOn) cancelAutoOff();
        lastEvent = ok ? (wasOn ? "切切 → 手电筒关" : "切切 → 手电筒开")
                : torch.lastError;
        ChopLog.log(lastEvent);
        if (ok && prefs.getBoolean("vibrate", true)) {
            if (!screenOn) {
                vibratePattern(wasOn ? new long[]{0, 45, 90, 45}
                        : new long[]{0, 75, 90, 75});
            } else {
                vibrate(wasOn ? 45 : 75);
            }
        }
    }

    private void openCamera() {
        try {
            Intent i = new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            lastEvent = "切切 → 打开相机";
            ChopLog.log(lastEvent);
            if (prefs.getBoolean("vibrate", true)) vibrate(75);
        } catch (Exception e) {
            lastEvent = "打开相机失败";
            ChopLog.log(lastEvent);
        }
    }

    private void scheduleAutoOff() {
        cancelAutoOff();
        int minutes = prefs.getInt("autoOffMin", 0);
        if (minutes <= 0) return;
        autoOffRunnable = () -> {
            if (torch != null && torch.on) {
                torch.set(false);
                lastEvent = "手电筒自动关闭（" + minutes + "分钟）";
            }
        };
        handler.postDelayed(autoOffRunnable, minutes * 60_000L);
    }

    private void cancelAutoOff() {
        if (autoOffRunnable != null) {
            handler.removeCallbacks(autoOffRunnable);
            autoOffRunnable = null;
        }
    }

    private void vibratePattern(long[] pattern) {
        try {
            android.os.Vibrator v = (android.os.Vibrator)
                    getSystemService(VIBRATOR_SERVICE);
            if (v != null) {
                v.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
            }
        } catch (Exception ignored) {
        }
    }

    private void vibrate(long ms) {
        try {
            Vibrator v;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE);
                v = vm == null ? null : vm.getDefaultVibrator();
            } else {
                v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            }
            if (v != null) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) {
            prefs.edit().putBoolean("enabled", false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_ACCELEROMETER) {
            detector.onAccel(e.timestamp, e.values[0], e.values[1], e.values[2]);
            maybeSleep(e.values[0], e.values[1], e.values[2]);
        } else if (type == Sensor.TYPE_GYROSCOPE) {
            detector.onGyro(e.values[0], e.values[1], e.values[2]);
        } else if (type == Sensor.TYPE_PROXIMITY) {
            float max = e.sensor.getMaximumRange();
            proximityNear = e.values[0] < Math.min(max, 5f);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if ("learning".equals(key) && detector != null) {
            detector.learning = p.getBoolean("learning", true);
            detector.setSensitivity(p.getInt("sensitivity", 1));
        }
        if ("sensitivity".equals(key) && detector != null) {
            detector.setSensitivity(p.getInt("sensitivity", 1));
        }
        if ("smartSleep".equals(key) && !p.getBoolean("smartSleep", true) && sleeping) {
            wakeFromSleep("智能休眠已关闭");
        }
        if (("pocket".equals(key) || "smartSleep".equals(key)) && !sleeping) {
            applySampling();
        }
        if ("notify".equals(key) && running) {
            startForegroundCompat();
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        sensorDesc = "未启动";
        cancelAutoOff();
        if (sm != null) {
            sm.unregisterListener(this);
            if (sigMotion != null) sm.cancelTriggerSensor(sigListener, sigMotion);
        }
        if (screenReceiver != null) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
        }
        if (torch != null) torch.unregister();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onDestroy();
    }
}
