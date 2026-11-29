package app.vercel.cinesync;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class AppUpdateChecker {

    private static final String GITHUB_API_LATEST = "https://api.github.com/repos/yashcodex121/cinesync-android/releases/latest";
    private static final String UPDATE_CHANNEL_ID = "cinesync_updates";
    private static final int UPDATE_NOTIFICATION_ID = 2002;

    public static void checkForUpdates(Activity activity) {
        new Thread(() -> {
            try {
                URL url = new URL(GITHUB_API_LATEST);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
                conn.setRequestProperty("User-Agent", "CineSync-Android");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                if (conn.getResponseCode() != 200) return;

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                reader.close();

                JSONObject json = new JSONObject(sb.toString());
                String tagName = json.optString("tag_name", "").replace("v", "").trim();
                String currentVersion = BuildConfig.VERSION_NAME.replace("v", "").trim();

                if (tagName.isEmpty() || !isNewerVersion(tagName, currentVersion)) {
                    return;
                }

                String downloadUrl = json.optString("html_url", "https://github.com/yashcodex121/cinesync-android/releases/latest");
                JSONArray assets = json.optJSONArray("assets");
                if (assets != null && assets.length() > 0) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.getJSONObject(i);
                        String assetUrl = asset.optString("browser_download_url", "");
                        if (assetUrl.endsWith(".apk")) {
                            downloadUrl = assetUrl;
                            break;
                        }
                    }
                }

                final String finalDownloadUrl = downloadUrl;
                final String finalVersion = "v" + tagName;

                new Handler(Looper.getMainLooper()).post(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        sendUpdateNotification(activity, finalVersion, finalDownloadUrl);
                        showUpdateDialog(activity, finalVersion, finalDownloadUrl);
                    }
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private static boolean isNewerVersion(String latest, String current) {
        try {
            String[] lParts = latest.split("\\.");
            String[] cParts = current.split("\\.");
            int len = Math.max(lParts.length, cParts.length);
            for (int i = 0; i < len; i++) {
                int lVal = i < lParts.length ? Integer.parseInt(lParts[i].replaceAll("[^0-9]", "")) : 0;
                int cVal = i < cParts.length ? Integer.parseInt(cParts[i].replaceAll("[^0-9]", "")) : 0;
                if (lVal > cVal) return true;
                if (lVal < cVal) return false;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static void sendUpdateNotification(Context context, String version, String downloadUrl) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    UPDATE_CHANNEL_ID,
                    "App Updates",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Notifications when a new CineSync APK update is available");
            manager.createNotificationChannel(channel);
        }

        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl));
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("🚀 Update Your App (" + version + ")")
                .setContentText("New CineSync APK update is available! Tap to download.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        manager.notify(UPDATE_NOTIFICATION_ID, builder.build());
    }

    private static void showUpdateDialog(Activity activity, String version, String downloadUrl) {
        new AlertDialog.Builder(activity)
                .setTitle("🚀 Update Your App (" + version + ")")
                .setMessage("CineSync ka naya update (" + version + ") aa gaya hai! Naye features aur smooth performance ke liye abhi update karein.")
                .setPositiveButton("Update Now", (dialog, which) -> {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl));
                    activity.startActivity(intent);
                })
                .setNegativeButton("Later", null)
                .show();
    }
}
