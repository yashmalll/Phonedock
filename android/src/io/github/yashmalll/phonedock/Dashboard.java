package io.github.yashmalll.phonedock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class Dashboard extends ScrollView {
    static final int DARK = 0xff090d0f;
    private static final int CLOCK_SURFACE = 0xff152223, CLOCK_TEXT = 0xffdce9e5;
    private static final int TILE = 0xff11181b, LINE = 0xff263236, WHITE = 0xffedf4f1;
    private static final int MINT = 0xff93d5b6, GOLD = 0xffe2bd91, MUTED = 0xffa1b1b1;
    private static final int PAGE_DOT = 0xff657678;
    private static final int FILL = -1, WRAP = -2;
    private static final int GRID_COLS = 12, GRID_ROWS = 6;
    private final LinearLayout page, pageBar;
    private final GridBoard board;
    private final FrameLayout clockFace;
    private final Dial dial;
    private final TextView host, connection;
    private final View indicator;
    private final TextClock date, clock;
    private final List<Metric> metrics = new ArrayList<>();
    private int measuredWidth, measuredHeight;
    private boolean connected;
    private boolean showDial = true, clock24h = true;
    private int activePageIdx = 0;
    private float touchDownX, touchDownY;
    private String appliedConfig = "";
    private JSONObject lastConfig, lastState;

    Dashboard(Context context, Runnable onDeviceTap) {
        super(context);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setBackgroundColor(DARK);
        page = column();
        page.setGravity(Gravity.CENTER_VERTICAL);
        addView(page);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(header, new LinearLayout.LayoutParams(FILL, WRAP));

        host = text("Устройства ▾", 14, MUTED, "sans-serif-medium");
        host.setMaxLines(1);
        host.setEllipsize(TextUtils.TruncateAt.END);
        host.setGravity(Gravity.START);
        host.setPadding(dp(2), dp(2), dp(8), dp(2));
        if (onDeviceTap != null) host.setOnClickListener(v -> onDeviceTap.run());
        header.addView(host, new LinearLayout.LayoutParams(0, WRAP, 1));

        indicator = new View(context);
        LinearLayout.LayoutParams dotSize = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotSize.leftMargin = dp(8);
        header.addView(indicator, dotSize);
        connection = text("", 13, MUTED, "sans-serif-medium");
        addAfter(header, connection, 6);

        board = new GridBoard(context);
        LinearLayout.LayoutParams boardSize = new LinearLayout.LayoutParams(FILL, dp(320));
        boardSize.topMargin = dp(6);
        page.addView(board, boardSize);

        pageBar = new LinearLayout(context);
        pageBar.setGravity(Gravity.CENTER);
        pageBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams barSize = new LinearLayout.LayoutParams(WRAP, WRAP);
        barSize.gravity = Gravity.CENTER_HORIZONTAL;
        barSize.topMargin = dp(4);
        page.addView(pageBar, barSize);

        clockFace = new FrameLayout(context);
        clockFace.setBackground(pill(CLOCK_SURFACE, LINE, 22));
        clockFace.setClipToOutline(true);
        dial = new Dial(context);
        clockFace.addView(dial, new FrameLayout.LayoutParams(FILL, FILL));
        LinearLayout timeBox = column();
        timeBox.setPadding(dp(18), 0, dp(8), dp(11));
        date = new TextClock(context);
        style(date, 15, MUTED, "sans-serif-medium");
        date.setFormat12Hour("EEE, d MMMM");
        date.setFormat24Hour("EEE, d MMMM");
        timeBox.addView(date);
        clock = new TextClock(context);
        style(clock, 60, CLOCK_TEXT, "sans-serif-light");
        clock.setLetterSpacing(-0.06f);
        clock.setIncludeFontPadding(false);
        clock.setSingleLine();
        applyClockFormat();
        timeBox.addView(clock);
        clockFace.addView(timeBox, new FrameLayout.LayoutParams(FILL, WRAP, Gravity.BOTTOM));

        addDefaultTiles();
        linkState("Подключение", GOLD, false);
    }

    private void addDefaultTiles() {
        metrics.clear();
        board.clearTiles();
        board.addTile(clockFace, 0, 0, 5, 6);
        addMetric("cpu", "Процессор", MINT, 5, 0, 7, 3);
        addMetric("memory", "Память", GOLD, 5, 3, 7, 3);
    }

    private void addMetric(String id, String label, int accent, int x, int y, int w, int h) {
        Metric m = new Metric(id, label, accent, w >= 4 && h >= 2);
        metrics.add(m);
        board.addTile(m, x, y, w, h);
    }

    private void applyClockFormat() {
        String fmt = clock24h ? "HH:mm" : "h:mm a";
        clock.setFormat12Hour(fmt);
        clock.setFormat24Hour(fmt);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    private GradientDrawable pill(int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }
    private TextView text(String value, int size, int color, String family) {
        TextView v = new TextView(getContext());
        style(v, size, color, family);
        v.setText(value);
        return v;
    }
    private void style(TextView v, int size, int color, String family) {
        v.setTextColor(color);
        v.setTextSize(size);
        v.setTypeface(Typeface.create(family, Typeface.NORMAL));
        v.setIncludeFontPadding(false);
    }
    private void addAfter(LinearLayout row, View view, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
        p.leftMargin = dp(margin);
        row.addView(view, p);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int height = MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom();
        if (width != measuredWidth || height != measuredHeight) {
            measuredWidth = width;
            measuredHeight = height;
            int pad = width >= dp(650) ? 18 : 10;
            page.setPadding(dp(pad), dp(4), dp(pad), dp(4));
            float scale = getResources().getConfiguration().fontScale;
            int headerHeight = Math.round(dp(16) * Math.max(1f, scale));
            int reserve = headerHeight + dp(pageBar.getVisibility() == View.VISIBLE ? 52 : 14);
            int boardHeight = Math.max(dp(220 * Math.max(1f, scale)), height - reserve);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) board.getLayoutParams();
            lp.height = boardHeight;
            board.setLayoutParams(lp);
            int clockW = board.widthForCols(width - dp(2 * pad));
            float divisor = clock24h ? 2.55f : 3.6f;
            clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    Math.min(dp(110), Math.max(dp(24), (clockW - dp(30)) / divisor)));
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void linkState(String name, int color, boolean online) {
        if (!name.contentEquals(connection.getText())) {
            connection.setText(name);
            indicator.setBackground(pill(color, 0, 8));
        }
        connected = online;
    }

    void setHostLabel(String machine) {
        if (machine == null || machine.isEmpty()) host.setText("Устройства ▾");
        else host.setText(machine + " ▾");
    }

    void clearAll() {
        for (Metric m : metrics) m.clear();
        linkState("Подключение", GOLD, false);
    }

    private void switchPage(int delta) {
        if (lastConfig == null) return;
        JSONArray pages = lastConfig.optJSONArray("pages");
        if (pages == null || pages.length() <= 1) return;
        int next = Math.max(0, Math.min(pages.length() - 1, activePageIdx + delta));
        if (next == activePageIdx) return;
        activePageIdx = next;
        appliedConfig = "";
        applyConfig(lastConfig);
        if (lastState != null) applyMetrics(lastState);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchDownX = ev.getX();
            touchDownY = ev.getY();
        } else if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = ev.getX() - touchDownX;
            float dy = ev.getY() - touchDownY;
            if (Math.abs(dx) > dp(48) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                switchPage(dx < 0 ? 1 : -1);
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void renderPageTabs(JSONArray pages) {
        pageBar.removeAllViews();
        if (pages == null || pages.length() <= 1) {
            pageBar.setVisibility(View.GONE);
            return;
        }
        pageBar.setVisibility(View.VISIBLE);
        for (int i = 0; i < pages.length(); i++) {
            final int targetIdx = i;
            boolean isActive = i == activePageIdx;
            FrameLayout target = new FrameLayout(getContext());
            View dot = new View(getContext());
            dot.setBackground(pill(isActive ? MINT : PAGE_DOT, 0, 8));
            int size = dp(isActive ? 7 : 5);
            target.addView(dot, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            JSONObject item = pages.optJSONObject(i);
            String name = item == null ? "" : item.optString("name");
            target.setContentDescription(name.isEmpty() ? "Страница " + (i + 1) : name);
            target.setSelected(isActive);
            target.setFocusable(true);
            target.setOnClickListener(v -> {
                if (activePageIdx != targetIdx) {
                    activePageIdx = targetIdx;
                    appliedConfig = "";
                    if (lastConfig != null) applyConfig(lastConfig);
                    if (lastState != null) applyMetrics(lastState);
                }
            });
            pageBar.addView(target, new LinearLayout.LayoutParams(dp(30), dp(34)));
        }
    }

    void applyConfig(JSONObject cfg) {
        if (cfg == null) return;
        lastConfig = cfg;
        JSONArray pages = cfg.optJSONArray("pages");
        if (pages != null && activePageIdx >= pages.length()) activePageIdx = 0;
        String signature = activePageIdx + "|" + cfg.toString();
        if (signature.equals(appliedConfig)) return;
        appliedConfig = signature;

        clock24h = cfg.optBoolean("clock24h", true);
        showDial = cfg.optBoolean("showDial", true);
        dial.setVisibility(showDial ? View.VISIBLE : View.GONE);
        applyClockFormat();

        renderPageTabs(pages);

        JSONArray tiles = null;
        if (pages != null && pages.length() > 0) {
            JSONObject activePage = pages.optJSONObject(activePageIdx);
            if (activePage != null) tiles = activePage.optJSONArray("tiles");
        } else {
            tiles = cfg.optJSONArray("tiles");
        }

        metrics.clear();
        board.clearTiles();
        if (tiles != null) {
            for (int i = 0; i < tiles.length(); i++) {
                JSONObject t = tiles.optJSONObject(i);
                if (t == null || !t.optBoolean("enabled", true)) continue;
                String id = t.optString("id");
                int w = Math.max(1, Math.min(GRID_COLS, t.optInt("w", 4)));
                int h = Math.max(1, Math.min(GRID_ROWS, t.optInt("h", 3)));
                int x = Math.max(0, Math.min(GRID_COLS - w, t.optInt("x", 0)));
                int y = Math.max(0, Math.min(GRID_ROWS - h, t.optInt("y", 0)));
                if ("clock".equals(id)) {
                    if (clockFace.getParent() == null) board.addTile(clockFace, x, y, w, h);
                    continue;
                }
                String label = t.optString("label", id);
                int accent = parseColor(t.optString("color"), defaultColor(id));
                addMetric(id, label, accent, x, y, w, h);
            }
        }
        measuredWidth = -1;
        requestLayout();
    }

    private static int parseColor(String hex, int fallback) {
        if (hex == null || !hex.matches("#[0-9a-fA-F]{6}")) return fallback;
        try {
            return Color.parseColor(hex);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static int defaultColor(String id) {
        switch (id) {
            case "memory": return GOLD;
            case "swap": return 0xfff0a6ca;
            case "disk": return 0xff8cc8ff;
            case "temp": return 0xfff29ca3;
            case "net": return 0xffd4b5ff;
            case "uptime": return WHITE;
            default: return MINT;
        }
    }

    private void applyMetrics(JSONObject state) {
        for (Metric m : metrics) {
            switch (m.id) {
                case "cpu": m.sample(state.optInt("cpu", -1)); break;
                case "swap": m.sample(state.optInt("swap", -1)); break;
                case "memory": m.sample(state.optInt("memory", -1)); break;
                case "disk": m.sample(state.optInt("disk", -1)); break;
                case "temp": m.sample(state.optInt("temp", -1)); break;
                case "net": m.sample(state.optInt("net", -1)); break;
                case "uptime": m.sampleLong(state.optLong("uptime", -1)); break;
            }
        }
    }

    void update(JSONObject state) {
        lastState = state;
        setHostLabel(state.optString("host"));
        connection.setContentDescription(null);
        linkState("В сети", MINT, true);
        applyConfig(state.optJSONObject("config"));
        applyMetrics(state);
    }

    void offline(String message) {
        if (connected) {
            for (Metric m : metrics) m.clear();
        }
        linkState("Нет связи", GOLD, false);
        connection.setContentDescription(message);
    }

    private static final class Placed {
        final View view;
        final int x, y, w, h;
        Placed(View view, int x, int y, int w, int h) {
            this.view = view; this.x = x; this.y = y; this.w = w; this.h = h;
        }
    }

    private final class GridBoard extends ViewGroup {
        private final List<Placed> items = new ArrayList<>();
        private int clockCols = 5;
        GridBoard(Context c) { super(c); }
        void clearTiles() { items.clear(); removeAllViews(); clockCols = 5; }
        void addTile(View v, int x, int y, int w, int h) {
            if (v == clockFace) clockCols = w;
            items.add(new Placed(v, x, y, w, h));
            addView(v);
        }
        int widthForCols(int totalWidth) {
            return Math.round(totalWidth * (clockCols / (float) GRID_COLS));
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            int gap = dp(8);
            float cellW = (width + gap) / (float) GRID_COLS;
            float cellH = (height + gap) / (float) GRID_ROWS;
            for (Placed p : items) {
                int cw = Math.max(0, Math.round(p.w * cellW) - gap);
                int ch = Math.max(0, Math.round(p.h * cellH) - gap);
                p.view.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, height);
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int height = b - t;
            int gap = dp(8);
            float cellW = (width + gap) / (float) GRID_COLS;
            float cellH = (height + gap) / (float) GRID_ROWS;
            for (Placed p : items) {
                int left = Math.round(p.x * cellW);
                int top = Math.round(p.y * cellH);
                int right = Math.max(left, Math.round((p.x + p.w) * cellW) - gap);
                int bottom = Math.max(top, Math.round((p.y + p.h) * cellH) - gap);
                p.view.layout(left, top, right, bottom);
            }
        }
    }

    private final class Metric extends LinearLayout {
        final String id;
        private final TextView value;
        private final Trace trace;
        Metric(String id, String label, int accent, boolean showChart) {
            super(Dashboard.this.getContext());
            this.id = id;
            setPadding(dp(14), dp(8), dp(12), dp(8));
            setGravity(Gravity.CENTER_VERTICAL);
            setBackground(pill(TILE, LINE, 18));
            LinearLayout numbers = column();
            TextView name = text(label, 14, MUTED, "sans-serif-medium");
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.END);
            numbers.addView(name);
            value = text("—", 28, accent, "sans-serif-medium");
            value.setLetterSpacing(-0.045f);
            numbers.addView(value);
            addView(numbers, new LinearLayout.LayoutParams(WRAP, WRAP));
            trace = new Trace(getContext(), accent, "net".equals(id));
            LinearLayout.LayoutParams plot = new LinearLayout.LayoutParams(0, FILL, 1);
            plot.leftMargin = dp(12);
            addView(trace, plot);
            if ("uptime".equals(id) || !showChart) trace.setVisibility(View.GONE);
        }
        void sample(int v) {
            if ("temp".equals(id)) {
                if (v < 0) { clear(); return; }
                value.setText(String.format(Locale.getDefault(), "%d°", v));
                trace.append(Math.min(100, v));
                return;
            }
            if ("net".equals(id)) {
                if (v < 0) { clear(); return; }
                if (v >= 1024) value.setText(String.format(Locale.getDefault(), "%.1f МБ/с", v / 1024f));
                else value.setText(String.format(Locale.getDefault(), "%d КБ/с", v));
                trace.append(v);
                return;
            }
            if (v < 0 || v > 100) { clear(); return; }
            value.setText(String.format(Locale.getDefault(), "%d%%", v));
            trace.append(v);
        }
        void sampleLong(long sec) {
            if (sec < 0) { clear(); return; }
            long days = sec / 86400;
            long hours = (sec % 86400) / 3600;
            long mins = (sec % 3600) / 60;
            if (days > 0) value.setText(String.format(Locale.getDefault(), "%dд %dч", days, hours));
            else if (hours > 0) value.setText(String.format(Locale.getDefault(), "%dч %dм", hours, mins));
            else value.setText(String.format(Locale.getDefault(), "%dм", mins));
        }
        void clear() { value.setText("—"); trace.samples.clear(); trace.invalidate(); }
    }

    private final class Trace extends View {
        private static final long WINDOW_MS = 60_000L;
        private final ArrayDeque<Sample> samples = new ArrayDeque<>();
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path(), area = new Path();
        private final int accent;
        private final boolean autoScale;
        Trace(Context c, int accent, boolean autoScale) {
            super(c);
            this.accent = accent;
            this.autoScale = autoScale;
            setContentDescription("График за последнюю минуту");
        }
        void append(int v) {
            long now = SystemClock.elapsedRealtime();
            if (!samples.isEmpty() && now - samples.getLast().time > 6000) samples.clear();
            while (!samples.isEmpty() && now - samples.getFirst().time > WINDOW_MS) samples.removeFirst();
            samples.addLast(new Sample(now, v));
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            float l = dp(2), r = getWidth() - dp(4), top = dp(8), bottom = getHeight() - dp(8);
            if (r <= l || bottom <= top) return;
            pen.setStyle(Paint.Style.FILL);
            pen.setColor(LINE);
            pen.setStrokeWidth(dp(1));
            for (int i = 0; i <= 2; i++) {
                float y = top + (bottom - top) * i / 2;
                canvas.drawLine(l, y, r, y, pen);
            }
            if (samples.isEmpty()) return;
            float maxVal = 100f;
            if (autoScale) {
                maxVal = 10f;
                for (Sample s : samples) if (s.value > maxVal) maxVal = s.value;
            }
            long end = samples.getLast().time;
            float firstX = r, x = r, y = bottom;
            path.reset();
            for (Sample sample : samples) {
                x = r - (end - sample.time) * (r - l) / WINDOW_MS;
                y = bottom - Math.min(maxVal, sample.value) * (bottom - top) / maxVal;
                if (sample == samples.getFirst()) { firstX = x; path.moveTo(x, y); }
                else path.lineTo(x, y);
            }
            area.set(path);
            area.lineTo(x, bottom);
            area.lineTo(firstX, bottom);
            area.close();
            pen.setColor((accent & 0x00ffffff) | 0x20000000);
            canvas.drawPath(area, pen);
            pen.setColor(accent);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(dp(2));
            pen.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(path, pen);
            pen.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, y, dp(3), pen);
        }
    }

    private static final class Sample {
        final long time;
        final int value;
        Sample(long time, int value) { this.time = time; this.value = value; }
    }

    // An analogue dial shares the minute tick with the digital clock; no animation loop.
    private final class Dial extends View {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Calendar now = Calendar.getInstance();
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                invalidate();
                postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L);
            }
        };
        Dial(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); tick.run(); }
        @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }
        @Override protected void onDraw(Canvas canvas) {
            float radius = Math.min(dp(48), Math.min(getWidth() * .17f, getHeight() * .17f));
            canvas.save();
            canvas.translate(getWidth() - dp(15) - radius, dp(14) + radius);
            pen.setColor(PAGE_DOT);
            for (int index = 0; index < 60; index++) {
                boolean hour = index % 5 == 0;
                pen.setStrokeWidth(hour ? dp(2) : dp(1));
                canvas.drawLine(0, -radius, 0, -radius * (hour ? .81f : .94f), pen);
                canvas.rotate(6);
            }
            now.setTimeZone(java.util.TimeZone.getDefault());
            now.setTimeInMillis(System.currentTimeMillis());
            int minute = now.get(Calendar.MINUTE);
            pen.setColor(CLOCK_TEXT);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeWidth(dp(2));
            canvas.rotate((now.get(Calendar.HOUR) + minute / 60f) * 30f);
            canvas.drawLine(0, 0, 0, -radius * .48f, pen);
            canvas.rotate(minute * 6f - (now.get(Calendar.HOUR) + minute / 60f) * 30f);
            canvas.drawLine(0, 0, 0, -radius * .69f, pen);
            canvas.drawCircle(0, 0, dp(2), pen);
            canvas.restore();
        }
    }
}
