package org.telegram.redflag;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Боковая панель Red Flag. Всё личное хранится только в телефоне. */
public class PanelActivity extends Activity {
    private static final String ME = "me";
    private LinearLayout column;
    private Weather weather;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(14), dp(14), dp(14));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF7A0F18);
        scroll.addView(column);
        LinearLayout root = new LinearLayout(this);
        root.setGravity(Gravity.END);
        root.setBackgroundColor(0x88000000);
        root.setOnClickListener(v -> finish());     // нажатие мимо панели закрывает её
        scroll.setClickable(true);
        root.addView(scroll, new LinearLayout.LayoutParams(dp(250), -1));
        setContentView(root);

        weather = new Weather(this);
        TextView chip = weather.view(0xFFFFFFFF);
        chip.setTextSize(22);
        chip.setPadding(0, dp(30), 0, dp(14));
        column.addView(chip);
        weather.refresh(false);
        button("💱 Курсы валют", () -> new Info(this).rates());
        button("🔮 Гороскоп", () -> new Info(this).horoscope());
        button("🖼 Коробочка с фото", this::box);
        button("📝 Заметки", this::notes);
        button("📅 Календарь", this::calendar);
        button("⏰ Напоминания", this::reminders);
        button("✕ Закрыть", this::finish);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == 30) weather.refresh(true);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void button(String label, Runnable action) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(17);
        b.setTextColor(0xFFFFFFFF);
        b.setPadding(dp(14), dp(14), dp(10), dp(14));
        GradientDrawable back = new GradientDrawable();
        back.setColor(0x33FFFFFF);
        back.setCornerRadius(dp(14));
        b.setBackground(back);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.setMargins(0, dp(4), 0, dp(4));
        column.addView(b, space);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private EditText input(String text, String hint) {
        EditText e = new EditText(this);
        e.setText(text);
        e.setHint(hint);
        return e;
    }

    private void save(int id, String kind, String key, String text, long time) {
        try {
            Store.save(this, ME, id, kind, key, text, time);
        } catch (Exception e) {
            toast("Не сохранено: " + e.getMessage());
        }
    }

    private void remove(int id, String question, Runnable next) {
        new AlertDialog.Builder(this).setMessage(question)
                .setPositiveButton("Удалить", (d, w) -> {
                    Store.delete(this, ME, id);
                    next.run();
                })
                .setNegativeButton("Отмена", null).show();
    }

    // ---------- заметки ----------

    private void notes() {
        JSONArray found = Store.list(this, ME, "note");
        String[] rows = new String[found.length() + 1];
        rows[0] = "➕ Новая заметка";
        for (int i = 0; i < found.length(); i++) {
            rows[i + 1] = found.optJSONObject(i).optString("text").split("\n", 2)[0];
        }
        new AlertDialog.Builder(this).setTitle("Заметки")
                .setItems(rows, (d, i) -> editNote(i == 0 ? null : found.optJSONObject(i - 1)))
                .setNegativeButton("Закрыть", null).show();
    }

    private void editNote(JSONObject old) {
        int id = old == null ? 0 : old.optInt("id");
        EditText e = input(old == null ? "" : old.optString("text"), "Текст заметки");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setView(e)
                .setPositiveButton("Сохранить", (d, w) -> {
                    if (!e.getText().toString().trim().isEmpty()) {
                        save(id, "note", "", e.getText().toString(), 0);
                    }
                    notes();
                })
                .setNegativeButton("Отмена", null);
        if (old != null) b.setNeutralButton("Удалить", (d, w) -> remove(id, "Удалить заметку?", this::notes));
        AlertDialog dialog = b.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    // ---------- календарь ----------

    private void calendar() {
        Calendar now = Calendar.getInstance();
        new DatePickerDialog(this, (v, year, month, day) -> {
            String key = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
            JSONArray found = Store.list(this, ME, "day");
            String old = "";
            for (int i = 0; i < found.length(); i++) {
                JSONObject r = found.optJSONObject(i);
                if (r.optString("key").equals(key)) old = r.optString("text");
            }
            EditText e = input(old, "Что запланировано? Пустой текст удаляет запись");
            new AlertDialog.Builder(this)
                    .setTitle(String.format(Locale.US, "%02d.%02d.%04d", day, month + 1, year)).setView(e)
                    .setPositiveButton("Сохранить", (d, w) -> save(0, "day", key, e.getText().toString(), 0))
                    .setNeutralButton("Все записи", (d, w) -> allDays())
                    .setNegativeButton("Закрыть", null).show();
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void allDays() {
        JSONArray found = Store.list(this, ME, "day");
        String[] rows = new String[found.length()];
        for (int i = 0; i < rows.length; i++) {
            String key = found.optJSONObject(i).optString("key");
            rows[i] = key.substring(8) + "." + key.substring(5, 7) + "." + key.substring(0, 4)
                    + " — " + found.optJSONObject(i).optString("text");
        }
        java.util.Arrays.sort(rows, (a, b) -> (a.substring(6, 10) + a.substring(3, 5) + a.substring(0, 2))
                .compareTo(b.substring(6, 10) + b.substring(3, 5) + b.substring(0, 2)));
        if (rows.length == 0) toast("Записей пока нет");
        else new AlertDialog.Builder(this).setTitle("Записи в календаре").setItems(rows, null)
                .setNegativeButton("Закрыть", null).show();
    }

    // ---------- напоминания ----------

    private void reminders() {
        JSONArray found = Store.list(this, ME, "reminder");
        SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);
        String[] rows = new String[found.length() + 1];
        rows[0] = "➕ Новое напоминание";
        for (int i = 0; i < found.length(); i++) {
            JSONObject r = found.optJSONObject(i);
            rows[i + 1] = (r.optBoolean("done") ? "✓ " : "⏰ ")
                    + format.format(new Date(r.optLong("time") * 1000)) + "\n" + r.optString("text");
        }
        new AlertDialog.Builder(this).setTitle("Напоминания")
                .setItems(rows, (d, i) -> {
                    if (i == 0) newReminder();
                    else remove(found.optJSONObject(i - 1).optInt("id"), "Удалить напоминание?", () -> {
                        Reminders.schedule(this);
                        reminders();
                    });
                })
                .setNegativeButton("Закрыть", null).show();
    }

    private void newReminder() {
        EditText e = input("", "О чём напомнить?");
        new AlertDialog.Builder(this).setTitle("Новое напоминание").setView(e)
                .setPositiveButton("Выбрать время", (d, w) -> {
                    String text = e.getText().toString().trim();
                    if (text.isEmpty()) toast("Напишите, о чём напомнить");
                    else pickTime(text);
                })
                .setNegativeButton("Отмена", null).show();
    }

    private void pickTime(String text) {
        Calendar when = Calendar.getInstance();
        new DatePickerDialog(this, (dv, year, month, date) ->
                new TimePickerDialog(this, (tv, hour, minute) -> {
                    when.set(year, month, date, hour, minute, 0);
                    if (when.getTimeInMillis() <= System.currentTimeMillis()) {
                        toast("Это время уже прошло");
                        return;
                    }
                    save(0, "reminder", "", text, when.getTimeInMillis() / 1000);
                    Reminders.schedule(this);
                    reminders();
                }, when.get(Calendar.HOUR_OF_DAY), when.get(Calendar.MINUTE), true).show(),
                when.get(Calendar.YEAR), when.get(Calendar.MONTH), when.get(Calendar.DAY_OF_MONTH)).show();
    }

    // ---------- коробочка с фото ----------

    private void box() {
        JSONArray found = Store.list(this, ME, "photo");
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Коробочка: " + found.length() + " фото")
                .setView(scroll)
                .setPositiveButton("➕ Добавить", (d, w) -> startActivityForResult(
                        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("image/*"), 1))
                .setNegativeButton("Закрыть", null).create();
        for (int i = 0; i < found.length(); i++) {
            int id = found.optJSONObject(i).optInt("id");
            ImageView image = new ImageView(this);
            image.setAdjustViewBounds(true);
            image.setImageBitmap(decode(Store.file(this, ME, id), 480));
            image.setPadding(dp(12), dp(6), dp(12), dp(6));
            image.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setItems(new String[]{"📤 Отправить в группу или человеку", "🗑 Удалить"}, (d, what) -> {
                        dialog.dismiss();
                        if (what == 0) send(id);
                        else remove(id, "Удалить фото?", this::box);
                    }).show());
            list.addView(image, new LinearLayout.LayoutParams(-1, -2));
        }
        dialog.show();
    }

    private static Bitmap decode(File file, int width) {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), size);
        BitmapFactory.Options read = new BitmapFactory.Options();
        read.inSampleSize = Math.max(1, size.outWidth / width);
        return BitmapFactory.decodeFile(file.getPath(), read);
    }

    // открывает обычный выбор чата Telegram: там выбираете группу или человека
    private void send(int id) {
        try {
            File copy = Photos.shared(this, "photo" + id + ".jpg");
            try (InputStream in = new java.io.FileInputStream(Store.file(this, ME, id));
                 OutputStream out = new FileOutputStream(copy)) {
                copy(in, out);
            }
            Uri uri = Uri.parse("content://" + getPackageName() + ".redflag/" + copy.getName());
            Intent share = new Intent(Intent.ACTION_SEND).setType("image/jpeg")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .setClassName(getPackageName(), "org.telegram.ui.LaunchActivity");
            startActivity(share);
            finish();
        } catch (Exception e) {
            toast("Не отправлено: " + e.getMessage());
        }
    }

    private static void copy(InputStream in, OutputStream out) throws java.io.IOException {
        byte[] part = new byte[8192];
        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code != 1 || result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            int id = Store.save(this, ME, 0, "photo", "", "", System.currentTimeMillis() / 1000);
            try (InputStream in = getContentResolver().openInputStream(data.getData());
                 OutputStream out = new FileOutputStream(Store.file(this, ME, id))) {
                copy(in, out);
            }
            box();
        } catch (Exception e) {
            toast("Фото не добавлено: " + e.getMessage());
        }
    }
}
