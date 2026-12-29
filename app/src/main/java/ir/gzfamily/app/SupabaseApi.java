package ir.gzfamily.app;

import android.net.Uri;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

public final class SupabaseApi {
    public interface UploadProgressListener { void onProgress(long sent, long total); }
    public static final String BASE = "https://ctnlddlyjtlcpkqvfxxx.supabase.co";
    // Publishable key is intended for use in public mobile clients. All data is protected by user JWTs and RLS.
    public static final String KEY = "sb_publishable_Ku1Pq9-2y_h0_nNnH_hvtg_LGDxrqfC";

    private SupabaseApi() {}

    public static String call(String method, String path, JSONObject body, String accessToken, String prefer)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("X-Client-Info", "gz-family-native-android/2.0");
        if (accessToken != null && !accessToken.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + accessToken);
        }
        if (prefer != null && !prefer.isEmpty()) c.setRequestProperty("Prefer", prefer);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] data = body.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
        }
        return readResponse(c);
    }

    public static String upload(String objectPath, InputStream input, long size, String mime, String accessToken)
            throws Exception { return upload(objectPath,input,size,mime,accessToken,null); }

    public static String upload(String objectPath, InputStream input, long size, String mime, String accessToken, UploadProgressListener listener)
            throws Exception {
        String encoded = encodePath(objectPath);
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/storage/v1/object/family-media/" + encoded).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(30000);
        c.setReadTimeout(120000);
        c.setDoOutput(true);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + accessToken);
        c.setRequestProperty("Content-Type", mime == null ? "application/octet-stream" : mime);
        c.setRequestProperty("x-upsert", "false");
        if (size >= 0) c.setFixedLengthStreamingMode(size);
        else c.setChunkedStreamingMode(8192);
        try (OutputStream out = c.getOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            long sent = 0;
            while ((n = input.read(buffer)) != -1) {
                out.write(buffer, 0, n); sent += n;
                if (listener != null) listener.onProgress(sent, size);
            }
            out.flush();
        } finally {
            try { input.close(); } catch (Exception ignored) {}
        }
        return readResponse(c);
    }

    public static String deleteObject(String objectPath, String accessToken) throws Exception {
        JSONObject item = new JSONObject().put("name", objectPath);
        JSONObject body = new JSONObject().put("prefixes", new org.json.JSONArray().put(objectPath));
        // Supabase's remove endpoint expects a list of object paths.
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/storage/v1/object/family-media").openConnection();
        c.setRequestMethod("DELETE");
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + accessToken);
        c.setRequestProperty("Content-Type", "application/json");
        JSONObject payload = new JSONObject().put("prefixes", new org.json.JSONArray().put(objectPath));
        byte[] bytes = payload.toString().getBytes("UTF-8");
        c.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
        return readResponse(c);
    }

    public static String sign(String objectPath, String accessToken) throws Exception {
        String encoded = encodePath(objectPath);
        JSONObject body = new JSONObject().put("expiresIn", 3600);
        String response = call("POST", "/storage/v1/object/sign/family-media/" + encoded, body, accessToken, null);
        JSONObject json = new JSONObject(response);
        String signed = json.optString("signedURL", "");
        if (signed.startsWith("http://") || signed.startsWith("https://")) return signed;
        if (!signed.startsWith("/")) signed = "/" + signed;
        return BASE + "/storage/v1" + signed;
    }

    private static String encodePath(String path) {
        String[] parts = path.split("/");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append('/');
            out.append(Uri.encode(part));
        }
        return out.toString();
    }

    private static String readResponse(HttpURLConnection c) throws Exception {
        int status = c.getResponseCode();
        InputStream stream = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder value = new StringBuilder();
        if (stream != null) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) value.append(line);
            }
        }
        String body = value.toString();
        c.disconnect();
        if (status < 200 || status >= 300) {
            String message = body;
            try {
                JSONObject err = new JSONObject(body);
                message = err.optString("message", err.optString("msg", err.optString("error_description", err.optString("error", body))));
            } catch (Exception ignored) {}
            throw new IOException("HTTP " + status + ": " + message);
        }
        return body;
    }
}
