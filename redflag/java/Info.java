package org.telegram.redflag;

import android.app.AlertDialog;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Xml;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Курсы валют (НБУ) и гороскоп на день (ignio.com). Идут напрямую из интернета, не через сервер чата. */
class Info {
    private static final String RATES = "https://bank.gov.ua/NBUStatService/v1/statdirectory/exchange?json";
    private static final String HOROSCOPE = "https://ignio.com/r/export/utf/xml/daily/com.xml";
    private static final String[] CURRENCIES = {"USD", "EUR", "PLN", "GBP", "CHF", "CZK"};
    private static final String[] SIGNS = {"♈ Овен", "♉ Телец", "♊ Близнецы", "♋ Рак", "♌ Лев", "♍ Дева",
            "♎ Весы", "♏ Скорпион", "♐ Стрелец", "♑ Козерог", "♒ Водолей", "♓ Рыбы"};
    private static final String[] TAGS = {"aries", "taurus", "gemini", "cancer", "leo", "virgo",
            "libra", "scorpio", "sagittarius", "capricorn", "aquarius", "pisces"};

    private final Activity app;
    private final SharedPreferences saved;

    Info(Activity app) {
        this.app = app;
        saved = app.getSharedPreferences("info", Context.MODE_PRIVATE);
    }

    // ---------- курсы валют ----------

    void rates() {
        toast("Загружаю курсы…");
        new Thread(() -> {
            String text;
            try {
                text = formatRates(download(RATES));
                saved.edit().putString("rates", text).apply();
            } catch (Exception e) {
                String old = saved.getString("rates", "");
                text = old.isEmpty() ? null : "Нет связи, показаны сохранённые курсы.\n\n" + old;
            }
            final String result = text;
            app.runOnUiThread(() -> {
                if (app.isFinishing()) return;
                if (result == null) {
                    toast("Курсы не загрузились: проверьте интернет");
                    return;
                }
                new AlertDialog.Builder(app).setTitle("💱 Курсы валют").setMessage(result)
                        .setPositiveButton("Закрыть", null).show();
            });
        }).start();
    }

    private static String formatRates(String body) throws Exception {
        JSONArray all = new JSONArray(body);
        StringBuilder out = new StringBuilder();
        String date = "";
        for (String code : CURRENCIES) {
            for (int i = 0; i < all.length(); i++) {
                JSONObject one = all.getJSONObject(i);
                if (!code.equals(one.getString("cc"))) continue;
                date = one.getString("exchangedate");
                out.append(String.format(Locale.US, "1 %s = %.2f грн\n", code, one.getDouble("rate")));
            }
        }
        if (out.length() == 0) throw new Exception("нет данных");
        return "Официальный курс НБУ на " + date + "\n\n" + out + "\nВ обменниках курс другой.";
    }

    // ---------- гороскоп ----------

    void horoscope() {
        new AlertDialog.Builder(app).setTitle("🔮 Ваш знак")
                .setItems(SIGNS, (d, which) -> loadSign(which))
                .setNegativeButton("Отмена", null).show();
    }

    private void loadSign(int sign) {
        final String today = new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new Date());
        new Thread(() -> {
            String text = null;
            String xml = saved.getString("horo", "");
            try {
                text = find(xml, TAGS[sign], today);
                // сайт запрещает скачивать чаще раза в час
                if (text == null && System.currentTimeMillis() - saved.getLong("horo_time", 0) > 3600000L) {
                    saved.edit().putLong("horo_time", System.currentTimeMillis()).apply();
                    xml = download(HOROSCOPE);
                    text = find(xml, TAGS[sign], today);
                    saved.edit().putString("horo", xml).apply();
                }
            } catch (Exception e) {
                saved.edit().remove("horo_time").apply();   // не вышло: можно повторить сразу
            }
            final String result = text;
            app.runOnUiThread(() -> {
                if (app.isFinishing()) return;
                if (result == null) {
                    toast("Гороскоп на сегодня не загрузился. Попробуйте позже");
                    return;
                }
                new AlertDialog.Builder(app).setTitle(SIGNS[sign] + " · " + today).setMessage(result)
                        .setPositiveButton("Закрыть", null)
                        .setNegativeButton("Другой знак", (d, w) -> horoscope())
                        .setNeutralButton("ignio.com", (d, w) -> site()).show();
            });
        }).start();
    }

    /** Текст для знака на нужную дату или null, если в файле этой даты нет. */
    private static String find(String xml, String sign, String date) throws Exception {
        if (xml.isEmpty()) return null;
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new StringReader(xml));
        String day = null;
        boolean mine = false;
        for (int e = p.next(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
            if (e == XmlPullParser.START_TAG) {
                String tag = p.getName();
                if (tag.equals("date")) {
                    for (int i = 0; i < p.getAttributeCount(); i++) {
                        if (date.equals(p.getAttributeValue(i))) day = p.getAttributeName(i);
                    }
                } else if (tag.equals(sign)) {
                    mine = true;
                } else if (mine && tag.equals(day)) {
                    return p.nextText().trim();
                }
            } else if (e == XmlPullParser.END_TAG && p.getName().equals(sign)) {
                mine = false;
            }
        }
        return null;
    }

    private void site() {
        try {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://ignio.com/")));
        } catch (RuntimeException e) {
            toast("Нет браузера");
        }
    }

    private static String download(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private void toast(String message) {
        Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
    }
}
