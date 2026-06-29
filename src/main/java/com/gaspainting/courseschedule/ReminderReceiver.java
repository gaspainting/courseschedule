package com.gaspainting.courseschedule;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            ReminderScheduler.scheduleAll(context);
            return;
        }
        if (!ReminderScheduler.ACTION_COURSE_REMINDER.equals(intent.getAction())) {
            return;
        }

        String title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE);
        String room = intent.getStringExtra(ReminderScheduler.EXTRA_ROOM);
        String teacher = intent.getStringExtra(ReminderScheduler.EXTRA_TEACHER);
        String time = intent.getStringExtra(ReminderScheduler.EXTRA_TIME);
        if (title == null || title.trim().isEmpty()) {
            title = "课程提醒";
        }
        StringBuilder content = new StringBuilder();
        if (time != null && !time.trim().isEmpty()) {
            content.append(time.trim());
        }
        if (room != null && !room.trim().isEmpty()) {
            if (content.length() > 0) {
                content.append(" · ");
            }
            content.append(room.trim());
        }
        if (teacher != null && !teacher.trim().isEmpty()) {
            if (content.length() > 0) {
                content.append(" · ");
            }
            content.append(teacher.trim());
        }
        if (content.length() == 0) {
            content.append("准备上课啦");
        }

        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        ensureChannel(manager);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context,
                title.hashCode(),
                openIntent,
                pendingFlags(PendingIntent.FLAG_UPDATE_CURRENT)
        );

        android.app.Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new android.app.Notification.Builder(context, ReminderScheduler.CHANNEL_ID)
                : new android.app.Notification.Builder(context);
        builder.setSmallIcon(com.gaspainting.courseschedule.R.drawable.ic_notification)
                .setContentTitle("快上课了：" + title)
                .setContentText(content.toString())
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setShowWhen(true)
                .setColor(Color.rgb(37, 99, 235))
                .setDefaults(android.app.Notification.DEFAULT_SOUND |
                        android.app.Notification.DEFAULT_VIBRATE);
        if (Build.VERSION.SDK_INT >= 16) {
            builder.setStyle(new android.app.Notification.BigTextStyle()
                    .bigText(content.toString()));
            builder.setPriority(android.app.Notification.PRIORITY_HIGH);
        }
        manager.notify(Math.abs((title + content).hashCode()), builder.build());

        ReminderScheduler.scheduleAll(context);
    }

    private static void ensureChannel(NotificationManager manager) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationChannel existing = manager.getNotificationChannel(ReminderScheduler.CHANNEL_ID);
        if (existing != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                ReminderScheduler.CHANNEL_ID,
                "上课提醒",
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("课程开始前提醒");
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
    }

    private static int pendingFlags(int baseFlags) {
        if (Build.VERSION.SDK_INT >= 23) {
            return baseFlags | PendingIntent.FLAG_IMMUTABLE;
        }
        return baseFlags;
    }
}
