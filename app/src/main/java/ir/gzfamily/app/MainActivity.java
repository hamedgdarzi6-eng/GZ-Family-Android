package ir.gzfamily.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.widget.ProgressBar;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import androidx.core.content.FileProvider;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Environment;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.animation.ObjectAnimator;
import android.view.animation.LinearInterpolator;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.util.UUID;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService uploadWorker = Executors.newSingleThreadExecutor();
    private final int GOLD = Color.rgb(220, 184, 96);
    private final int RUBY = Color.rgb(171, 33, 54);
    private final int MUTED_DARK = Color.rgb(166, 169, 178);
    private int bg, panel, fg, muted, accent;
    private LinearLayout root, content, uploadPanel;
    private TextView uploadProgressText;
    private ProgressBar uploadProgressBar;
    private boolean uploadInProgress=false;
    private String uploadFileName="";
    private String uploadDetail="آماده‌سازی ارسال…";
    private int uploadPercent=0;
    private boolean uploadIndeterminate=false;
    private ScrollView scroll;
    private boolean light;
    private float textScale = 1.0f;
    private boolean registerMode;
    private boolean musicEnabled;
    private boolean musicStarting;
    private float musicVolume = 0.55f;
    private MediaPlayer mediaPlayer;
    private ObjectAnimator recordAnimator;
    private String activeMusicPath = "", activeTrackTitle = "", activeTrackId = "", activeTrackMime = "audio/mpeg";
    private JSONArray musicTracks = new JSONArray();
    private android.content.SharedPreferences prefs;

    private String accessToken = "";
    private String refreshToken = "";
    private String userId = "";
    private String userEmail = "";
    private String displayName = "";
    private String familyId = "";
    private String familyName = "";
    private String role = "";
    private String memberStatus = "";
    private String inviteCode = "";
    private String musicPath = "";
    private String familyLogoPath = "";
    private String welcomeImagePath = "";
    private String welcomeMessage = "به خانواده خوش آمدید";
    private String announcement = "";
    private String currentPage = "home";
    private String pendingInviteCode = "";
    private String pickPurpose = "file";
    private String archiveFilter = "all";
    private JSONArray cachedFiles = new JSONArray();
    private JSONArray cachedMembers = new JSONArray();
    private JSONArray cachedRequests = new JSONArray();

    private static final int PICK_FILE = 401;
    private static final String NOTICE_CHANNEL = "gz_family_updates";
    private final Handler noticeHandler = new Handler(Looper.getMainLooper());
    private boolean noticeBaselineReady = false;
    private String lastNoticeId = "";
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback connectivityCallback;
    private boolean lastOnlineState = true;

    private interface Job { void run() throws Exception; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("gz_family_native", MODE_PRIVATE);
        lastNoticeId = prefs.getString("last_notice_id", "");
        noticeBaselineReady = prefs.getBoolean("notice_baseline_done", !lastNoticeId.isEmpty());
        light = prefs.getBoolean("light_theme", false);
        textScale = prefs.getInt("text_scale_percent", 100) / 100f;
        musicEnabled = prefs.getBoolean("music_enabled", false);
        activeMusicPath=prefs.getString("active_music_path","");
        activeTrackTitle=prefs.getString("active_track_title","");
        activeTrackId=prefs.getString("active_track_id","");
        musicVolume = prefs.getInt("music_volume", 55) / 100f;
        accessToken = readSecurePref("access_token");
        refreshToken = readSecurePref("refresh_token");
        userId = prefs.getString("user_id", "");
        userEmail = prefs.getString("email", "");
        displayName = prefs.getString("display_name", "");
        registerMode = prefs.getString("saved_username", "").isEmpty();
        applyPalette();
        registerConnectivityMonitor();
        createNoticeChannel();
        Constraints notificationConstraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED).build();
        PeriodicWorkRequest notificationWork = new PeriodicWorkRequest.Builder(
                FamilyNotificationWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(notificationConstraints).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "gz_family_notification_sync", ExistingPeriodicWorkPolicy.KEEP, notificationWork);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 733);
        }
        readInviteIntent(getIntent());
        if (!accessToken.isEmpty() && !userId.isEmpty()) {
            if (!isOnline() && restoreCachedContext()) showPage("home");
            else loadContext();
        } else {
            showAuth();
        }
    }

    private void readInviteIntent(Intent intent) {
        if (intent != null && intent.getData() != null) {
            String code = intent.getData().getQueryParameter("code");
            if (code != null && !code.trim().isEmpty()) pendingInviteCode = code.trim();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readInviteIntent(intent);
        if (!pendingInviteCode.isEmpty() && familyId.isEmpty() && !accessToken.isEmpty()) showSetup();
    }

    private void applyPalette() {
        if (light) {
            bg = Color.rgb(247,247,249);
            panel = Color.WHITE;
            fg = Color.rgb(30,31,36);
            muted = Color.rgb(112,114,124);
            accent = RUBY;
        } else {
            bg = Color.rgb(9,10,13);
            panel = Color.rgb(23,24,29);
            fg = Color.rgb(247,247,249);
            muted = MUTED_DARK;
            accent = GOLD;
        }
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(light ? Color.WHITE : Color.rgb(15,16,19));
        getWindow().getDecorView().setSystemUiVisibility(light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
    }

    private void async(Job job) {
        worker.execute(() -> {
            try { job.run(); }
            catch (Exception e) {
                String message = niceError(e);
                runOnUiThread(() -> toast(message));
            }
        });
    }

    private String niceError(Exception e) {
        String s = e.getMessage() == null ? "خطای نامشخص" : e.getMessage();
        if (s.contains("Invalid login credentials")) return "نام کاربری یا کد شخصی درست نیست.";
        if (s.contains("Email not confirmed")) return "حساب هنوز تأیید نشده است.";
        if (s.contains("already registered")) return "این نام کاربری قبلاً ثبت شده است.";
        if (s.contains("Invitation code was not found")) return "کد دعوت پیدا نشد.";
        if (s.contains("already a family member")) return "این حساب از قبل عضو خانواده است.";
        if (s.contains("Family approval is required")) return "عضویت باید توسط مدیر تأیید شود.";
        if (s.contains("Administrator access required")) return "این بخش فقط برای مدیر خانواده است.";
        if (s.contains("Only the family owner")) return "این کار فقط در اختیار مدیر اصلی است.";
        if (s.contains("blocked from this family")) return "این حساب از خانواده مسدود شده است.";
        if (s.contains("Invalid family access code")) return "رمز مشترک خانواده درست نیست.";
        if (s.contains("Family access code must be")) return "رمز خانواده باید حداقل ۱۰ نویسه باشد.";
        if (s.contains("Only the family owner can set")) return "فقط مدیر اصلی می‌تواند رمز خانواده را تغییر دهد.";
        if (s.contains("HTTP 401")) return "نشست ورود منقضی شده است؛ دوباره وارد شو.";
        if (s.contains("HTTP 403")) return "برای این کار دسترسی نداری.";
        if (s.contains("HTTP 404")) return "این بخش هنوز در سرور آماده نیست.";
        if (s.length() > 200) s = s.substring(0,200);
        return s;
    }

    private String api(String method, String path, JSONObject body, String prefer) throws Exception {
        try {
            return SupabaseApi.call(method, path, body, accessToken, prefer);
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("HTTP 401") && !refreshToken.isEmpty()) {
                refreshSession();
                return SupabaseApi.call(method, path, body, accessToken, prefer);
            }
            throw e;
        }
    }

    private void refreshSession() throws Exception {
        JSONObject body = new JSONObject().put("refresh_token", refreshToken);
        String raw = SupabaseApi.call("POST", "/auth/v1/token?grant_type=refresh_token", body, null, null);
        JSONObject session = new JSONObject(raw);
        saveSession(session);
    }

    private void saveSession(JSONObject session) {
        accessToken = session.optString("access_token", accessToken);
        refreshToken = session.optString("refresh_token", refreshToken);
        JSONObject user = session.optJSONObject("user");
        if (user != null) {
            userId = user.optString("id", userId);
            userEmail = user.optString("email", userEmail);
        }
        prefs.edit().putString("access_token",encryptForPrefs(accessToken))
                .putString("refresh_token",encryptForPrefs(refreshToken))
                .putString("user_id",userId)
                .putString("email",userEmail)
                .putString("display_name",displayName).apply();
    }

    private static final String SESSION_KEY_ALIAS = "gz_family_session_key";

    private SecretKey sessionKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(SESSION_KEY_ALIAS)) {
            return (SecretKey) store.getKey(SESSION_KEY_ALIAS, null);
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(SESSION_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    private String encryptForPrefs(String value) {
        if (value == null || value.isEmpty()) return "";
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, sessionKey());
            byte[] encrypted = cipher.doFinal(value.getBytes("UTF-8"));
            byte[] iv = cipher.getIV();
            byte[] packed = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, packed, 0, iv.length);
            System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
            return "enc:" + Base64.encodeToString(packed, Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IllegalStateException("ذخیره امن نشست ورود انجام نشد.", e);
        }
    }

    private String readSecurePref(String key) {
        String stored = prefs.getString(key, "");
        if (stored == null || stored.isEmpty() || !stored.startsWith("enc:")) return stored == null ? "" : stored;
        try {
            byte[] packed = Base64.decode(stored.substring(4), Base64.NO_WRAP);
            byte[] iv = new byte[12];
            byte[] encrypted = new byte[packed.length - 12];
            System.arraycopy(packed, 0, iv, 0, 12);
            System.arraycopy(packed, 12, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, sessionKey(), new javax.crypto.spec.GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), "UTF-8");
        } catch (Exception e) {
            prefs.edit().remove(key).apply();
            return "";
        }
    }

    private JSONObject json(String... pairs) {
        JSONObject out = new JSONObject();
        try { for(int i=0;i+1<pairs.length;i+=2) out.put(pairs[i],pairs[i+1]); }
        catch(Exception ignored) {}
        return out;
    }

    private String enc(String s) {
        try { return URLEncoder.encode(s,"UTF-8").replace("+","%20"); }
        catch(Exception e) { return s; }
    }

    private void signIn(String username, String password) {
        async(() -> {
            JSONObject body = new JSONObject().put("action","login")
                    .put("username",username.trim()).put("password",password);
            String raw = SupabaseApi.call("POST","/functions/v1/gz-family-auth",body,null,null);
            JSONObject session = new JSONObject(raw);
            saveSession(session);
            if(readSecurePref("family_passcode").isEmpty()){
                String encryptedPasscode=encryptForPrefs(password);
                if(encryptedPasscode.isEmpty()) throw new Exception("ذخیره امن رمز خانواده انجام نشد.");
                prefs.edit().putString("family_passcode",encryptedPasscode).apply();
            }
            runOnUiThread(() -> loadContext());
        });
    }

    private void signUp(String name, String username, String password) {
        async(() -> {
            JSONObject body = new JSONObject().put("action","register")
                    .put("username",username.trim()).put("password",password)
                    .put("display_name",name.trim());
            String raw = SupabaseApi.call("POST","/functions/v1/gz-family-auth",body,null,null);
            JSONObject session = new JSONObject(raw);
            displayName = name.trim();
            saveSession(session);
            String encryptedPasscode=encryptForPrefs(password);
            if(encryptedPasscode.isEmpty()) throw new Exception("ذخیره امن رمز خانواده انجام نشد.");
            prefs.edit().putString("saved_username",username.trim().toLowerCase(Locale.US))
                .putString("family_passcode",encryptedPasscode).apply();
            runOnUiThread(() -> loadContext());
        });
    }

    private void logout() {
        async(() -> {
            try { api("POST","/auth/v1/logout",null,null); } catch(Exception ignored) {}
            stopMusic();
            accessToken = ""; refreshToken = ""; userId = ""; userEmail = "";
            familyId = ""; familyName = ""; role = ""; inviteCode = "";
            String savedUsername=prefs.getString("saved_username","");
            String savedDisplayName=prefs.getString("display_name",displayName);
            String savedFamilyPasscode=prefs.getString("family_passcode","");
            boolean savedLight=prefs.getBoolean("light_theme",false);
            int savedTextScale=prefs.getInt("text_scale_percent",100);
            int savedMusicVolume=prefs.getInt("music_volume",55);
            prefs.edit().clear().putString("saved_username",savedUsername)
                .putString("display_name",savedDisplayName)
                .putString("family_passcode",savedFamilyPasscode)
                .putBoolean("light_theme",savedLight)
                .putInt("text_scale_percent",savedTextScale)
                .putInt("music_volume",savedMusicVolume).apply();
            lastNoticeId="";noticeBaselineReady=false;
            registerMode=savedUsername.isEmpty();
            runOnUiThread(() -> showAuth());
        });
    }


    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= 23) {
                Network network = cm.getActiveNetwork();
                if (network == null) return false;
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                return caps != null
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            }
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception ignored) { return false; }
    }

    private String cacheKey(String part) { return "gz_offline_" + familyId + "_" + part; }

    private void saveCachedArray(String name, JSONArray value) {
        if (familyId == null || familyId.isEmpty() || value == null) return;
        prefs.edit().putString(cacheKey(name), value.toString()).apply();
    }

    private JSONArray readCachedArray(String name) {
        try { return new JSONArray(prefs.getString(cacheKey(name), "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private void saveCachedContext() {
        if (familyId == null || familyId.isEmpty()) return;
        try {
            JSONObject saved = new JSONObject()
                .put("family_id", familyId).put("family_name", familyName)
                .put("role", role).put("member_status", memberStatus)
                .put("invite_code", inviteCode).put("music_path", musicPath)
                .put("family_logo_path", familyLogoPath).put("welcome_image_path", welcomeImagePath)
                .put("welcome_message", welcomeMessage).put("announcement", announcement)
                .put("display_name", displayName);
            prefs.edit().putString("gz_offline_last_family_id", familyId)
                .putString(cacheKey("context"), saved.toString()).apply();
        } catch (Exception ignored) {}
    }

    private boolean restoreCachedContext() {
        try {
            if (familyId == null || familyId.isEmpty())
                familyId = prefs.getString("gz_offline_last_family_id", "");
            if (familyId.isEmpty()) return false;
            String savedText = prefs.getString(cacheKey("context"), "");
            if (savedText.isEmpty()) return false;
            JSONObject saved = new JSONObject(savedText);
            String savedFamilyId = saved.optString("family_id", "");
            if (savedFamilyId.isEmpty()) return false;
            familyId = savedFamilyId;
            familyName = saved.optString("family_name", "GZ Family");
            role = saved.optString("role", "member");
            memberStatus = saved.optString("member_status", "approved");
            inviteCode = saved.optString("invite_code", "");
            musicPath = saved.optString("music_path", "");
            familyLogoPath = saved.optString("family_logo_path", "");
            welcomeImagePath = saved.optString("welcome_image_path", "");
            welcomeMessage = saved.optString("welcome_message", "به خانواده خوش آمدید");
            announcement = saved.optString("announcement", "");
            displayName = saved.optString("display_name", displayName);
            cachedFiles = readCachedArray("files");
            cachedMembers = readCachedArray("members");
            cachedRequests = readCachedArray("requests");
            musicTracks = readCachedArray("music_tracks");
            return "approved".equals(memberStatus) || memberStatus.isEmpty();
        } catch (Exception ignored) { return false; }
    }

    private void loadContext() {
        async(() -> {
            try {
                String raw = api("GET","/rest/v1/family_members?select=family_id,role,member_status,display_name&user_id=eq."
                        + enc(userId) + "&limit=1",null,null);
                JSONArray rows = new JSONArray(raw);
                if (rows.length() > 0) {
                    JSONObject m = rows.getJSONObject(0);
                    familyId = m.optString("family_id");
                    role = m.optString("role","member");
                    memberStatus = m.optString("member_status","approved");
                    if (!m.optString("display_name").isEmpty()) displayName = m.optString("display_name");
                    if ("blocked".equals(memberStatus)) {
                        runOnUiThread(() -> showBlocked());
                        return;
                    }
                    if ("approved".equals(memberStatus)) {
                        loadFamilyDetails();
                        saveCachedContext();
                        if (isOnline()) warmOfflineCache();
                        if (isOnline()) recordVisit();
                        if (isOnline()) startNotificationPolling();
                        runOnUiThread(() -> showPage("home"));
                        return;
                    }
                }
                String requests = api("GET","/rest/v1/family_join_requests?select=id,status,family_id&user_id=eq."
                        + enc(userId) + "&order=created_at.desc&limit=1",null,null);
                JSONArray pending = new JSONArray(requests);
                cachedRequests = pending;
                saveCachedArray("requests", pending);
                if (pending.length() > 0 && "pending".equals(pending.getJSONObject(0).optString("status"))) {
                    runOnUiThread(() -> showPending());
                } else {
                    runOnUiThread(() -> showSetup());
                }
            } catch (Exception e) {
                if (restoreCachedContext()) {
                    runOnUiThread(() -> {
                        showPage("home");
                        toast("اینترنت در دسترس نیست؛ اطلاعات ذخیره‌شده نمایش داده می‌شود.");
                    });
                } else {
                    throw e;
                }
            }
        });
    }

    private void loadFamilyDetails() throws Exception {
        String raw = api("GET","/rest/v1/families?select=name,invite_code&id=eq." + enc(familyId) + "&limit=1",null,null);
        JSONArray rows = new JSONArray(raw);
        if (rows.length()>0) {
            JSONObject f=rows.getJSONObject(0);
            familyName=f.optString("name","GZ Family");
            inviteCode=f.optString("invite_code","");
        }
        String s = api("GET","/rest/v1/family_settings?select=welcome_message,announcement_text,background_music_path,family_logo_path,welcome_image_path&family_id=eq."
                + enc(familyId) + "&limit=1",null,null);
        JSONArray settings = new JSONArray(s);
        if (settings.length()>0) {
            JSONObject v=settings.getJSONObject(0);
            welcomeMessage=v.optString("welcome_message","به خانواده خوش آمدید");
            announcement=v.optString("announcement_text","");
            musicPath=v.optString("background_music_path","");
            familyLogoPath=v.optString("family_logo_path","");
            welcomeImagePath=v.optString("welcome_image_path","");
            if ("null".equals(musicPath)) musicPath="";
            if ("null".equals(familyLogoPath)) familyLogoPath="";
            if ("null".equals(welcomeImagePath)) welcomeImagePath="";
        }
        saveCachedContext();
    }


    private void warmOfflineCache() {
        if (!isOnline() || familyId.isEmpty()) return;
        try {
            JSONArray files = new JSONArray(api("GET",
                "/rest/v1/family_files?select=id,storage_path,original_name,mime_type,size_bytes,uploaded_by,created_at&family_id=eq."
                +enc(familyId)+"&order=created_at.desc&limit=200",null,null));
            cachedFiles = files; saveCachedArray("files",files);
        } catch (Exception ignored) {}
        try {
            JSONArray members = new JSONArray(api("GET",
                "/rest/v1/family_members?select=user_id,role,member_status,display_name,joined_at&family_id=eq."
                +enc(familyId)+"&order=joined_at.asc",null,null));
            cachedMembers = members; saveCachedArray("members",members);
        } catch (Exception ignored) {}
        try {
            JSONArray tracks = new JSONArray(api("GET",
                "/rest/v1/family_music_tracks?select=id,storage_path,title,mime_type,size_bytes,uploaded_by,created_at&family_id=eq."
                +enc(familyId)+"&order=created_at.desc&limit=200",null,null));
            musicTracks = tracks; saveCachedArray("music_tracks",tracks);
        } catch (Exception ignored) {}
        if(isAdmin()) {
            try {
                JSONArray requests = new JSONArray(api("GET",
                    "/rest/v1/family_join_requests?select=id,user_id,display_name,invite_method,status,created_at&family_id=eq."
                    +enc(familyId)+"&status=eq.pending&order=created_at.asc",null,null));
                cachedRequests=requests; saveCachedArray("requests",requests);
            } catch(Exception ignored) {}
        }
        try {
            JSONArray notifications = new JSONArray(api("GET",
                "/rest/v1/family_notifications?select=id,title,message,created_at,read_at&user_id=eq."
                +enc(userId)+"&order=created_at.desc&limit=50",null,null));
            saveCachedArray("notifications",notifications);
        } catch(Exception ignored) {}
    }

    private void recordVisit() {
        if (!isOnline()) return;
        async(() -> {
            String visit = UUID.randomUUID().toString();
            JSONObject event = new JSONObject().put("family_id",familyId).put("user_id",userId)
                    .put("visit_id",visit).put("display_name",displayName.isEmpty()?"عضو خانواده":displayName);
            api("POST","/rest/v1/family_login_events",event,"return=minimal");
            JSONObject activity = new JSONObject().put("family_id",familyId).put("user_id",userId)
                    .put("event_type","login").put("details",new JSONObject().put("source","android_app"));
            api("POST","/rest/v1/family_activity_logs",activity,"return=minimal");
        });
    }

    private void createFamily(String name) {
        async(() -> {
            String code = makeInviteCode();
            JSONObject family = new JSONObject().put("name",name.trim()).put("created_by",userId).put("invite_code",code);
            JSONArray result = new JSONArray(api("POST","/rest/v1/families",family,"return=representation"));
            if (result.length()==0) throw new Exception("ساخت خانواده انجام نشد.");
            String id = result.getJSONObject(0).getString("id");
            JSONObject membership = new JSONObject().put("family_id",id).put("user_id",userId)
                    .put("role","owner").put("member_status","approved")
                    .put("display_name",displayName.isEmpty()?userEmail:displayName)
                    .put("invite_validated",false);
            api("POST","/rest/v1/family_members",membership,"return=minimal");
            JSONObject setting = new JSONObject().put("family_id",id).put("updated_by",userId)
                    .put("welcome_message","به خانواده خوش آمدید");
            api("POST","/rest/v1/family_settings",setting,"return=minimal");
            String familyPasscode=readSecurePref("family_passcode");
            if(familyPasscode.isEmpty()) throw new Exception("رمز ورود خانواده پیدا نشد؛ دوباره وارد حساب شو.");
            JSONObject passcodeBody=new JSONObject().put("p_family_id",id).put("p_passcode",familyPasscode);
            api("POST","/rest/v1/rpc/set_family_join_passcode",passcodeBody,null);
            familyId=id; role="owner"; memberStatus="approved"; familyName=name.trim(); inviteCode=code;
            welcomeMessage="به خانواده خوش آمدید"; announcement=""; musicPath=""; familyLogoPath=""; welcomeImagePath="";
            saveCachedContext();
            recordVisit();
            runOnUiThread(() -> { startNotificationPolling(); showPage("home"); });
        });
    }

    private String makeInviteCode() {
        final String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for(int i=0;i<24;i++) b.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return b.toString();
    }

    private void requestJoin(String code, String name, String method) {
        async(() -> {
            String accessCode=readSecurePref("family_passcode");
            if(accessCode.isEmpty()) throw new Exception("رمز ورود خانواده پیدا نشد؛ دوباره وارد حساب شو.");
            JSONObject body = new JSONObject().put("p_invite_code",code.trim())
                    .put("p_display_name",name.trim()).put("p_invite_method",method)
                    .put("p_access_code",accessCode);
            api("POST","/rest/v1/rpc/request_family_join",body,null);
            displayName=name.trim();
            prefs.edit().putString("display_name",displayName).apply();
            runOnUiThread(() -> showPending());
        });
    }

    private void showAuth() {
        applyPalette();
        root = column(); root.setBackgroundColor(bg); setContentView(root);
        LinearLayout top=column(); top.setPadding(dp(24),dp(34),dp(24),dp(18));
        TextView logo=text("GZ",40,accent,true); logo.setGravity(Gravity.CENTER);
        logo.setBackground(shape(panel,24,accent));
        top.addView(logo,new LinearLayout.LayoutParams(dp(82),dp(82)));
        top.addView(text("GZ FAMILY",22,fg,true)); gap(top,4);
        top.addView(text("فضای امن و خصوصی خاطرات خانواده",13,muted,false)); root.addView(top);
        LinearLayout form=column(); form.setPadding(dp(22),dp(20),dp(22),dp(22));
        form.setBackground(shape(panel,22,light?Color.rgb(224,224,230):Color.rgb(54,48,37)));
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2); fp.setMargins(dp(18),dp(10),dp(18),dp(12));root.addView(form,fp);
        form.addView(text(registerMode?"ساخت حساب خانوادگی":"ورود به GZ Family",19,fg,true));gap(form,14);
        EditText name = null;
        if(registerMode){
            name=field("اسم شما",InputType.TYPE_CLASS_TEXT);
            form.addView(name);gap(form,10);
        } else {
            form.addView(text(displayName.isEmpty()?"حساب خانوادگی":displayName,15,fg,true));gap(form,10);
        }
        EditText pass=field(registerMode?"رمز مشترک خانواده (حداقل ۱۰ نویسه)":"رمز حساب شما",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(pass);gap(form,14);
        final EditText finalName=name;
        form.addView(button(registerMode?"ساخت حساب":"ورود",true,()->{
            String p=pass.getText().toString();
            if(p.length()<10){toast("رمز ورود باید حداقل ۱۰ نویسه باشد.");return;}
            if(registerMode){
                String n=finalName.getText().toString().trim();
                if(n.length()<2){toast("اسم شما را وارد کن.");return;}
                String generatedUsername="u"+UUID.randomUUID().toString().replace("-","").substring(0,20);
                signUp(n,generatedUsername,p);
            } else {
                String savedUsername=prefs.getString("saved_username","");
                if(savedUsername.isEmpty()){registerMode=true;showAuth();return;}
                signIn(savedUsername,p);
            }
        }));
        gap(form,12);
        form.addView(button(registerMode?"قبلاً حساب دارم؛ ورود":"حساب ندارم؛ ثبت‌نام",false,()->{registerMode=!registerMode;showAuth();}));
        TextView note=text("مدیر رمز عضویت را تعیین می‌کند؛ اعضا برای اولین عضویت همان رمز و کد دعوت را وارد می‌کنند.",11,muted,false);
        note.setPadding(dp(22),dp(12),dp(22),dp(12)); root.addView(note);
    }

    private void showSetup() {
        applyPalette(); root=column();root.setBackgroundColor(bg);setContentView(root);
        content=column();content.setPadding(dp(22),dp(32),dp(22),dp(24));
        root.addView(content);
        content.addView(text("به GZ Family خوش آمدی",24,fg,true));gap(content,8);
        content.addView(text("یک خانواده جدید بساز یا با کد دعوت به خانواده‌ات درخواست عضویت بده.",13,muted,false));gap(content,20);
        LinearLayout c=card();c.addView(text("ساخت خانواده جدید",18,fg,true));gap(c,10);
        EditText family=field("نام خانواده",InputType.TYPE_CLASS_TEXT);c.addView(family);gap(c,10);
        c.addView(button("ساخت خانواده و مدیر شدن",true,()->{
            String n=family.getText().toString().trim();if(n.length()<2){toast("نام خانواده را وارد کن.");return;}createFamily(n);
        }));
        LinearLayout j=card();j.addView(text("درخواست عضویت",18,fg,true));gap(j,8);
        EditText memberName=field("نام نمایشی",InputType.TYPE_CLASS_TEXT);
        memberName.setText(displayName);j.addView(memberName);gap(j,8);
        EditText code=field("کد دعوت خانواده",InputType.TYPE_CLASS_TEXT);code.setAllCaps(true);code.setText(pendingInviteCode);j.addView(code);gap(j,10);
        j.addView(button("ارسال درخواست عضویت",true,()->{
            String n=memberName.getText().toString().trim(), k=code.getText().toString().trim();
            if(n.isEmpty()||k.isEmpty()){toast("نام و کد دعوت را وارد کن.");return;}requestJoin(k,n,(!pendingInviteCode.isEmpty() && pendingInviteCode.equalsIgnoreCase(k))?"link":"code");
        }));
        gap(content,20);content.addView(button("خروج از حساب",false,()->logout()));
    }

    private void showPending() {
        applyPalette();root=column();root.setBackgroundColor(bg);setContentView(root);
        LinearLayout box=column();box.setGravity(Gravity.CENTER);box.setPadding(dp(28),dp(40),dp(28),dp(30));
        root.addView(box,new LinearLayout.LayoutParams(-1,0,1));
        TextView icon=text("⌛",42,accent,true);icon.setGravity(Gravity.CENTER);box.addView(icon);
        box.addView(text("درخواست عضویت ارسال شد",22,fg,true));
        box.addView(text("پس از تأیید مدیر خانواده، آرشیو و اعضا برایت فعال می‌شوند.",13,muted,false));
        gap(box,22);box.addView(button("بررسی وضعیت درخواست",true,()->loadContext()));gap(box,10);
        box.addView(button("خروج از حساب",false,()->logout()));
    }

    private void showBlocked() {
        applyPalette();root=column();root.setBackgroundColor(bg);setContentView(root);
        LinearLayout box=column();box.setGravity(Gravity.CENTER);box.setPadding(dp(24),dp(40),dp(24),dp(40));
        root.addView(box,new LinearLayout.LayoutParams(-1,0,1));
        box.addView(text("دسترسی این حساب مسدود شده است.",20,fg,true));
        box.addView(text("برای پیگیری با مدیر خانواده تماس بگیر.",13,muted,false));
        gap(box,16);box.addView(button("خروج",true,()->logout()));
    }

    private void showPage(String page) {
        if(recordAnimator!=null){recordAnimator.cancel();recordAnimator=null;}
        startNotificationPolling();
        currentPage=page;applyPalette();
        root=column();root.setBackgroundColor(bg);setContentView(root);
        LinearLayout header=row();header.setPadding(dp(16),dp(12),dp(16),dp(10));
        if (familyLogoPath.isEmpty()) {
            TextView mark=text("GZ",20,accent,true);mark.setGravity(Gravity.CENTER);
            mark.setBackground(shape(panel,13,accent));header.addView(mark,new LinearLayout.LayoutParams(dp(46),dp(44)));
        } else {
            ImageView mark=new ImageView(this);mark.setScaleType(ImageView.ScaleType.CENTER_CROP);
            mark.setBackground(shape(panel,13,accent));mark.setClipToOutline(true);
            header.addView(mark,new LinearLayout.LayoutParams(dp(46),dp(44)));
            loadSignedImage(familyLogoPath,mark);
        }
        LinearLayout labels=column();labels.setPadding(dp(10),0,dp(8),0);
        labels.addView(text(familyName.isEmpty()?"GZ FAMILY":familyName,16,fg,true));
        labels.addView(text(displayName.isEmpty()?userEmail:displayName,11,muted,false));
        header.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(button(light?"تیره":"روشن",false,()->{light=!light;prefs.edit().putBoolean("light_theme",light).apply();showPage(currentPage);}));
        root.addView(header);
        TextView connectionState = text(isOnline() ? "● آنلاین" : "● آفلاین • اطلاعات ذخیره‌شده",
                10, isOnline() ? accent : muted, true);
        connectionState.setPadding(dp(16), dp(2), dp(16), dp(5));
        root.addView(connectionState);
        if(uploadInProgress){
            uploadPanel=column();uploadPanel.setPadding(dp(14),dp(10),dp(14),dp(10));
            uploadPanel.setBackground(shape(panel,15,accent));
            uploadProgressText=text("در حال ارسال فایل: "+uploadFileName+"\n"+uploadDetail,12,fg,true);
            uploadPanel.addView(uploadProgressText);
            uploadProgressBar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            uploadProgressBar.setMax(100);uploadProgressBar.setProgress(uploadPercent);
            uploadProgressBar.setIndeterminate(uploadIndeterminate);
            LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(-1,dp(8));up.topMargin=dp(8);uploadPanel.addView(uploadProgressBar,up);
            LinearLayout.LayoutParams upp=new LinearLayout.LayoutParams(-1,-2);upp.setMargins(dp(14),dp(5),dp(14),dp(5));root.addView(uploadPanel,upp);
        } else {uploadPanel=null;uploadProgressText=null;uploadProgressBar=null;}
        scroll=new ScrollView(this);scroll.setFillViewport(false);
        content=column();content.setPadding(dp(16),dp(8),dp(16),dp(18));scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        switch(page){
            case "home": buildHome();break;
            case "archive": buildArchive();break;
            case "music": buildMusicLibrary();break;
            case "music_player": buildMusicPlayer();break;
            case "members": buildMembers();break;
            case "admin": buildAdmin();break;
            case "settings": buildSettings();break;
            case "notifications": buildNotificationsSafely();break;
            default: buildHome();
        }
        if (!"music_player".equals(page)) {
        // Compact Samsung-inspired music dock, anchored directly above bottom navigation.
        LinearLayout music=row();music.setGravity(Gravity.CENTER_VERTICAL);
        music.setPadding(dp(12),dp(9),dp(12),dp(9));
        music.setBackground(shape(panel,20,light?Color.rgb(224,224,230):Color.rgb(76,65,43)));
        TextView musicIcon=text("♫",23,accent,true);musicIcon.setGravity(Gravity.CENTER);
        musicIcon.setBackground(shape(light?Color.rgb(255,239,239):Color.rgb(48,40,27),14,light?Color.rgb(245,220,220):Color.rgb(93,77,47)));
        music.addView(musicIcon,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout musicInfo=column();musicInfo.setGravity(Gravity.CENTER_VERTICAL);
        musicInfo.setPadding(dp(11),0,dp(8),0);
        musicInfo.addView(text("موسیقی خانواده",13,fg,true));
        musicInfo.addView(text(musicEnabled?"در حال پخش در پس‌زمینه":"برای پخش، دکمه را بزن",10,muted,false));
        music.addView(musicInfo,new LinearLayout.LayoutParams(0,-2,1));
        music.setOnClickListener(v -> showPage("music_player"));
        TextView musicAction=text(musicEnabled?"Ⅱ":"▶",19,light?Color.WHITE:Color.rgb(28,25,19),true);
        musicAction.setGravity(Gravity.CENTER);musicAction.setBackground(shape(accent,16,accent));
        musicAction.setOnClickListener(v->toggleMusic());
        music.addView(musicAction,new LinearLayout.LayoutParams(dp(48),dp(42)));
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,-2);
        mp.setMargins(dp(12),dp(5),dp(12),dp(8));root.addView(music,mp);
        }
        if (!"music_player".equals(page)) {
        LinearLayout nav=row();nav.setPadding(dp(4),dp(5),dp(4),dp(5));nav.setBackgroundColor(light?Color.WHITE:Color.rgb(15,16,19));
        addNav(nav,"خانه","home");addNav(nav,"آرشیو","archive");addNav(nav,"موسیقی","music");addNav(nav,"اعضا","members");
        if(isAdmin()) addNav(nav,"مدیریت","admin");
        addNav(nav,"تنظیمات","settings");addNav(nav,"اعلان","notifications");
        root.addView(nav);
        }
    }

    private void addNav(LinearLayout nav,String label,String page) {
        TextView v=text(label,10,currentPage.equals(page)?accent:muted,true);v.setGravity(Gravity.CENTER);
        v.setPadding(dp(1),dp(10),dp(1),dp(10));v.setOnClickListener(w->showPage(page));
        nav.addView(v,new LinearLayout.LayoutParams(0,-2,1));
    }

    private void renderHomeCounters(int fileCount,int memberCount){
        LinearLayout stats=column();stats.setPadding(dp(14),dp(13),dp(14),dp(13));stats.setBackground(shape(panel,16,0));
        stats.addView(text("آرشیو: "+fileCount+" فایل    •    اعضای تأییدشده: "+memberCount,13,accent,true));
        if(content!=null) content.addView(stats,2);
    }

    private void buildHome() {
        title("سلام، "+(displayName.isEmpty()?"خوش آمدی":displayName),welcomeMessage);
        if (!welcomeImagePath.isEmpty()) {
            ImageView welcome=new ImageView(this);
            welcome.setScaleType(ImageView.ScaleType.CENTER_CROP);
            welcome.setBackground(shape(panel,18,accent));
            welcome.setClipToOutline(true);
            LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,dp(150));
            wp.bottomMargin=dp(12);content.addView(welcome,wp);
            loadSignedImage(welcomeImagePath,welcome);
        }
        LinearLayout hero=card();hero.setBackground(shape(light?Color.rgb(255,244,244):Color.rgb(39,32,21),20,accent));
        hero.addView(text("GZ FAMILY",12,accent,true));gap(hero,8);
        hero.addView(text("خاطرات خانواده، یک‌جا و همیشه همراه",21,fg,true));gap(hero,8);
        hero.addView(text("عکس‌ها، ویدئوها، موسیقی و اسناد خانوادگی با کیفیت اصلی.",13,muted,false));
        gap(hero,15);hero.addView(button("افزودن فایل",true,()->chooseFile("file")));
        LinearLayout code=card();code.addView(text("کد دعوت خانواده",15,fg,true));gap(code,6);
        code.addView(text(inviteCode.isEmpty()?"کد دعوت در دسترس نیست":inviteCode,16,accent,true));gap(code,9);
        code.addView(button("کپی کد دعوت",false,()->copy(inviteCode)));gap(code,7);
        code.addView(button("اشتراک‌گذاری لینک دعوت",false,()->shareInviteLink()));
        if(!announcement.isEmpty()){
            LinearLayout a=card();a.addView(text("اطلاعیه خانواده",15,fg,true));gap(a,6);a.addView(text(announcement,13,muted,false));
        }
        LinearLayout summary=card();summary.addView(text("دسترسی سریع",16,fg,true));gap(summary,10);
        summary.addView(button("دیدن آرشیو خانوادگی",false,()->showPage("archive")));gap(summary,8);
        summary.addView(button("مشاهده اعضای خانواده",false,()->showPage("members")));
        LinearLayout notif=card();notif.addView(text("اعلان‌های جدید",15,fg,true));gap(notif,6);
        notif.addView(button("باز کردن اعلان‌ها",false,()->showPage("notifications")));
        loadHomeCounters();
    }

    private void loadHomeCounters() {
        if(!isOnline()){
            renderHomeCounters(cachedFiles.length(),cachedMembers.length());
            return;
        }
        async(() -> {
            String f=api("GET","/rest/v1/family_files?select=id&family_id=eq."+enc(familyId),null,null);
            String m=api("GET","/rest/v1/family_members?select=user_id&family_id=eq."+enc(familyId)+"&member_status=eq.approved",null,null);
            JSONArray files=new JSONArray(f),members=new JSONArray(m);
            runOnUiThread(()->renderHomeCounters(files.length(),members.length()));
        });
    }

    private void buildArchive() {
        title("آرشیو خانوادگی","عکس‌ها، ویدئوها و اسناد خانواده");
        LinearLayout upload=card();upload.addView(text("افزودن به آرشیو",17,fg,true));gap(upload,7);
        upload.addView(text("فایل‌ها با کیفیت اصلی ذخیره می‌شوند.",12,muted,false));gap(upload,10);
        LinearLayout first=row();
        first.addView(button("افزودن عکس",true,()->chooseFile("image")),new LinearLayout.LayoutParams(0,-2,1));
        TextView videoButton=button("افزودن ویدئو",false,()->chooseFile("video"));
        LinearLayout.LayoutParams videoParams=new LinearLayout.LayoutParams(0,-2,1);videoParams.setMargins(dp(6),0,0,0);
        first.addView(videoButton,videoParams);upload.addView(first);gap(upload,7);
        LinearLayout second=row();
        second.addView(button("افزودن سند",false,()->chooseFile("document")),new LinearLayout.LayoutParams(0,-2,1));
        second.addView(button("انتخاب هر نوع فایل",false,()->chooseFile("file")),new LinearLayout.LayoutParams(0,-2,1));upload.addView(second);

        LinearLayout filters=row();filters.setPadding(0,dp(2),0,dp(8));
        addArchiveFilter(filters,"همه","all");
        addArchiveFilter(filters,"عکس‌ها","image");
        addArchiveFilter(filters,"ویدئوها","video");
        addArchiveFilter(filters,"اسناد","document");
        content.addView(filters);
        LinearLayout listing=column();content.addView(listing);
        cachedFiles=readCachedArray("files");
        renderArchiveFiles(listing);
        if (!isOnline()) return;
        async(() -> {
            try {
                JSONArray fresh=new JSONArray(api("GET","/rest/v1/family_files?select=id,storage_path,original_name,mime_type,size_bytes,uploaded_by,created_at&family_id=eq."
                        +enc(familyId)+"&order=created_at.desc&limit=200",null,null));
                cachedFiles=fresh;
                saveCachedArray("files",fresh);
                runOnUiThread(()->{if("archive".equals(currentPage))renderArchiveFiles(listing);});
            } catch(Exception e) {
                runOnUiThread(()->{if("archive".equals(currentPage))toast("فهرست ذخیره‌شده نمایش داده می‌شود.");});
            }
        });
    }

    private void renderArchiveFiles(LinearLayout listing) {
        listing.removeAllViews();
        int shown=0;
        for(int i=0;i<cachedFiles.length();i++){
            try{
                JSONObject item=cachedFiles.getJSONObject(i);
                if(matchesArchiveFilter(item)){addFileCard(item,listing);shown++;}
            }catch(Exception ignored){}
        }
        if(shown==0){
            LinearLayout empty=card(listing);
            empty.addView(text(cachedFiles.length()==0?"هنوز فایلی در آرشیو ذخیره نشده است.":"در این دسته فایلی وجود ندارد.",13,muted,false));
        }
    }

    private void addArchiveFilter(LinearLayout row,String label,String filter){
        TextView b=button(label,archiveFilter.equals(filter),()->{
            archiveFilter=filter;showPage("archive");
        });
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
        p.setMargins(dp(2),0,dp(2),0);row.addView(b,p);
    }

    private boolean matchesArchiveFilter(JSONObject item){
        String mime=item.optString("mime_type","").toLowerCase(Locale.US);
        if(mime.startsWith("audio/")) return false;
        if("all".equals(archiveFilter)) return true;
        if("image".equals(archiveFilter)) return mime.startsWith("image/");
        if("video".equals(archiveFilter)) return mime.startsWith("video/");
        if("audio".equals(archiveFilter)) return false;
        return !mime.startsWith("image/")&&!mime.startsWith("video/")&&!mime.startsWith("audio/");
    }

    private void addFileCard(JSONObject f) { addFileCard(f, content); }

    private void addFileCard(JSONObject f, LinearLayout parent) {
        String id=f.optString("id"),path=f.optString("storage_path"),name=f.optString("original_name","فایل");
        String mime=f.optString("mime_type","");String uploader=f.optString("uploaded_by","");
        long size=f.optLong("size_bytes",0);
        LinearLayout c=card(parent);c.addView(text(name,14,fg,true));gap(c,4);
        c.addView(text(mime+"   •   "+formatSize(size),11,muted,false));gap(c,9);
        LinearLayout actions=row();
        TextView download=button("دانلود",true,()->downloadFile(path,name,mime));
        actions.addView(download,new LinearLayout.LayoutParams(0,-2,1));
        if(userId.equals(uploader)){
            TextView del=button("حذف فایل من",false,()->confirmDelete(id,path,name));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(7),0,0,0);actions.addView(del,p);
        }
        c.addView(actions);
        gap(c,7);
        c.addView(button(isOfflineMediaSaved(path)?"بازکردن آفلاین":"ذخیره برای استفاده آفلاین",
                false,()->{if(isOfflineMediaSaved(path))openOfflineFile(path,name,mime);else downloadForOffline(path,name,mime);}));
    }



    private void buildMusicLibrary(){
        title("موسیقی خانواده","کتابخانه اختصاصی آهنگ‌ها؛ جدا از آرشیو فایل‌ها");
        if(isAdmin()){
            LinearLayout admin=card();admin.addView(text("مدیریت کتابخانه",16,fg,true));gap(admin,7);
            admin.addView(text("افزودن آهنگ، ویرایش نام و حذف آهنگ‌ها",12,muted,false));gap(admin,9);
            admin.addView(button("＋ افزودن موسیقی جدید",true,()->chooseFile("music_track")));
        }
        LinearLayout list=card();list.addView(text("همه موسیقی‌ها",16,fg,true));gap(list,8);
        musicTracks=readCachedArray("music_tracks");
        renderMusicTracks(list);
        if(!isOnline()) return;
        async(()->{
            try {
                JSONArray fresh=new JSONArray(api("GET","/rest/v1/family_music_tracks?select=id,storage_path,title,mime_type,size_bytes,uploaded_by,created_at&family_id=eq."+enc(familyId)+"&order=created_at.desc&limit=200",null,null));
                musicTracks=fresh;
                saveCachedArray("music_tracks",fresh);
                runOnUiThread(()->{if("music".equals(currentPage))renderMusicTracks(list);});
            } catch(Exception e) {
                runOnUiThread(()->{if("music".equals(currentPage))toast("کتابخانه ذخیره‌شده موسیقی نمایش داده می‌شود.");});
            }
        });
    }

    private void renderMusicTracks(LinearLayout list){
        while(list.getChildCount()>2) list.removeViewAt(2);
        if(musicTracks.length()==0){list.addView(text(isOnline()?"هنوز آهنگی اضافه نشده است.":"آهنگ ذخیره‌شده‌ای برای حالت آفلاین وجود ندارد.",13,muted,false));return;}
        for(int i=0;i<musicTracks.length();i++){
            JSONObject t=musicTracks.optJSONObject(i);if(t==null)continue;
            String name=t.optString("title","موسیقی"),path=t.optString("storage_path"),mime=t.optString("mime_type","audio/mpeg");
            LinearLayout item=column();item.setPadding(dp(10),dp(10),dp(10),dp(10));item.setBackground(shape(bg,15,light?Color.rgb(232,222,222):Color.rgb(61,54,43)));
            item.addView(text("♫  "+name,14,fg,true));gap(item,3);item.addView(text(formatSize(t.optLong("size_bytes",0))+"  •  "+mime,10,muted,false));gap(item,8);
            LinearLayout actions=row();actions.addView(button("پخش",true,()->playTrack(t)),new LinearLayout.LayoutParams(0,-2,1));
            TextView dl=button("دانلود",false,()->downloadFile(path,name,mime));LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(0,-2,1);dlp.setMargins(dp(5),0,0,0);actions.addView(dl,dlp);
            if(isAdmin()){TextView edit=button("ویرایش نام",false,()->editMusicTrack(t));LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,-2,1);ep.setMargins(dp(5),0,0,0);actions.addView(edit,ep);}
            item.addView(actions);
            gap(item,7);
            item.addView(button(isOfflineMediaSaved(path)?"پخش آفلاین":"ذخیره برای پخش آفلاین",false,
                ()->{if(isOfflineMediaSaved(path))playTrack(t);else downloadForOffline(path,name,mime);}));
            if(isAdmin()){gap(item,7);item.addView(button("حذف از کتابخانه",false,()->deleteMusicTrack(t)));}
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,-2);ip.bottomMargin=dp(8);list.addView(item,ip);
        }
    }



    private void playTrack(JSONObject t){
        activeTrackId=t.optString("id");activeMusicPath=t.optString("storage_path");activeTrackTitle=t.optString("title","موسیقی");activeTrackMime=t.optString("mime_type","audio/mpeg");
        prefs.edit().putString("active_track_id",activeTrackId).putString("active_music_path",activeMusicPath).putString("active_track_title",activeTrackTitle).apply();
        musicEnabled=true;prefs.edit().putBoolean("music_enabled",true).apply();stopMusicPlayerOnly();startMusic();showPage("music_player");
    }

    private void buildMusicPlayer(){
        content.setGravity(Gravity.CENTER_HORIZONTAL);title("پخش‌کننده موسیقی","GZ FAMILY • MUSIC PLAYER");
        LinearLayout art=column();art.setGravity(Gravity.CENTER);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,dp(270));content.addView(art,ap);
        TextView disc=text("♫",76,Color.WHITE,true);disc.setGravity(Gravity.CENTER);disc.setBackground(shape(Color.rgb(35,36,42),150,accent));art.addView(disc,new LinearLayout.LayoutParams(dp(220),dp(220)));
        if(musicEnabled){recordAnimator=ObjectAnimator.ofFloat(disc,"rotation",0f,360f);recordAnimator.setDuration(14000);recordAnimator.setInterpolator(new LinearInterpolator());recordAnimator.setRepeatCount(ObjectAnimator.INFINITE);recordAnimator.start();}
        gap(content,12);content.addView(text(activeTrackTitle.isEmpty()?"هنوز آهنگی انتخاب نشده":activeTrackTitle,19,fg,true));gap(content,4);
        content.addView(text("موسیقی خانواده",11,muted,false));gap(content,20);
        LinearLayout controls=row();controls.setGravity(Gravity.CENTER);controls.addView(button("قبلی",false,()->stepMusic(-1)));
        TextView play=button(musicEnabled?"Ⅱ":"▶",true,()->toggleMusic());LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(82),dp(62));pp.setMargins(dp(12),0,dp(12),0);controls.addView(play,pp);
        controls.addView(button("بعدی",false,()->stepMusic(1)));content.addView(controls);gap(content,18);
        content.addView(button("دانلود این آهنگ",false,()->{if(!activeMusicPath.isEmpty())downloadFile(activeMusicPath,activeTrackTitle,activeTrackMime);else toast("ابتدا یک آهنگ انتخاب کن.");}));gap(content,8);
        content.addView(button("فهرست همه آهنگ‌ها",false,()->showPage("music")));
    }

    private void stepMusic(int delta){
        if(musicTracks.length()==0){showPage("music");return;}int index=-1;
        for(int i=0;i<musicTracks.length();i++){JSONObject t=musicTracks.optJSONObject(i);if(t!=null&&activeTrackId.equals(t.optString("id"))){index=i;break;}}
        int next=index<0?0:(index+delta+musicTracks.length())%musicTracks.length();playTrack(musicTracks.optJSONObject(next));
    }

    private void editMusicTrack(JSONObject t){
        EditText name=field("نام آهنگ",InputType.TYPE_CLASS_TEXT);name.setText(t.optString("title"));
        new AlertDialog.Builder(this).setTitle("ویرایش نام آهنگ").setView(name).setNegativeButton("لغو",null).setPositiveButton("ذخیره",(d,w)->async(()->{
            String value=name.getText().toString().trim();if(value.isEmpty())throw new Exception("نام آهنگ خالی است.");
            JSONObject patch=new JSONObject().put("title",value).put("updated_at",utcNow());
            api("PATCH","/rest/v1/family_music_tracks?id=eq."+enc(t.optString("id"))+"&family_id=eq."+enc(familyId),patch,"return=minimal");
            runOnUiThread(()->showPage("music"));
        })).show();
    }

    private void deleteMusicTrack(JSONObject t){
        String id=t.optString("id"),path=t.optString("storage_path"),name=t.optString("title");
        new AlertDialog.Builder(this).setTitle("حذف آهنگ").setMessage("«"+name+"» از کتابخانه موسیقی حذف شود؟").setNegativeButton("لغو",null).setPositiveButton("حذف",(d,w)->async(()->{
            SupabaseApi.deleteObject(path,accessToken);
            api("DELETE","/rest/v1/family_music_tracks?id=eq."+enc(id)+"&family_id=eq."+enc(familyId),null,null);
            if(id.equals(activeTrackId)){activeTrackId="";activeTrackTitle="";activeMusicPath="";musicEnabled=false;stopMusicPlayerOnly();prefs.edit().putBoolean("music_enabled",false).remove("active_track_id").remove("active_music_path").remove("active_track_title").apply();}
            runOnUiThread(()->showPage("music"));
        })).show();
    }

    private void buildMembers() {
        title("اعضای خانواده","اعضای فعال و تأییدشده");
        TextView load=text("در حال دریافت اعضا…",12,muted,false);content.addView(load);
        cachedMembers=readCachedArray("members");
        if(!isOnline()){
            content.removeView(load);
            renderCachedMembers();
            return;
        }
        async(() -> {
            try {
                cachedMembers=new JSONArray(api("GET","/rest/v1/family_members?select=user_id,role,member_status,display_name,joined_at&family_id=eq."
                        +enc(familyId)+"&order=joined_at.asc",null,null));
                saveCachedArray("members",cachedMembers);
                runOnUiThread(()->{if("members".equals(currentPage)){content.removeView(load);renderCachedMembers();}});
            } catch(Exception e) {
                runOnUiThread(()->{if("members".equals(currentPage)){content.removeView(load);renderCachedMembers();}});
            }
        });
    }

    private void renderCachedMembers() {
        if(cachedMembers.length()==0){LinearLayout c=card();c.addView(text("فهرست ذخیره‌شده اعضا وجود ندارد.",13,muted,false));return;}
        for(int i=0;i<cachedMembers.length();i++){
            try{
                JSONObject m=cachedMembers.getJSONObject(i);
                String memberState=m.optString("member_status","approved");
                if ("blocked".equals(memberState) && !"owner".equals(role)) continue;
                LinearLayout c=card();
                String n=m.optString("display_name","عضو خانواده");
                c.addView(text(n,15,fg,true));gap(c,4);
                c.addView(text(roleLabel(m.optString("role"))+"   •   "+("blocked".equals(memberState)?"مسدود":"فعال")+"   •   "+shortId(m.optString("user_id")),11,muted,false));
                if(isOnline() && "owner".equals(role) && !userId.equals(m.optString("user_id"))){
                    gap(c,8);c.addView(button("مدیریت عضو",false,()->manageMember(m)));
                }
            }catch(Exception ignored){}
        }
    }



    private void buildAdmin() {
        title("پنل مدیریت","مدیریت درخواست‌ها، اعضا و فعالیت‌های خانواده");
        LinearLayout req=card();req.addView(text("درخواست‌های عضویت",17,fg,true));gap(req,7);
        TextView loading=text("در حال بررسی درخواست‌ها…",12,muted,false);req.addView(loading);
        cachedRequests=readCachedArray("requests");
        if(!isOnline()){
            req.removeView(loading);
            if(cachedRequests.length()==0)req.addView(text("درخواست ذخیره‌شده‌ای برای نمایش وجود ندارد.",12,muted,false));
            for(int i=0;i<cachedRequests.length();i++){
                JSONObject item=cachedRequests.optJSONObject(i);if(item==null)continue;
                req.addView(text(item.optString("display_name","عضو جدید")+" • بررسی پس از اتصال اینترنت",12,muted,false));
            }
        } else async(() -> {
            try {
                cachedRequests=new JSONArray(api("GET","/rest/v1/family_join_requests?select=id,user_id,display_name,invite_method,status,created_at&family_id=eq."
                        +enc(familyId)+"&status=eq.pending&order=created_at.asc",null,null));
                saveCachedArray("requests",cachedRequests);
                runOnUiThread(()->{
                    req.removeView(loading);
                    if(cachedRequests.length()==0){req.addView(text("درخواست در انتظار وجود ندارد.",12,muted,false));}
                    for(int i=0;i<cachedRequests.length();i++){
                        try{
                            JSONObject item=cachedRequests.getJSONObject(i);
                            LinearLayout box=column();box.setPadding(dp(10),dp(10),dp(10),dp(10));
                            box.setBackground(shape(bg,12,0));box.addView(text(item.optString("display_name"),14,fg,true));
                            box.addView(text("روش دعوت: "+item.optString("invite_method"),11,muted,false));
                            LinearLayout actions=row();
                            actions.addView(button("تأیید",true,()->reviewRequest(item.optString("id"),true)),new LinearLayout.LayoutParams(0,-2,1));
                            TextView reject=button("رد درخواست",false,()->reviewRequest(item.optString("id"),false));
                            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);rp.setMargins(dp(6),0,0,0);actions.addView(reject,rp);
                            box.addView(actions);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(8);req.addView(box,bp);
                        }catch(Exception ignored){}
                    }
                });
            } catch(Exception e) {
                runOnUiThread(()->{req.removeView(loading);req.addView(text("درخواست‌های ذخیره‌شده نمایش داده می‌شوند.",12,muted,false));});
            }
        });
        LinearLayout options=card();options.addView(text("ابزارهای مدیر",17,fg,true));gap(options,10);
        options.addView(button("مدیریت اعضا و نقش‌ها",false,()->showPage("members")));gap(options,8);
        options.addView(button("تنظیم پیام خوش‌آمد و اطلاعیه",false,()->showPage("settings")));gap(options,8);
        options.addView(button("انتخاب موسیقی خانواده",false,()->chooseFile("music")));gap(options,8);
        options.addView(button("ثبت تصویر لوگو",false,()->chooseFile("logo")));gap(options,8);
        options.addView(button("ثبت تصویر خوش‌آمد",false,()->chooseFile("welcome")));gap(options,8);
        options.addView(button("گزارش ورود و فعالیت",false,()->showActivityLogs()));
    }

    private void buildSettings() {
        title("تنظیمات","ظاهر و تنظیمات اختصاصی خانواده");
        LinearLayout theme=card();theme.addView(text("پوسته برنامه",16,fg,true));gap(theme,8);
        theme.addView(button(light?"فعال‌سازی حالت مشکی و طلایی":"فعال‌سازی حالت سفید و قرمز",false,()->{
            light=!light;prefs.edit().putBoolean("light_theme",light).apply();showPage("settings");
        }));
        LinearLayout accessibility=card();
        accessibility.addView(text("اندازه نوشته‌ها",16,fg,true));gap(accessibility,5);
        TextView scaleLabel=text("اندازه فعلی: "+Math.round(textScale*100)+"٪",12,muted,false);
        accessibility.addView(scaleLabel);
        accessibility.addView(text("برای خوانایی بهتر، اندازه متن را بیشتر کن.",11,muted,false));
        SeekBar fontScale=new SeekBar(this);fontScale.setMax(50);
        fontScale.setProgress(Math.max(0,Math.min(50,Math.round(textScale*100)-100)));
        fontScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean fromUser){scaleLabel.setText("اندازه فعلی: "+(100+p)+"٪");}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){
                textScale=(100+s.getProgress())/100f;
                prefs.edit().putInt("text_scale_percent",Math.round(textScale*100)).apply();
                showPage(currentPage);
            }
        });
        accessibility.addView(fontScale);
        LinearLayout music=card();music.addView(text("موسیقی پس‌زمینه",16,fg,true));gap(music,7);
        music.addView(text(musicPath.isEmpty()?"مدیر هنوز موسیقی خانواده را انتخاب نکرده است.":"موسیقی خانواده تنظیم شده است.",12,muted,false));gap(music,8);
        music.addView(button(musicEnabled?"خاموش‌کردن موسیقی":"پخش موسیقی",true,()->toggleMusic()));
        TextView volume=text("بلندی صدا",12,muted,false);music.addView(volume);
        SeekBar seek=new SeekBar(this);seek.setMax(100);seek.setProgress((int)(musicVolume*100));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){musicVolume=p/100f;prefs.edit().putInt("music_volume",p).apply();if(mediaPlayer!=null)mediaPlayer.setVolume(musicVolume,musicVolume);}
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });music.addView(seek);
        if(isAdmin()){
            LinearLayout family=card();family.addView(text("تنظیمات خانواده",16,fg,true));gap(family,8);
            EditText welcome=field("پیام خوش‌آمد",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);welcome.setText(welcomeMessage);family.addView(welcome);gap(family,8);
            EditText announce=field("اطلاعیه خانواده",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);announce.setText(announcement);family.addView(announce);gap(family,10);
            family.addView(button("ذخیره تنظیمات",true,()->saveSettings(welcome.getText().toString(),announce.getText().toString())));
            gap(family,10);
            if("owner".equals(role)){
                EditText sharedPasscode=field("رمز عضویت اعضای جدید (حداقل ۱۰ نویسه)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
                family.addView(sharedPasscode);
                gap(family,8);family.addView(button("تغییر رمز عضویت اعضای جدید",false,()->saveFamilyPasscode(sharedPasscode.getText().toString())));
                gap(family,10);
            }
            family.addView(button("مدیریت کتابخانه موسیقی",false,()->showPage("music")));
        }
        LinearLayout account=card();account.addView(text("حساب",16,fg,true));gap(account,7);
        account.addView(text(userEmail,12,muted,false));gap(account,10);
        account.addView(button("خروج از حساب",false,()->logout()));
    }

    private void saveFamilyPasscode(String passcode) {
        if(!isOnline()){toast("تغییر رمز عضویت به اینترنت نیاز دارد.");return;}
        if(passcode==null||passcode.length()<10||passcode.length()>128){
            toast("رمز مشترک باید بین ۱۰ تا ۱۲۸ نویسه باشد.");return;
        }
        async(() -> {
            JSONObject body=new JSONObject().put("p_family_id",familyId).put("p_passcode",passcode);
            api("POST","/rest/v1/rpc/set_family_join_passcode",body,null);
            String encrypted=encryptForPrefs(passcode);
            if(encrypted.isEmpty()) throw new Exception("ذخیره امن رمز خانواده انجام نشد.");
            prefs.edit().putString("family_passcode",encrypted).apply();
            runOnUiThread(()->toast("رمز عضویت خانواده تغییر کرد."));
        });
    }

    private void buildNotificationsSafely() {
        final LinearLayout target = content;
        try {
            buildNotifications();
        } catch (Throwable failure) {
            try {
                target.removeAllViews();
                TextView message = text("نمایش اعلان‌ها با خطا روبه‌رو شد. به خانه برگرد و دوباره امتحان کن.",13,muted,false);
                target.addView(message);
            } catch (Throwable ignored) {}
        }
    }

    private void buildNotifications() {
        final LinearLayout pageContent = content;
        title("اعلان‌ها","درخواست عضویت، فعالیت‌ها و اطلاعیه‌های خانواده");
        final TextView loading = text("در حال دریافت اعلان‌ها…",12,muted,false);
        pageContent.addView(loading);
        JSONArray cached = readCachedArray("notifications");
        if (!isOnline() || accessToken.isEmpty() || userId.isEmpty()) {
            renderNotificationsInto(pageContent,cached,false);
            pageContent.removeView(loading);
            return;
        }
        async(() -> {
            JSONArray rows;
            boolean fresh = true;
            try {
                String response = api("GET","/rest/v1/family_notifications?select=id,title,message,created_at,read_at&user_id=eq."
                        +enc(userId)+"&order=created_at.desc&limit=50",null,null);
                rows = new JSONArray(response);
                saveCachedArray("notifications",rows);
            } catch (Exception error) {
                rows = cached;
                fresh = false;
            }
            final JSONArray result = rows;
            final boolean canMarkRead = fresh;
            runOnUiThread(() -> {
                if (!"notifications".equals(currentPage) || content != pageContent || isFinishing()) return;
                try {
                    pageContent.removeView(loading);
                    renderNotificationsInto(pageContent,result,canMarkRead);
                } catch (Throwable failure) {
                    pageContent.removeAllViews();
                    pageContent.addView(text("اعلان‌ها فعلاً قابل نمایش نیستند.",13,muted,false));
                }
            });
        });
    }

    private void renderNotificationsInto(LinearLayout target,JSONArray rows,boolean canMarkRead) {
        if (rows == null || rows.length() == 0) {
            LinearLayout empty = column();
            empty.setPadding(dp(15),dp(14),dp(15),dp(14));
            empty.setBackground(shape(panel,17,light?Color.rgb(235,235,239):Color.rgb(43,42,39)));
            empty.addView(text(canMarkRead?"اعلان جدیدی وجود ندارد.":"اعلان ذخیره‌شده‌ای وجود ندارد.",13,muted,false));
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1,-2);
            ep.bottomMargin = dp(11);
            target.addView(empty,ep);
            return;
        }
        for (int i=0;i<rows.length();i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null) continue;
            LinearLayout entry = column();
            entry.setPadding(dp(15),dp(14),dp(15),dp(14));
            entry.setBackground(shape(panel,17,light?Color.rgb(235,235,239):Color.rgb(43,42,39)));
            String heading = item.optString("title","اعلان خانواده");
            String body = item.optString("message","");
            entry.addView(text(heading,15,fg,true));
            if (!body.isEmpty()) {
                gap(entry,5);
                entry.addView(text(body,12,muted,false));
            }
            String created = item.optString("created_at","");
            if (!created.isEmpty()) {
                gap(entry,7);
                entry.addView(text(created,10,muted,false));
            }
            if (canMarkRead && item.isNull("read_at")) {
                final String notificationId = item.optString("id","");
                if (!notificationId.isEmpty()) {
                    gap(entry,7);
                    entry.addView(button("علامت‌گذاری به‌عنوان خوانده‌شده",false,()->markNotification(notificationId)));
                }
            }
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1,-2);
            ep.bottomMargin = dp(11);
            target.addView(entry,ep);
        }
    }

    private void reviewRequest(String id,boolean approve) {
        if(!isOnline()){toast("بررسی درخواست به اینترنت نیاز دارد.");return;}
        async(() -> {
            JSONObject body=new JSONObject().put("p_request_id",id).put("p_approve",approve);
            api("POST","/rest/v1/rpc/review_family_join_request",body,null);
            runOnUiThread(()->showPage("admin"));
        });
    }

    private void manageMember(JSONObject m) {
        if(!isOnline()){toast("مدیریت اعضا به اینترنت نیاز دارد.");return;}
        String target=m.optString("user_id");
        String currentRole=m.optString("role","member");
        new AlertDialog.Builder(this).setTitle(m.optString("display_name","عضو خانواده"))
            .setItems(new String[]{"تبدیل به مدیر","تبدیل به عضو عادی","مسدودکردن حساب","رفع مسدودی"},(d,which)->{
                String newRole=which==0?"admin":which==1?"member":currentRole;
                String newStatus=which==2?"blocked":"approved";
                async(()->{
                    JSONObject body=new JSONObject().put("p_family_id",familyId).put("p_user_id",target)
                        .put("p_new_role",newRole).put("p_new_status",newStatus);
                    api("POST","/rest/v1/rpc/manage_family_member",body,null);
                    runOnUiThread(()->showPage("members"));
                });
            }).show();
    }

    private void saveSettings(String welcome,String notice) {
        if(!isOnline()){toast("ذخیره تغییرات به اینترنت نیاز دارد.");return;}
        async(() -> {
            JSONObject body=new JSONObject().put("welcome_message",welcome.trim())
                    .put("announcement_text",notice.trim()).put("updated_by",userId);
            String response=api("PATCH","/rest/v1/family_settings?family_id=eq."+enc(familyId),body,"return=minimal");
            welcomeMessage=welcome.trim();announcement=notice.trim();
            runOnUiThread(()->{toast("تنظیمات ذخیره شد.");showPage("settings");});
        });
    }

    private void showActivityLogs() {
        if(!isOnline()){toast("گزارش فعالیت برای دریافت به اینترنت نیاز دارد.");return;}
        new AlertDialog.Builder(this).setTitle("گزارش فعالیت")
            .setMessage("گزارش زمان ورود و فعالیت‌ها در حال دریافت است.")
            .setPositiveButton("نمایش", (d,w)->{
                async(()->{
                    String a=api("GET","/rest/v1/family_login_events?select=display_name,logged_at&family_id=eq."+enc(familyId)+"&order=logged_at.desc&limit=30",null,null);
                    String b=api("GET","/rest/v1/family_activity_logs?select=event_type,created_at&family_id=eq."+enc(familyId)+"&order=created_at.desc&limit=30",null,null);
                    JSONArray logins=new JSONArray(a), activities=new JSONArray(b);
                    StringBuilder msg=new StringBuilder("ورودها:\n");
                    for(int i=0;i<logins.length();i++){JSONObject x=logins.getJSONObject(i);msg.append(x.optString("display_name")).append(" • ").append(x.optString("logged_at")).append("\n");}
                    msg.append("\nفعالیت‌ها:\n");
                    for(int i=0;i<activities.length();i++){JSONObject x=activities.getJSONObject(i);msg.append(x.optString("event_type")).append(" • ").append(x.optString("created_at")).append("\n");}
                    final String finalMsg=msg.toString();
                    runOnUiThread(()->new AlertDialog.Builder(this).setTitle("گزارش خانواده").setMessage(finalMsg).setPositiveButton("بستن",null).show());
                });
            }).setNegativeButton("بستن",null).show();
    }

    private void markNotification(String id) {
        async(() -> {
            JSONObject body=new JSONObject().put("read_at",utcNow());
            api("PATCH","/rest/v1/family_notifications?id=eq."+enc(id),body,"return=minimal");
            runOnUiThread(()->showPage("notifications"));
        });
    }

    private void chooseFile(String purpose) {
        pickPurpose=purpose;
        Intent intent=new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if("music".equals(purpose)||"audio".equals(purpose)||"music_track".equals(purpose)) intent.setType("audio/*");
        else if("image".equals(purpose)||"logo".equals(purpose)||"welcome".equals(purpose)) intent.setType("image/*");
        else if("video".equals(purpose)) intent.setType("video/*");
        else if("document".equals(purpose)){
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{
                "application/pdf","application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-powerpoint",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "text/plain","text/csv","application/rtf",
                "application/vnd.oasis.opendocument.text",
                "application/vnd.oasis.opendocument.spreadsheet",
                "application/vnd.oasis.opendocument.presentation"
            });
        } else intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(Intent.createChooser(intent,"انتخاب فایل از برنامه دلخواه"),PICK_FILE);}
        catch(Exception e){toast("انتخاب فایل در دسترس نیست.");}
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==PICK_FILE && resultCode==RESULT_OK && data!=null && data.getData()!=null) {
            Uri uri=data.getData();
            String purpose=pickPurpose;
            String fileName=getDisplayName(uri);
            long fileSize=getFileSize(uri);
            uploadInProgress=true;uploadFileName=fileName;
            uploadDetail="آماده‌سازی ارسال…";uploadPercent=0;uploadIndeterminate=false;
            showPage(currentPage);
            updateUploadProgress("آماده‌سازی ارسال…",0,false);
            uploadWorker.execute(() -> {
                try { uploadSelected(uri,purpose,fileName,fileSize); }
                catch(Exception e){ runOnUiThread(()->{uploadInProgress=false;uploadFileName="";uploadDetail="";uploadPercent=0;uploadIndeterminate=false;showPage(currentPage);toast("ارسال فایل ناموفق بود: "+e.getMessage());}); }
            });
        }
    }

    private void uploadSelected(Uri uri,String purpose,String displayName,long totalBytes) throws Exception {
        String original=getDisplayName(uri);
        String mime=getContentResolver().getType(uri);
        if(mime==null) mime="application/octet-stream";
        long size=getFileSize(uri);
        String safe=original.replaceAll("[^A-Za-z0-9._-]","_");
        String path=familyId+"/"+userId+"/"+System.currentTimeMillis()+"_"+safe;
        if(size<0) throw new Exception("حجم فایل توسط فایل‌منیجر مشخص نشد؛ نمی‌توان ارسالِ ادامه‌پذیر را فعال کرد.");
        try(InputStream check=getContentResolver().openInputStream(uri)){
            if(check==null) throw new Exception("خواندن فایل ممکن نشد.");
        }
        String resumePrefKey="gz_tus_upload_url_"+Integer.toHexString(path.hashCode());
        String previousUploadUrl=prefs.getString(resumePrefKey,"");
        SupabaseApi.uploadResumable(path,size,mime,accessToken,previousUploadUrl,
            () -> getContentResolver().openInputStream(uri),
            (sent,total)->runOnUiThread(()->{
                int percent=(int)Math.min(100,(sent*100L)/total);
                updateUploadProgress(formatSize(sent)+" از "+formatSize(total)+"  •  "+percent+"٪",percent,false);
            }),
            new SupabaseApi.NetworkChecker(){
                public boolean isOnline(){return MainActivity.this.isOnline();}
                public void onPaused(){runOnUiThread(()->updateUploadProgress("اینترنت قطع شده؛ ارسال در همین نقطه متوقف است و منتظر اتصال می‌ماند.",uploadProgressBar==null?0:uploadProgressBar.getProgress(),false));}
                public void onResumed(){runOnUiThread(()->updateUploadProgress("اتصال برقرار شد؛ ادامه ارسال…",uploadProgressBar==null?0:uploadProgressBar.getProgress(),false));}
                public void onUploadUrl(String url){
                    if(url==null||url.isEmpty())prefs.edit().remove(resumePrefKey).apply();
                    else prefs.edit().putString(resumePrefKey,url).apply();
                }
            });
        if(!"logo".equals(purpose)&&!"welcome".equals(purpose)&&!"music_track".equals(purpose)) {
            JSONObject record=new JSONObject().put("family_id",familyId).put("storage_path",path)
                    .put("original_name",original).put("mime_type",mime).put("size_bytes",Math.max(size,0))
                    .put("uploaded_by",userId);
            api("POST","/rest/v1/family_files",record,"return=minimal");
        }
        if("music_track".equals(purpose)) {
            String trackTitle=original.replaceFirst("(?i)\\.[a-z0-9]{2,5}$","");
            JSONObject track=new JSONObject().put("family_id",familyId).put("storage_path",path).put("title",trackTitle)
                .put("mime_type",mime).put("size_bytes",Math.max(size,0)).put("uploaded_by",userId);
            api("POST","/rest/v1/family_music_tracks",track,"return=minimal");
        }
        if("music".equals(purpose)||"logo".equals(purpose)||"welcome".equals(purpose)) {
            String key="music".equals(purpose)?"background_music_path":"logo".equals(purpose)?"family_logo_path":"welcome_image_path";
            JSONObject patch=new JSONObject().put(key,path).put("updated_by",userId);
            api("PATCH","/rest/v1/family_settings?family_id=eq."+enc(familyId),patch,"return=minimal");
            if("music".equals(purpose)) musicPath=path;
            if("logo".equals(purpose)) familyLogoPath=path;
            if("welcome".equals(purpose)) welcomeImagePath=path;
        }
        String saved=original;
        runOnUiThread(()->{uploadInProgress=false;uploadFileName="";uploadDetail="";uploadPercent=0;uploadIndeterminate=false;archiveFilter="all";toast("فایل با موفقیت بارگذاری شد: "+saved);showPage("music_track".equals(purpose)?"music":"archive");});
    }

    private void updateUploadProgress(String detail,int percent,boolean indeterminate){
        uploadDetail=detail==null?"":detail;
        uploadIndeterminate=indeterminate;
        if(!indeterminate)uploadPercent=Math.max(0,Math.min(100,percent));
        if(!uploadInProgress||uploadProgressText==null||uploadProgressBar==null)return;
        uploadProgressText.setText("در حال ارسال فایل: "+uploadFileName+"\n"+uploadDetail);
        uploadProgressBar.setIndeterminate(uploadIndeterminate);
        if(!uploadIndeterminate)uploadProgressBar.setProgress(uploadPercent);
    }

    private String getDisplayName(Uri uri) {
        String name=null;
        try(android.database.Cursor c=getContentResolver().query(uri,null,null,null,null)){
            if(c!=null&&c.moveToFirst()){
                int i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if(i>=0)name=c.getString(i);
            }
        }catch(Exception ignored){}
        return name==null?"family-file":name;
    }

    private long getFileSize(Uri uri) {
        try(android.database.Cursor c=getContentResolver().query(uri,null,null,null,null)){
            if(c!=null&&c.moveToFirst()){
                int i=c.getColumnIndex(android.provider.OpenableColumns.SIZE);
                if(i>=0)return c.getLong(i);
            }
        }catch(Exception ignored){}
        return -1;
    }

    private void loadSignedImage(String path,ImageView target) {
        if(!isOnline()) return;
        async(() -> {
            String signed=SupabaseApi.sign(path,accessToken);
            java.net.HttpURLConnection connection=(java.net.HttpURLConnection)new java.net.URL(signed).openConnection();
            connection.setConnectTimeout(15000);connection.setReadTimeout(20000);
            Bitmap bitmap;
            try(InputStream in=connection.getInputStream()){bitmap=BitmapFactory.decodeStream(in);}
            finally{connection.disconnect();}
            if(bitmap!=null)runOnUiThread(()->target.setImageBitmap(bitmap));
        });
    }

    private void refreshFamilySettings() {
        if (!isOnline()) return;
        async(() -> {
            String raw=api("GET","/rest/v1/family_settings?select=welcome_message,announcement_text,background_music_path,family_logo_path,welcome_image_path&family_id=eq."
                +enc(familyId)+"&limit=1",null,null);
            JSONArray rows=new JSONArray(raw);
            if(rows.length()>0){
                JSONObject v=rows.getJSONObject(0);
                String newMusic=v.optString("background_music_path","");
                String oldMusic=musicPath;
                welcomeMessage=v.optString("welcome_message",welcomeMessage);
                announcement=v.optString("announcement_text","");
                musicPath="null".equals(newMusic)?"":newMusic;
                familyLogoPath=v.optString("family_logo_path","");
                welcomeImagePath=v.optString("welcome_image_path","");
                if("null".equals(familyLogoPath))familyLogoPath="";
                if("null".equals(welcomeImagePath))welcomeImagePath="";
                saveCachedContext();
                if(musicEnabled&&!oldMusic.equals(musicPath)){
                    stopMusicPlayerOnly();
                    if(!musicPath.isEmpty())startMusic();
                }
            }
        });
    }

    private void downloadFile(String path,String name,String mime) {
        if(!isOnline()){
            toast(isOfflineMediaSaved(path)?"این فایل در حافظه آفلاین برنامه ذخیره شده است.":"برای دانلود این فایل به اینترنت وصل شو.");
            return;
        }
        async(() -> {
            String signed=SupabaseApi.sign(path,accessToken);
            runOnUiThread(()->{
                try{
                    DownloadManager manager=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
                    DownloadManager.Request req=new DownloadManager.Request(Uri.parse(signed));
                    req.setTitle(name);req.setDescription("دانلود فایل از GZ Family");
                    req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    String folder=Environment.DIRECTORY_DOWNLOADS;
                    String destination="پوشه دانلودها";
                    if(mime!=null&&mime.startsWith("image/")){folder=Environment.DIRECTORY_PICTURES;destination="گالری تصاویر";}
                    else if(mime!=null&&mime.startsWith("video/")){folder=Environment.DIRECTORY_MOVIES;destination="گالری ویدئوها";}
                    else if(mime!=null&&mime.startsWith("audio/")){folder=Environment.DIRECTORY_MUSIC;destination="موسیقی";}
                    req.setDestinationInExternalPublicDir(folder,name.replaceAll("[\\\\/:*?\"<>|]","_"));
                    req.setAllowedOverMetered(true);req.setAllowedOverRoaming(false);
                    manager.enqueue(req);toast("دانلود شروع شد؛ پس از تکمیل در "+destination+" قرار می‌گیرد.");
                }catch(Exception e){toast("شروع دانلود ممکن نشد.");}
            });
        });
    }


    private void openOfflineFile(String path,String name,String mime) {
        String local=prefs.getString(offlineMediaPrefKey(path),"");
        if(local.isEmpty()||!new File(local).isFile()){toast("نسخه آفلاین این فایل پیدا نشد.");return;}
        try {
            Uri contentUri=FileProvider.getUriForFile(this,getPackageName()+".offlinefiles",new File(local));
            Intent view=new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(contentUri,mime==null||mime.isEmpty()?"*/*":mime);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(view,"باز کردن "+name));
        } catch(Exception e) {
            toast("برنامه‌ای برای باز کردن این نوع فایل پیدا نشد.");
        }
    }

    private void confirmDelete(String id,String path,String name) {
        new AlertDialog.Builder(this).setTitle("حذف فایل")
            .setMessage("فقط فایل‌هایی که خودت بارگذاری کرده‌ای قابل حذف هستند. فایل «"+name+"» حذف شود؟")
            .setNegativeButton("لغو",null).setPositiveButton("حذف",(d,w)->async(()->{
                JSONObject settingsPatch=new JSONObject();
                if(path.equals(musicPath)){
                    settingsPatch.put("background_music_path",JSONObject.NULL);
                    musicPath="";musicEnabled=false;
                    prefs.edit().putBoolean("music_enabled",false).apply();
                    runOnUiThread(()->stopMusic());
                }
                if(path.equals(familyLogoPath)){
                    settingsPatch.put("family_logo_path",JSONObject.NULL);familyLogoPath="";
                }
                if(path.equals(welcomeImagePath)){
                    settingsPatch.put("welcome_image_path",JSONObject.NULL);welcomeImagePath="";
                }
                if(settingsPatch.length()>0){
                    settingsPatch.put("updated_by",userId);
                    api("PATCH","/rest/v1/family_settings?family_id=eq."+enc(familyId),settingsPatch,"return=minimal");
                }
                SupabaseApi.deleteObject(path,accessToken);
                api("DELETE","/rest/v1/family_files?id=eq."+enc(id)+"&uploaded_by=eq."+enc(userId),null,null);
                runOnUiThread(()->showPage("archive"));
            })).show();
    }

    private void toggleMusic() {
        if(!activeMusicPath.isEmpty()){
            if(musicEnabled){musicEnabled=false;prefs.edit().putBoolean("music_enabled",false).apply();stopMusic();showPage(currentPage);return;}
            musicEnabled=true;prefs.edit().putBoolean("music_enabled",true).apply();startMusic();showPage(currentPage);return;
        }
        if(musicEnabled){musicEnabled=false;prefs.edit().putBoolean("music_enabled",false).apply();stopMusic();showPage(currentPage);return;}
        if(musicPath.isEmpty()){toast("مدیر خانواده هنوز موسیقی پس‌زمینه را انتخاب نکرده است.");return;}
        musicEnabled=true;prefs.edit().putBoolean("music_enabled",true).apply();
        startMusic();showPage(currentPage);
    }

    private void startMusic() {
        String source=activeMusicPath.isEmpty()?musicPath:activeMusicPath;
        if(!musicEnabled||source.isEmpty()||musicStarting)return;
        musicStarting=true;
        async(() -> {
            String local=prefs.getString(offlineMediaPrefKey(source),"");
            File localFile=local.isEmpty()?null:new File(local);
            String mediaSource;
            if(localFile!=null&&localFile.isFile()) mediaSource=localFile.getAbsolutePath();
            else if(!isOnline()) {
                musicStarting=false;
                runOnUiThread(()->toast("برای پخش آفلاین، ابتدا آهنگ را با دکمه «ذخیره برای پخش آفلاین» ذخیره کن."));
                return;
            } else mediaSource=SupabaseApi.sign(source,accessToken);
            final String playable=mediaSource;
            runOnUiThread(()->{
                try{
                    stopMusicPlayerOnly();
                    mediaPlayer=new MediaPlayer();
                    mediaPlayer.setDataSource(playable);
                    mediaPlayer.setLooping(true);
                    mediaPlayer.setVolume(musicVolume,musicVolume);
                    mediaPlayer.setOnPreparedListener(mp->{musicStarting=false;if(musicEnabled)mp.start();});
                    mediaPlayer.setOnErrorListener((mp,what,extra)->{musicStarting=false;toast("پخش موسیقی انجام نشد.");return true;});
                    mediaPlayer.prepareAsync();
                }catch(Exception e){musicStarting=false;toast("پخش موسیقی انجام نشد.");}
            });
        });
    }

    private String offlineMediaPrefKey(String path) {
        return "gz_offline_media_" + Integer.toHexString(path.hashCode());
    }

    private boolean isOfflineMediaSaved(String path) {
        String local=prefs.getString(offlineMediaPrefKey(path),"");
        return !local.isEmpty() && new File(local).isFile();
    }

    private void downloadForOffline(String path,String name,String mime) {
        if(isOfflineMediaSaved(path)){toast("این فایل از قبل برای استفاده آفلاین ذخیره شده است.");return;}
        if(!isOnline()){toast("برای ذخیره آفلاین ابتدا به اینترنت وصل شو.");return;}
        async(() -> {
            File folder=new File(getFilesDir(),"offline_media");
            if(!folder.exists()&&!folder.mkdirs())throw new Exception("ساخت پوشه ذخیره آفلاین ممکن نشد.");
            String key=Integer.toHexString(path.hashCode());
            File target=new File(folder,key+".bin");
            File temp=new File(folder,key+".part");
            String signed=SupabaseApi.sign(path,accessToken);
            java.net.HttpURLConnection connection=(java.net.HttpURLConnection)new java.net.URL(signed).openConnection();
            connection.setConnectTimeout(20000);connection.setReadTimeout(120000);
            try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(temp)){
                byte[] buffer=new byte[64*1024];int n;
                while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                out.flush();
            } finally {connection.disconnect();}
            if(target.exists())target.delete();
            if(!temp.renameTo(target)){temp.delete();throw new Exception("ذخیره فایل کامل نشد.");}
            prefs.edit().putString(offlineMediaPrefKey(path),target.getAbsolutePath()).apply();
            runOnUiThread(()->{
                toast("«"+name+"» برای استفاده آفلاین ذخیره شد.");
                if("music".equals(currentPage))showPage("music");
            });
        });
    }


    private void registerConnectivityMonitor() {
        if (Build.VERSION.SDK_INT < 21) return;
        try {
            connectivityManager=(ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);
            if(connectivityManager==null)return;
            NetworkRequest request=new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build();
            connectivityCallback=new ConnectivityManager.NetworkCallback(){
                @Override public void onAvailable(Network network){handleConnectivityChange();}
                @Override public void onLost(Network network){handleConnectivityChange();}
                @Override public void onCapabilitiesChanged(Network network,NetworkCapabilities caps){handleConnectivityChange();}
            };
            connectivityManager.registerNetworkCallback(request,connectivityCallback);
        } catch(Exception ignored) {}
    }

    private void handleConnectivityChange() {
        noticeHandler.postDelayed(() -> {
            boolean onlineNow=isOnline();
            if(onlineNow==lastOnlineState)return;
            lastOnlineState=onlineNow;
            if(!familyId.isEmpty()){
                if(onlineNow){
                    startNotificationPolling();
                    refreshFamilySettings();
                    async(()->warmOfflineCache());
                }
                runOnUiThread(()->showPage(currentPage));
            }
        },900);
    }

    private void unregisterConnectivityMonitor() {
        try {
            if(connectivityManager!=null&&connectivityCallback!=null)
                connectivityManager.unregisterNetworkCallback(connectivityCallback);
        } catch(Exception ignored) {}
        connectivityCallback=null;
    }

    private void createNoticeChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(
                    NOTICE_CHANNEL, "اعلان‌های GZ Family", NotificationManager.IMPORTANCE_DEFAULT);
                channel.setDescription("اطلاعیه‌ها، عضویت و فایل‌های جدید خانواده");
                manager.createNotificationChannel(channel);
            }
        }
    }

    private final Runnable noticeRunnable = new Runnable() {
        @Override public void run() {
            if (familyId.isEmpty() || accessToken.isEmpty()) return;
            if (!isOnline()) { noticeHandler.postDelayed(this, 60000); return; }
            async(() -> {
                synchronized (FamilyNotificationWorker.class) {
                lastNoticeId = prefs.getString("last_notice_id", lastNoticeId);
                noticeBaselineReady = prefs.getBoolean("notice_baseline_done", !lastNoticeId.isEmpty());
                String raw = api("GET", "/rest/v1/family_notifications?select=id,title,message&user_id=eq."
                    + enc(userId) + "&order=created_at.desc&limit=50", null, null);
                JSONArray rows = new JSONArray(raw);
                if (rows.length() > 0) {
                    if (!noticeBaselineReady) {
                        lastNoticeId = rows.getJSONObject(0).optString("id", "");
                        noticeBaselineReady = true;
                        prefs.edit().putString("last_notice_id", lastNoticeId)
                            .putBoolean("notice_baseline_done", true).apply();
                    } else {
                        java.util.ArrayList<JSONObject> fresh = new java.util.ArrayList<>();
                        for (int i = 0; i < rows.length(); i++) {
                            JSONObject item = rows.getJSONObject(i);
                            String id = item.optString("id", "");
                            if (id.equals(lastNoticeId)) break;
                            fresh.add(item);
                        }
                        for (int i = fresh.size() - 1; i >= 0; i--) {
                            JSONObject item = fresh.get(i);
                            postLocalNotification(item.optString("id"),
                                item.optString("title", "GZ Family"),
                                item.optString("message", "اعلان جدید"));
                        }
                        lastNoticeId = rows.getJSONObject(0).optString("id", lastNoticeId);
                        prefs.edit().putString("last_notice_id", lastNoticeId).apply();
                    }
                } else if (!noticeBaselineReady) {
                    noticeBaselineReady = true;
                    prefs.edit().putBoolean("notice_baseline_done", true).apply();
                }
                }
            });
            noticeHandler.postDelayed(this, 60000);
        }
    };

    private void startNotificationPolling() {
        if (!isOnline()) { noticeHandler.removeCallbacks(noticeRunnable); return; }
        if (!familyId.isEmpty()) {
            noticeHandler.removeCallbacks(noticeRunnable);
            noticeHandler.postDelayed(noticeRunnable, 12000);
        }
    }

    private void stopNotificationPolling() {
        noticeHandler.removeCallbacks(noticeRunnable);
    }

    private void postLocalNotification(String id, String title, String message) {
        try {
            NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if (manager == null) return;
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, NOTICE_CHANNEL)
                : new Notification.Builder(this);
            Intent openApp = new Intent(this, MainActivity.class);
            openApp.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pending = PendingIntent.getActivity(this, id.hashCode(), openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.setContentIntent(pending)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis());
            manager.notify(id.hashCode(), builder.build());
        } catch (Exception ignored) {}
    }

    private void stopMusicPlayerOnly() {
        musicStarting=false;
        if(mediaPlayer!=null){try{mediaPlayer.stop();}catch(Exception ignored){}try{mediaPlayer.release();}catch(Exception ignored){}mediaPlayer=null;}
    }
    private void stopMusic(){stopMusicPlayerOnly();}
    @Override protected void onStop(){super.onStop();stopMusic();stopNotificationPolling();}
    @Override protected void onResume(){
        super.onResume();
        lastNoticeId=prefs.getString("last_notice_id",lastNoticeId);
        noticeBaselineReady=prefs.getBoolean("notice_baseline_done",!lastNoticeId.isEmpty());
        boolean onlineNow=isOnline();
        boolean changed=onlineNow!=lastOnlineState;
        if(!familyId.isEmpty()){
            startNotificationPolling();
            refreshFamilySettings();
            if(changed) showPage(currentPage);
        }
        lastOnlineState=onlineNow;
        if(musicEnabled&&(!activeMusicPath.isEmpty()||!musicPath.isEmpty()))startMusic();
    }

    private boolean isAdmin(){return "owner".equals(role)||"admin".equals(role);}
    private String roleLabel(String r){return "owner".equals(r)?"مدیر اصلی":"admin".equals(r)?"مدیر":"عضو";}
    private String shortId(String id){return id.length()>12?id.substring(0,8)+"…":id;}
    private String formatSize(long size){
        if(size<0)return "حجم نامشخص";
        if(size<1024)return size+" بایت";
        if(size<1024*1024)return String.format(Locale.US,"%.1f KB",size/1024f);
        return String.format(Locale.US,"%.1f MB",size/(1024f*1024f));
    }
    private void shareInviteLink(){
        if(inviteCode==null||inviteCode.isEmpty()){toast("لینک دعوت در دسترس نیست.");return;}
        Intent send=new Intent(Intent.ACTION_SEND);send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT,"برای درخواست عضویت در GZ Family این لینک را باز کن:\ngzfamily://join?code="+Uri.encode(inviteCode));
        startActivity(Intent.createChooser(send,"اشتراک‌گذاری دعوت‌نامه"));
    }

    private String utcNow(){
        SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date());
    }

    private void copy(String value){
        if(value==null||value.isEmpty()){toast("کدی برای کپی وجود ندارد.");return;}
        ClipboardManager manager=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        manager.setPrimaryClip(ClipData.newPlainText("GZ Family",value));toast("کد دعوت کپی شد.");
    }

    private EditText field(String hint,int type){
        EditText e=new EditText(this);e.setSingleLine(type!= (InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        e.setHint(hint);e.setTextColor(fg);e.setHintTextColor(muted);e.setTextSize(14*textScale);
        e.setInputType(type);e.setPadding(dp(13),dp(9),dp(13),dp(9));e.setBackground(shape(bg,12,light?Color.rgb(220,220,226):Color.rgb(58,56,51)));
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);return e;
    }
    private TextView text(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size*textScale);t.setTextColor(color);
        t.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius,int stroke){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    private void gap(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    private TextView button(String label,boolean primary,Runnable action){
        TextView b=text(label,13,primary?(light?Color.WHITE:Color.rgb(20,20,22)):accent,true);
        b.setGravity(Gravity.CENTER);b.setPadding(dp(14),dp(12),dp(14),dp(12));
        b.setBackground(shape(primary?accent:panel,13,primary?accent:light?Color.rgb(232,207,207):Color.rgb(70,62,47)));
        b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout card(){ return card(content); }
    private LinearLayout card(LinearLayout parent){
        LinearLayout c=column();c.setPadding(dp(15),dp(14),dp(15),dp(14));c.setBackground(shape(panel,17,light?Color.rgb(235,235,239):Color.rgb(43,42,39)));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(11);parent.addView(c,p);return c;
    }
    private void title(String main,String sub){
        content.addView(text(main,23,fg,true));gap(content,4);content.addView(text(sub,12,muted,false));gap(content,17);
    }
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}

    @Override public void onBackPressed(){
        if(!"home".equals(currentPage)&&!familyId.isEmpty()){showPage("home");}
        else if(!familyId.isEmpty()){new AlertDialog.Builder(this).setMessage("از برنامه خارج شوی؟").setNegativeButton("ماندن",null).setPositiveButton("خروج", (d,w)->finish()).show();}
        else super.onBackPressed();
    }
    @Override protected void onDestroy(){
        unregisterConnectivityMonitor();
        stopMusic();if(recordAnimator!=null)recordAnimator.cancel();worker.shutdownNow();uploadWorker.shutdownNow();super.onDestroy();
    }
}
