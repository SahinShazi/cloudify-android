package com.cloudify.app;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Tiny native REST client for Firebase Auth + Realtime Database.
 * Same Firebase project / data model as the web Cloudify app
 * (users/{uid}/uploads, users/{uid}/api_settings), without the Firebase
 * SDK or a WebView. Auth token is passed as ?auth=... like the web SDK does.
 */
public final class FirebaseRest {
    public static final String API_KEY = "AIzaSyAUgcxci1PeKb5drBcx4eKe-GP2Ueu58A0";
    public static final String DB_URL = "https://e-commerce-ccd7e-default-rtdb.firebaseio.com";
    private static final String IDENTITY = "https://identitytoolkit.googleapis.com/v1/";
    private static final String SECURE_TOKEN = "https://securetoken.googleapis.com/v1/token?key=" + API_KEY;

    private FirebaseRest() {}

    public static class ApiException extends Exception {
        public final String code;
        public final int http;
        public ApiException(String code, String message, int http) {
            super(message == null ? code : message);
            this.code = code == null ? "" : code;
            this.http = http;
        }
    }

    public static class AuthResult {
        public String uid = "";
        public String email = "";
        public String idToken = "";
        public String refreshToken = "";
        public long expiresAt = 0L;
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static String errorMessage(String body, String fallback) {
        if (body != null && !body.isEmpty()) {
            try {
                JSONObject o = new JSONObject(body);
                if (o.has("error")) {
                    Object err = o.get("error");
                    if (err instanceof JSONObject) {
                        Object msg = ((JSONObject) err).opt("message");
                        if (msg != null) return String.valueOf(msg);
                    } else if (err != null && err != JSONObject.NULL) {
                        return String.valueOf(err);
                    }
                }
            } catch (Exception ignored) {}
        }
        return fallback;
    }

    private static JSONObject authPost(String path, JSONObject body) throws IOException, ApiException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(IDENTITY + path + "?key=" + API_KEY);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            byte[] bytes = body.toString().getBytes("UTF-8");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.close();
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(is);
            if (code >= 200 && code < 300) {
                if (text.isEmpty()) return new JSONObject();
                try {
                    return new JSONObject(text);
                } catch (Exception e) {
                    throw new IOException("Bad JSON response");
                }
            }
            String msg = errorMessage(text, "HTTP_" + code);
            throw new ApiException(msg, msg, code);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static AuthResult parseAuth(JSONObject o, long now) {
        AuthResult r = new AuthResult();
        if (o == null) return r;
        r.uid = o.optString("localId", o.optString("userId", o.optString("user_id", "")));
        r.email = o.optString("email", "");
        r.idToken = o.optString("idToken", o.optString("id_token", ""));
        r.refreshToken = o.optString("refreshToken", o.optString("refresh_token", ""));
        long expiresIn = 3600;
        String exp = o.optString("expiresIn", o.optString("expires_in", "3600"));
        try {
            expiresIn = Long.parseLong(exp.trim());
        } catch (Exception ignored) {}
        r.expiresAt = now + expiresIn * 1000L;
        return r;
    }

    public static AuthResult signUp(String email, String password) throws IOException, ApiException {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email);
            body.put("password", password);
            body.put("returnSecureToken", true);
        } catch (Exception ignored) {}
        return parseAuth(authPost("accounts:signUp", body), System.currentTimeMillis());
    }

    public static AuthResult signIn(String email, String password) throws IOException, ApiException {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email);
            body.put("password", password);
            body.put("returnSecureToken", true);
        } catch (Exception ignored) {}
        return parseAuth(authPost("accounts:signInWithPassword", body), System.currentTimeMillis());
    }

    /** sendPasswordResetEmail equivalent. */
    public static void sendPasswordReset(String email) throws IOException, ApiException {
        JSONObject body = new JSONObject();
        try {
            body.put("requestType", "PASSWORD_RESET");
            body.put("email", email);
        } catch (Exception ignored) {}
        authPost("accounts:sendOobCode", body);
    }

    public static AuthResult refresh(String refreshToken) throws IOException, ApiException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(SECURE_TOKEN);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("Accept", "application/json");
            String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refreshToken, "UTF-8");
            byte[] bytes = body.getBytes("UTF-8");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.close();
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(is);
            if (code >= 200 && code < 300) {
                try {
                    return parseAuth(new JSONObject(text), System.currentTimeMillis());
                } catch (Exception e) {
                    throw new IOException("Bad token response");
                }
            }
            String msg = errorMessage(text, "HTTP_" + code);
            throw new ApiException(msg, msg, code);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Accounts:update with a new password. Returns fresh tokens. */
    public static AuthResult updatePassword(String idToken, String newPassword) throws IOException, ApiException {
        JSONObject body = new JSONObject();
        try {
            body.put("idToken", idToken);
            body.put("password", newPassword);
            body.put("returnSecureToken", true);
        } catch (Exception ignored) {}
        JSONObject o = authPost("accounts:update", body);
        AuthResult r = parseAuth(o, System.currentTimeMillis());
        if (r.idToken.isEmpty()) r.idToken = o.optString("idToken", "");
        if (r.uid.isEmpty()) r.uid = o.optString("localId", "");
        return r;
    }

    public static boolean isSessionInvalid(ApiException e) {
        String c = e.code == null ? "" : e.code.toUpperCase();
        return c.contains("TOKEN_EXPIRED") || c.contains("INVALID_REFRESH_TOKEN") || c.contains("USER_DISABLED")
                || c.contains("USER_NOT_FOUND") || c.contains("INVALID_GRANT") || c.contains("CREDENTIAL_TOO_OLD_LOGIN_AGAIN")
                || c.contains("EMAIL_NOT_FOUND");
    }

    private static JSONObject dbRequest(String method, String path, String idToken, JSONObject payload)
            throws IOException, ApiException {
        HttpURLConnection conn = null;
        try {
            String clean = path;
            if (clean.startsWith("/")) clean = clean.substring(1);
            URL url = new URL(DB_URL + "/" + clean + ".json?auth=" + URLEncoder.encode(idToken, "UTF-8"));
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod(method);
            conn.setRequestProperty("Accept", "application/json");
            if (payload != null) {
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = payload.toString().getBytes("UTF-8");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = conn.getOutputStream();
                os.write(bytes);
                os.close();
            }
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(is);
            if (code < 200 || code >= 300) {
                String msg = errorMessage(text, "HTTP_" + code);
                throw new ApiException(msg, msg, code);
            }
            if (text == null || text.trim().isEmpty() || "null".equals(text.trim())) return null;
            try {
                return new JSONObject(text);
            } catch (Exception e) {
                return null;
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static JSONObject dbGet(String path, String idToken) throws IOException, ApiException {
        return dbRequest("GET", path, idToken, null);
    }

    public static void dbPut(String path, String idToken, JSONObject value) throws IOException, ApiException {
        dbRequest("PUT", path, idToken, value == null ? new JSONObject() : value);
    }

    /** update() equivalent (merge fields). */
    public static void dbPatch(String path, String idToken, JSONObject value) throws IOException, ApiException {
        dbRequest("PATCH", path, idToken, value == null ? new JSONObject() : value);
    }

    /** push() equivalent. Returns the generated push id (name). */
    public static String dbPost(String path, String idToken, JSONObject value) throws IOException, ApiException {
        JSONObject r = dbRequest("POST", path, idToken, value == null ? new JSONObject() : value);
        return r == null ? "" : r.optString("name", "");
    }

    public static void dbDelete(String path, String idToken) throws IOException, ApiException {
        dbRequest("DELETE", path, idToken, null);
    }
}
