package ir.gzfamily.app;

import android.net.Uri;
import android.util.Base64;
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


    public interface InputStreamFactory { InputStream open() throws Exception; }
    public interface NetworkChecker {
        boolean isOnline();
        void onPaused();
        void onResumed();
        void onUploadUrl(String url);
    }

    /**
     * Resumable Supabase Storage upload using TUS. The server-confirmed offset is
     * queried again after every interrupted PATCH, so bytes already accepted are not sent twice.
     */
    public static String uploadResumable(String objectPath, long size, String mime, String accessToken,
            String previousUploadUrl, InputStreamFactory inputFactory,
            UploadProgressListener progress, NetworkChecker network) throws Exception {
        if (size < 0) throw new IOException("حجم فایل مشخص نیست؛ امکان ارسال ادامه‌پذیر وجود ندارد.");
        final long chunkSize = 6L * 1024L * 1024L;
        String uploadUrl = previousUploadUrl == null ? "" : previousUploadUrl;
        long offset = 0L;
        int retries = 0;
        InputStream source = null;
        long sourceOffset = 0L;
        try {
            while (offset < size) {
                if (network != null && !network.isOnline()) {
                    if (network != null) network.onPaused();
                    while (network != null && !network.isOnline()) Thread.sleep(2000L);
                    if (network != null) network.onResumed();
                }
                try {
                    if (uploadUrl.isEmpty()) {
                        uploadUrl = createTusUpload(objectPath, size, mime, accessToken);
                        if (network != null) network.onUploadUrl(uploadUrl);
                        offset = 0L;
                        sourceOffset = 0L;
                    }
                    long serverOffset = getTusOffset(uploadUrl, accessToken);
                    if (serverOffset < 0L) {
                        uploadUrl = "";
                        if (network != null) network.onUploadUrl("");
                        if (source != null) { try { source.close(); } catch (Exception ignored) {} source = null; }
                        continue;
                    }
                    offset = serverOffset;
                    if (progress != null) progress.onProgress(offset, size);
                    if (offset >= size) break;

                    if (source == null || sourceOffset != offset) {
                        if (source != null) try { source.close(); } catch (Exception ignored) {}
                        source = inputFactory.open();
                        if (source == null) throw new IOException("خواندن فایل ممکن نشد.");
                        skipFully(source, offset);
                        sourceOffset = offset;
                    }
                    long partLength = Math.min(chunkSize, size - offset);
                    long nextOffset = patchTusChunk(uploadUrl, accessToken, source, partLength, offset, size, progress);
                    sourceOffset += partLength;
                    offset = nextOffset;
                    retries = 0;
                    if (network != null) network.onResumed();
                } catch (Exception e) {
                    if (source != null) { try { source.close(); } catch (Exception ignored) {} source = null; }
                    sourceOffset = -1L;
                    int status = httpStatus(e);
                    if (status >= 400 && status < 500 && status != 408 && status != 409 && status != 429) throw e;
                    retries++;
                    if (network != null) network.onPaused();
                    if (network != null) {
                        while (!network.isOnline()) Thread.sleep(2000L);
                    }
                    if (retries > 20) throw e;
                    Thread.sleep(Math.min(20000L, 1500L * retries));
                }
            }
            if (progress != null) progress.onProgress(size, size);
            if (network != null) network.onUploadUrl("");
            return "{\"Key\":\"" + objectPath.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
        } finally {
            if (source != null) try { source.close(); } catch (Exception ignored) {}
        }
    }

    private static String createTusUpload(String objectPath, long size, String mime, String accessToken) throws Exception {
        URL endpoint = new URL("https://ctnlddlyjtlcpkqvfxxx.storage.supabase.co/storage/v1/upload/resumable");
        HttpURLConnection c = (HttpURLConnection) endpoint.openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(30000);
        c.setReadTimeout(30000);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + accessToken);
        c.setRequestProperty("Tus-Resumable", "1.0.0");
        c.setRequestProperty("Upload-Length", String.valueOf(size));
        c.setRequestProperty("x-upsert", "false");
        String contentType = mime == null || mime.isEmpty() ? "application/octet-stream" : mime;
        c.setRequestProperty("Upload-Metadata",
                "bucketName " + b64("family-media") + ",objectName " + b64(objectPath)
                + ",contentType " + b64(contentType) + ",cacheControl " + b64("3600"));
        try {
            int status = c.getResponseCode();
            if (status != 201) throw tusHttpError(c, status);
            String location = c.getHeaderField("Location");
            if (location == null || location.isEmpty()) throw new IOException("سرور نشانی ادامه ارسال را برنگرداند.");
            return new URL(endpoint, location).toString();
        } finally { c.disconnect(); }
    }

    private static long getTusOffset(String uploadUrl, String accessToken) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(uploadUrl).openConnection();
        c.setRequestMethod("HEAD");
        c.setConnectTimeout(30000);
        c.setReadTimeout(30000);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + accessToken);
        c.setRequestProperty("Tus-Resumable", "1.0.0");
        try {
            int status = c.getResponseCode();
            if (status == 404 || status == 410) return -1L;
            if (status < 200 || status >= 300) throw tusHttpError(c, status);
            String value = c.getHeaderField("Upload-Offset");
            if (value == null) throw new IOException("سرور موقعیت ارسال را برنگرداند.");
            return Long.parseLong(value);
        } finally { c.disconnect(); }
    }

    private static long patchTusChunk(String uploadUrl, String accessToken, InputStream source,
            long partLength, long offset, long total, UploadProgressListener progress) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(uploadUrl).openConnection();
        c.setRequestMethod("PATCH");
        c.setConnectTimeout(30000);
        c.setReadTimeout(120000);
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(partLength);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + accessToken);
        c.setRequestProperty("Tus-Resumable", "1.0.0");
        c.setRequestProperty("Upload-Offset", String.valueOf(offset));
        c.setRequestProperty("Content-Type", "application/offset+octet-stream");
        try {
            try (OutputStream out = c.getOutputStream()) {
                byte[] buffer = new byte[64 * 1024];
                long sent = 0L;
                while (sent < partLength) {
                    int wanted = (int)Math.min(buffer.length, partLength - sent);
                    int n = source.read(buffer, 0, wanted);
                    if (n < 0) throw new IOException("فایل پیش از پایان ارسال تمام شد.");
                    out.write(buffer, 0, n);
                    sent += n;
                    if (progress != null) progress.onProgress(offset + sent, total);
                }
                out.flush();
            }
            int status = c.getResponseCode();
            if (status != 204) throw tusHttpError(c, status);
            String value = c.getHeaderField("Upload-Offset");
            return value == null ? offset + partLength : Long.parseLong(value);
        } finally { c.disconnect(); }
    }

    private static void skipFully(InputStream in, long count) throws IOException {
        long left = count;
        byte[] buffer = new byte[64 * 1024];
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped > 0) { left -= skipped; continue; }
            int n = in.read(buffer, 0, (int)Math.min(buffer.length, left));
            if (n < 0) throw new IOException("خواندن فایل برای ادامه ارسال ممکن نشد.");
            left -= n;
        }
    }

    private static String b64(String value) throws Exception {
        return Base64.encodeToString(value.getBytes("UTF-8"), Base64.NO_WRAP);
    }

    private static int httpStatus(Exception e) {
        if (e == null || e.getMessage() == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("HTTP (\\d{3})").matcher(e.getMessage());
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static IOException tusHttpError(HttpURLConnection c, int status) throws Exception {
        InputStream stream = status >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder body = new StringBuilder();
        if (stream != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
            String line; while ((line = r.readLine()) != null) body.append(line);
        }
        String message = body.toString();
        try { if (!message.isEmpty()) message = new JSONObject(message).optString("message", message); }
        catch (Exception ignored) {}
        return new IOException("HTTP " + status + ": " + message);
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
