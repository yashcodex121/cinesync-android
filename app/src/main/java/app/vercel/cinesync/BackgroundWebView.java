package app.vercel.cinesync;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.webkit.WebView;

public class BackgroundWebView extends WebView {

    public BackgroundWebView(Context context) {
        super(context);
    }

    public BackgroundWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public BackgroundWebView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        // Always keep Blink visibility ACTIVE even when INVISIBLE/GONE (another app opened or screen off)
        // so audio decoding & playback never throttle or glitch in background.
        super.onWindowVisibilityChanged(View.VISIBLE);
    }
}
