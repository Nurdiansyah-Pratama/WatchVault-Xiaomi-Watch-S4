package com.watchvault.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class VaultStore {
    private static final String TAG = "WatchVaultStore";
    public static final int OUT_SIZE = 320;
    public static final int MAX_ITEMS = 20;

    public static final class VaultItem {
        public String id;
        public String title;
        public String category; // "QRIS", "TIKET", "FOTO"
        public boolean isQr;
        public float zoom;      // 1.0f .. 2.2f
        public int rev;
        public String cloudUrl;
        public int sizeBytes;
        public long createdAt;

        public JSONObject toJson(boolean includeCloud) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("title", title);
                o.put("category", category);
                o.put("isQr", isQr);
                o.put("zoom", zoom);
                o.put("rev", rev);
                if (includeCloud) o.put("cloudUrl", cloudUrl != null ? cloudUrl : "");
                o.put("sizeBytes", sizeBytes);
                o.put("createdAt", createdAt);
            } catch (Throwable ignored) {}
            return o;
        }

        public static VaultItem fromJson(JSONObject o) {
            VaultItem it = new VaultItem();
            it.id = o.optString("id", "");
            it.title = o.optString("title", "QR / Foto");
            it.category = o.optString("category", "QRIS");
            it.isQr = o.optBoolean("isQr", true);
            it.zoom = (float) o.optDouble("zoom", 1.0);
            it.rev = o.optInt("rev", 1);
            it.cloudUrl = o.optString("cloudUrl", "");
            it.sizeBytes = o.optInt("sizeBytes", 0);
            it.createdAt = o.optLong("createdAt", System.currentTimeMillis());
            return it;
        }
    }

    private static final Object LOCK = new Object();
    private static File vaultDir;
    private static File indexFile;
    private static final List<VaultItem> items = new ArrayList<>();
    private static int manifestRev = 1;
    private static boolean initialized = false;

    public static volatile boolean serverRunning = false;
    public static volatile boolean cloudOk = false;
    public static volatile String cloudStatus = "Menyiapkan sync...";
    public static volatile long lastWatchSyncMs = 0L;
    public static volatile Runnable onStateChanged = null;

    private static final ExecutorService netExec = Executors.newSingleThreadExecutor();

    public static void init(Context ctx) {
        synchronized (LOCK) {
            if (initialized) return;
            vaultDir = new File(ctx.getFilesDir(), "vault");
            if (!vaultDir.exists()) vaultDir.mkdirs();
            indexFile = new File(vaultDir, "index.json");
            loadFromDiskLocked();
            initialized = true;
        }
        syncManifestToCloudAsync();
    }

    private static void loadFromDiskLocked() {
        items.clear();
        if (!indexFile.exists()) return;
        try {
            byte[] data = readFileBytes(indexFile);
            if (data == null || data.length == 0) return;
            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
            manifestRev = root.optInt("manifestRev", 1);
            JSONArray arr = root.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    VaultItem it = VaultItem.fromJson(arr.getJSONObject(i));
                    if (it.id != null && !it.id.isEmpty() && getImageFile(it.id).exists()) {
                        items.add(it);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "loadFromDisk failed: " + t.getMessage());
        }
    }

    private static void saveToDiskLocked() {
        try {
            JSONObject root = new JSONObject();
            root.put("manifestRev", manifestRev);
            JSONArray arr = new JSONArray();
            for (VaultItem it : items) {
                arr.put(it.toJson(true));
            }
            root.put("items", arr);
            FileOutputStream fos = new FileOutputStream(indexFile);
            fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
        } catch (Throwable t) {
            Log.e(TAG, "saveToDisk failed: " + t.getMessage());
        }
    }

    public static File getImageFile(String id) {
        return new File(vaultDir, id + ".jpg");
    }

    public static File getOriginalFile(String id) {
        return new File(vaultDir, id + "_orig.jpg");
    }

    public static byte[] getImageBytes(String id) {
        if (id == null || id.contains("..") || id.contains("/")) return null;
        File f = getImageFile(id);
        if (!f.exists()) return null;
        return readFileBytes(f);
    }

    public static Bitmap loadThumbnail(String id) {
        File f = getImageFile(id);
        if (!f.exists()) return null;
        return BitmapFactory.decodeFile(f.getAbsolutePath());
    }

    public static Bitmap loadOriginalOrProcessed(String id) {
        File orig = getOriginalFile(id);
        if (orig.exists()) {
            Bitmap b = BitmapFactory.decodeFile(orig.getAbsolutePath());
            if (b != null) return b;
        }
        return loadThumbnail(id);
    }

    public static Bitmap decodeUriSafely(Context ctx, Uri uri) {
        try {
            InputStream is1 = ctx.getContentResolver().openInputStream(uri);
            if (is1 == null) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(is1, null, opts);
            is1.close();

            int maxDim = Math.max(opts.outWidth, opts.outHeight);
            int sample = 1;
            while (maxDim / sample > 1280) {
                sample *= 2;
            }

            InputStream is2 = ctx.getContentResolver().openInputStream(uri);
            if (is2 == null) return null;
            BitmapFactory.Options opts2 = new BitmapFactory.Options();
            opts2.inSampleSize = sample;
            opts2.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeStream(is2, null, opts2);
            is2.close();
            return bmp;
        } catch (Throwable t) {
            Log.e(TAG, "decodeUriSafely error: " + t.getMessage());
            return null;
        }
    }

    // Renders crisp 320x320 square optimized for Xiaomi Watch S4 round AMOLED!
    // isQr=true: white quiet-zone padding + sharp high-contrast fit/crop so barcode scanners read effortlessly.
    // isQr=false: edge-to-edge center-crop photo.
    public static Bitmap renderForWatch(Bitmap src, boolean isQr, float zoom) {
        if (src == null) return null;
        float z = Math.max(1.0f, Math.min(2.5f, zoom));
        Bitmap out = Bitmap.createBitmap(OUT_SIZE, OUT_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(isQr ? Color.WHITE : Color.BLACK);

        int pad = isQr ? 14 : 0;
        int inner = OUT_SIZE - pad * 2;
        int sw = src.getWidth();
        int sh = src.getHeight();
        int minSide = Math.min(sw, sh);

        Rect srcRect;
        RectF dstRect;

        if (isQr && z <= 1.05f) {
            // Fit entire image inside white card (unless very tall phone screenshot -> center square!)
            float aspect = (float) Math.max(sw, sh) / (float) Math.max(1, minSide);
            if (aspect > 1.35f) {
                // Tall screenshot (e.g., GoPay/BCA QRIS screenshot): crop central square so QR isn't tiny!
                int sq = minSide;
                int sx = (sw - sq) / 2;
                int sy = (sh - sq) / 2;
                srcRect = new Rect(sx, sy, sx + sq, sy + sq);
                dstRect = new RectF(pad, pad, pad + inner, pad + inner);
            } else {
                // Already roughly square QR/ticket: preserve whole quiet zone!
                float scale = Math.min((float) inner / sw, (float) inner / sh);
                float dw = sw * scale;
                float dh = sh * scale;
                float left = (OUT_SIZE - dw) / 2f;
                float top = (OUT_SIZE - dh) / 2f;
                srcRect = new Rect(0, 0, sw, sh);
                dstRect = new RectF(left, top, left + dw, top + dh);
            }
        } else {
            // Center square crop with zoom factor (1.0x .. 2.5x)
            int cropSide = Math.max(32, Math.round(minSide / z));
            int sx = (sw - cropSide) / 2;
            int sy = (sh - cropSide) / 2;
            srcRect = new Rect(sx, sy, sx + cropSide, sy + cropSide);
            dstRect = new RectF(pad, pad, pad + inner, pad + inner);
        }

        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        canvas.drawBitmap(src, srcRect, dstRect, p);
        return out;
    }

    public static VaultItem addItem(Bitmap originalBmp, String title, String category, boolean isQr, float zoom) {
        if (originalBmp == null) return null;
        String id = "v" + Long.toString(System.currentTimeMillis(), 36);
        String cleanTitle = (title == null || title.trim().isEmpty()) ? (category + " Baru") : title.trim();
        if (cleanTitle.length() > 26) cleanTitle = cleanTitle.substring(0, 26);

        Bitmap rendered = renderForWatch(originalBmp, isQr, zoom);
        byte[] jpg = compressJpeg(rendered, isQr ? 92 : 84);
        byte[] origJpg = compressJpeg(downscaleMax(originalBmp, 960), 88);

        final VaultItem item = new VaultItem();
        item.id = id;
        item.title = cleanTitle;
        item.category = (category == null || category.isEmpty()) ? "QRIS" : category;
        item.isQr = isQr;
        item.zoom = zoom;
        item.rev = 1;
        item.cloudUrl = "";
        item.sizeBytes = jpg.length;
        item.createdAt = System.currentTimeMillis();

        synchronized (LOCK) {
            writeFileBytes(getImageFile(id), jpg);
            writeFileBytes(getOriginalFile(id), origJpg);
            items.add(0, item); // Newest at top!
            while (items.size() > MAX_ITEMS) {
                VaultItem dropped = items.remove(items.size() - 1);
                getImageFile(dropped.id).delete();
                getOriginalFile(dropped.id).delete();
            }
            manifestRev++;
            saveToDiskLocked();
        }
        notifyUi();
        uploadItemAndSyncAsync(item, jpg);
        return item;
    }

    public static void updateItem(String id, Bitmap sourceBmp, String title, String category, boolean isQr, float zoom) {
        byte[] newJpg = null;
        VaultItem target = null;
        synchronized (LOCK) {
            for (VaultItem it : items) {
                if (it.id.equals(id)) {
                    target = it;
                    break;
                }
            }
            if (target == null) return;
            String cleanTitle = (title == null || title.trim().isEmpty()) ? target.title : title.trim();
            if (cleanTitle.length() > 26) cleanTitle = cleanTitle.substring(0, 26);
            boolean visualChanged = (target.isQr != isQr) || (Math.abs(target.zoom - zoom) > 0.02f);
            target.title = cleanTitle;
            target.category = (category == null || category.isEmpty()) ? target.category : category;
            target.isQr = isQr;
            target.zoom = zoom;
            if (visualChanged && sourceBmp != null) {
                Bitmap rendered = renderForWatch(sourceBmp, isQr, zoom);
                newJpg = compressJpeg(rendered, isQr ? 92 : 84);
                writeFileBytes(getImageFile(id), newJpg);
                target.sizeBytes = newJpg.length;
                target.rev++;
                target.cloudUrl = "";
            }
            manifestRev++;
            saveToDiskLocked();
        }
        notifyUi();
        if (newJpg != null) {
            uploadItemAndSyncAsync(target, newJpg);
        } else {
            syncManifestToCloudAsync();
        }
    }

    public static void moveItem(String id, int delta) {
        synchronized (LOCK) {
            int idx = -1;
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id.equals(id)) { idx = i; break; }
            }
            if (idx < 0) return;
            int dst = idx + delta;
            if (dst < 0 || dst >= items.size()) return;
            VaultItem it = items.remove(idx);
            items.add(dst, it);
            manifestRev++;
            saveToDiskLocked();
        }
        notifyUi();
        syncManifestToCloudAsync();
    }

    public static void deleteItem(String id) {
        synchronized (LOCK) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id.equals(id)) {
                    items.remove(i);
                    break;
                }
            }
            getImageFile(id).delete();
            getOriginalFile(id).delete();
            manifestRev++;
            saveToDiskLocked();
        }
        notifyUi();
        syncManifestToCloudAsync();
    }

    public static List<VaultItem> getItemsSnapshot() {
        synchronized (LOCK) {
            return new ArrayList<>(items);
        }
    }

    public static int getManifestRev() {
        synchronized (LOCK) {
            return manifestRev;
        }
    }

    public static String buildManifestJson() {
        JSONObject root = new JSONObject();
        try {
            synchronized (LOCK) {
                root.put("rev", manifestRev);
                root.put("port", VaultConfig.PORT);
                JSONArray ipsArr = new JSONArray();
                for (String ip : getLocalIpv4s()) ipsArr.put(ip);
                root.put("ips", ipsArr);
                JSONArray arr = new JSONArray();
                for (VaultItem it : items) {
                    JSONObject o = new JSONObject();
                    o.put("id", it.id);
                    o.put("title", it.title);
                    o.put("category", it.category);
                    o.put("isQr", it.isQr);
                    o.put("rev", it.rev);
                    o.put("cloudUrl", it.cloudUrl != null ? it.cloudUrl : "");
                    arr.put(o);
                }
                root.put("items", arr);
            }
        } catch (Throwable ignored) {}
        return root.toString();
    }

    public static void uploadItemAndSyncAsync(final VaultItem item, final byte[] jpgBytes) {
        netExec.execute(new Runnable() {
            @Override
            public void run() {
                cloudStatus = "Mengunggah cadangan cloud...";
                notifyUi();
                String url = uploadToLitterbox(jpgBytes, item.id + ".jpg");
                if (url != null && url.startsWith("https://")) {
                    synchronized (LOCK) {
                        for (VaultItem it : items) {
                            if (it.id.equals(item.id)) {
                                it.cloudUrl = url;
                                break;
                            }
                        }
                        saveToDiskLocked();
                    }
                }
                pushManifestNow();
            }
        });
    }

    public static void syncManifestToCloudAsync() {
        netExec.execute(new Runnable() {
            @Override
            public void run() {
                // Ensure any item missing cloudUrl gets uploaded for cloud fallback
                List<VaultItem> snap = getItemsSnapshot();
                for (VaultItem it : snap) {
                    if (it.cloudUrl == null || it.cloudUrl.isEmpty()) {
                        byte[] bytes = getImageBytes(it.id);
                        if (bytes != null && bytes.length > 0) {
                            String url = uploadToLitterbox(bytes, it.id + ".jpg");
                            if (url != null && url.startsWith("https://")) {
                                synchronized (LOCK) {
                                    for (VaultItem cur : items) {
                                        if (cur.id.equals(it.id)) {
                                            cur.cloudUrl = url;
                                            break;
                                        }
                                    }
                                    saveToDiskLocked();
                                }
                            }
                        }
                    }
                }
                pushManifestNow();
            }
        });
    }

    private static void pushManifestNow() {
        HttpURLConnection conn = null;
        try {
            String json = buildManifestJson();
            conn = (HttpURLConnection) new URL(VaultConfig.RELAY_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "text/plain");
            conn.setRequestProperty("User-Agent", "WatchVault/1.0");
            byte[] payload = json.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(payload.length);
            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            cloudOk = (code >= 200 && code < 300);
            cloudStatus = cloudOk ? "Siap Sync (Direct + Cloud OK)" : "Direct OK · Cloud HTTP " + code;
            Log.i(TAG, "Manifest push -> HTTP " + code);
        } catch (Throwable t) {
            cloudOk = false;
            cloudStatus = "Direct HP OK · Cloud offline";
            Log.w(TAG, "Manifest push failed: " + t.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
            notifyUi();
        }
    }

    private static String uploadToLitterbox(byte[] imgBytes, String filename) {
        HttpURLConnection conn = null;
        try {
            String boundary = "----WatchVault" + System.currentTimeMillis();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            String head = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"reqtype\"\r\n\r\nfileupload\r\n"
                    + "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"time\"\r\n\r\n72h\r\n"
                    + "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"fileToUpload\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: image/jpeg\r\n\r\n";
            String tail = "\r\n--" + boundary + "--\r\n";
            body.write(head.getBytes(StandardCharsets.UTF_8));
            body.write(imgBytes);
            body.write(tail.getBytes(StandardCharsets.UTF_8));
            byte[] payload = body.toByteArray();

            conn = (HttpURLConnection) new URL(VaultConfig.CLOUD_UPLOAD_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setRequestProperty("User-Agent", "WatchVault/1.0");
            conn.setFixedLengthStreamingMode(payload.length);
            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                String resp = sb.toString().trim();
                if (resp.startsWith("https://")) {
                    Log.i(TAG, "Cloud image uploaded: " + resp);
                    return resp;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Cloud upload failed: " + t.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        return "";
    }

    public static List<String> getLocalIpv4s() {
        List<String> wifi = new ArrayList<>();
        List<String> other = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                String name = nif.getName() != null ? nif.getName().toLowerCase() : "";
                if (name.startsWith("dummy") || name.startsWith("ap")) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String ip = addr.getHostAddress();
                        if (ip != null && !ip.isEmpty()) {
                            if (name.startsWith("wlan")) wifi.add(ip);
                            else other.add(ip);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        wifi.addAll(other);
        return wifi;
    }

    public static void markWatchSynced() {
        lastWatchSyncMs = System.currentTimeMillis();
        notifyUi();
    }

    private static void notifyUi() {
        Runnable cb = onStateChanged;
        if (cb != null) cb.run();
    }

    private static Bitmap downscaleMax(Bitmap bmp, int maxSide) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int m = Math.max(w, h);
        if (m <= maxSide) return bmp;
        float s = (float) maxSide / m;
        Matrix mat = new Matrix();
        mat.postScale(s, s);
        return Bitmap.createBitmap(bmp, 0, 0, w, h, mat, true);
    }

    private static byte[] compressJpeg(Bitmap bmp, int quality) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos);
        return baos.toByteArray();
    }

    private static byte[] readFileBytes(File f) {
        try {
            FileInputStream fis = new FileInputStream(f);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) baos.write(buf, 0, n);
            fis.close();
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeFileBytes(File f, byte[] data) {
        try {
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(data);
            fos.flush();
            fos.close();
        } catch (Throwable t) {
            Log.e(TAG, "writeFileBytes failed: " + t.getMessage());
        }
    }
}
