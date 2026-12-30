package com.example.netcellanalyzer;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.CellInfo;
import android.telephony.TelephonyManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.location.LocationManagerCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final long INTERVAL_MS = 20_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            measure();
            handler.postDelayed(this, INTERVAL_MS);
        }
    };
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<String[]> permission = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                asked = true;
                restart();
            });

    private DatabaseHelper database;
    private TelephonyManager telephony;
    private boolean started;
    private boolean asked;

    private TextView power, type, operator, snr, band, cell, time, notice, empty;
    private Button noticeButton, sync;
    private TextView from, to;
    // Minutes as "yyyy-MM-dd HH:mm". A null pick means the first or the latest reading.
    private String first, latest, pickedFrom, pickedTo;
    private boolean drawn;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        fitSystemBars();

        power = findViewById(R.id.power);
        type = findViewById(R.id.networkType);
        operator = row(R.id.rowOperator, R.string.operator);
        snr = row(R.id.rowSnr, R.string.snr);
        band = row(R.id.rowBand, R.string.frequency_band);
        cell = row(R.id.rowCell, R.string.cell_id);
        time = row(R.id.rowTime, R.string.time_stamp);
        notice = findViewById(R.id.notice);
        noticeButton = findViewById(R.id.noticeButton);
        empty = findViewById(R.id.empty);
        sync = findViewById(R.id.syncButton);
        from = findViewById(R.id.from);
        to = findViewById(R.id.to);
        from.setOnClickListener(v -> pick(true));
        to.setOnClickListener(v -> pick(false));
        sync.setOnClickListener(v -> {
            pickedTo = null;
            refresh(true);
            restart();
        });

        if (state != null) {
            asked = state.getBoolean("asked");
            pickedFrom = state.getString("from");
            pickedTo = state.getString("to");
        }
        database = new DatabaseHelper(this);
        telephony = getSystemService(TelephonyManager.class);
        refresh(true);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("asked", asked);
        state.putString("from", pickedFrom);
        state.putString("to", pickedTo);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        restart();
    }

    @Override
    protected void onStop() {
        started = false;
        handler.removeCallbacks(tick);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        io.execute(database::close);
        io.shutdown();
        super.onDestroy();
    }

    private void restart() {
        handler.removeCallbacks(tick);
        if (!started) return;
        if (!allowed()) {
            clearLive();
            showNotice(R.string.need_location, R.string.allow, v -> askPermission());
            if (!asked) {
                asked = true;
                askPermission();
            }
            return;
        }
        tick.run();
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean refusedBefore;

    private void askPermission() {
        // After two refusals Android stops showing its dialog, so open the app's settings.
        if (refusedBefore
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            return;
        }
        refusedBefore = true;
        permission.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION});
    }

    private void measure() {
        if (!allowed()) {
            restart();
            return;
        }
        if (!LocationManagerCompat.isLocationEnabled(getSystemService(LocationManager.class))) {
            clearLive();
            showNotice(R.string.location_off, R.string.turn_on,
                    v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                telephony.requestCellInfoUpdate(getMainExecutor(),
                        new TelephonyManager.CellInfoCallback() {
                            @Override
                            public void onCellInfo(@NonNull List<CellInfo> cells) {
                                show(cells);
                            }

                            @Override
                            public void onError(int code, Throwable detail) {
                                show(Collections.emptyList());
                            }
                        });
            } else {
                show(telephony.getAllCellInfo());
            }
        } catch (SecurityException | IllegalStateException | UnsupportedOperationException e) {
            show(Collections.emptyList()); // permission just revoked, or no mobile radio
        }
    }

    private void show(List<CellInfo> cells) {
        if (!started) return;
        String now = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        Reading r = CellReader.read(cells, telephony.getNetworkOperatorName(), now);
        if (r == null) {
            clearLive();
            showNotice(R.string.no_signal, 0, null);
            return;
        }
        notice.setVisibility(View.GONE);
        noticeButton.setVisibility(View.GONE);
        power.setText(getString(R.string.dbm, number(r.dbm)));
        type.setText(r.networkType);
        operator.setText(Stats.displayName(r.operator));
        snr.setText(r.snr == null ? getString(R.string.not_reported)
                : getString(R.string.db, number(r.snr)));
        Integer mhz = r.band == null ? null : Bands.megahertz(r.band);
        band.setText(r.band == null ? getString(R.string.not_reported)
                : mhz == null ? getString(R.string.band, r.band)
                : getString(R.string.band_mhz, r.band, mhz));
        cell.setText(r.cellId == null ? getString(R.string.not_reported) : String.valueOf(r.cellId));
        time.setText(r.timestamp);
        io.execute(() -> database.logData(r));
        refresh(false);
    }

    private void clearLive() {
        power.setText(getString(R.string.dbm, "––"));
        type.setText("––");
        for (TextView v : new TextView[]{operator, snr, band, cell, time}) v.setText("––");
    }

    private void showNotice(int message, int action, View.OnClickListener onClick) {
        notice.setText(message);
        notice.setVisibility(View.VISIBLE);
        noticeButton.setVisibility(action == 0 ? View.GONE : View.VISIBLE);
        if (action != 0) noticeButton.setText(action);
        noticeButton.setOnClickListener(onClick);
    }

    /** Reloads the dates and the charts together, so they always describe the same readings. */
    private void refresh(boolean animate) {
        String a = pickedFrom, b = pickedTo;
        io.execute(() -> {
            String[] range = database.getRange();
            Stats stats = range == null ? null : new Stats(database.getReadings(
                    a == null ? range[0] : a, b == null ? range[1] : b));
            runOnUiThread(() -> {
                // Skip a result that was overtaken by a newer pick.
                if (isDestroyed() || !Objects.equals(a, pickedFrom)
                        || !Objects.equals(b, pickedTo)) return;
                from.setEnabled(range != null);
                to.setEnabled(range != null);
                empty.setVisibility(stats == null || stats.count == 0 ? View.VISIBLE : View.GONE);
                empty.setText(range == null ? R.string.no_readings : R.string.no_readings_in_range);
                if (range == null) return;
                first = range[0];
                latest = range[1];
                from.setText(label(a == null ? first : a));
                to.setText(label(b == null ? latest : b));
                draw(stats, animate || !drawn);
                drawn = true;
            });
        });
    }

    /** Asks for a day, then a time, for one end of the range. */
    private void pick(boolean start) {
        String current = start ? (pickedFrom == null ? first : pickedFrom)
                : (pickedTo == null ? latest : pickedTo);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis(current));
        DatePickerDialog dates = new DatePickerDialog(this, (d, year, month, day) ->
                new TimePickerDialog(this, (t, hour, minute) -> setRange(start,
                        String.format(Locale.US, "%04d-%02d-%02d %02d:%02d",
                                year, month + 1, day, hour, minute)),
                        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        dates.getDatePicker().setMinDate(millis(first));
        dates.getDatePicker().setMaxDate(millis(latest));
        dates.show();
    }

    private void setRange(boolean start, String minute) {
        // The first or latest reading is stored as null, so that end keeps following the history.
        String a = start ? minute : (pickedFrom == null ? first : pickedFrom);
        String b = start ? (pickedTo == null ? latest : pickedTo) : minute;
        if (a.compareTo(b) > 0) { // picked the wrong way round
            String swap = a;
            a = b;
            b = swap;
        }
        pickedFrom = a.compareTo(first) <= 0 ? null : a;
        pickedTo = b.compareTo(latest) >= 0 ? null : b;
        refresh(true);
    }

    private static long millis(String minute) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(minute).getTime();
        } catch (ParseException e) {
            return System.currentTimeMillis();
        }
    }

    private void draw(Stats s, boolean animate) {
        int[] operatorColors = {getColor(R.color.chart_purple), getColor(R.color.chart_pink),
                getColor(R.color.chart_coral)};
        List<Float> values = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        SpannableStringBuilder legend = new SpannableStringBuilder();
        for (Map.Entry<String, Float> e : s.operatorShare.entrySet()) {
            int color = operatorColors[values.size()];
            values.add(e.getValue() / 100);
            colors.add(color);
            line(legend, color, e.getKey(), Math.round(e.getValue()) + "%");
        }
        donut(R.id.chartOperator).showShares(floats(values), ints(colors), animate);
        legend(R.id.chartOperator, legend);

        values.clear();
        colors.clear();
        legend = new SpannableStringBuilder();
        for (Map.Entry<Integer, Float> e : s.generationShare.entrySet()) {
            int color = generationColor(e.getKey());
            values.add(e.getValue() / 100);
            colors.add(color);
            line(legend, color, e.getKey() == 0 ? getString(R.string.unknown) : e.getKey() + "G",
                    Math.round(e.getValue()) + "%");
        }
        donut(R.id.chartNetwork).showShares(floats(values), ints(colors), animate);
        legend(R.id.chartNetwork, legend);

        legend = new SpannableStringBuilder();
        if (s.averageSnr == null) {
            donut(R.id.chartSnr).showGauges(new float[]{0}, new int[]{0}, "––", animate);
            legend.append(getString(R.string.not_reported));
        } else {
            donut(R.id.chartSnr).showGauges(new float[]{fraction(s.averageSnr, -10, 30)},
                    new int[]{getColor(R.color.chart_purple)}, number(Math.round(s.averageSnr)),
                    animate);
            legend.append(getString(R.string.snr_scale));
        }
        legend(R.id.chartSnr, legend);

        values.clear();
        colors.clear();
        legend = new SpannableStringBuilder();
        for (Map.Entry<Integer, Float> e : s.averagePower.entrySet()) {
            int color = generationColor(e.getKey());
            values.add(fraction(e.getValue(), -120, -50));
            colors.add(color);
            line(legend, color, e.getKey() + "G",
                    getString(R.string.dbm, number(Math.round(e.getValue()))));
        }
        donut(R.id.chartPower).showGauges(floats(values), ints(colors), "", animate);
        legend(R.id.chartPower, legend);
    }

    private int generationColor(int generation) {
        switch (generation) {
            case 5: return getColor(R.color.chart_amber);
            case 4: return getColor(R.color.chart_purple);
            case 3: return getColor(R.color.chart_pink);
            case 2: return getColor(R.color.chart_coral);
            default: return getColor(R.color.text_secondary);
        }
    }

    private static float fraction(float value, float low, float high) {
        return Math.max(0.02f, Math.min(1, (value - low) / (high - low)));
    }

    private static void line(SpannableStringBuilder out, int color, String name, String value) {
        if (out.length() > 0) out.append('\n');
        int start = out.length();
        out.append("● ");
        out.setSpan(new ForegroundColorSpan(color), start, out.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append(name).append(' ').append(value);
    }

    /** Uses a real minus sign, which lines up with the digits. */
    private static String number(int value) {
        return value < 0 ? "−" + -value : String.valueOf(value);
    }

    private static String label(String minute) {
        return new SimpleDateFormat("d MMM HH:mm", Locale.getDefault())
                .format(new Date(millis(minute)));
    }

    private static float[] floats(List<Float> list) {
        float[] out = new float[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    private static int[] ints(List<Integer> list) {
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    private DonutView donut(int chart) {
        return findViewById(chart).findViewById(R.id.donut);
    }

    private void legend(int chart, CharSequence text) {
        TextView view = findViewById(chart).findViewById(R.id.legend);
        view.setText(text);
    }

    private TextView row(int id, int label) {
        View row = findViewById(id);
        ((TextView) row.findViewById(R.id.label)).setText(label);
        return row.findViewById(R.id.value);
    }

    /** Keeps the purple status bar of the original on phones that draw behind it. */
    private void fitSystemBars() {
        ((TextView) findViewById(R.id.chartOperator).findViewById(R.id.title)).setText(R.string.avg_op_time);
        ((TextView) findViewById(R.id.chartNetwork).findViewById(R.id.title)).setText(R.string.avg_time);
        ((TextView) findViewById(R.id.chartSnr).findViewById(R.id.title)).setText(R.string.avg_net_time);
        ((TextView) findViewById(R.id.chartPower).findViewById(R.id.title)).setText(R.string.avg_sig_power);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat bars =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(!night);
        View statusBar = findViewById(R.id.statusBar);
        View content = findViewById(R.id.content);
        int bottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            statusBar.getLayoutParams().height = i.top;
            statusBar.requestLayout();
            content.setPadding(i.left, 0, i.right, bottom + i.bottom);
            return insets;
        });
    }
}
