package app.vercel.cinesync;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.webkit.WebViewAssetLoader;

import java.lang.ref.WeakReference;

public class MainActivity extends AppCompatActivity {

    private static final String APP_URL = "https://appassets.androidplatform.net/assets/index.html";
    private static WeakReference<MainActivity> activeInstance;
    private WebViewAssetLoader assetLoader;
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }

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

        String startUrl = resolveStartUrl(getIntent());
        webView.loadUrl(startUrl);
        AppUpdateChecker.checkForUpdates(this);
    }

    private String resolveStartUrl(Intent intent) {
        if (intent != null) {
            if (Intent.ACTION_SEND.equals(intent.getAction())) {
                String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
                if (shared != null && !shared.trim().isEmpty()) {
                    return APP_URL + "?yt=" + Uri.encode(shared.trim());
                }
            }
            if (intent.getData() != null) {
                Uri data = intent.getData();
                String room = data.getQueryParameter("room");
                if (room != null && !room.trim().isEmpty()) {
                    return APP_URL + "?room=" + Uri.encode(room.trim());
                }
            }
        }
        return APP_URL;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (webView != null && intent != null) {
            if (Intent.ACTION_SEND.equals(intent.getAction())) {
                String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
                if (shared != null && !shared.trim().isEmpty()) {
                    String escaped = org.json.JSONObject.quote(shared.trim());
                    webView.evaluateJavascript("if(window.handleSharedYouTubeUrl) window.handleSharedYouTubeUrl(" + escaped + ");", null);
                    return;
                }
            }
            if (intent.getData() != null) {
                String target = resolveStartUrl(intent);
                if (!target.equals(APP_URL)) {
                    webView.loadUrl(target);
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        // Hardware rendering & smooth scrolling
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Keep WebView renderer at IMPORTANT priority even when another app is in front
            // so background audio never starves, lags, or crackles.
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }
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
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        // Desktop Chrome UA unlocks 1080p / 2K (1440p) / 4K streams in YouTube embed instead of mobile WebView 360p/480p cap
        settings.setUserAgentString("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);

        webView.addJavascriptInterface(new AndroidMediaBridge(), "AndroidMediaBridge");

        assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (assetLoader != null && request != null && request.getUrl() != null) {
                    WebResourceResponse res = assetLoader.shouldInterceptRequest(request.getUrl());
                    if (res != null) return res;
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri != null && uri.getHost() != null ? uri.getHost().toLowerCase() : "";
                if (host.equals("vercel.com") || host.endsWith(".vercel.com")) {
                    view.loadUrl(APP_URL);
                    return true;
                }
                if (host.equals("appassets.androidplatform.net")
                        || host.contains("youtube.com")
                        || host.contains("youtu.be")
                        || host.contains("googlevideo.com")
                        || host.contains("saavncdn.com")
                        || host.contains("onrender.com")) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    return true;
                } catch (Exception ignored) {}
                return false;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    String offlineHtml = "<!DOCTYPE html><html><body style='margin:0;background:#070912;color:#fff;font-family:sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;height:100vh;text-align:center;padding:24px;'>"
                            + "<div style='font-size:44px;margin-bottom:12px;'>🎬</div>"
                            + "<h2 style='margin:0 0 8px;'>Connection Issue</h2>"
                            + "<p style='color:#94a3b8;font-size:14px;margin:0 0 22px;'>Internet check karein aur dubara try karein.</p>"
                            + "<button onclick=\"location.replace('" + APP_URL + "')\" style='background:#6366f1;color:#fff;border:none;border-radius:12px;padding:12px 26px;font-size:15px;font-weight:700;'>Retry CineSync</button>"
                            + "</body></html>";
                    view.loadDataWithBaseURL(APP_URL, offlineHtml, "text/html", "UTF-8", null);
                }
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
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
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
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
        customView = null;
    }

    public class AndroidMediaBridge {
        @JavascriptInterface
        public void startBackgroundPlayback(String title, String artist) {
            MediaNotificationService.startService(MainActivity.this, title, artist, "");
        }

        @JavascriptInterface
        public void startBackgroundPlayback(String title, String artist, String thumbUrl) {
            MediaNotificationService.startService(MainActivity.this, title, artist, thumbUrl);
        }

        @JavascriptInterface
        public void pauseBackgroundPlayback(String title, String artist) {
            MediaNotificationService.pauseService(MainActivity.this, title, artist, "");
        }

        @JavascriptInterface
        public void pauseBackgroundPlayback(String title, String artist, String thumbUrl) {
            MediaNotificationService.pauseService(MainActivity.this, title, artist, thumbUrl);
        }

        @JavascriptInterface
        public void stopBackgroundPlayback() {
            MediaNotificationService.stopService(MainActivity.this);
        }

        @JavascriptInterface
        public void setPortraitFullscreen(boolean enable) {
            runOnUiThread(() -> {
                if (enable) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
                    getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_FULLSCREEN
                                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
                    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                }
            });
        }

        @JavascriptInterface
        public void openYouTubeApp() {
            runOnUiThread(() -> {
                try {
                    Intent ytIntent = getPackageManager().getLaunchIntentForPackage("com.google.android.youtube");
                    if (ytIntent != null) {
                        ytIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(ytIntent);
                        return;
                    }
                } catch (Exception ignored) {}
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com")));
                } catch (Exception ignored) {}
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Do not call webView.onResume() here since onPause() keeps WebView active;
        // calling it unnecessarily resets WebView audio buffers and causes glitches.
        AppUpdateChecker.checkForUpdates(this);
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
