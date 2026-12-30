package org.telegram.redflag;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

/** Будильник для напоминаний: срабатывает и при закрытом приложении, и после перезагрузки. */
public class Reminders extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            JSONArray due = Store.due(context, "me");
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(new NotificationChannel("redflag", "Напоминания",
                        NotificationManager.IMPORTANCE_HIGH));
            }
            for (int i = 0; i < due.length(); i++) {
                JSONObject r = due.getJSONObject(i);
                Notification.Builder b = Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(context, "redflag") : new Notification.Builder(context);
                b.setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("⏰ Напоминание")
                        .setContentText(r.getString("text")).setAutoCancel(true)
                        .setDefaults(Notification.DEFAULT_ALL);
                manager.notify(77000 + r.getInt("id"), b.build());
            }
        } catch (Exception e) {
            android.util.Log.e("redflag", "reminder", e);
        }
        schedule(context);
    }

    /** Ставит один будильник на ближайшее невыполненное напоминание. */
    static void schedule(Context context) {
        JSONArray all = Store.list(context, "me", "reminder");
        long next = Long.MAX_VALUE;
        for (int i = 0; i < all.length(); i++) {
            JSONObject r = all.optJSONObject(i);
            if (!r.optBoolean("done")) next = Math.min(next, r.optLong("time") * 1000);
        }
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent ring = PendingIntent.getBroadcast(context, 77,
                new Intent(context, Reminders.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        alarms.cancel(ring);
        if (next == Long.MAX_VALUE) return;
        if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring);    // может опоздать
        } else {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring);
        }
    }
}
