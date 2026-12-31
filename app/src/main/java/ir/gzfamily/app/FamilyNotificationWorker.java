package ir.gzfamily.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.KeyStore;
import java.util.ArrayList;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;

public final class FamilyNotificationWorker extends Worker {
    private static final String PREFS = "gz_family_native";
    private static final String CHANNEL = "gz_family_updates";
    private static final String KEY_ALIAS = "gz_family_session_key";

    public FamilyNotificationWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull @Override public Result doWork() {
        synchronized (FamilyNotificationWorker.class) {
            try {
                SharedPreferences prefs = getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String token = decrypt(prefs.getString("access_token", ""));
                String userId = prefs.getString("user_id", "");
                if (token.isEmpty() || userId.isEmpty()) return Result.success();

                String refreshToken = decrypt(prefs.getString("refresh_token", ""));
                String cursor = prefs.getString("last_notice_id", "");
                String raw;
                try {
                    raw = fetchNotifications(userId, token);
                } catch (Exception authError) {
                    if (authError.getMessage() == null
                            || !authError.getMessage().contains("HTTP 401")
                            || refreshToken.isEmpty()) throw authError;
                    JSONObject refreshBody = new JSONObject().put("refresh_token", refreshToken);
                    JSONObject session = new JSONObject(SupabaseApi.call(
                        "POST", "/auth/v1/token?grant_type=refresh_token",
                        refreshBody, null, null));
                    token = session.optString("access_token", "");
                    refreshToken = session.optString("refresh_token", refreshToken);
                    if (token.isEmpty()) throw authError;
                    prefs.edit()
                        .putString("access_token", encrypt(token))
                        .putString("refresh_token", encrypt(refreshToken)).apply();
                    raw = fetchNotifications(userId, token);
                }
                JSONArray rows = new JSONArray(raw);
                boolean baselineDone = prefs.getBoolean("notice_baseline_done", !cursor.isEmpty());
                if (rows.length() == 0) {
                    if (!baselineDone) prefs.edit().putBoolean("notice_baseline_done", true).apply();
                    return Result.success();
                }

                String newest = rows.getJSONObject(0).optString("id", "");
                if (!baselineDone) {
                    prefs.edit().putString("last_notice_id", newest)
                        .putBoolean("notice_baseline_done", true).apply();
                    return Result.success();
                }

                ArrayList<JSONObject> fresh = new ArrayList<>();
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject item = rows.getJSONObject(i);
                    if (cursor.equals(item.optString("id", ""))) break;
                    fresh.add(item);
                }
                for (int i = fresh.size() - 1; i >= 0; i--) {
                    JSONObject item = fresh.get(i);
                    postNotification(item.optString("id"),
                        item.optString("title", "GZ Family"),
                        item.optString("message", "اعلان جدید"));
                }
                prefs.edit().putString("last_notice_id", newest).apply();
                return Result.success();
            } catch (Exception e) {
                return Result.retry();
            }
        }
    }

    private String fetchNotifications(String userId, String token) throws Exception {
        return SupabaseApi.call("GET",
            "/rest/v1/family_notifications?select=id,title,message&user_id=eq."
                + userId + "&order=created_at.desc&limit=50",
            null, token, null);
    }

    private String encrypt(String value) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(KEY_ALIAS, null);
        if (key == null) throw new IllegalStateException("Session key unavailable");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] encrypted = cipher.doFinal(value.getBytes("UTF-8"));
        byte[] iv = cipher.getIV();
        byte[] packed = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
        return "enc:" + Base64.encodeToString(packed, Base64.NO_WRAP);
    }

    private String decrypt(String value) {
        if (value == null || !value.startsWith("enc:")) return "";
        try {
            byte[] packed = Base64.decode(value.substring(4), Base64.NO_WRAP);
            if (packed.length <= 12) return "";
            byte[] iv = new byte[12];
            byte[] encrypted = new byte[packed.length - 12];
            System.arraycopy(packed, 0, iv, 0, 12);
            System.arraycopy(packed, 12, encrypted, 0, encrypted.length);
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            SecretKey key = (SecretKey) store.getKey(KEY_ALIAS, null);
            if (key == null) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new javax.crypto.spec.GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private void postNotification(String id, String title, String message) {
        Context context = getApplicationContext();
        NotificationManager manager = (NotificationManager)
            context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL, "اعلان‌های GZ Family", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("اطلاعیه‌ها، عضویت و فایل‌های جدید خانواده");
            manager.createNotificationChannel(channel);
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(context, CHANNEL)
            : new Notification.Builder(context);
        Intent openApp = new Intent(context, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, id.hashCode(), openApp,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        builder.setContentIntent(pending)
            .setSmallIcon(ir.gzfamily.app.R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(new Notification.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis());
        manager.notify(id.hashCode(), builder.build());
    }
}
