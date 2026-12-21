package com.mrcaddlr.tvinstaller;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.LocalServices;

public class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService probes = Executors.newFixedThreadPool(32);
    private TextView status;
    private TextView device;
    private Button scanButton;
    private Button installButton;
    private String tvIp;
    private boolean adbConnected;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        scanForTv();
    }

    private void buildUi() {
        getWindow().setStatusBarColor(Color.rgb(10, 11, 16));
        getWindow().setNavigationBarColor(Color.rgb(10, 11, 16));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(30), dp(24), dp(24));
        root.setBackgroundColor(Color.rgb(10, 11, 16));

        TextView eyebrow = new TextView(this);
        eyebrow.setText("APPLE TV FOR ANDROID");
        eyebrow.setTextColor(Color.rgb(155, 164, 184));
        eyebrow.setTextSize(12);
        eyebrow.setLetterSpacing(.12f);
        root.addView(eyebrow);

        TextView title = new TextView(this);
        title.setText("TV Installer");
        title.setTextColor(Color.WHITE);
        title.setTextSize(32);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(8);
        root.addView(title, titleParams);

        TextView intro = new TextView(this);
        intro.setText("Find your TCL TV and install the latest launcher build over Wi-Fi.");
        intro.setTextColor(Color.rgb(190, 196, 210));
        intro.setTextSize(15);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(-1, -2);
        introParams.topMargin = dp(8);
        root.addView(intro, introParams);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        panel.setBackgroundColor(Color.rgb(25, 28, 38));
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(-1, -2);
        panelParams.topMargin = dp(28);
        root.addView(panel, panelParams);

        TextView label = new TextView(this);
        label.setText("YOUR TV");
        label.setTextColor(Color.rgb(155, 164, 184));
        label.setTextSize(11);
        label.setLetterSpacing(.1f);
        panel.addView(label);

        device = new TextView(this);
        device.setText("Searching your Wi-Fi network…");
        device.setTextColor(Color.WHITE);
        device.setTextSize(18);
        device.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams deviceParams = new LinearLayout.LayoutParams(-1, -2);
        deviceParams.topMargin = dp(10);
        panel.addView(device, deviceParams);

        status = new TextView(this);
        status.setText("Make sure your phone and TV are on the same Wi-Fi.");
        status.setTextColor(Color.rgb(174, 181, 197));
        status.setTextSize(13);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(8);
        panel.addView(status, statusParams);

        scanButton = new Button(this);
        scanButton.setText("Find TV");
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(-1, -2);
        scanParams.topMargin = dp(22);
        panel.addView(scanButton, scanParams);
        scanButton.setOnClickListener(v -> scanForTv());

        installButton = new Button(this);
        installButton.setText("Download and install launcher");
        installButton.setEnabled(false);
        LinearLayout.LayoutParams installParams = new LinearLayout.LayoutParams(-1, -2);
        installParams.topMargin = dp(12);
        panel.addView(installButton, installParams);
        installButton.setOnClickListener(v -> downloadAndInstall());

        TextView note = new TextView(this);
        note.setText("First connection: approve the ADB debugging prompt on your TV. The app never changes your TV's default Home app or disables its stock launcher.");
        note.setTextColor(Color.rgb(135, 145, 165));
        note.setTextSize(12);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(22);
        root.addView(note, noteParams);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void scanForTv() {
        scanButton.setEnabled(false);
        installButton.setEnabled(false);
        tvIp = null;
        adbConnected = false;
        device.setText("Searching your Wi-Fi network…");
        status.setText("Checking for Android TV devices with ADB enabled.");
        worker.execute(() -> {
            try {
                List<String> candidates = findOpenAdbHosts();
                if (candidates.isEmpty()) {
                    showScanFailure("No ADB device found. Check that the TV is on the same Wi-Fi and network ADB is enabled.");
                    return;
                }
                AbsAdbConnectionManager manager = AdbConnectionManager.get(this);
                String unauthorizedIp = null;
                for (String host : candidates) {
                    boolean connected = false;
                    try {
                        connected = manager.connect(host, 5555);
                    } catch (Exception ignored) { }
                    if (!connected) {
                        if (unauthorizedIp == null) unauthorizedIp = host;
                        try { manager.disconnect(); } catch (Exception ignored) { }
                        continue;
                    }
                    String info = shell(manager, "getprop ro.product.manufacturer; getprop ro.product.model; getprop ro.product.device");
                    String lower = info.toLowerCase();
                    if (lower.contains("tcl") || lower.contains("g09")) {
                        tvIp = host;
                        adbConnected = true;
                        String pretty = info.replace("\r", "").trim().replace("\n", " ");
                        runOnUiThread(() -> {
                            device.setText(pretty.isEmpty() ? "TCL Android TV" : pretty);
                            status.setText("Connected at " + host + ":5555");
                            installButton.setEnabled(true);
                            scanButton.setEnabled(true);
                        });
                        return;
                    }
                    try { manager.disconnect(); } catch (Exception ignored) { }
                }
                if (unauthorizedIp != null) {
                    final String found = unauthorizedIp;
                    runOnUiThread(() -> {
                        device.setText("TCL TV may be available");
                        status.setText("ADB is responding at " + found + ", but this phone is not authorized yet. Approve the debugging prompt on the TV, then tap Find TV again.");
                        scanButton.setEnabled(true);
                    });
                } else {
                    showScanFailure("ADB devices were found, but none identified itself as the TCL TV.");
                }
            } catch (Exception e) {
                showScanFailure("Scan failed: " + safeMessage(e));
            }
        });
    }

    private List<String> findOpenAdbHosts() throws Exception {
        List<String> hosts = new ArrayList<>();
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface network = interfaces.nextElement();
            if (!network.isUp() || network.isLoopback() || network.isVirtual()) continue;
            for (InterfaceAddress item : network.getInterfaceAddresses()) {
                InetAddress address = item.getAddress();
                if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) continue;
                short prefix = item.getNetworkPrefixLength();
                byte[] local = address.getAddress();
                int ip = ((local[0] & 255) << 24) | ((local[1] & 255) << 16)
                        | ((local[2] & 255) << 8) | (local[3] & 255);
                int mask = prefix <= 0 ? 0 : (int) (0xffffffffL << (32 - prefix));
                int networkBase = ip & mask;
                int first = networkBase + 1;
                int last = (networkBase | ~mask) - 1;
                if (last - first > 253) {
                    int block = ip & 0xffffff00;
                    first = block + 1;
                    last = block + 254;
                }
                final int start = first;
                final int end = last;
                CountDownLatch latch = new CountDownLatch(Math.max(0, end - start + 1));
                List<String> found = Collections.synchronizedList(new ArrayList<>());
                for (int candidate = start; candidate <= end; candidate++) {
                    final int target = candidate;
                    probes.execute(() -> {
                        try {
                            byte[] bytes = ByteBuffer.allocate(4).putInt(target).array();
                            String host = InetAddress.getByAddress(bytes).getHostAddress();
                            try (Socket socket = new Socket()) {
                                socket.connect(new java.net.InetSocketAddress(host, 5555), 280);
                                found.add(host);
                            }
                        } catch (Exception ignored) {
                        } finally {
                            latch.countDown();
                        }
                    });
                }
                latch.await(7, TimeUnit.SECONDS);
                hosts.addAll(found);
            }
        }
        return hosts;
    }

    private void downloadAndInstall() {
        if (tvIp == null) return;
        installButton.setEnabled(false);
        scanButton.setEnabled(false);
        status.setText("Getting the latest launcher build from GitHub…");
        worker.execute(() -> {
            try {
                File apk = downloadLatestApk();
                AbsAdbConnectionManager manager = AdbConnectionManager.get(this);
                if (!adbConnected && !manager.connect(tvIp, 5555)) {
                    throw new IllegalStateException("ADB connection was lost. Approve the TV prompt if it appears, then scan again.");
                }
                runOnUiThread(() -> status.setText("Sending APK to " + tvIp + "…"));
                pushApk(manager, apk, "/data/local/tmp/appletv-android.apk");
                runOnUiThread(() -> status.setText("Installing launcher on the TV…"));
                String result = shell(manager, "pm install -r /data/local/tmp/appletv-android.apk");
                if (!result.contains("Success")) {
                    throw new IllegalStateException(result.isEmpty() ? "The TV did not confirm installation." : result.trim());
                }
                try { manager.disconnect(); } catch (Exception ignored) { }
                adbConnected = false;
                runOnUiThread(() -> {
                    device.setText("Launcher installed");
                    status.setText("Success. The launcher is on your TV. Choose it as the Home app only after you have tested it.");
                    installButton.setEnabled(false);
                    scanButton.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Install failed: " + safeMessage(e));
                    installButton.setEnabled(tvIp != null);
                    scanButton.setEnabled(true);
                });
            }
        });
    }

    private File downloadLatestApk() throws Exception {
        URL api = new URL("https://api.github.com/repos/mrcaddlr/appletv-android/releases/tags/latest");
        HttpURLConnection connection = (HttpURLConnection) api.openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "AppleTV-Android-Phone-Installer");
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new IllegalStateException("No published launcher build is available yet (GitHub returned " + code + ").");
            ByteArrayOutputStream jsonBytes = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                copy(input, jsonBytes);
            }
            JSONObject release = new JSONObject(jsonBytes.toString(StandardCharsets.UTF_8.name()));
            JSONArray assets = release.getJSONArray("assets");
            String downloadUrl = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if ("app-release.apk".equals(asset.optString("name"))) {
                    downloadUrl = asset.optString("browser_download_url");
                    break;
                }
            }
            if (downloadUrl == null || downloadUrl.isEmpty()) throw new IllegalStateException("The latest GitHub release does not contain app-release.apk yet.");
            HttpURLConnection apkConnection = (HttpURLConnection) new URL(downloadUrl).openConnection();
            apkConnection.setConnectTimeout(15000);
            apkConnection.setReadTimeout(45000);
            apkConnection.setRequestProperty("User-Agent", "AppleTV-Android-Phone-Installer");
            try {
                if (apkConnection.getResponseCode() != 200) throw new IllegalStateException("Could not download the launcher APK.");
                File output = new File(getCacheDir(), "app-release.apk");
                try (InputStream input = apkConnection.getInputStream(); FileOutputStream file = new FileOutputStream(output)) {
                    copy(input, file);
                }
                if (output.length() < 10000) throw new IllegalStateException("The downloaded APK looks incomplete.");
                return output;
            } finally {
                apkConnection.disconnect();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void pushApk(AbsAdbConnectionManager manager, File apk, String remotePath) throws Exception {
        try (InputStream source = new java.io.FileInputStream(apk);
             AdbStream stream = manager.openStream(LocalServices.SYNC)) {
            OutputStream output = stream.openOutputStream();
            InputStream response = stream.openInputStream();
            writeSyncRequest(output, "SEND", remotePath + ",0644");
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = source.read(buffer)) != -1) {
                if (count == 0) continue;
                writeSyncData(output, buffer, count);
            }
            writeSyncIdAndInt(output, "DONE", (int) (System.currentTimeMillis() / 1000L));
            byte[] id = new byte[4];
            readFully(response, id);
            String reply = new String(id, StandardCharsets.US_ASCII);
            if ("FAIL".equals(reply)) {
                int length = readIntLE(response);
                byte[] message = new byte[Math.min(Math.max(length, 0), 4096)];
                readFully(response, message);
                throw new IllegalStateException(new String(message, StandardCharsets.UTF_8));
            }
            if (!"OKAY".equals(reply)) throw new IllegalStateException("Unexpected ADB file-transfer response: " + reply);
        }
    }

    private static String shell(AbsAdbConnectionManager manager, String command) throws Exception {
        try (AdbStream stream = manager.openStream("shell:" + command);
             InputStream input = stream.openInputStream();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            copy(input, output);
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void writeSyncRequest(OutputStream output, String id, String path) throws Exception {
        byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
        ByteBuffer request = ByteBuffer.allocate(8 + bytes.length).order(ByteOrder.LITTLE_ENDIAN);
        request.put(id.getBytes(StandardCharsets.US_ASCII));
        request.putInt(bytes.length);
        request.put(bytes);
        output.write(request.array());
    }

    private static void writeSyncData(OutputStream output, byte[] data, int length) throws Exception {
        ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        header.put("DATA".getBytes(StandardCharsets.US_ASCII));
        header.putInt(length);
        output.write(header.array());
        output.write(data, 0, length);
    }

    private static void writeSyncIdAndInt(OutputStream output, String id, int value) throws Exception {
        ByteBuffer packet = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        packet.put(id.getBytes(StandardCharsets.US_ASCII));
        packet.putInt(value);
        output.write(packet.array());
        output.flush();
    }

    private static int readIntLE(InputStream input) throws Exception {
        byte[] bytes = new byte[4];
        readFully(input, bytes);
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static void readFully(InputStream input, byte[] bytes) throws Exception {
        int offset = 0;
        while (offset < bytes.length) {
            int count = input.read(bytes, offset, bytes.length - offset);
            if (count < 0) throw new java.io.EOFException("Unexpected end of ADB response.");
            offset += count;
        }
    }

    private static void copy(InputStream input, OutputStream output) throws Exception {
        byte[] buffer = new byte[32 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    }

    private void showScanFailure(String message) {
        runOnUiThread(() -> {
            device.setText("TV not found");
            status.setText(message);
            scanButton.setEnabled(true);
        });
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null || message.trim().isEmpty() ? e.getClass().getSimpleName() : message;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
        probes.shutdownNow();
    }
}
