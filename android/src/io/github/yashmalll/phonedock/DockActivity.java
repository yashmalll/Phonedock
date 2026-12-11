package io.github.yashmalll.phonedock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.json.JSONArray;
import org.json.JSONObject;

public final class DockActivity extends Activity {
    private static final class Device {
        String server, pin, token, host;
        Device(String server, String pin, String token, String host) {
            this.server = server;
            this.pin = pin;
            this.token = token;
            this.host = host;
        }
        String displayName() {
            return (host != null && !host.isEmpty()) ? host : server;
        }
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(android.os.Looper.getMainLooper());
    private final List<Device> devices = new ArrayList<>();
    private LinearLayout layout;
    private TextView status;
    private Dashboard dashboard;
    private SharedPreferences prefs;
    private String server = "", pin = "", token = "";
    private boolean active;
    private int generation;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("dock", MODE_PRIVATE);
        applyFullscreen();
        select(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        select(intent);
        if (active && !token.isEmpty()) poll();
    }
    @Override protected void onResume() {
        super.onResume();
        applyFullscreen();
        active = true;
        if (!token.isEmpty()) poll();
    }
    @Override protected void onPause() {
        active = false;
        ui.removeCallbacks(pollAgain);
        super.onPause();
    }
    @Override protected void onDestroy() {
        generation++;
        worker.shutdownNow();
        super.onDestroy();
    }
    private final Runnable pollAgain = this::poll;

    private void loadDevices() {
        devices.clear();
        String raw = prefs.getString("devices", "");
        if (!raw.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String s = o.optString("server");
                    String p = o.optString("pin");
                    String t = o.optString("token");
                    String h = o.optString("host");
                    if (!s.isEmpty() && !p.isEmpty() && !t.isEmpty()) {
                        devices.add(new Device(s, p, t, h));
                    }
                }
            } catch (Exception ignored) {}
        }
        if (devices.isEmpty()) {
            String legacyServer = prefs.getString("server", "");
            String legacyPin = prefs.getString("pin", "");
            String legacyToken = prefs.getString("token", "");
            if (!legacyServer.isEmpty() && !legacyPin.isEmpty() && !legacyToken.isEmpty()) {
                devices.add(new Device(legacyServer, legacyPin, legacyToken, ""));
            }
        }
    }

    private void saveDevices() {
        JSONArray arr = new JSONArray();
        for (Device d : devices) {
            try {
                JSONObject o = new JSONObject();
                o.put("server", d.server);
                o.put("pin", d.pin);
                o.put("token", d.token);
                o.put("host", d.host != null ? d.host : "");
                arr.put(o);
            } catch (Exception ignored) {}
        }
        prefs.edit()
                .putString("devices", arr.toString())
                .putString("active_pin", pin)
                .apply();
    }

    private Device findDevice(String key) {
        if (key == null || key.isEmpty()) return null;
        for (Device d : devices) {
            if (key.equals(d.pin)) return d;
        }
        return null;
    }

    private void upsertDevice(String s, String p, String t, String h) {
        Device existing = findDevice(p);
        if (existing != null) {
            existing.server = s;
            existing.token = t;
            if (h != null && !h.isEmpty()) existing.host = h;
        } else {
            devices.add(new Device(s, p, t, h != null ? h : ""));
        }
        server = s;
        pin = p;
        token = t;
        saveDevices();
    }

    private void activateDevice(Device d) {
        server = d.server;
        pin = d.pin;
        token = d.token;
        saveDevices();
    }

    private void select(Intent intent) {
        generation++;
        ui.removeCallbacks(pollAgain);
        loadDevices();
        String activePin = prefs.getString("active_pin", "");
        Device current = findDevice(activePin);
        if (current == null && !devices.isEmpty()) current = devices.get(0);
        if (current != null) {
            server = current.server;
            pin = current.pin;
            token = current.token;
        } else {
            server = "";
            pin = "";
            token = "";
        }

        Uri link = intent != null ? intent.getData() : null;
        if (link != null) {
            try {
                if (!"phonedock".equals(link.getScheme()) || !"connect".equals(link.getHost())) throw new Exception();
                URI endpoint = new URI(link.getQueryParameter("server"));
                String key = link.getQueryParameter("pin");
                if (!"https".equals(endpoint.getScheme()) || endpoint.getHost() == null ||
                    !endpoint.getHost().matches("[0-9]+(\\.[0-9]+){3}") || endpoint.getPort() < 1 ||
                    endpoint.getPort() > 65535 || !endpoint.getRawPath().isEmpty() ||
                    endpoint.getRawUserInfo() != null || endpoint.getRawFragment() != null ||
                    endpoint.getRawQuery() != null || key == null || !key.matches("[0-9a-f]{64}")) throw new Exception();
                Device existing = findDevice(key);
                if (existing != null && !existing.token.isEmpty()) {
                    // Reuse credential across DHCP IP changes for the same pinned computer.
                    existing.server = endpoint.toString();
                    activateDevice(existing);
                    showDashboard();
                    return;
                }
                server = endpoint.toString();
                pin = key;
                token = "";
                connectScreen();
                showPair();
                return;
            } catch (Exception e) {
                connectScreen();
                status.setText("Некорректная ссылка. Отсканируйте QR-код на компьютере.");
                return;
            }
        }
        if (!server.isEmpty() && !token.isEmpty()) {
            showDashboard();
            return;
        }
        connectScreen();
        status.setText("Отсканируйте QR-код на компьютере, затем нажмите «Подключить к компьютеру» на странице в браузере.");
    }

    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
    private TextView label(String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(4), 0, dp(6));
        layout.addView(view);
        return view;
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyFullscreen();
    }
    private void applyFullscreen() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
            return;
        }
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    private void setFullscreenContent(View content) {
        if (Build.VERSION.SDK_INT >= 28) {
            content.setOnApplyWindowInsetsListener((view, insets) -> {
                android.view.DisplayCutout cutout = insets.getDisplayCutout();
                int left = cutout == null ? 0 : cutout.getSafeInsetLeft();
                int top = cutout == null ? 0 : cutout.getSafeInsetTop();
                int right = cutout == null ? 0 : cutout.getSafeInsetRight();
                int bottom = cutout == null ? 0 : cutout.getSafeInsetBottom();
                if (Build.VERSION.SDK_INT >= 30) {
                    bottom = Math.max(bottom, insets.getInsets(WindowInsets.Type.ime()).bottom);
                }
                view.setPadding(left, top, right, bottom);
                return insets;
            });
        }
        setContentView(content);
        applyFullscreen();
    }
    private void showDashboard() {
        dashboard = new Dashboard(this, this::showDeviceMenu);
        Device d = findDevice(pin);
        if (d != null) dashboard.setHostLabel(d.displayName());
        setFullscreenContent(dashboard);
    }

    private void showDeviceMenu() {
        List<CharSequence> items = new ArrayList<>();
        for (Device d : devices) {
            String prefix = d.pin.equals(pin) ? "✓ " : "   ";
            items.add(prefix + d.displayName());
        }
        int addIndex = items.size();
        items.add("+ Добавить устройство");
        int removeIndex = devices.isEmpty() ? -1 : items.size();
        if (removeIndex >= 0) items.add("Отвязать текущее устройство");

        new AlertDialog.Builder(this)
                .setTitle("Привязанные устройства")
                .setItems(items.toArray(new CharSequence[0]), (dialog, which) -> {
                    if (which < devices.size()) {
                        Device chosen = devices.get(which);
                        if (!chosen.pin.equals(pin)) {
                            generation++;
                            ui.removeCallbacks(pollAgain);
                            activateDevice(chosen);
                            if (dashboard != null) {
                                dashboard.clearAll();
                                dashboard.setHostLabel(chosen.displayName());
                            }
                            if (active) poll();
                        }
                    } else if (which == addIndex) {
                        generation++;
                        ui.removeCallbacks(pollAgain);
                        connectScreen();
                        status.setText("Отсканируйте QR-код на новом компьютере, затем нажмите «Подключить к компьютеру» в браузере.");
                    } else if (which == removeIndex) {
                        removeCurrentDevice();
                    }
                })
                .show();
    }

    private void removeCurrentDevice() {
        generation++;
        ui.removeCallbacks(pollAgain);
        for (int i = 0; i < devices.size(); i++) {
            if (devices.get(i).pin.equals(pin)) {
                devices.remove(i);
                break;
            }
        }
        if (devices.isEmpty()) {
            server = "";
            pin = "";
            token = "";
            saveDevices();
            connectScreen();
            status.setText("Отсканируйте QR-код на компьютере, затем нажмите «Подключить к компьютеру» на странице в браузере.");
        } else {
            Device next = devices.get(0);
            activateDevice(next);
            if (dashboard != null) {
                dashboard.clearAll();
                dashboard.setHostLabel(next.displayName());
            } else {
                showDashboard();
            }
            if (active) poll();
        }
    }

    private void connectScreen() {
        dashboard = null;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setPadding(dp(24),dp(32),dp(24),dp(32));
        scroll.setBackgroundColor(Dashboard.DARK);
        scroll.addView(layout);
        setFullscreenContent(scroll);
        label("PhoneDock", 18, Color.rgb(147, 213, 182));
        label("Подключение к компьютеру", 28, Color.WHITE);
        status = label("", 16, Color.LTGRAY);
        if (!devices.isEmpty()) {
            Button back = new Button(this);
            back.setText("Назад к устройствам");
            back.setOnClickListener(v -> {
                Device fallback = findDevice(prefs.getString("active_pin", ""));
                if (fallback == null) fallback = devices.get(0);
                activateDevice(fallback);
                showDashboard();
                if (active) poll();
            });
            layout.addView(back);
        }
    }
    private void showPair() {
        status.setText("Введите шестизначный код с экрана компьютера.");
        EditText code = new EditText(this);
        code.setSingleLine();
        code.setContentDescription("Код сопряжения");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        layout.addView(code);
        Button button = new Button(this);
        button.setText("Подключить");
        layout.addView(button);
        button.setOnClickListener(v -> {
            String value = code.getText().toString();
            if (!value.matches("[0-9]{6}")) { code.setError("Нужно 6 цифр"); return; }
            button.setEnabled(false);
            request("/api/pair", value, (result, error, http) -> {
                button.setEnabled(true);
                if (error != null) { status.setText(error); return; }
                String issued = result.optString("token");
                if (!issued.matches("[0-9a-f]{64}")) {status.setText("Некорректный ответ компьютера.");return;}
                upsertDevice(server, pin, issued, "");
                showDashboard();
                if (active) poll();
            });
        });
    }
    private void poll() {
        ui.removeCallbacks(pollAgain);
        if (!active || token.isEmpty() || dashboard == null) return;
        request("/api/state", null, (result, error, http) -> {
            if (http == 401) {
                Device existing = findDevice(pin);
                if (existing != null) existing.token = "";
                token = "";
                connectScreen();
                showPair();
                return;
            }
            if (error == null) {
                dashboard.update(result);
                String machine = result.optString("host");
                Device d = findDevice(pin);
                if (d != null && (!server.equals(d.server) || (!machine.isEmpty() && !machine.equals(d.host)))) {
                    d.server = server;
                    if (!machine.isEmpty()) d.host = machine;
                    saveDevices();
                }
            } else dashboard.offline(error);
            ui.removeCallbacks(pollAgain);
            if (active) ui.postDelayed(pollAgain, 2000);
        });
    }

    private interface Reply { void done(JSONObject body, String error, int http); }
    private static SSLSocketFactory pinned(String key) throws GeneralSecurityException {
        X509TrustManager trust = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] c, String auth) throws CertificateException { throw new CertificateException(); }
            public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                if (chain == null || chain.length == 0) throw new CertificateException();
                chain[0].checkValidity();
                try {
                    byte[] digest = MessageDigest.getInstance("SHA-256").digest(chain[0].getPublicKey().getEncoded());
                    StringBuilder hex = new StringBuilder();
                    for (byte b : digest) hex.append(String.format(java.util.Locale.ROOT,"%02x",b & 255));
                    if (!key.contentEquals(hex)) throw new CertificateException("PhoneDock identity mismatch");
                } catch (NoSuchAlgorithmException e) { throw new CertificateException(e); }
            }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{trust}, null);
        return context.getSocketFactory();
    }

    private void request(String path, String code, Reply callback) {
        final String base = server, key = pin, credential = token;
        final int version = generation;
        worker.execute(() -> {
            JSONObject body = null;
            String error = null;
            int http = 0;
            HttpsURLConnection c = null;
            try {
                c = (HttpsURLConnection) new URI(base + path).toURL().openConnection();
                c.setSSLSocketFactory(pinned(key));
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(4000);
                c.setReadTimeout(4000);
                if (code != null) {
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type","application/json");
                    try (OutputStream out = c.getOutputStream()) {
                        out.write(new JSONObject().put("code",code).toString().getBytes(StandardCharsets.UTF_8));
                    }
                } else c.setRequestProperty("Authorization","Bearer " + credential);
                http = c.getResponseCode();
                if (http == 200) {
                    try (InputStream in = c.getInputStream()) {
                        ByteArrayOutputStream data = new ByteArrayOutputStream();
                        byte[] buffer = new byte[512];
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            if (data.size() + n > 8192) throw new IOException();
                            data.write(buffer,0,n);
                        }
                        body = new JSONObject(data.toString("UTF-8"));
                    }
                } else if (http == 429) error = "Слишком много попыток. Подождите минуту.";
                else if (http == 401) error = "Код неверен или истёк. Обновите страницу на ПК.";
                else error = "Компьютер временно недоступен.";
            } catch (Exception e) {
                error = "Нет защищённого соединения. Проверьте Wi-Fi и адрес компьютера.";
            } finally { if (c != null) c.disconnect(); }
            final JSONObject result = body;
            final String message = error;
            final int response = http;
            ui.post(() -> { if (version == generation) callback.done(result, message, response); });
        });
    }
}
