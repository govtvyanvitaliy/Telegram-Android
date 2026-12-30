package org.telegram.redflag;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;

/** Личные записи из боковой панели. Лежат только в телефоне, у каждого аккаунта свои. */
final class Store {
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("personal_local", Context.MODE_PRIVATE);
    }

    private static JSONArray all(Context c, String owner) {
        try {
            return new JSONArray(prefs(c).getString(owner, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static void write(Context c, String owner, JSONArray rows) {
        prefs(c).edit().putString(owner, rows.toString()).apply();
    }

    /** Записи одного вида, новые сверху. */
    static synchronized JSONArray list(Context c, String owner, String kind) {
        JSONArray rows = all(c, owner), found = new JSONArray();
        for (int i = rows.length() - 1; i >= 0; i--) {
            JSONObject r = rows.optJSONObject(i);
            if (r.optString("kind").equals(kind)) found.put(r);
        }
        return found;
    }

    /** id = 0 — новая запись. Для календаря на дату одна запись, пустой текст её удаляет. */
    static synchronized int save(Context c, String owner, int id, String kind, String key,
                                 String text, long time) throws JSONException {
        JSONArray rows = all(c, owner), result = new JSONArray();
        int number = id > 0 ? id : prefs(c).getInt("next", 1);
        boolean placed = false, empty = kind.equals("day") && text.trim().isEmpty();
        JSONObject row = new JSONObject().put("id", number).put("kind", kind).put("key", key)
                .put("text", text.trim()).put("time", time).put("done", false);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            boolean sameDay = kind.equals("day") && r.optString("kind").equals("day")
                    && r.optString("key").equals(key);
            if (r.optInt("id") == id || sameDay) {
                if (!empty && !placed) result.put(row);
                placed = true;
            } else result.put(r);
        }
        if (!placed && !empty) result.put(row);
        prefs(c).edit().putInt("next", Math.max(number + 1, prefs(c).getInt("next", 1))).apply();
        write(c, owner, result);
        return number;
    }

    static synchronized void delete(Context c, String owner, int id) {
        JSONArray rows = all(c, owner), result = new JSONArray();
        for (int i = 0; i < rows.length(); i++) {
            if (rows.optJSONObject(i).optInt("id") != id) result.put(rows.optJSONObject(i));
        }
        write(c, owner, result);
        file(c, owner, id).delete();
    }

    static File file(Context c, String owner, int id) {
        File folder = new File(c.getFilesDir(), "my_" + Integer.toHexString(owner.hashCode()));
        folder.mkdirs();
        return new File(folder, String.valueOf(id));
    }

    /** Напоминания, время которых пришло; сразу помечаются выполненными. */
    static synchronized JSONArray due(Context c, String owner) throws JSONException {
        JSONArray rows = all(c, owner), found = new JSONArray();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            if (r.optString("kind").equals("reminder") && !r.optBoolean("done")
                    && r.optLong("time") <= System.currentTimeMillis() / 1000) {
                r.put("done", true);
                found.put(r);
            }
        }
        if (found.length() > 0) write(c, owner, rows);
        return found;
    }
}
