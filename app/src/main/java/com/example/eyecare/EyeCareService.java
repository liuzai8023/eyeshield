package com.example.eyecare;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

public class EyeCareService extends Service {
    public static final String PREFS_NAME = "eyecare_prefs";
    public static final String KEY_FILTER_ENABLED = "filter_enabled";
    public static final String KEY_BACK_BALL_ENABLED = "back_ball_enabled";
    public static final String KEY_DIM_LEVEL = "dim_level";
    public static final String KEY_WARM_LEVEL = "warm_level";
    public static final String ACTION_UPDATE = "com.example.eyecare.ACTION_UPDATE";
    public static final String ACTION_STOP_ALL = "com.example.eyecare.ACTION_STOP_ALL";

    private static final String CHANNEL_ID = "eyecare_channel";
    private static final int NOTIF_ID = 101;

    private WindowManager windowManager;
    private View filterView;
    private TextView backBallView;
    private WindowManager.LayoutParams backBallParams;

    private boolean isFilterEnabled = true;
    private boolean isBackBallEnabled = false;
    private int dimLevel = 25;
    private int warmLevel = 30;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int screenWidth = 1080;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenWidth = dm.widthPixels;
        startForegroundCompat();
        loadSettings();
        applyAllViews();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP_ALL.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        loadSettings();
        applyAllViews();
        if (!isFilterEnabled && !isBackBallEnabled) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void loadSettings() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        isFilterEnabled = sp.getBoolean(KEY_FILTER_ENABLED, true);
        isBackBallEnabled = sp.getBoolean(KEY_BACK_BALL_ENABLED, false);
        dimLevel = sp.getInt(KEY_DIM_LEVEL, 25);
        warmLevel = sp.getInt(KEY_WARM_LEVEL, 30);
    }

    private int getOverlayWindowType() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            return WindowManager.LayoutParams.TYPE_PHONE;
        }
    }

    private void applyAllViews() {
        // 1. 护眼遮罩层
        if (isFilterEnabled) {
            if (filterView == null) {
                filterView = new View(this);
                WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        getOverlayWindowType(),
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT
                );
                try {
                    windowManager.addView(filterView, params);
                } catch (Exception e) {
                    filterView = null;
                }
            }
            updateFilterColor();
        } else {
            removeFilterView();
        }

        // 2. 极简半透明贴边返回小圆点（仅当用户开启时显示）
        if (isBackBallEnabled) {
            if (backBallView == null) {
                setupBackBall();
            }
        } else {
            removeBackBall();
        }
    }

    private void updateFilterColor() {
        if (filterView == null) return;
        int totalAlpha = Math.min(210, (int) ((dimLevel + warmLevel) * 2.55f));
        float warmRatio = (dimLevel + warmLevel) == 0 ? 0 : (float) warmLevel / (dimLevel + warmLevel);
        int r = (int) (255 * warmRatio);
        int g = (int) (155 * warmRatio);
        int b = 0;
        filterView.setBackgroundColor(Color.argb(totalAlpha, r, g, b));
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private void setupBackBall() {
        int size = dp(38);
        backBallView = new TextView(this);
        backBallView.setText("‹");
        backBallView.setTextColor(Color.parseColor("#CCFFFFFF"));
        backBallView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        backBallView.setGravity(Gravity.CENTER);
        backBallView.setPadding(0, 0, dp(2), dp(2));

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#66121212"));
        bg.setStroke(dp(1), Color.parseColor("#66FFFFFF"));
        backBallView.setBackground(bg);

        backBallParams = new WindowManager.LayoutParams(
                size,
                size,
                getOverlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        backBallParams.gravity = Gravity.TOP | Gravity.START;
        backBallParams.x = screenWidth - size - dp(6);
        backBallParams.y = dp(240);

        backBallView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private boolean isMoved;
            private boolean isLongPressed;

            private final Runnable longPressRunnable = () -> {
                isLongPressed = true;
                openMainApp();
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = backBallParams.x;
                        initialY = backBallParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        isMoved = false;
                        isLongPressed = false;
                        v.setAlpha(1.0f);
                        handler.postDelayed(longPressRunnable, 550);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (event.getRawX() - initialTouchX);
                        int dy = (int) (event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            isMoved = true;
                            handler.removeCallbacks(longPressRunnable);
                        }
                        if (isMoved) {
                            backBallParams.x = initialX + dx;
                            backBallParams.y = initialY + dy;
                            try {
                                windowManager.updateViewLayout(backBallView, backBallParams);
                            } catch (Exception ignored) {
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPressRunnable);
                        v.setAlpha(0.75f);
                        if (!isMoved && !isLongPressed && event.getAction() == MotionEvent.ACTION_UP) {
                            boolean ok = BackAccessibilityService.performGlobalBack();
                            if (!ok) {
                                Toast.makeText(EyeCareService.this,
                                        "未开启无障碍服务（长按小圆点可打开设置）",
                                        Toast.LENGTH_SHORT).show();
                            }
                        } else if (isMoved) {
                            // 松手自动贴近左右边缘，不挡阅读视线
                            int center = backBallParams.x + size / 2;
                            backBallParams.x = (center < screenWidth / 2)
                                    ? dp(4)
                                    : (screenWidth - size - dp(4));
                            try {
                                windowManager.updateViewLayout(backBallView, backBallParams);
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                }
                return false;
            }
        });
        backBallView.setAlpha(0.75f);

        try {
            windowManager.addView(backBallView, backBallParams);
        } catch (Exception e) {
            backBallView = null;
        }
    }

    private void openMainApp() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
    }

    private void startForegroundCompat() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, piFlags);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "护眼后台服务", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }

        Notification notif = builder
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("护眼滤镜运行中")
                .setContentText("点击此处重新调节亮度或护眼色温")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();

        try {
            startForeground(NOTIF_ID, notif);
        } catch (Exception ignored) {
        }
    }

    private void removeFilterView() {
        if (filterView != null) {
            try {
                windowManager.removeView(filterView);
            } catch (Exception ignored) {
            }
            filterView = null;
        }
    }

    private void removeBackBall() {
        if (backBallView != null) {
            try {
                windowManager.removeView(backBallView);
            } catch (Exception ignored) {
            }
            backBallView = null;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        removeFilterView();
        removeBackBall();
    }
}
