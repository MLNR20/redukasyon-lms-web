package com.mycompany.lms_redukasyon.storage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Keeps uploaded images in a Docker container instead of the database. The container runs an
 * S3-compatible object store (SeaweedFS, see {@code docker-compose.yml}); this class talks to it over
 * HTTP with AWS Signature V4, using only the JDK so the WAR gets no new libraries. Any other
 * S3-compatible service (MinIO, AWS S3, Cloudflare R2, ...) works if you change the settings below.
 *
 * <p>Settings: environment variable or -D system property.
 * <ul>
 *   <li>{@code LMS_STORAGE_ACCESS_KEY} and {@code LMS_STORAGE_SECRET_KEY}: required. Without them
 *       {@link #isConfigured()} is false and uploads are refused (nothing falls back to the database).</li>
 *   <li>{@code LMS_STORAGE_ENDPOINT}: default {@code http://127.0.0.1:8333}.</li>
 *   <li>{@code LMS_STORAGE_BUCKET}: default {@code lms-images}; created on the first upload if missing.</li>
 * </ul>
 * Object names are made by the server (never from user input) and are checked again here.
 */
public final class ImageStorage {

    /** An object read back from the container. */
    public static final class Stored {
        public final byte[] data;
        public final String contentType;

        Stored(byte[] data, String contentType) {
            this.data = data;
            this.contentType = contentType;
        }
    }

    private static final String REGION = "us-east-1"; // MinIO's default; the value only has to match on both sides
    private static final Pattern SAFE_KEY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9/_-]{0,98}");
    private static final Pattern SAFE_BUCKET = Pattern.compile("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]");
    private static final DateTimeFormatter AMZ_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final int MAX_RESPONSE_BYTES = 20 * 1024 * 1024;

    private static volatile boolean bucketReady;

    private ImageStorage() {
    }

    public static boolean isConfigured() {
        return setting("LMS_STORAGE_ACCESS_KEY") != null && setting("LMS_STORAGE_SECRET_KEY") != null;
    }

    /** Stores (or overwrites) an object. */
    public static void put(String key, byte[] data, String contentType) throws IOException {
        checkKey(key);
        ensureBucket();
        Response r = send("PUT", objectPath(key), data, contentType);
        if (r.status != 200) {
            throw new IOException("Image storage refused the upload (HTTP " + r.status + ").");
        }
    }

    /** Reads an object, or null if it does not exist. */
    public static Stored get(String key) throws IOException {
        checkKey(key);
        Response r = send("GET", objectPath(key), null, null);
        if (r.status == 404) {
            return null;
        }
        if (r.status != 200) {
            throw new IOException("Image storage could not read the image (HTTP " + r.status + ").");
        }
        return new Stored(r.body, r.contentType);
    }

    /** Removes an object. A missing object is not an error. */
    public static void delete(String key) throws IOException {
        checkKey(key);
        Response r = send("DELETE", objectPath(key), null, null);
        if (r.status != 204 && r.status != 200 && r.status != 404) {
            throw new IOException("Image storage could not delete the image (HTTP " + r.status + ").");
        }
    }

    // ------------------------------------------------------------------ plumbing

    private static void ensureBucket() throws IOException {
        if (bucketReady) {
            return;
        }
        Response r = send("PUT", "/" + bucket(), null, null);
        // 200 = created, 409 = it already exists (and is ours)
        if (r.status != 200 && r.status != 409) {
            throw new IOException("Image storage could not create the bucket (HTTP " + r.status + ").");
        }
        bucketReady = true;
    }

    private static final class Response {
        int status;
        byte[] body = new byte[0];
        String contentType;
    }

    private static Response send(String method, String path, byte[] body, String contentType) throws IOException {
        String accessKey = setting("LMS_STORAGE_ACCESS_KEY");
        String secretKey = setting("LMS_STORAGE_SECRET_KEY");
        if (accessKey == null || secretKey == null) {
            throw new IOException("Image storage is not configured.");
        }
        URL url = new URL(endpoint() + path);
        String host = url.getHost() + (url.getPort() == -1 ? "" : ":" + url.getPort());
        byte[] payload = body == null ? new byte[0] : body;
        String payloadHash = hex(sha256(payload));
        String amzDate = AMZ_DATE.format(Instant.now());
        String day = amzDate.substring(0, 8);
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";

        String canonicalRequest = method + "\n" + path + "\n" + "\n"
                + "host:" + host + "\n"
                + "x-amz-content-sha256:" + payloadHash + "\n"
                + "x-amz-date:" + amzDate + "\n"
                + "\n" + signedHeaders + "\n" + payloadHash;
        String scope = day + "/" + REGION + "/s3/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n"
                + hex(sha256(canonicalRequest.getBytes(StandardCharsets.UTF_8)));

        byte[] signingKey = hmac(hmac(hmac(hmac(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), day),
                REGION), "s3"), "aws4_request");
        String signature = hex(hmac(signingKey, stringToSign));

        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(5_000);
            conn.setReadTimeout(30_000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("x-amz-date", amzDate);
            conn.setRequestProperty("x-amz-content-sha256", payloadHash);
            conn.setRequestProperty("Authorization", "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + scope
                    + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature);
            if (body != null) {
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(payload.length);
                if (contentType != null) {
                    conn.setRequestProperty("Content-Type", contentType);
                }
                conn.getOutputStream().write(payload);
            }
            Response r = new Response();
            r.status = conn.getResponseCode();
            r.contentType = conn.getContentType();
            InputStream in = r.status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (in != null) {
                r.body = readLimited(in);
            }
            return r;
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] readLimited(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = stream.read(buffer)) != -1) {
                if (out.size() + n > MAX_RESPONSE_BYTES) {
                    throw new IOException("Image storage answered with too much data.");
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static String objectPath(String key) {
        return "/" + bucket() + "/" + key;
    }

    private static void checkKey(String key) {
        if (key == null || !SAFE_KEY.matcher(key).matches() || key.contains("//") || key.contains("..")) {
            throw new IllegalArgumentException("Bad storage key.");
        }
    }

    private static String bucket() {
        String name = setting("LMS_STORAGE_BUCKET");
        if (name == null) {
            return "lms-images";
        }
        if (!SAFE_BUCKET.matcher(name).matches()) {
            throw new IllegalStateException("LMS_STORAGE_BUCKET is not a valid bucket name.");
        }
        return name;
    }

    private static String endpoint() {
        String value = setting("LMS_STORAGE_ENDPOINT");
        if (value == null) {
            return "http://127.0.0.1:8333";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String setting(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isEmpty()) {
            value = System.getenv(name);
        }
        return (value == null || value.isEmpty()) ? null : value;
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }
}
