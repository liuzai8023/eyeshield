package com.example.eyecare;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQUEST_OVERLAY_CODE = 1001;
    private static final String DOUBAO_HOME = "https://www.doubao.com";

    // 白名单域名：严格仅允许豆包及其登录认证必需的域名
    private static final String[] ALLOWED_HOST_SUFFIXES = new String[]{
            "doubao.com",
            "bytedance.com",
            "volcengine.com",
            "zijieapi.com",
            "bytescm.com",
            "byteimg.com",
            "bytedns.com"
    };

    private SharedPreferences prefs;

    // 视图容器
    private ScrollView pageEyeCare;
    private LinearLayout pageDoubao;
    private TextView tabEyeBtn;
    private TextView tabDoubaoBtn;

    // 护眼页控件
    private TextView tvDimLabel;
    private TextView tvWarmLabel;
    private SeekBar sbDim;
    private SeekBar sbWarm;
    private CheckBox cbBackBall;
    private TextView tvAccessStatus;

    // 豆包页控件
    private WebView webView;
    private ProgressBar webProgress;
    private boolean doubaoLoaded = false;

    private int currentTab = 0;
    private boolean pendingConfirmAction = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(EyeCareService.PREFS_NAME, MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#121212"));

        // 中间内容区
        FrameLayout contentContainer = new FrameLayout(this);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);

        pageEyeCare = buildEyeCarePage();
        pageDoubao = buildDoubaoPage();
        pageDoubao.setVisibility(View.GONE);

        contentContainer.addView(pageEyeCare);
        contentContainer.addView(pageDoubao);

        // 底部导航栏
        LinearLayout bottomBar = buildBottomBar();

        root.addView(contentContainer, contentLp);
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        setContentView(root);
        switchTab(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAccessibilityStatus();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private GradientDrawable roundRect(String colorHex, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(radiusDp));
        gd.setColor(Color.parseColor(colorHex));
        return gd;
    }

    // ==================== 第一页：护眼与悬浮返回 ====================
    private ScrollView buildEyeCarePage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(24), dp(20), dp(20));

        // 标题
        TextView title = new TextView(this);
        title.setText("夜间护眼与悬浮控制");
        title.setTextColor(Color.parseColor("#F1F1F1"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setPadding(0, 0, 0, dp(4));

        TextView subtitle = new TextView(this);
        subtitle.setText("调好后点「确定」，面板自动隐藏，不占桌面");
        subtitle.setTextColor(Color.parseColor("#9E9E9E"));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setPadding(0, 0, 0, dp(18));

        container.addView(title);
        container.addView(subtitle);

        // --- 卡片 1：亮度与暖色 ---
        LinearLayout filterCard = createCard();
        int savedDim = prefs.getInt(EyeCareService.KEY_DIM_LEVEL, 25);
        int savedWarm = prefs.getInt(EyeCareService.KEY_WARM_LEVEL, 30);

        tvDimLabel = createCardLabel("屏幕降暗：" + savedDim + "%");
        sbDim = createStyledSeekBar(75, savedDim, "#66BB6A");
        sbDim.setOnSeekBarChangeListener(new SimpleSeekListener(p -> {
            tvDimLabel.setText("屏幕降暗：" + p + "%");
            prefs.edit().putInt(EyeCareService.KEY_DIM_LEVEL, p)
                    .putBoolean(EyeCareService.KEY_FILTER_ENABLED, true).apply();
            if (hasOverlayPermission()) {
                startEyeCareService();
            }
        }));

        tvWarmLabel = createCardLabel("暖黄护眼：" + savedWarm + "%");
        tvWarmLabel.setPadding(0, dp(14), 0, dp(6));
        sbWarm = createStyledSeekBar(60, savedWarm, "#FFB74D");
        sbWarm.setOnSeekBarChangeListener(new SimpleSeekListener(p -> {
            tvWarmLabel.setText("暖黄护眼：" + p + "%");
            prefs.edit().putInt(EyeCareService.KEY_WARM_LEVEL, p)
                    .putBoolean(EyeCareService.KEY_FILTER_ENABLED, true).apply();
            if (hasOverlayPermission()) {
                startEyeCareService();
            }
        }));

        // 主按钮行：确定并隐藏 / 关闭护眼
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, dp(18), 0, 0);

        Button btnConfirm = createPillButton("确定并隐藏", "#2E7D32", "#FFFFFF");
        btnConfirm.setOnClickListener(v -> {
            prefs.edit()
                    .putBoolean(EyeCareService.KEY_FILTER_ENABLED, true)
                    .putBoolean(EyeCareService.KEY_BACK_BALL_ENABLED, cbBackBall.isChecked())
                    .putInt(EyeCareService.KEY_DIM_LEVEL, sbDim.getProgress())
                    .putInt(EyeCareService.KEY_WARM_LEVEL, sbWarm.getProgress())
                    .apply();
            pendingConfirmAction = true;
            ensureOverlayAndStart(true);
        });

        Button btnStopFilter = createPillButton("关闭护眼", "#3A3A3A", "#E0E0E0");
        btnStopFilter.setOnClickListener(v -> {
            prefs.edit().putBoolean(EyeCareService.KEY_FILTER_ENABLED, false).apply();
            startEyeCareService();
            Toast.makeText(this, "护眼滤镜已关闭", Toast.LENGTH_SHORT).show();
        });

        LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, dp(44), 1.3f);
        btnLp1.setMargins(0, 0, dp(10), 0);
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, dp(44), 1.0f);

        actionRow.addView(btnConfirm, btnLp1);
        actionRow.addView(btnStopFilter, btnLp2);

        filterCard.addView(tvDimLabel);
        filterCard.addView(sbDim);
        filterCard.addView(tvWarmLabel);
        filterCard.addView(sbWarm);
        filterCard.addView(actionRow);
        container.addView(filterCard);

        // --- 卡片 2：极简悬浮返回键 ---
        LinearLayout backCard = createCard();
        LinearLayout.LayoutParams cardMargin = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardMargin.topMargin = dp(16);
        backCard.setLayoutParams(cardMargin);

        TextView backTitle = createCardLabel("极简贴边返回键（夜间盲按）");
        backTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);

        TextView backHint = new TextView(this);
        backHint.setText("• 单击小圆点 = 系统返回\n• 长按小圆点 = 重新打开本面板\n• 拖动后自动吸附屏幕边缘，不挡论文文字");

        backHint.setTextColor(Color.parseColor("#9E9E9E"));
        backHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        backHint.setPadding(0, dp(6), 0, dp(10));

        cbBackBall = new CheckBox(this);
        cbBackBall.setText("显示悬浮返回小圆点");
        cbBackBall.setTextColor(Color.parseColor("#EEEEEE"));
        cbBackBall.setChecked(prefs.getBoolean(EyeCareService.KEY_BACK_BALL_ENABLED, false));
        cbBackBall.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(EyeCareService.KEY_BACK_BALL_ENABLED, isChecked).apply();
            if (isChecked) {
                ensureOverlayAndStart(false);
            } else {
                startEyeCareService();
            }
        });

        tvAccessStatus = new TextView(this);
        tvAccessStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvAccessStatus.setPadding(0, dp(6), 0, dp(10));

        Button btnOpenAccess = createPillButton("尝试打开系统隐藏无障碍设置", "#263238", "#80CBC4");
        btnOpenAccess.setOnClickListener(v -> tryOpenAccessibilitySettings());

        backCard.addView(backTitle);
        backCard.addView(backHint);
        backCard.addView(cbBackBall);
        backCard.addView(tvAccessStatus);
        backCard.addView(btnOpenAccess, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        container.addView(backCard);

        // 底部彻底退出按钮
        Button btnExitAll = createPillButton("彻底关闭所有后台服务", "#2A1E1E", "#EF9A9A");
        btnExitAll.setOnClickListener(v -> {
            prefs.edit()
                    .putBoolean(EyeCareService.KEY_FILTER_ENABLED, false)
                    .putBoolean(EyeCareService.KEY_BACK_BALL_ENABLED, false)
                    .apply();
            cbBackBall.setChecked(false);
            stopService(new Intent(this, EyeCareService.class));
            Toast.makeText(this, "已关闭所有护眼与悬浮服务", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams exitLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        exitLp.topMargin = dp(18);
        container.addView(btnExitAll, exitLp);

        scroll.addView(container);
        return scroll;
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(roundRect("#1E1E1E", 14));
        return card;
    }

    private TextView createCardLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#E8E8E8"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(0, 0, 0, dp(6));
        return tv;
    }

    private SeekBar createStyledSeekBar(int max, int progress, String colorHex) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        int color = Color.parseColor(colorHex);
        sb.getProgressDrawable().setColorFilter(color, PorterDuff.Mode.SRC_IN);
        sb.getThumb().setColorFilter(color, PorterDuff.Mode.SRC_IN);
        return sb;
    }

    private Button createPillButton(String text, String bgHex, String textHex) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.parseColor(textHex));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setAllCaps(false);
        btn.setBackground(roundRect(bgHex, 10));
        return btn;
    }

    private void refreshAccessibilityStatus() {
        if (tvAccessStatus == null) return;
        if (BackAccessibilityService.isEnabled()) {
            tvAccessStatus.setText("无障碍状态：已开启（悬浮返回键可正常全局返回）");
            tvAccessStatus.setTextColor(Color.parseColor("#81C784"));
        } else {
            tvAccessStatus.setText("无障碍状态：未开启（点击下方按钮尝试撬开 S3 隐藏设置）");
            tvAccessStatus.setTextColor(Color.parseColor("#FFB74D"));
        }
    }

    private void tryOpenAccessibilitySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Toast.makeText(this, "请在列表中找到「护眼助手-悬浮返回键」并开启", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "步步高系统已彻底移除无障碍设置，无法启用全局返回键", Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasOverlayPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
    }

    private void ensureOverlayAndStart(boolean hideAfterStart) {
        if (!hasOverlayPermission()) {
            Toast.makeText(this, "请先授予悬浮窗权限", Toast.LENGTH_LONG).show();
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, REQUEST_OVERLAY_CODE);
            } catch (Exception e) {
                Toast.makeText(this, "无法打开权限页，请在系统设置中手动开启悬浮窗权限", Toast.LENGTH_LONG).show();
            }
            return;
        }
        startEyeCareService();
        if (hideAfterStart) {
            Toast.makeText(this, "护眼已开启，面板已退回后台", Toast.LENGTH_SHORT).show();
            moveTaskToBack(true);
        }
    }

    private void startEyeCareService() {
        Intent i = new Intent(this, EyeCareService.class);
        i.setAction(EyeCareService.ACTION_UPDATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_CODE && hasOverlayPermission()) {
            startEyeCareService();
            if (pendingConfirmAction) {
                pendingConfirmAction = false;
                moveTaskToBack(true);
            }
        }
    }

    // ==================== 第二页：纯白名单豆包 AI ====================
    @SuppressLint("SetJavaScriptEnabled")
    private LinearLayout buildDoubaoPage() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);

        // 顶部精简工具栏（无地址栏、无外部跳转）
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#1A1A1A"));
        topBar.setPadding(dp(10), dp(6), dp(10), dp(6));

        TextView btnWebBack = createTopActionBtn("‹ 返回");
        btnWebBack.setOnClickListener(v -> {
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
            } else {
                Toast.makeText(this, "已在豆包首页", Toast.LENGTH_SHORT).show();
            }
        });

        TextView tvTitle = new TextView(this);
        tvTitle.setText("豆包 AI（已锁定防分心）");
        tvTitle.setTextColor(Color.parseColor("#E0E0E0"));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvTitle.setGravity(Gravity.CENTER);

        TextView btnReload = createTopActionBtn("刷新");
        btnReload.setOnClickListener(v -> {
            if (webView != null) webView.reload();
        });

        TextView btnHome = createTopActionBtn("首页");
        btnHome.setOnClickListener(v -> {
            if (webView != null) webView.loadUrl(DOUBAO_HOME);
        });

        topBar.addView(btnWebBack);
        topBar.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        topBar.addView(btnReload);
        topBar.addView(btnHome);

        webProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        webProgress.setMax(100);
        webProgress.setVisibility(View.GONE);

        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);

        CookieManager.getInstance().setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) {
                    webProgress.setVisibility(View.VISIBLE);
                    webProgress.setProgress(newProgress);
                } else {
                    webProgress.setVisibility(View.GONE);
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrlWhitelist(url);
            }

            @TargetApi(Build.VERSION_CODES.N)
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrlWhitelist(request.getUrl().toString());
            }
        });

        container.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        container.addView(webProgress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        container.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        return container;
    }

    private TextView createTopActionBtn(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#80CBC4"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(dp(10), dp(6), dp(10), dp(6));
        return tv;
    }

    /**
     * 返回 true 表示拦截，返回 false 表示允许 WebView 加载
     */
    private boolean handleUrlWhitelist(String url) {
        if (url == null) return true;
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        // 拦截一切拉起外部 App 的协议（如 weixin://, intent:// 等）
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            Toast.makeText(this, "已拦截外部应用跳转", Toast.LENGTH_SHORT).show();
            return true;
        }
        String host = uri.getHost();
        if (host == null) return true;
        host = host.toLowerCase();
        for (String allowed : ALLOWED_HOST_SUFFIXES) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return false;
            }
        }
        Toast.makeText(this, "已拦截外部网页：仅限访问豆包", Toast.LENGTH_SHORT).show();
        return true;
    }

    // ==================== 底部导航栏 ====================
    private LinearLayout buildBottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.parseColor("#1B1B1B"));

        tabEyeBtn = createTabButton("护眼与悬浮");
        tabEyeBtn.setOnClickListener(v -> switchTab(0));

        tabDoubaoBtn = createTabButton("豆包 AI");
        tabDoubaoBtn.setOnClickListener(v -> switchTab(1));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
        bar.addView(tabEyeBtn, lp);
        bar.addView(tabDoubaoBtn, lp);
        return bar;
    }

    private TextView createTabButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        return tv;
    }

    private void switchTab(int index) {
        currentTab = index;
        if (index == 0) {
            pageEyeCare.setVisibility(View.VISIBLE);
            pageDoubao.setVisibility(View.GONE);
            tabEyeBtn.setTextColor(Color.parseColor("#81C784"));
            tabDoubaoBtn.setTextColor(Color.parseColor("#888888"));
        } else {
            pageEyeCare.setVisibility(View.GONE);
            pageDoubao.setVisibility(View.VISIBLE);
            tabEyeBtn.setTextColor(Color.parseColor("#888888"));
            tabDoubaoBtn.setTextColor(Color.parseColor("#81C784"));
            if (!doubaoLoaded) {
                doubaoLoaded = true;
                webView.loadUrl(DOUBAO_HOME);
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (currentTab == 1 && webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        interface OnChange { void onChanged(int progress); }
        private final OnChange callback;
        SimpleSeekListener(OnChange callback) { this.callback = callback; }
        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            if (fromUser) callback.onChanged(progress);
        }
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
