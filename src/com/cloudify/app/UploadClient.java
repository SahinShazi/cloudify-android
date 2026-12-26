package com.cloudify.app;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * ImgBB + Cloudinary multipart uploads, streaming the picked file from its
 * content Uri (no full-file byte[] in memory). Signing matches the web app:
 * Cloudinary signature = SHA1("timestamp=<ts>" + apiSecret),
 * destroy signature    = SHA1("public_id=<id>&timestamp=<ts>" + apiSecret).
 */
public final class UploadClient {

    public static class UploadRecord {
        public String provider = "";
        public String url = "";
        public String thumb = "";
        public String display = "";
        public String deleteUrl = null;
        public String publicId = null;
        public String resourceType = null;
        public String format = null;
    }

    private UploadClient() {}

    public static String sha1Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static String fileExt(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1);
    }

    private static class Field {
        final String name, value;
        Field(String n, String v) { name = n; value = v; }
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

    /** POST multipart/form-data. If fileIn != null it is streamed as fileField. */
    private static JSONObject postMultipart(String urlStr, String fileField, String fileName,
                                              String mime, InputStream fileIn, List<Field> fields)
            throws IOException {
        String boundary = "----CloudifyBoundary" + System.currentTimeMillis() + Long.toHexString(System.nanoTime());
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(30000);
            conn.setReadTimeout(300000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setRequestProperty("Accept", "application/json");
            conn.setChunkedStreamingMode(8192);
            OutputStream os = conn.getOutputStream();
            String crlf = "\r\n";
            if (fields != null) {
                for (Field f : fields) {
                    os.write(("--" + boundary + crlf).getBytes("UTF-8"));
                    os.write(("Content-Disposition: form-data; name=\"" + f.name + "\"" + crlf + crlf).getBytes("UTF-8"));
                    os.write(f.value.getBytes("UTF-8"));
                    os.write(crlf.getBytes("UTF-8"));
                }
            }
            if (fileIn != null) {
                String safeName = (fileName == null || fileName.isEmpty()) ? "file" : fileName.replace("\"", "_");
                String safeMime = (mime == null || mime.isEmpty()) ? "application/octet-stream" : mime;
                os.write(("--" + boundary + crlf).getBytes("UTF-8"));
                os.write(("Content-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + safeName + "\"" + crlf).getBytes("UTF-8"));
                os.write(("Content-Type: " + safeMime + crlf + crlf).getBytes("UTF-8"));
                byte[] buf = new byte[8192];
                int n;
                while ((n = fileIn.read(buf)) != -1) os.write(buf, 0, n);
                fileIn.close();
                os.write(crlf.getBytes("UTF-8"));
            }
            os.write(("--" + boundary + "--" + crlf).getBytes("UTF-8"));
            os.close();
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(is);
            if (text == null || text.trim().isEmpty()) return new JSONObject();
            try {
                return new JSONObject(text);
            } catch (Exception e) {
                throw new IOException("Bad JSON response (HTTP " + code + ")");
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Web: fetch POST https://api.imgbb.com/1/upload?key=... with form field "image". */
    public static UploadRecord uploadToImgbb(InputStream in, String fileName, String mime, String apiKey)
            throws IOException {
        JSONObject data = postMultipart(
                "https://api.imgbb.com/1/upload?key=" + apiKey,
                "image", fileName, mime, in, null);
        if (!data.optBoolean("success", false)) return null;
        JSONObject d = data.optJSONObject("data");
        if (d == null) return null;
        UploadRecord r = new UploadRecord();
        r.provider = "imgbb";
        JSONObject image = d.optJSONObject("image");
        String url = image != null ? image.optString("url", "") : d.optString("url", "");
        JSONObject thumb = d.optJSONObject("thumb");
        r.url = url;
        r.thumb = thumb != null ? thumb.optString("url", url) : url;
        String display = d.optString("display_url", "");
        r.display = display.isEmpty() ? url : display;
        String del = d.optString("delete_url", null);
        r.deleteUrl = (del == null || del.isEmpty() || "null".equals(del)) ? null : del;
        if (r.url == null || r.url.isEmpty()) return null;
        return r;
    }

    /** Web: signed POST https://api.cloudinary.com/v1_1/<cloud>/auto/upload. */
    public static UploadRecord uploadToCloudinary(InputStream in, String fileName, String mime,
                                                  String cloudName, String apiKey, String apiSecret)
            throws IOException {
        long timestamp = System.currentTimeMillis() / 1000L;
        String signature = sha1Hex("timestamp=" + timestamp + apiSecret);
        List<Field> fields = new ArrayList<Field>();
        fields.add(new Field("api_key", apiKey));
        fields.add(new Field("timestamp", String.valueOf(timestamp)));
        fields.add(new Field("signature", signature));
        JSONObject data = postMultipart(
                "https://api.cloudinary.com/v1_1/" + cloudName + "/auto/upload",
                "file", fileName, mime, in, fields);
        String secureUrl = data.optString("secure_url", "");
        if (secureUrl.isEmpty()) return null;
        UploadRecord r = new UploadRecord();
        r.provider = "cloudinary";
        r.url = secureUrl;
        r.display = secureUrl;
        String thumbUrl = secureUrl;
        String resourceType = data.optString("resource_type", "");
        if ("video".equals(resourceType)) {
            thumbUrl = secureUrl.replaceAll("\\.[^/.]+$", ".jpg");
        }
        r.thumb = thumbUrl;
        r.publicId = data.optString("public_id", null);
        r.resourceType = resourceType.isEmpty() ? null : resourceType;
        String format = data.optString("format", "");
        r.format = format.isEmpty() ? fileExt(fileName) : format;
        return r;
    }

    /** Web deleteItem cloudinary branch: signed POST .../<resourceType>/destroy. */
    public static void destroyCloudinary(String publicId, String resourceType,
                                         String cloudName, String apiKey, String apiSecret)
            throws IOException {
        long timestamp = System.currentTimeMillis() / 1000L;
        String signature = sha1Hex("public_id=" + publicId + "&timestamp=" + timestamp + apiSecret);
        List<Field> fields = new ArrayList<Field>();
        fields.add(new Field("public_id", publicId));
        fields.add(new Field("api_key", apiKey));
        fields.add(new Field("timestamp", String.valueOf(timestamp)));
        fields.add(new Field("signature", signature));
        String rt = (resourceType == null || resourceType.isEmpty()) ? "image" : resourceType;
        postMultipart("https://api.cloudinary.com/v1_1/" + cloudName + "/" + rt + "/destroy",
                null, null, null, null, fields);
    }

    /** Web deleteItem imgbb branch: GET deleteUrl. */
    public static void fetchDeleteUrl(String deleteUrl) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(deleteUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("GET");
            conn.getResponseCode();
            InputStream is = conn.getErrorStream();
            if (is != null) is.close();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
