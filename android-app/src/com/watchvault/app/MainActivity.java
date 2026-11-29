package com.watchvault.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_PICK_IMAGE = 1001;

    private TextView tvStatus;
    private TextView tvSubStatus;
    private LinearLayout listContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        VaultStore.init(getApplicationContext());
        startVaultService();
        requestNotifPermIfNeeded();
        buildUi();

        VaultStore.onStateChanged = new Runnable() {
            @Override
            public void run() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        refreshUi();
                    }
                });
            }
        };

        handleIncomingShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingShare(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        startVaultService();
        refreshUi();
    }

    @Override
    protected void onDestroy() {
        VaultStore.onStateChanged = null;
        super.onDestroy();
    }

    private void startVaultService() {
        try {
            Intent svc = new Intent(this, VaultHttpService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
        } catch (Throwable ignored) {}
    }

    private void requestNotifPermIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 201);
            }
        }
    }

    private void handleIncomingShare(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_SEND.equals(intent.getAction()) && intent.getType() != null && intent.getType().startsWith("image/")) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) {
                openEditorFromUri(uri);
            }
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0B0F17"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(42), dp(18), dp(30));

        TextView title = new TextView(this);
        title.setText("WatchVault");
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Simpan QRIS, Tiket & Foto ke Xiaomi Watch S4 (Offline)");
        subtitle.setTextColor(Color.parseColor("#94A3B8"));
        subtitle.setTextSize(13.5f);
        subtitle.setPadding(0, dp(3), 0, dp(16));
        root.addView(subtitle);

        // Status Card
        LinearLayout statusCard = makeCard("#131B2B", "#1E293B");
        tvStatus = new TextView(this);
        tvStatus.setTextColor(Color.parseColor("#34D399"));
        tvStatus.setTextSize(14);
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        statusCard.addView(tvStatus);

        tvSubStatus = new TextView(this);
        tvSubStatus.setTextColor(Color.parseColor("#CBD5E1"));
        tvSubStatus.setTextSize(12.5f);
        tvSubStatus.setPadding(0, dp(5), 0, 0);
        statusCard.addView(tvSubStatus);
        root.addView(statusCard);

        // Primary Action Row
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(14);
        actionRow.setLayoutParams(arLp);

        Button btnUpload = makeButton("+ UPLOAD QR / FOTO", "#2563EB", Color.WHITE);
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, dp(48), 1.55f);
        b1Lp.rightMargin = dp(8);
        btnUpload.setLayoutParams(b1Lp);
        btnUpload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickImageFromPhone();
            }
        });
        actionRow.addView(btnUpload);

        Button btnSync = makeButton("SYNC CLOUD", "#1E293B", Color.parseColor("#38BDF8"));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, dp(48), 1.0f);
        btnSync.setLayoutParams(b2Lp);
        btnSync.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                VaultStore.syncManifestToCloudAsync();
                Toast.makeText(MainActivity.this, "Memperbarui sinkronisasi — tekan SYNC di jam!", Toast.LENGTH_SHORT).show();
            }
        });
        actionRow.addView(btnSync);
        root.addView(actionRow);

        // Section Label
        TextView secLabel = new TextView(this);
        secLabel.setText("DAFTAR QR & FOTO DI JAM (URUTAN SESUAI DAFTAR)");
        secLabel.setTextColor(Color.parseColor("#64748B"));
        secLabel.setTextSize(11.5f);
        secLabel.setTypeface(Typeface.DEFAULT_BOLD);
        secLabel.setPadding(dp(2), dp(20), 0, dp(8));
        root.addView(secLabel);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        // Help Tip Card
        LinearLayout tipCard = makeCard("#101724", "#1E293B");
        LinearLayout.LayoutParams tipLp = (LinearLayout.LayoutParams) tipCard.getLayoutParams();
        tipLp.topMargin = dp(16);
        TextView tip = new TextView(this);
        tip.setText("Cara pakai:\n"
                + "1. Tekan + UPLOAD QR / FOTO (atau Share langsung dari Galeri / GoPay / BCA / KAI).\n"
                + "2. Atur urutan (▲/▼), ganti judul, atau hapus dari daftar ini.\n"
                + "3. Buka WatchVault di Xiaomi Watch S4 lalu tap SYNC — semua foto tersimpan OFFLINE di jam.\n"
                + "4. Di jam, tap gambar QR sekali untuk Mode Scan Terang Maksimal!");
        tip.setTextColor(Color.parseColor("#94A3B8"));
        tip.setTextSize(12);
        tip.setLineSpacing(dp(3), 1f);
        tipCard.addView(tip);
        root.addView(tipCard);

        scroll.addView(root);
        setContentView(scroll);
        refreshUi();
    }

    private void refreshUi() {
        List<VaultStore.VaultItem> list = VaultStore.getItemsSnapshot();
        List<String> ips = VaultStore.getLocalIpv4s();
        String ipStr = ips.isEmpty() ? "-" : ips.get(0);

        tvStatus.setText("● " + VaultStore.cloudStatus + "  ·  " + list.size() + " item");
        String lastSync = "Belum pernah sinkron dari jam";
        if (VaultStore.lastWatchSyncMs > 0) {
            long sec = Math.max(0, (System.currentTimeMillis() - VaultStore.lastWatchSyncMs) / 1000);
            if (sec < 60) lastSync = "Jam terakhir sinkron: " + sec + " dtk lalu";
            else lastSync = "Jam terakhir sinkron: " + (sec / 60) + " mnt lalu";
        }
        tvSubStatus.setText("IP Lokal HP: " + ipStr + ":" + VaultConfig.PORT + "  ·  " + lastSync);

        listContainer.removeAllViews();
        if (list.isEmpty()) {
            LinearLayout empty = makeCard("#111827", "#1F2937");
            TextView tv = new TextView(this);
            tv.setText("Belum ada QR atau foto tersimpan.\nTekan tombol + UPLOAD QR / FOTO di atas untuk menambahkan QRIS, tiket, atau foto.");
            tv.setTextColor(Color.parseColor("#94A3B8"));
            tv.setTextSize(13.5f);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(8), dp(18), dp(8), dp(18));
            empty.addView(tv);
            listContainer.addView(empty);
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            final VaultStore.VaultItem item = list.get(i);
            final int index = i;
            final int total = list.size();

            LinearLayout card = makeCard("#141C2B", "#233046");
            LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) card.getLayoutParams();
            clp.bottomMargin = dp(10);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            ImageView thumb = new ImageView(this);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(64), dp(64));
            tLp.rightMargin = dp(12);
            thumb.setLayoutParams(tLp);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(item.isQr ? Color.WHITE : Color.BLACK);
            Bitmap bmp = VaultStore.loadThumbnail(item.id);
            if (bmp != null) thumb.setImageBitmap(bmp);
            thumb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openEditDialog(item);
                }
            });
            topRow.addView(thumb);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(this);
            String modeTxt = item.isQr ? "MODE QR" : "FOTO";
            badge.setText("#" + (index + 1) + "  ·  " + item.category + "  ·  " + modeTxt);
            badge.setTextColor(getCategoryColor(item.category));
            badge.setTextSize(11);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            info.addView(badge);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(item.title);
            tvTitle.setTextColor(Color.WHITE);
            tvTitle.setTextSize(16.5f);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvTitle.setPadding(0, dp(2), 0, dp(2));
            info.addView(tvTitle);

            int kb = Math.max(1, Math.round(item.sizeBytes / 1024f));
            String cloudTag = (item.cloudUrl != null && !item.cloudUrl.isEmpty()) ? "Cloud OK" : "Lokal HP";
            TextView tvMeta = new TextView(this);
            tvMeta.setText(kb + " KB  ·  " + cloudTag + "  ·  rev " + item.rev);
            tvMeta.setTextColor(Color.parseColor("#94A3B8"));
            tvMeta.setTextSize(11.5f);
            info.addView(tvMeta);

            topRow.addView(info);
            card.addView(topRow);

            // Control Bar: Up | Down | Edit | Hapus
            LinearLayout ctrlRow = new LinearLayout(this);
            ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            crLp.topMargin = dp(10);
            ctrlRow.setLayoutParams(crLp);

            Button bUp = makeSmallBtn("▲ Naik", index > 0 ? "#1E293B" : "#111827", index > 0 ? Color.WHITE : Color.parseColor("#475569"));
            bUp.setEnabled(index > 0);
            bUp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { VaultStore.moveItem(item.id, -1); }
            });
            ctrlRow.addView(bUp);

            Button bDown = makeSmallBtn("▼ Turun", index < total - 1 ? "#1E293B" : "#111827", index < total - 1 ? Color.WHITE : Color.parseColor("#475569"));
            bDown.setEnabled(index < total - 1);
            bDown.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { VaultStore.moveItem(item.id, 1); }
            });
            ctrlRow.addView(bDown);

            Button bEdit = makeSmallBtn("Edit", "#0E3A57", Color.parseColor("#38BDF8"));
            bEdit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openEditDialog(item); }
            });
            ctrlRow.addView(bEdit);

            Button bDel = makeSmallBtn("Hapus", "#3B131A", Color.parseColor("#FB7185"));
            bDel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmDelete(item); }
            });
            ctrlRow.addView(bDel);

            card.addView(ctrlRow);
            listContainer.addView(card);
        }
    }

    private void pickImageFromPhone() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, REQ_PICK_IMAGE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            openEditorFromUri(data.getData());
        }
    }

    private void openEditorFromUri(Uri uri) {
        Bitmap bmp = VaultStore.decodeUriSafely(this, uri);
        if (bmp == null) {
            Toast.makeText(this, "Gagal membaca gambar!", Toast.LENGTH_SHORT).show();
            return;
        }
        showItemEditorDialog(null, bmp);
    }

    private void openEditDialog(VaultStore.VaultItem existing) {
        Bitmap src = VaultStore.loadOriginalOrProcessed(existing.id);
        showItemEditorDialog(existing, src);
    }

    private void showItemEditorDialog(final VaultStore.VaultItem existing, final Bitmap sourceBmp) {
        final boolean isEdit = (existing != null);
        final String[] selectedCat = new String[]{isEdit ? existing.category : "QRIS"};
        final boolean[] isQrMode = new boolean[]{isEdit ? existing.isQr : true};
        final float[] zoomVal = new float[]{isEdit ? existing.zoom : 1.0f};

        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(10));
        box.setBackgroundColor(Color.parseColor("#0F172A"));

        // Round Watch S4 Live Preview!
        final WatchPreviewView preview = new WatchPreviewView(this);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(dp(206), dp(206));
        pvLp.gravity = Gravity.CENTER_HORIZONTAL;
        pvLp.bottomMargin = dp(10);
        preview.setLayoutParams(pvLp);
        box.addView(preview);

        final Runnable updatePreview = new Runnable() {
            @Override
            public void run() {
                if (sourceBmp != null) {
                    Bitmap rendered = VaultStore.renderForWatch(sourceBmp, isQrMode[0], zoomVal[0]);
                    preview.setBitmap(rendered, isQrMode[0]);
                }
            }
        };
        updatePreview.run();

        TextView lblTitle = new TextView(this);
        lblTitle.setText("Nama / Label di Jam:");
        lblTitle.setTextColor(Color.parseColor("#94A3B8"));
        lblTitle.setTextSize(12);
        box.addView(lblTitle);

        final EditText etTitle = new EditText(this);
        etTitle.setText(isEdit ? existing.title : "");
        etTitle.setHint("Contoh: QRIS BCA, Tiket KAI, Parkir");
        etTitle.setHintTextColor(Color.parseColor("#64748B"));
        etTitle.setTextColor(Color.WHITE);
        etTitle.setSingleLine(true);
        etTitle.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable etBg = new GradientDrawable();
        etBg.setColor(Color.parseColor("#1E293B"));
        etBg.setCornerRadius(dp(10));
        etTitle.setBackground(etBg);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        etLp.topMargin = dp(4);
        etLp.bottomMargin = dp(12);
        etTitle.setLayoutParams(etLp);
        box.addView(etTitle);

        // Category selector row
        TextView lblCat = new TextView(this);
        lblCat.setText("Kategori:");
        lblCat.setTextColor(Color.parseColor("#94A3B8"));
        lblCat.setTextSize(12);
        box.addView(lblCat);

        final String[] cats = new String[]{"QRIS", "TIKET", "FOTO"};
        final Button[] catBtns = new Button[3];
        LinearLayout catRow = new LinearLayout(this);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        catLp.topMargin = dp(4);
        catLp.bottomMargin = dp(10);
        catRow.setLayoutParams(catLp);

        final CheckBox cbQr = new CheckBox(this);
        final Runnable styleCatBtns = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < cats.length; i++) {
                    boolean active = cats[i].equals(selectedCat[0]);
                    GradientDrawable gd = new GradientDrawable();
                    gd.setCornerRadius(dp(10));
                    gd.setColor(active ? getCategoryColor(cats[i]) : Color.parseColor("#1E293B"));
                    catBtns[i].setBackground(gd);
                    catBtns[i].setTextColor(active ? Color.BLACK : Color.parseColor("#CBD5E1"));
                }
            }
        };

        for (int i = 0; i < cats.length; i++) {
            final int ci = i;
            Button b = new Button(this);
            b.setText(cats[i]);
            b.setTextSize(12);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setAllCaps(false);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            if (i > 0) blp.leftMargin = dp(6);
            b.setLayoutParams(blp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCat[0] = cats[ci];
                    if ("FOTO".equals(cats[ci])) {
                        isQrMode[0] = false;
                        cbQr.setChecked(false);
                    } else {
                        isQrMode[0] = true;
                        cbQr.setChecked(true);
                    }
                    styleCatBtns.run();
                    updatePreview.run();
                }
            });
            catBtns[i] = b;
            catRow.addView(b);
        }
        styleCatBtns.run();
        box.addView(catRow);

        // White QR Border Checkbox
        cbQr.setText("Mode QR (Bingkai Putih Tajam agar mudah discan)");
        cbQr.setTextColor(Color.WHITE);
        cbQr.setTextSize(13);
        cbQr.setChecked(isQrMode[0]);
        cbQr.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                isQrMode[0] = isChecked;
                updatePreview.run();
            }
        });
        box.addView(cbQr);

        // Zoom / Crop QR selector (super useful for full phone screenshots!)
        TextView lblZoom = new TextView(this);
        lblZoom.setText("Perbesar / Crop Tengah (jika upload screenshot penuh):");
        lblZoom.setTextColor(Color.parseColor("#94A3B8"));
        lblZoom.setTextSize(12);
        lblZoom.setPadding(0, dp(8), 0, dp(4));
        box.addView(lblZoom);

        final float[] zooms = new float[]{1.0f, 1.3f, 1.6f, 2.0f};
        final String[] zoomLabels = new String[]{"1.0x", "1.3x", "1.6x", "2.0x"};
        final Button[] zoomBtns = new Button[zooms.length];
        LinearLayout zoomRow = new LinearLayout(this);
        zoomRow.setOrientation(LinearLayout.HORIZONTAL);
        final Runnable styleZoomBtns = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < zooms.length; i++) {
                    boolean active = Math.abs(zoomVal[0] - zooms[i]) < 0.08f;
                    GradientDrawable gd = new GradientDrawable();
                    gd.setCornerRadius(dp(8));
                    gd.setColor(active ? Color.parseColor("#2563EB") : Color.parseColor("#1E293B"));
                    zoomBtns[i].setBackground(gd);
                    zoomBtns[i].setTextColor(Color.WHITE);
                }
            }
        };
        for (int i = 0; i < zooms.length; i++) {
            final int zi = i;
            Button zb = new Button(this);
            zb.setText(zoomLabels[i]);
            zb.setTextSize(12);
            zb.setAllCaps(false);
            LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i > 0) zlp.leftMargin = dp(6);
            zb.setLayoutParams(zlp);
            zb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    zoomVal[0] = zooms[zi];
                    styleZoomBtns.run();
                    updatePreview.run();
                }
            });
            zoomBtns[i] = zb;
            zoomRow.addView(zb);
        }
        styleZoomBtns.run();
        box.addView(zoomRow);

        sv.addView(box);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        builder.setTitle(isEdit ? "Edit QR / Foto" : "Tambah ke WatchVault");
        builder.setView(sv);
        builder.setPositiveButton(isEdit ? "SIMPAN" : "UPLOAD KE VAULT", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                String label = etTitle.getText().toString().trim();
                if (isEdit) {
                    VaultStore.updateItem(existing.id, sourceBmp, label, selectedCat[0], isQrMode[0], zoomVal[0]);
                    Toast.makeText(MainActivity.this, "Diperbarui! Tap SYNC di Watch S4.", Toast.LENGTH_SHORT).show();
                } else {
                    VaultStore.addItem(sourceBmp, label, selectedCat[0], isQrMode[0], zoomVal[0]);
                    Toast.makeText(MainActivity.this, "Tersimpan! Buka WatchVault di jam lalu tap SYNC.", Toast.LENGTH_SHORT).show();
                }
                refreshUi();
            }
        });
        builder.setNegativeButton("Batal", null);
        builder.show();
    }

    private void confirmDelete(final VaultStore.VaultItem item) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Hapus " + item.title + "?")
                .setMessage("Foto ini akan dihapus dari HP dan otomatis terhapus dari jam saat kamu menekan SYNC di Watch S4.")
                .setPositiveButton("Hapus", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        VaultStore.deleteItem(item.id);
                        refreshUi();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private int getCategoryColor(String cat) {
        if ("QRIS".equals(cat)) return Color.parseColor("#34D399");
        if ("TIKET".equals(cat)) return Color.parseColor("#FBBF24");
        return Color.parseColor("#38BDF8");
    }

    private LinearLayout makeCard(String bgHex, String strokeHex) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(dp(16));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        card.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(lp);
        return card;
    }

    private Button makeButton(String text, String bgHex, int textColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(textColor);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(dp(14));
        b.setBackground(gd);
        return b;
    }

    private Button makeSmallBtn(String text, String bgHex, int textColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(textColor);
        b.setTextSize(11.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(dp(10));
        b.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // Custom circular Watch S4 bezel preview widget!
    private static final class WatchPreviewView extends View {
        private Bitmap bmp;
        private boolean isQr = true;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();

        public WatchPreviewView(Activity ctx) {
            super(ctx);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setColor(Color.parseColor("#38BDF8"));
            ringPaint.setStrokeWidth(6f);
        }

        public void setBitmap(Bitmap b, boolean qr) {
            this.bmp = b;
            this.isQr = qr;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) / 2f - 6f;
            float cx = w / 2f, cy = h / 2f;

            canvas.save();
            clipPath.reset();
            clipPath.addCircle(cx, cy, r, Path.Direction.CW);
            canvas.clipPath(clipPath);
            canvas.drawColor(Color.BLACK);

            // Inscribed square (same ratio 304/466 as on Watch S4!)
            float sq = r * 2f * (304f / 466f);
            float left = cx - sq / 2f;
            float top = cy - sq / 2f;
            if (isQr) {
                paint.setColor(Color.WHITE);
                canvas.drawRoundRect(left, top, left + sq, top + sq, 18f, 18f, paint);
            }
            if (bmp != null) {
                canvas.drawBitmap(bmp, null, new android.graphics.RectF(left, top, left + sq, top + sq), paint);
            }
            canvas.restore();
            canvas.drawCircle(cx, cy, r, ringPaint);
        }
    }
}
