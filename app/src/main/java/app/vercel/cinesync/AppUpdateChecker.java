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
import android.provider.Settings;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class AppUpdateChecker {

    private static final String GITHUB_LATEST_REDIRECT = "https://github.com/yashcodex121/cinesync-android/releases/latest";
    private static final String GITHUB_API_LATEST = "https://api.github.com/repos/yashcodex121/cinesync-android/releases/latest";
    private static final String UPDATE_CHANNEL_ID = "cinesync_updates";
    private static final int UPDATE_NOTIFICATION_ID = 2002;
    private static volatile boolean isDownloading = false;
    private static long lastCheckTimeMs = 0L;
    private static String lastNotifiedVersion = "";

    public static void checkForUpdates(Activity activity) {
        long now = System.currentTimeMillis();
        if (now - lastCheckTimeMs < 60_000L) {
            return;
        }
        lastCheckTimeMs = now;

        new Thread(() -> {
            try {
                String tagName = "";
                String downloadUrl = "";

                // 1. Primary: GitHub releases/latest redirect (no API rate limit on mobile CGNAT IPs)
                try {
                    HttpURLConnection redirConn = (HttpURLConnection) new URL(GITHUB_LATEST_REDIRECT).openConnection();
                    redirConn.setInstanceFollowRedirects(false);
                    redirConn.setConnectTimeout(10000);
                    redirConn.setReadTimeout(10000);
                    redirConn.setRequestProperty("User-Agent", "CineSync-Android");
                    int code = redirConn.getResponseCode();
                    String location = redirConn.getHeaderField("Location");
                    redirConn.disconnect();
                    if ((code == 301 || code == 302 || code == 307 || code == 308)
                            && location != null && location.contains("/releases/tag/")) {
                        String rawTag = location.substring(location.lastIndexOf("/releases/tag/") + "/releases/tag/".length()).trim();
                        if (!rawTag.isEmpty()) {
                            String vTag = rawTag.startsWith("v") ? rawTag : ("v" + rawTag);
                            tagName = rawTag.replace("v", "").trim();
                            downloadUrl = "https://github.com/yashcodex121/cinesync-android/releases/download/"
                                    + vTag + "/CineSync-" + vTag + ".apk";
                        }
                    }
                } catch (Exception ignored) {}

                // 2. Fallback: GitHub JSON API
                if (tagName.isEmpty() || downloadUrl.isEmpty()) {
                    URL url = new URL(GITHUB_API_LATEST);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
                    conn.setRequestProperty("User-Agent", "CineSync-Android");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(10000);

                    if (conn.getResponseCode() == 200) {
                        BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line);
                        }
                        reader.close();

                        JSONObject json = new JSONObject(sb.toString());
                        tagName = json.optString("tag_name", "").replace("v", "").trim();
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
                    }
                }

                String currentVersion = BuildConfig.VERSION_NAME.replace("v", "").trim();
                if (tagName.isEmpty() || downloadUrl.isEmpty() || !isNewerVersion(tagName, currentVersion)) {
                    return;
                }

                final String finalDownloadUrl = downloadUrl;
                final String finalVersion = "v" + tagName;
                if (finalVersion.equals(lastNotifiedVersion)) {
                    return;
                }
                lastNotifiedVersion = finalVersion;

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

    private static void ensureNotificationChannel(NotificationManager manager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    UPDATE_CHANNEL_ID,
                    "App Updates",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("In-app APK update download & install notifications");
            manager.createNotificationChannel(channel);
        }
    }

    private static void sendUpdateNotification(Context context, String version, String downloadUrl) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        ensureNotificationChannel(manager);

        Intent updateIntent = new Intent(context, UpdateActionReceiver.class);
        updateIntent.setAction(UpdateActionReceiver.ACTION_START_UPDATE);
        updateIntent.putExtra("version", version);
        updateIntent.putExtra("url", downloadUrl);

        PendingIntent updatePendingIntent = PendingIntent.getBroadcast(
                context, 101, updateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("CineSync Update Available (" + version + ")")
                .setContentText("Tap Update Now to download & install directly.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(updatePendingIntent)
                .addAction(android.R.drawable.stat_sys_download, "Update Now", updatePendingIntent);

        manager.notify(UPDATE_NOTIFICATION_ID, builder.build());
    }

    private static void showUpdateDialog(Activity activity, String version, String downloadUrl) {
        new AlertDialog.Builder(activity)
                .setTitle("Update Available (" + version + ")")
                .setMessage("CineSync ka naya version (" + version + ") ready hai. Directly app ke andar se update karein?")
                .setPositiveButton("Update Now", (dialog, which) ->
                        startDirectUpdate(activity.getApplicationContext(), version, downloadUrl))
                .setNegativeButton("Later", null)
                .show();
    }

    public static void startDirectUpdate(Context context, String version, String downloadUrl) {
        if (isDownloading) {
            new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(context, "Update already downloading...", Toast.LENGTH_SHORT).show());
            return;
        }
        isDownloading = true;

        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context, "Downloading CineSync " + version + "...", Toast.LENGTH_SHORT).show());

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) ensureNotificationChannel(manager);

        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                String currentUrl = downloadUrl;
                for (int redirects = 0; redirects < 6; redirects++) {
                    URL url = new URL(currentUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "CineSync-Android");
                    int code = conn.getResponseCode();
                    if (code == HttpURLConnection.HTTP_MOVED_TEMP
                            || code == HttpURLConnection.HTTP_MOVED_PERM
                            || code == HttpURLConnection.HTTP_SEE_OTHER
                            || code == 307 || code == 308) {
                        String next = conn.getHeaderField("Location");
                        conn.disconnect();
                        if (next == null || next.isEmpty()) break;
                        currentUrl = next;
                    } else {
                        break;
                    }
                }

                if (conn == null || conn.getResponseCode() != 200) {
                    throw new RuntimeException("Download failed");
                }

                File updateDir = new File(context.getCacheDir(), "updates");
                if (!updateDir.exists()) updateDir.mkdirs();
                File apkFile = new File(updateDir, "CineSync-update.apk");

                int totalBytes = conn.getContentLength();
                InputStream in = conn.getInputStream();
                FileOutputStream out = new FileOutputStream(apkFile);

                byte[] buffer = new byte[8192];
                int bytesRead;
                long downloaded = 0;
                int lastPercent = -1;

                while ((bytesRead = in.read(buffer)) != -1) {
                    out.write(buffer, 0, bytesRead);
                    downloaded += bytesRead;
                    if (totalBytes > 0 && manager != null) {
                        int percent = (int) ((downloaded * 100L) / totalBytes);
                        if (percent != lastPercent && (percent % 5 == 0 || percent == 100)) {
                            lastPercent = percent;
                            NotificationCompat.Builder progressBuilder = new NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                                    .setSmallIcon(R.mipmap.ic_launcher)
                                    .setContentTitle("Downloading CineSync " + version)
                                    .setContentText(percent + "% completed")
                                    .setProgress(100, percent, false)
                                    .setOngoing(true)
                                    .setOnlyAlertOnce(true);
                            manager.notify(UPDATE_NOTIFICATION_ID, progressBuilder.build());
                        }
                    }
                }

                out.flush();
                out.close();
                in.close();
                conn.disconnect();

                if (manager != null) {
                    Intent installReceiverIntent = new Intent(context, UpdateActionReceiver.class);
                    installReceiverIntent.setAction(UpdateActionReceiver.ACTION_INSTALL_APK);
                    installReceiverIntent.putExtra("filePath", apkFile.getAbsolutePath());
                    PendingIntent installPending = PendingIntent.getBroadcast(
                            context, 102, installReceiverIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                    );

                    NotificationCompat.Builder readyBuilder = new NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                            .setSmallIcon(R.mipmap.ic_launcher)
                            .setContentTitle("Update Ready (" + version + ")")
                            .setContentText("Tap to install CineSync " + version)
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setAutoCancel(true)
                            .setContentIntent(installPending)
                            .addAction(android.R.drawable.stat_sys_download_done, "Install", installPending);
                    manager.notify(UPDATE_NOTIFICATION_ID, readyBuilder.build());
                }

                installApk(context, apkFile);
            } catch (Exception e) {
                if (manager != null) {
                    NotificationCompat.Builder errBuilder = new NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                            .setSmallIcon(R.mipmap.ic_launcher)
                            .setContentTitle("Update Failed")
                            .setContentText("Could not download CineSync " + version + ". Please retry.")
                            .setAutoCancel(true);
                    manager.notify(UPDATE_NOTIFICATION_ID, errBuilder.build());
                }
            } finally {
                if (conn != null) conn.disconnect();
                isDownloading = false;
            }
        }).start();
    }

    public static void installApk(Context context, File apkFile) {
        if (!apkFile.exists()) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !context.getPackageManager().canRequestPackageInstalls()) {
            new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(context,
                            "Allow 'Install unknown apps' for CineSync, then tap the Update Ready notification.",
                            Toast.LENGTH_LONG).show());
            Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName()));
            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(permIntent);
            return;
        }

        Uri apkUri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                apkFile
        );

        Intent installIntent = new Intent(Intent.ACTION_VIEW);
        installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(installIntent);
    }
}
