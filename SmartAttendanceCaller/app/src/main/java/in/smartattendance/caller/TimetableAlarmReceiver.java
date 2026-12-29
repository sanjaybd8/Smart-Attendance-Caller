package in.smartattendance.caller;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import java.util.Calendar;

public class TimetableAlarmReceiver extends BroadcastReceiver {
    public static final String CHANNEL_ID = "timetable_alerts";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            rescheduleAll(context);
            return;
        }

        long id = intent.getLongExtra("id", -1);
        String subject = intent.getStringExtra("subject");
        String type = intent.getStringExtra("type");
        String room = intent.getStringExtra("room");
        String timeStr = intent.getStringExtra("timeStr");
        int dayOfWeek = intent.getIntExtra("dayOfWeek", Calendar.MONDAY);
        int hour = intent.getIntExtra("hour", 9);
        int minute = intent.getIntExtra("minute", 0);
        int remindBefore = intent.getIntExtra("remindBefore", 10);

        showAlertNotification(context, id, subject, type, room, timeStr, remindBefore);

        // Schedule next week's occurrence
        if (id != -1) {
            scheduleEntry(context, id, dayOfWeek, hour, minute, remindBefore, subject, type, room, timeStr);
        }
    }

    private void showAlertNotification(Context context, long id, String subject, String type, String room, String timeStr, int remindBefore) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Uri soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (soundUri == null) {
            soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Lecture & Practical Reminders",
                NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Alerts with tone for upcoming lectures and practicals");
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0, 400, 200, 400});
            AudioAttributes audioAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
            channel.setSound(soundUri, audioAttrs);
            nm.createNotificationChannel(channel);
        }

        Intent openApp = new Intent(context, MainActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(
            context, (int) id, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String title = type + ": " + subject;
        String text = (remindBefore > 0 ? "Starts in " + remindBefore + " min" : "Starting now")
            + " (" + timeStr + ")"
            + (room != null && !room.isEmpty() ? " • " + room : "");

        Notification.Builder builder = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            ? new Notification.Builder(context, CHANNEL_ID)
            : new Notification.Builder(context).setSound(soundUri);

        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_HIGH);

        nm.notify((int) (id % Integer.MAX_VALUE), builder.build());
    }

    public static void scheduleEntry(Context context, long id, int dayOfWeek, int hour, int minute,
                                     int remindBefore, String subject, String type, String room, String timeStr) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.DAY_OF_WEEK, dayOfWeek);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.MINUTE, -remindBefore);

        // If this time already passed this week, move to next week
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.WEEK_OF_YEAR, 1);
        }

        Intent intent = new Intent(context, TimetableAlarmReceiver.class);
        intent.putExtra("id", id);
        intent.putExtra("subject", subject);
        intent.putExtra("type", type);
        intent.putExtra("room", room);
        intent.putExtra("timeStr", timeStr);
        intent.putExtra("dayOfWeek", dayOfWeek);
        intent.putExtra("hour", hour);
        intent.putExtra("minute", minute);
        intent.putExtra("remindBefore", remindBefore);

        PendingIntent pi = PendingIntent.getBroadcast(
            context, (int) id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                Intent showIntent = new Intent(context, MainActivity.class);
                PendingIntent showPi = PendingIntent.getActivity(
                    context, (int) id, showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                AlarmManager.AlarmClockInfo alarmClockInfo =
                    new AlarmManager.AlarmClockInfo(cal.getTimeInMillis(), showPi);
                am.setAlarmClock(alarmClockInfo, pi);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
            }
        } catch (SecurityException e) {
            am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        }
    }

    public static void cancelEntry(Context context, long id) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, TimetableAlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(
            context, (int) id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        am.cancel(pi);
    }

    public static void rescheduleAll(Context context) {
        MainActivity.DB db = new MainActivity.DB(context);
        SQLiteDatabase r = db.getReadableDatabase();
        Cursor c = r.rawQuery("SELECT id,day_of_week,hour,minute,remind_before,subject,type,room FROM timetable", null);
        while (c.moveToNext()) {
            long id = c.getLong(0);
            int dow = c.getInt(1);
            int hr = c.getInt(2);
            int min = c.getInt(3);
            int rb = c.getInt(4);
            String subj = c.getString(5);
            String type = c.getString(6);
            String room = c.getString(7);
            String timeStr = String.format(java.util.Locale.US, "%02d:%02d", hr, min);
            scheduleEntry(context, id, dow, hr, min, rb, subj, type, room, timeStr);
        }
        c.close();
        db.close();
    }
}
