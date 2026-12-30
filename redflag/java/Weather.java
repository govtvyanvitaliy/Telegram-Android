package org.telegram.redflag;

import android.app.AlertDialog;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** Погода в шапке по приблизительному местоположению. Данные: Open-Meteo.com. */
class Weather {
    private static final String COARSE = "android.permission.ACCESS_COARSE_LOCATION";
    private static final long FRESH = 30 * 60 * 1000;

    private final Activity app;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView chip;
    private boolean busy;

    Weather(Activity app) {
        this.app = app;
        prefs = app.getSharedPreferences("weather", Activity.MODE_PRIVATE);
    }

    TextView view(int color) {
        chip = new TextView(app);
        chip.setTextColor(color);
        chip.setTextSize(14);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setText(prefs.getString("short", "📍"));
        chip.setContentDescription("Погода");
        chip.setOnClickListener(v -> {
            if (!allowed()) app.requestPermissions(new String[]{COARSE}, 30);
            else if (prefs.contains("details")) details();
            else refresh(true);
        });
        return chip;
    }

    private boolean allowed() {
        return android.os.Build.VERSION.SDK_INT < 23
                || app.checkSelfPermission(COARSE) == PackageManager.PERMISSION_GRANTED;
    }

    private void details() {
        new AlertDialog.Builder(app).setTitle("Погода рядом с вами")
                .setMessage(prefs.getString("details", ""))
                .setPositiveButton("Обновить", (d, w) -> refresh(true))
                .setNegativeButton("Закрыть", null).show();
    }

    /** asked — пользователь нажал сам, тогда об ошибках сообщаем. */
    void refresh(boolean asked) {
        if (chip == null || busy || !allowed()) return;
        if (!asked && System.currentTimeMillis() - prefs.getLong("time", 0) < FRESH) return;
        final LocationManager manager = (LocationManager) app.getSystemService(Activity.LOCATION_SERVICE);
        Location best = null;
        for (String provider : new String[]{"fused", LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER}) {
            try {
                Location found = manager.getLastKnownLocation(provider);
                if (found != null && (best == null || found.getTime() > best.getTime())) best = found;
            } catch (RuntimeException e) {
                // этого источника нет или нужен точный доступ
            }
        }
        if (best != null) {
            load(best, asked);
            return;
        }
        busy = true;
        final LocationListener once = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (!busy) return;
                busy = false;
                manager.removeUpdates(this);
                load(location, asked);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        try {
            manager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, once, Looper.getMainLooper());
        } catch (RuntimeException e) {
            busy = false;
            if (asked) toast("Включите геолокацию в настройках телефона");
            return;
        }
        ui.postDelayed(() -> {
            if (!busy) return;
            busy = false;
            manager.removeUpdates(once);
            if (asked) toast("Местоположение не определено. Проверьте, включена ли геолокация");
        }, 20000);
    }

    private void load(Location where, boolean asked) {
        busy = true;
        // округляем: для погоды хватает, а точный адрес не уходит
        final String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current="
                        + "temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,"
                        + "weather_code,is_day&wind_speed_unit=ms", where.getLatitude(), where.getLongitude());
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                StringBuilder body = new StringBuilder();
                try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = in.readLine()) != null) body.append(line);
                }
                JSONObject now = new JSONObject(body.toString()).getJSONObject("current");
                int code = now.getInt("weather_code");
                long degrees = Math.round(now.getDouble("temperature_2m"));
                String shortText = icon(code, now.optInt("is_day", 1) == 1) + " " + degrees + "°";
                String details = words(code) + ", " + degrees + " °C\n"
                        + "Ощущается как " + Math.round(now.getDouble("apparent_temperature")) + " °C\n"
                        + "Ветер " + Math.round(now.getDouble("wind_speed_10m")) + " м/с\n"
                        + "Влажность " + now.getInt("relative_humidity_2m") + "%\n\nДанные: Open-Meteo.com";
                ui.post(() -> {
                    busy = false;
                    prefs.edit().putString("short", shortText).putString("details", details)
                            .putLong("time", System.currentTimeMillis()).apply();
                    chip.setText(shortText);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    busy = false;
                    if (asked) toast("Погода не загрузилась: проверьте интернет");
                });
            }
        }).start();
    }

    private static String icon(int code, boolean day) {
        if (code == 0) return day ? "☀️" : "🌙";
        if (code <= 2) return "🌤";
        if (code == 3) return "☁️";
        if (code <= 48) return "🌫";
        if (code <= 67) return "🌧";
        if (code <= 77) return "❄️";
        if (code <= 82) return "🌦";
        if (code <= 86) return "❄️";
        return "⛈";
    }

    private static String words(int code) {
        if (code == 0) return "Ясно";
        if (code <= 2) return "Переменная облачность";
        if (code == 3) return "Пасмурно";
        if (code <= 48) return "Туман";
        if (code <= 57) return "Морось";
        if (code <= 67) return "Дождь";
        if (code <= 77) return "Снег";
        if (code <= 82) return "Ливень";
        if (code <= 86) return "Снегопад";
        return "Гроза";
    }

    private void toast(String message) {
        Toast.makeText(app, message, Toast.LENGTH_LONG).show();
    }
}
