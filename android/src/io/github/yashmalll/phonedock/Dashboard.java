package io.github.yashmalll.phonedock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.Calendar;
import java.util.Locale;

final class Dashboard extends ScrollView {
    private static final int PAPER = 0xffe6f4d0, INK = 0xff1a3027, DARK = 0xff0f1815;
    private static final int TILE = 0xff19251f, LINE = 0xff344139, WHITE = 0xffedf4e9;
    private static final int MINT = 0xffa4edbd, GOLD = 0xfff4c996, MUTED = 0xffb3c1b6;
    private static final int FILL = -1, WRAP = -2;
    private final LinearLayout page, body, readings;
    private final FrameLayout clockFace;
    private final TextView host, connection;
    private final View indicator;
    private final TextClock clock;
    private final Metric cpu, memory;
    private int measuredWidth, measuredHeight;
    private boolean connected;

    Dashboard(Context context) {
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
        View logo = new View(context);
        logo.setBackground(pill(0, MINT, 4));
        header.addView(logo, new LinearLayout.LayoutParams(dp(14), dp(21)));
        TextView brand = text("PhoneDock", 20, WHITE, "sans-serif-medium");
        addAfter(header, brand, 9);
        host = text("", 14, MUTED, "sans-serif");
        host.setMaxLines(1);
        host.setEllipsize(TextUtils.TruncateAt.END);
        host.setGravity(Gravity.END);
        LinearLayout.LayoutParams nameSize = new LinearLayout.LayoutParams(0, WRAP, 1);
        nameSize.leftMargin = dp(12);
        header.addView(host, nameSize);
        indicator = new View(context);
        LinearLayout.LayoutParams dotSize = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotSize.leftMargin = dp(14);
        header.addView(indicator, dotSize);
        connection = text("", 13, MUTED, "sans-serif-medium");
        addAfter(header, connection, 6);

        body = new LinearLayout(context);
        LinearLayout.LayoutParams bodySize = new LinearLayout.LayoutParams(FILL, WRAP);
        bodySize.topMargin = dp(12);
        page.addView(body, bodySize);

        clockFace = new FrameLayout(context);
        clockFace.setBackground(pill(PAPER, 0, 22));
        clockFace.setClipToOutline(true);
        clockFace.addView(new Dial(context), new FrameLayout.LayoutParams(FILL, FILL));
        LinearLayout timeBox = column();
        timeBox.setPadding(dp(18), 0, dp(8), dp(11));
        TextClock date = new TextClock(context);
        style(date, 15, INK, "sans-serif-medium");
        date.setFormat12Hour("EEE, d MMMM");
        date.setFormat24Hour("EEE, d MMMM");
        timeBox.addView(date);
        clock = new TextClock(context);
        style(clock, 60, INK, "sans-serif-light");
        clock.setLetterSpacing(-0.06f);
        clock.setIncludeFontPadding(false);
        clock.setSingleLine();
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        timeBox.addView(clock);
        clockFace.addView(timeBox, new FrameLayout.LayoutParams(FILL, WRAP, Gravity.BOTTOM));

        readings = column();
        cpu = new Metric("Процессор", MINT);
        memory = new Metric("Память", GOLD);
        readings.addView(cpu, new LinearLayout.LayoutParams(FILL, 0, 1));
        LinearLayout.LayoutParams ramSize = new LinearLayout.LayoutParams(FILL, 0, 1);
        ramSize.topMargin = dp(8);
        readings.addView(memory, ramSize);
        body.addView(clockFace);
        body.addView(readings);
        linkState("Подключение", GOLD, false);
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
            boolean wide = width >= dp(480);
            int pad = width >= dp(650) ? 22 : 14;
            page.setPadding(dp(pad), dp(10), dp(pad), dp(10));
            body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            float scale = getResources().getConfiguration().fontScale;
            int panelHeight = Math.max(dp(180 * Math.max(1f, scale)), Math.min(dp(370), height - dp(62)));
            LinearLayout.LayoutParams left = wide ? new LinearLayout.LayoutParams(0, panelHeight, 0.42f)
                                                  : new LinearLayout.LayoutParams(FILL, dp(206));
            LinearLayout.LayoutParams right = wide ? new LinearLayout.LayoutParams(0, panelHeight, 0.58f)
                                                   : new LinearLayout.LayoutParams(FILL, dp(228 * Math.max(1f, scale)));
            if (wide) right.leftMargin = dp(10); else right.topMargin = dp(10);
            clockFace.setLayoutParams(left);
            readings.setLayoutParams(right);
            float clockWidth = wide ? (width - dp(2 * pad + 10)) * 0.42f : width - dp(2 * pad);
            // Fit five tabular characters while retaining the user's font scaling for other text.
            clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    Math.min(dp(110), (clockWidth - dp(30)) / 2.55f));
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
    void update(String machine, int cpuLoad, int ramLoad) {
        host.setText(machine);
        connection.setContentDescription(null);
        linkState("В сети", MINT, true);
        cpu.sample(cpuLoad);
        memory.sample(ramLoad);
    }
    void offline(String message) {
        if (connected) {
            cpu.clear();
            memory.clear();
        }
        linkState("Нет связи", GOLD, false);
        connection.setContentDescription(message);
    }

    private final class Metric extends LinearLayout {
        private final TextView value;
        private final Trace trace;
        Metric(String label, int accent) {
            super(Dashboard.this.getContext());
            setPadding(dp(15), dp(8), dp(12), dp(8));
            setGravity(Gravity.CENTER_VERTICAL);
            setBackground(pill(TILE, LINE, 18));
            LinearLayout numbers = column();
            TextView name = text(label, 14, MUTED, "sans-serif-medium");
            numbers.addView(name);
            value = text("—", 33, accent, "sans-serif-medium");
            value.setLetterSpacing(-0.045f);
            numbers.addView(value);
            numbers.setMinimumWidth((int) Math.ceil(Math.max(name.getPaint().measureText("Процессор"),
                    value.getPaint().measureText("100%"))));
            addView(numbers, new LinearLayout.LayoutParams(WRAP, WRAP));
            trace = new Trace(getContext(), accent);
            LinearLayout.LayoutParams plot = new LinearLayout.LayoutParams(0, FILL, 1);
            plot.leftMargin = dp(14);
            addView(trace, plot);
        }
        void sample(int v) {
            if (v < 0 || v > 100) { clear(); return; }
            value.setText(String.format(Locale.getDefault(), "%d%%", v));
            trace.append(v);
        }
        void clear() { value.setText("—"); trace.samples.clear(); trace.invalidate(); }
    }

    private final class Trace extends View {
        private static final long WINDOW_MS = 60_000L;
        private final ArrayDeque<Sample> samples = new ArrayDeque<>();
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path(), area = new Path();
        private final int accent;
        Trace(Context c, int accent) {
            super(c);
            this.accent = accent;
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
            long end = samples.getLast().time;
            float firstX = r, x = r, y = bottom;
            path.reset();
            for (Sample sample : samples) {
                x = r - (end - sample.time) * (r - l) / WINDOW_MS;
                y = bottom - sample.value * (bottom - top) / 100f;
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
            pen.setColor(0xff9aad96);
            for (int index = 0; index < 60; index++) {
                boolean hour = index % 5 == 0;
                pen.setStrokeWidth(hour ? dp(2) : dp(1));
                canvas.drawLine(0, -radius, 0, -radius * (hour ? .81f : .94f), pen);
                canvas.rotate(6);
            }
            now.setTimeZone(java.util.TimeZone.getDefault());
            now.setTimeInMillis(System.currentTimeMillis());
            int minute = now.get(Calendar.MINUTE);
            pen.setColor(INK);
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
