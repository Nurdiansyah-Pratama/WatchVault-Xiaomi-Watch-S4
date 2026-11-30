package com.watchvault.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class VaultHttpService extends Service {
    private static final String TAG = "WatchVaultHttp";
    private static final String CHANNEL_ID = "watchvault_service_channel";
    private static final int NOTIF_ID = 7082;

    private ServerSocket serverSocket;
    private volatile boolean running = false;

    @Override
    public void onCreate() {
        super.onCreate();
        VaultStore.init(getApplicationContext());
        startForegroundNotification();
        startHttpServer();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!running) {
            startHttpServer();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        Log.w(TAG, "FGS timeout reached, stopping gracefully");
        stopSelf(startId);
    }

    @Override
    public void onDestroy() {
        running = false;
        VaultStore.serverRunning = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "WatchVault Sync", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Server lokal untuk sinkronisasi QR & foto ke Xiaomi Watch S4");
            nm.createNotificationChannel(ch);
        }
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE);

        Notification notif = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("WatchVault Siap Sinkron")
                .setContentText("Menyajikan QR & foto langsung ke Xiaomi Watch S4 (port " + VaultConfig.PORT + ")")
                .setSmallIcon(android.R.drawable.ic_menu_gallery)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();

        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Throwable t) {
            Log.w(TAG, "startForeground skipped safely: " + t.getMessage());
            stopSelf();
        }
    }

    private void startHttpServer() {
        running = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    serverSocket = new ServerSocket(VaultConfig.PORT, 16, InetAddress.getByName("0.0.0.0"));
                    serverSocket.setReuseAddress(true);
                    VaultStore.serverRunning = true;
                    Log.i(TAG, "WatchVault HTTP listening on port " + VaultConfig.PORT);
                    while (running) {
                        final Socket client = serverSocket.accept();
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                handleClient(client);
                            }
                        }, "VaultClient").start();
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "VaultHttp stopped: " + t.getMessage());
                } finally {
                    VaultStore.serverRunning = false;
                }
            }
        }, "VaultHttpThread").start();
    }

    private void handleClient(Socket client) {
        try {
            client.setSoTimeout(5000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            String reqLine = reader.readLine();
            String path = "/manifest";
            if (reqLine != null) {
                String[] parts = reqLine.split(" ");
                if (parts.length >= 2) path = parts[1];
            }
            int qIdx = path.indexOf('?');
            if (qIdx >= 0) path = path.substring(0, qIdx);
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {}

            OutputStream out = client.getOutputStream();
            if (path.startsWith("/img/")) {
                String fname = path.substring(5);
                if (fname.endsWith(".jpg")) fname = fname.substring(0, fname.length() - 4);
                byte[] jpg = VaultStore.getImageBytes(fname);
                if (jpg != null && jpg.length > 0) {
                    VaultStore.markWatchSynced();
                    String headers = "HTTP/1.1 200 OK\r\n"
                            + "Content-Type: image/jpeg\r\n"
                            + "Access-Control-Allow-Origin: *\r\n"
                            + "Cache-Control: no-store\r\n"
                            + "Content-Length: " + jpg.length + "\r\n"
                            + "Connection: close\r\n\r\n";
                    out.write(headers.getBytes(StandardCharsets.US_ASCII));
                    out.write(jpg);
                    out.flush();
                } else {
                    String resp = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                    out.write(resp.getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                }
                return;
            }

            String body;
            if (path.startsWith("/ping")) {
                body = "{\"ok\":true,\"service\":\"WatchVault\",\"port\":" + VaultConfig.PORT
                        + ",\"count\":" + VaultStore.getItemsSnapshot().size() + "}";
            } else {
                VaultStore.markWatchSynced();
                body = VaultStore.buildManifestJson();
            }

            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            String headers = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: application/json; charset=utf-8\r\n"
                    + "Access-Control-Allow-Origin: *\r\n"
                    + "Cache-Control: no-store\r\n"
                    + "Content-Length: " + payload.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(headers.getBytes(StandardCharsets.US_ASCII));
            out.write(payload);
            out.flush();
        } catch (Throwable t) {
            Log.w(TAG, "Client err: " + t.getMessage());
        } finally {
            try { client.close(); } catch (Throwable ignored) {}
        }
    }
}
