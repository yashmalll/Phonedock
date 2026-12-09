package io.github.yashmalll.phonedock;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.json.JSONObject;

public final class DockActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(android.os.Looper.getMainLooper());
    private LinearLayout layout;
    private TextView status;
    private Dashboard dashboard;
    private SharedPreferences prefs;
    private String server, pin, token;
    private boolean active;
    private int generation;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("dock", MODE_PRIVATE);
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

    private void select(Intent intent) {
        generation++;
        ui.removeCallbacks(pollAgain);
        server = prefs.getString("server", "");
        pin = prefs.getString("pin", "");
        token = prefs.getString("token", "");
        Uri link = intent.getData();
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
                // Reuse a credential across DHCP changes only for the same pinned computer.
                if (!key.equals(pin)) token = "";
                server = endpoint.toString();
                pin = key;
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
        if (server.isEmpty()) status.setText("Отсканируйте QR-код на компьютере, затем нажмите «Подключить к компьютеру» на странице в браузере.");
        else showPair();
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
    private void showDashboard() {
        dashboard = new Dashboard(this);
        dashboard.setFitsSystemWindows(true);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(dashboard);
    }
    private void connectScreen() {
        dashboard = null;
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setPadding(dp(24),dp(32),dp(24),dp(32));
        layout.setBackgroundColor(Color.rgb(16,23,19));
        scroll.addView(layout);
        setContentView(scroll);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        label("PhoneDock", 18, Color.rgb(181,235,141));
        label("Подключение к компьютеру", 28, Color.WHITE);
        status = label("", 16, Color.LTGRAY);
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
                token = issued;
                remember();
                showDashboard();
                if (active) poll();
            });
        });
    }
    private void remember() {
        prefs.edit().putString("server", server).putString("pin", pin).putString("token", token).apply();
    }
    private void poll() {
        ui.removeCallbacks(pollAgain);
        if (!active || token.isEmpty() || dashboard == null) return;
        request("/api/state", null, (result, error, http) -> {
            if (http == 401) {
                token = "";
                remember();
                connectScreen();
                showPair();
                return;
            }
            if (error == null) {
                dashboard.update(result.optString("host"), result.optInt("cpu", -1), result.optInt("memory", -1));
                if (!server.equals(prefs.getString("server", ""))) remember();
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
