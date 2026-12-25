package app.vercel.cinesync;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.io.File;

public class UpdateActionReceiver extends BroadcastReceiver {

    public static final String ACTION_START_UPDATE = "app.vercel.cinesync.ACTION_START_UPDATE";
    public static final String ACTION_INSTALL_APK = "app.vercel.cinesync.ACTION_INSTALL_APK";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (ACTION_START_UPDATE.equals(action)) {
            String version = intent.getStringExtra("version");
            String url = intent.getStringExtra("url");
            if (url != null && !url.isEmpty()) {
                AppUpdateChecker.startDirectUpdate(context.getApplicationContext(),
                        version != null ? version : "", url);
            }
        } else if (ACTION_INSTALL_APK.equals(action)) {
            String filePath = intent.getStringExtra("filePath");
            if (filePath != null && !filePath.isEmpty()) {
                AppUpdateChecker.installApk(context.getApplicationContext(), new File(filePath));
            }
        }
    }
}
