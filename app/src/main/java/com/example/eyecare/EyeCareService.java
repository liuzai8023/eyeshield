package com.example.eyecare;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

public class EyeCareService extends Service {
    private WindowManager windowManager;
    private View filterView;
    private LinearLayout controlContainer;
    private LinearLayout panelLayout;
    private TextView floatBall;
    private WindowManager.LayoutParams controlParams;

    private boolean isFilterEnabled = true;
    private int dimLevel = 20;   // 暗度 0~75 (避免全黑)
    private int warmLevel = 30;  // 护眼暖色 0~60

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        setupFilterOverlay();
        setupControlWindow();
        updateFilterColor();
    }

    private int getOverlayWindowType() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            return WindowManager.LayoutParams.TYPE_PHONE;
        }
    }

    private void setupFilterOverlay() {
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
        windowManager.addView(filterView, params);
    }

    private void setupControlWindow() {
        controlContainer = new LinearLayout(this);
        controlContainer.setOrientation(LinearLayout.VERTICAL);

        floatBall = new TextView(this);
        floatBall.setText("护眼");
        floatBall.setTextColor(Color.WHITE);
        floatBall.setGravity(Gravity.CENTER);
        floatBall.setWidth(110);
        floatBall.setHeight(110);
        GradientDrawable ballBg = new GradientDrawable();
        ballBg.setShape(GradientDrawable.OVAL);
        ballBg.setColor(Color.parseColor("#CC4CAF50"));
        floatBall.setBackground(ballBg);

        panelLayout = new LinearLayout(this);
        panelLayout.setOrientation(LinearLayout.VERTICAL);
        panelLayout.setPadding(30, 25, 30, 25);
        panelLayout.setVisibility(View.GONE);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setCornerRadius(20);
        panelBg.setColor(Color.parseColor("#E6222222"));
        panelLayout.setBackground(panelBg);

        TextView tvDim = createLabel("降低亮度: " + dimLevel + "%");
        SeekBar sbDim = new SeekBar(this);
        sbDim.setMax(75);
        sbDim.setProgress(dimLevel);
        sbDim.setOnSeekBarChangeListener(new SimpleSeekListener(progress -> {
            dimLevel = progress;
            tvDim.setText("降低亮度: " + dimLevel + "%");
            updateFilterColor();
        }));

        TextView tvWarm = createLabel("护眼滤镜: " + warmLevel + "%");
        SeekBar sbWarm = new SeekBar(this);
        sbWarm.setMax(60);
        sbWarm.setProgress(warmLevel);
        sbWarm.setOnSeekBarChangeListener(new SimpleSeekListener(progress -> {
            warmLevel = progress;
            tvWarm.setText("护眼滤镜: " + warmLevel + "%");
            updateFilterColor();
        }));

        LinearLayout btnRow = new LinearLayout(this);
        Button btnToggle = new Button(this);
        btnToggle.setText("暂停护眼");
        btnToggle.setOnClickListener(v -> {
            isFilterEnabled = !isFilterEnabled;
            btnToggle.setText(isFilterEnabled ? "暂停护眼" : "开启护眼");
            updateFilterColor();
        });

        Button btnClose = new Button(this);
        btnClose.setText("退出");
        btnClose.setOnClickListener(v -> stopSelf());

        btnRow.addView(btnToggle);
        btnRow.addView(btnClose);

        panelLayout.addView(tvDim);
        panelLayout.addView(sbDim);
        panelLayout.addView(tvWarm);
        panelLayout.addView(sbWarm);
        panelLayout.addView(btnRow);

        controlContainer.addView(floatBall);
        controlContainer.addView(panelLayout);

        controlParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                getOverlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        controlParams.gravity = Gravity.TOP | Gravity.START;
        controlParams.x = 50;
        controlParams.y = 300;

        floatBall.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private boolean isMoved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = controlParams.x;
                        initialY = controlParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        isMoved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (event.getRawX() - initialTouchX);
                        int dy = (int) (event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isMoved = true;
                        controlParams.x = initialX + dx;
                        controlParams.y = initialY + dy;
                        windowManager.updateViewLayout(controlContainer, controlParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!isMoved) {
                            panelLayout.setVisibility(
                                    panelLayout.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE
                            );
                        }
                        return true;
                }
                return false;
            }
        });

        windowManager.addView(controlContainer, controlParams);
    }

    private TextView createLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setPadding(0, 10, 0, 5);
        return tv;
    }

    private void updateFilterColor() {
        if (!isFilterEnabled) {
            filterView.setBackgroundColor(Color.TRANSPARENT);
            return;
        }
        int totalAlpha = Math.min(210, (int) ((dimLevel + warmLevel) * 2.55f));
        float warmRatio = (dimLevel + warmLevel) == 0 ? 0 : (float) warmLevel / (dimLevel + warmLevel);
        int r = (int) (255 * warmRatio);
        int g = (int) (160 * warmRatio);
        int b = 0;
        filterView.setBackgroundColor(Color.argb(totalAlpha, r, g, b));
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (filterView != null) windowManager.removeView(filterView);
        if (controlContainer != null) windowManager.removeView(controlContainer);
    }

    private static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        interface OnChange { void onChanged(int progress); }
        private final OnChange callback;
        SimpleSeekListener(OnChange callback) { this.callback = callback; }
        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) { callback.onChanged(progress); }
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
