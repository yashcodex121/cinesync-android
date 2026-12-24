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
        // Keep Blink visibility ACTIVE when minimized or screen-off so YouTube & audio play in background
        if (visibility != View.GONE) {
            super.onWindowVisibilityChanged(visibility);
        } else {
            super.onWindowVisibilityChanged(View.VISIBLE);
        }
    }
}
