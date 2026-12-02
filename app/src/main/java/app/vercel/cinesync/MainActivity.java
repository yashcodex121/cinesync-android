package app.vercel.cinesync;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.lang.ref.WeakReference;

public class MainActivity extends AppCompatActivity {

    private static final String APP_URL = "https://cinesync-gray.vercel.app";
    private static WeakReference<MainActivity> activeInstance;
    private WebView webView;
    private FrameLayout fullscreenContainer;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    public static void dispatchMediaAction(String action) {
        MainActivity activity = activeInstance != null ? activeInstance.get() : null;
        if (activity == null || activity.webView == null) return;
        activity.runOnUiThread(() -> {
            String js = "";
            if ("toggle".equals(action)) {
                js = "document.getElementById('playPauseBtn')?.click();";
            } else if ("play".equals(action)) {
                js = "if(typeof playActiveMedia==='function') playActiveMedia();";
            } else if ("pause".equals(action)) {
                js = "if(typeof pauseActiveMedia==='function') pauseActiveMedia();";
            } else if ("next".equals(action)) {
                js = "document.getElementById('skipNextBtn')?.click();";
            } else if ("prev".equals(action)) {
                js = "document.getElementById('rewindBtn')?.click();";
            } else if ("duck".equals(action)) {
                js = "var a=document.getElementById('htmlAudioPlayer');if(a)a.volume=0.2;";
            } else if ("unduck".equals(action)) {
                js = "var a=document.getElementById('htmlAudioPlayer');var s=document.getElementById('volumeSlider');if(a)a.volume=s?(parseInt(s.value)/100):0.8;";
            }
            if (!js.isEmpty() && activity.webView != null) {
                activity.webView.evaluateJavascript(js, null);
            }
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeInstance = new WeakReference<>(this);
        setContentView(R.layout.activity_main);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        webView = findViewById(R.id.webview);
        fullscreenContainer = findViewById(R.id.fullscreen_container);

        setupWebView();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (customView != null) {
                    hideCustomView();
                } else if (webView.canGoBack()) {
                    webView.goBack();
                } else {
                    // Move app to background instead of killing audio
                    moveTaskToBack(true);
                }
            }
        });

        webView.loadUrl(APP_URL);
        AppUpdateChecker.checkForUpdates(this);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        // Hardware rendering & smooth scrolling
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setNestedScrollingEnabled(true);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);

        webView.addJavascriptInterface(new AndroidMediaBridge(), "AndroidMediaBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                fullscreenContainer.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                fullscreenContainer.setVisibility(View.VISIBLE);
                webView.setVisibility(View.GONE);
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
            }
        });
    }

    private void hideCustomView() {
        if (customView == null) return;
        fullscreenContainer.removeView(customView);
        fullscreenContainer.setVisibility(View.GONE);
        webView.setVisibility(View.VISIBLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
        customView = null;
    }

    public class AndroidMediaBridge {
        @JavascriptInterface
        public void startBackgroundPlayback(String title, String artist) {
            MediaNotificationService.startService(MainActivity.this, title, artist);
        }

        @JavascriptInterface
        public void pauseBackgroundPlayback(String title, String artist) {
            MediaNotificationService.pauseService(MainActivity.this, title, artist);
        }

        @JavascriptInterface
        public void stopBackgroundPlayback() {
            MediaNotificationService.stopService(MainActivity.this);
        }

        @JavascriptInterface
        public void setPortraitFullscreen(boolean enable) {
            runOnUiThread(() -> {
                if (enable) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                    getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_FULLSCREEN
                                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Do not call webView.onResume() here since onPause() keeps WebView active;
        // calling it unnecessarily resets WebView audio buffers and causes glitches.
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Keep WebView active so background music & autoplay radio continue non-stop
    }

    @Override
    protected void onDestroy() {
        MediaNotificationService.stopService(this);
        if (activeInstance != null && activeInstance.get() == this) {
            activeInstance.clear();
        }
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.destroy();
        }
        super.onDestroy();
    }
}
