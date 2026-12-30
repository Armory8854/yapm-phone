package yapm.phone;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONException;
import org.json.JSONObject;

/** Talks to YAPM. The addresses are described in YAPM's API.md */
class Api {
    static final int TIMEOUT = 8000;

    /** YAPM answered, but said no */
    static class Refused extends IOException {
        final int status;

        Refused(int status, String reason) {
            super(reason);
            this.status = status;
        }
    }

    interface Progress {
        /** Return false to stop */
        boolean at(long done, long total);
    }

    volatile String address = "";
    volatile String key = "";
    /** From the last answer to get() */
    String etag = "";

    boolean isLoggedIn() {
        return !key.isEmpty();
    }

    /** People type 192.168.1.20:8000, without the http part */
    static String cleanAddress(String typed) {
        String address = typed.trim().replaceAll("/+$", "");
        if (address.isEmpty()) return "";
        return address.contains("://") ? address : "http://" + address;
    }

    String get(String path) throws IOException {
        return send("GET", path, null, "");
    }

    /** Null if nothing changed since the answer with this etag */
    String getIfChanged(String path, String oldTag) throws IOException {
        return send("GET", path, null, oldTag);
    }

    String post(String path, JSONObject body) throws IOException {
        return send("POST", path, body, "");
    }

    String delete(String path) throws IOException {
        return send("DELETE", path, null, "");
    }

    private String send(String method, String path, JSONObject body, String oldTag) throws IOException {
        HttpURLConnection connection = open(address + path, true);
        try {
            connection.setRequestMethod(method);
            if (!oldTag.isEmpty()) connection.setRequestProperty("If-None-Match", oldTag);
            if (body != null) {
                byte[] bytes = body.toString().getBytes("UTF-8");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = connection.getResponseCode();
            if (status == 304) return null;
            check(connection, status);
            String tag = connection.getHeaderField("ETag");
            etag = tag == null ? "" : tag;
            return readText(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    /** Saves a file. It only gets its real name when it is complete */
    void download(String link, File file, Progress progress) throws IOException {
        // The key is only for YAPM. Audio links have their own, and can lead to other servers
        boolean withKey = !link.contains("key=");
        String url = address + link;
        HttpURLConnection connection = null;
        File part = new File(file.getPath() + ".part");
        try {
            int status = 0;
            for (int step = 0; step < 8; step++) {
                connection = open(url, withKey);
                status = connection.getResponseCode();
                String next = connection.getHeaderField("Location");
                if (status < 300 || status >= 400 || next == null) break;
                // Android doesn't go from http to https by itself
                url = new URL(new URL(url), next).toString();
                connection.disconnect();
                withKey = false;
            }
            check(connection, status);
            long total = connection.getContentLengthLong();
            long done = 0;
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[64 * 1024];
                for (int count; (count = in.read(buffer)) != -1; ) {
                    out.write(buffer, 0, count);
                    done += count;
                    if (progress != null && !progress.at(done, total)) throw new IOException("Stopped");
                }
            }
            if (total >= 0 && done != total) throw new IOException("The connection was lost");
            if (!part.renameTo(file)) throw new IOException("Could not save the file");
        } finally {
            part.delete();
            if (connection != null) connection.disconnect();
        }
    }

    private HttpURLConnection open(String url, boolean withKey) throws IOException {
        HttpURLConnection connection;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
        } catch (ClassCastException | IllegalArgumentException e) {
            throw new IOException("That is not a web address");
        }
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT * 2);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "YAPM phone");
        if (withKey && isLoggedIn()) connection.setRequestProperty("Authorization", "Bearer " + key);
        return connection;
    }

    private static void check(HttpURLConnection connection, int status) throws IOException {
        if (status >= 200 && status < 300) return;
        String reason = "";
        try (InputStream in = connection.getErrorStream()) {
            if (in != null) reason = new JSONObject(readText(in)).optString("error");
        } catch (JSONException e) {
            // Something else than YAPM answered
        }
        throw new Refused(status, reason.isEmpty() ? "The server said no (" + status + ")" : reason);
    }

    static String readText(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        for (int count; (count = in.read(buffer)) != -1; ) out.write(buffer, 0, count);
        return out.toString("UTF-8");
    }
}
