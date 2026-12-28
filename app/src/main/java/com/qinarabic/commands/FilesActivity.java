package com.qinarabic.commands;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shows a QR code; the iPhone opens it in Safari and sends files into the car's Downloads folder. */
public class FilesActivity extends Activity {
    /** Intent extra: offer the car report instead of receiving files. */
    static final String REPORT = "report";

    private UploadServer server;
    private boolean started;
    private int choice;
    private Uri lastFile;
    private TextView status, link;
    private ImageView code;
    private Button open;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = Ui.page(this);
        page.addView(Ui.text(this, 20, Color.WHITE,
                "1. صِل الآيفون بنقطة اتصال السيارة، أو صِل السيارة بنقطة اتصال الآيفون.\n"
                        + (report() ? "2. امسح الرمز بكاميرا الآيفون وانسخ التقرير."
                        : "2. امسح الرمز بكاميرا الآيفون واختر الملفات.")));
        code = new ImageView(this);
        code.setContentDescription("رمز QR لصفحة الإرسال");
        page.addView(code, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 260)));
        link = Ui.text(this, 18, Ui.MUTED, "");
        link.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        page.addView(link);
        status = Ui.text(this, 22, Color.WHITE, report() ? "" : "بانتظار الملفات…");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);
        open = Ui.button(this, "فتح الملف الأخير", Ui.GREEN, this::openLastFile);
        open.setVisibility(View.GONE);
        page.addView(open);
        page.addView(Ui.button(this, "الرمز لا يفتح؟ جرّب عنوانًا آخر", Ui.GREY, () -> {
            choice++;
            showCode();
        }));
        if (Build.VERSION.SDK_INT < 29) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 0);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (!report()) {
            serve("");
            return;
        }
        status.setText("جارٍ فحص السيارة… قد يستغرق دقيقة.");
        new Thread(() -> {
            String text = Report.build(this);
            runOnUiThread(() -> {
                if (!started || server != null) return;
                status.setText("التقرير جاهز.");
                serve(text);
            });
        }, "report").start();
    }

    private boolean report() {
        return getIntent().getBooleanExtra(REPORT, false);
    }

    private void serve(String text) {
        try {
            String token = String.valueOf(100_000 + new SecureRandom().nextInt(900_000));
            server = new UploadServer(token, page(text), this::save);
            showCode();
        } catch (IOException e) {
            status.setText("تعذّر تشغيل الاستقبال: " + e.getMessage());
        }
    }

    @Override protected void onStop() {
        started = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
            // The socket is gone either way.
        }
        server = null;
        super.onStop();
    }

    private void showCode() {
        List<String> addresses = addresses();
        if (server == null || addresses.isEmpty()) {
            code.setImageBitmap(null);
            link.setText("لا توجد شبكة Wi-Fi. شغّل نقطة الاتصال ثم اضغط الزر في الأسفل.");
            return;
        }
        String url = server.url(addresses.get(choice % addresses.size()));
        link.setText(url);
        code.setImageBitmap(qr(url));
    }

    /** Local addresses with Wi-Fi first. Mobile data also uses private addresses the phone cannot reach. */
    private static List<String> addresses() {
        List<String> wifi = new ArrayList<>(), other = new ArrayList<>();
        try {
            for (NetworkInterface net : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = net.getName();
                if (!net.isUp() || name.matches("(rmnet|ccmni|tun|dummy).*")) continue;
                for (InetAddress address : Collections.list(net.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        (name.matches("(wlan|swlan|ap|softap).*") ? wifi : other).add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            // Same as having no network, which the screen explains.
        }
        wifi.addAll(other);
        return wifi;
    }

    private static Bitmap qr(String text) {
        try {
            BitMatrix cells = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 520, 520);
            Bitmap bitmap = Bitmap.createBitmap(520, 520, Bitmap.Config.RGB_565);
            for (int y = 0; y < 520; y++) {
                for (int x = 0; x < 520; x++) bitmap.setPixel(x, y, cells.get(x, y) ? Color.BLACK : Color.WHITE);
            }
            return bitmap;
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }

    private void save(String name, InputStream body) throws IOException {
        runOnUiThread(() -> status.setText("جارٍ استقبال: " + name));
        try {
            Uri uri = Build.VERSION.SDK_INT >= 29 ? saveToMediaStore(name, body) : saveToFolder(name, body);
            runOnUiThread(() -> {
                lastFile = uri;
                // Older Android does not let an app hand out a plain file path; open those from the file manager.
                open.setVisibility(Build.VERSION.SDK_INT >= 29 ? View.VISIBLE : View.GONE);
                status.setText("وصل الملف إلى مجلد التنزيلات: " + name);
            });
        } catch (IOException | RuntimeException e) {
            runOnUiThread(() -> status.setText("لم يُحفظ الملف: " + name + "\n" + e.getMessage()));
            throw e;
        }
    }

    private Uri saveToMediaStore(String name, InputStream body) throws IOException {
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("تعذّر إنشاء الملف في مجلد التنزيلات");
        try (OutputStream out = resolver.openOutputStream(uri)) {
            copy(body, out);
        } catch (IOException | RuntimeException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        values.clear();
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return uri;
    }

    private static Uri saveToFolder(String name, InputStream body) throws IOException {
        File folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        folder.mkdirs();
        File file = new File(folder, name);
        for (int i = 1; !file.createNewFile(); i++) file = new File(folder, i + "-" + name);
        try (OutputStream out = new FileOutputStream(file)) {
            copy(body, out);
        } catch (IOException | RuntimeException e) {
            file.delete();
            throw e;
        }
        return Uri.fromFile(file);
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) out.write(buffer, 0, n);
    }

    private byte[] page(String text) throws IOException {
        try (InputStream in = getResources().openRawResource(report() ? R.raw.report : R.raw.upload)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            if (!report()) return out.toByteArray();
            return out.toString("UTF-8").replace("REPORT", TextUtils.htmlEncode(text)).getBytes(StandardCharsets.UTF_8);
        }
    }

    private void openLastFile() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(lastFile, getContentResolver().getType(lastFile))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException e) {
            status.setText("لا يوجد تطبيق يفتح هذا النوع. ستجد الملف في مجلد التنزيلات.");
        }
    }
}
