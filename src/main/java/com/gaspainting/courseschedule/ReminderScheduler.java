package com.gaspainting.courseschedule;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public final class ReminderScheduler {
    public static final String PREFS = "course_schedule_state";
    public static final String ACTION_COURSE_REMINDER = "com.gaspainting.courseschedule.COURSE_REMINDER";
    public static final String CHANNEL_ID = "course_reminders";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_ROOM = "room";
    public static final String EXTRA_TEACHER = "teacher";
    public static final String EXTRA_TIME = "time";

    private static final int MAX_SLOT_COUNT = 16;
    private static final int DEFAULT_SLOT_COUNT = 10;
    private static final int DEFAULT_FIRST_START_MINUTE = 8 * 60;
    private static final int DEFAULT_CLASS_MINUTES = 45;
    private static final int DEFAULT_BREAK_MINUTES = 10;
    private static final int DEFAULT_REMINDER_MINUTES = 10;

    private ReminderScheduler() {
    }

    public static void scheduleAll(Context context) {
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        cancelAll(appContext, prefs);
        if (!prefs.getBoolean("reminder_enabled", false)) {
            return;
        }

        int activeSlotCount = clamp(prefs.getInt("slot_count", DEFAULT_SLOT_COUNT), 1, MAX_SLOT_COUNT);
        int[][] slotMinutes = loadSlotMinutes(prefs);
        int remindBefore = clamp(prefs.getInt("reminder_minutes", DEFAULT_REMINDER_MINUTES), 0, 180);
        List<CourseInfo> courses = loadCourses(prefs, activeSlotCount);
        if (courses.isEmpty()) {
            return;
        }

        AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }

        long now = System.currentTimeMillis();
        Calendar dayCursor = Calendar.getInstance();
        List<Integer> requestCodes = new ArrayList<>();
        for (int offset = 0; offset <= 14; offset++) {
            Calendar date = (Calendar) dayCursor.clone();
            date.add(Calendar.DAY_OF_YEAR, offset);
            int appDay = appDayOfWeek(date);
            for (CourseInfo course : courses) {
                if (course.day != appDay || course.startSlot < 1 || course.startSlot > activeSlotCount) {
                    continue;
                }
                Calendar classStart = (Calendar) date.clone();
                int startMinute = slotMinutes[course.startSlot - 1][0];
                classStart.set(Calendar.HOUR_OF_DAY, startMinute / 60);
                classStart.set(Calendar.MINUTE, startMinute % 60);
                classStart.set(Calendar.SECOND, 0);
                classStart.set(Calendar.MILLISECOND, 0);

                long triggerAt = classStart.getTimeInMillis() - remindBefore * 60L * 1000L;
                if (triggerAt <= now + 30_000L) {
                    continue;
                }

                int requestCode = requestCode(course, classStart);
                PendingIntent pendingIntent = PendingIntent.getBroadcast(
                        appContext,
                        requestCode,
                        reminderIntent(appContext, course, slotMinutes),
                        pendingFlags(PendingIntent.FLAG_UPDATE_CURRENT)
                );
                if (Build.VERSION.SDK_INT >= 23) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
                } else {
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
                }
                requestCodes.add(requestCode);
            }
        }
        prefs.edit().putString("reminder_request_codes", joinCodes(requestCodes)).apply();
    }

    public static void cancelAll(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        cancelAll(context.getApplicationContext(), prefs);
    }

    private static void cancelAll(Context context, SharedPreferences prefs) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        String stored = prefs.getString("reminder_request_codes", "");
        if (stored == null || stored.trim().isEmpty()) {
            return;
        }
        String[] parts = stored.split(",");
        for (String part : parts) {
            try {
                int code = Integer.parseInt(part.trim());
                PendingIntent pendingIntent = PendingIntent.getBroadcast(
                        context,
                        code,
                        new Intent(context, ReminderReceiver.class).setAction(ACTION_COURSE_REMINDER),
                        pendingFlags(PendingIntent.FLAG_NO_CREATE)
                );
                if (pendingIntent != null) {
                    alarmManager.cancel(pendingIntent);
                    pendingIntent.cancel();
                }
            } catch (Exception ignored) {
            }
        }
        prefs.edit().remove("reminder_request_codes").apply();
    }

    private static Intent reminderIntent(Context context, CourseInfo course, int[][] slotMinutes) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(ACTION_COURSE_REMINDER);
        intent.putExtra(EXTRA_TITLE, course.title);
        intent.putExtra(EXTRA_ROOM, course.room);
        intent.putExtra(EXTRA_TEACHER, course.teacher);
        intent.putExtra(EXTRA_TIME, courseTime(course, slotMinutes));
        return intent;
    }

    private static int pendingFlags(int baseFlags) {
        if (Build.VERSION.SDK_INT >= 23) {
            return baseFlags | PendingIntent.FLAG_IMMUTABLE;
        }
        return baseFlags;
    }

    private static List<CourseInfo> loadCourses(SharedPreferences prefs, int activeSlotCount) {
        List<CourseInfo> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("courses", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                String title = object.optString("title", "").trim();
                int startSlot = object.optInt("startSlot", 1);
                if (title.isEmpty() || startSlot > activeSlotCount) {
                    continue;
                }
                result.add(new CourseInfo(
                        object.optString("id", "course_" + i),
                        title,
                        object.optString("room", "").trim(),
                        object.optString("teacher", "").trim(),
                        clamp(object.optInt("day", 1), 1, 7),
                        clamp(startSlot, 1, MAX_SLOT_COUNT),
                        clamp(object.optInt("span", 1), 1, MAX_SLOT_COUNT)
                ));
            }
        } catch (JSONException ignored) {
        }
        return result;
    }

    private static int[][] loadSlotMinutes(SharedPreferences prefs) {
        int[][] result = defaultSlotMinutes(
                clamp(prefs.getInt("class_minutes", DEFAULT_CLASS_MINUTES), 20, 120),
                clamp(prefs.getInt("break_minutes", DEFAULT_BREAK_MINUTES), 0, 60)
        );
        try {
            JSONArray array = new JSONArray(prefs.getString("slot_times", "[]"));
            for (int i = 0; i < MAX_SLOT_COUNT && i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                int start = parseClockMinute(object.optString("start"), result[i][0]);
                int end = parseClockMinute(object.optString("end"), result[i][1]);
                if (end > start) {
                    result[i][0] = start;
                    result[i][1] = end;
                }
            }
        } catch (JSONException ignored) {
        }
        return result;
    }

    private static int[][] defaultSlotMinutes(int classMinutes, int breakMinutes) {
        int[][] result = new int[MAX_SLOT_COUNT][2];
        int start = DEFAULT_FIRST_START_MINUTE;
        for (int i = 0; i < MAX_SLOT_COUNT; i++) {
            int end = Math.min(23 * 60 + 59, start + classMinutes);
            result[i][0] = start;
            result[i][1] = end;
            start = Math.min(23 * 60 + 59, end + breakMinutes);
        }
        return result;
    }

    private static int appDayOfWeek(Calendar calendar) {
        int day = calendar.get(Calendar.DAY_OF_WEEK);
        return day == Calendar.SUNDAY ? 7 : day - 1;
    }

    private static int requestCode(CourseInfo course, Calendar classStart) {
        String key = course.id + "_" + new SimpleDateFormat("yyyyMMdd", Locale.US)
                .format(classStart.getTime()) + "_" + course.startSlot;
        return key.hashCode();
    }

    private static String courseTime(CourseInfo course, int[][] slotMinutes) {
        int endSlot = Math.min(MAX_SLOT_COUNT, course.startSlot + course.span - 1);
        return "第" + course.startSlot + "-" + endSlot + "节 " +
                formatMinute(slotMinutes[course.startSlot - 1][0]) + "-" +
                formatMinute(slotMinutes[endSlot - 1][1]);
    }

    private static String joinCodes(List<Integer> codes) {
        StringBuilder builder = new StringBuilder();
        for (Integer code : codes) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(code);
        }
        return builder.toString();
    }

    private static int parseClockMinute(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        String[] parts = value.trim().split(":");
        if (parts.length != 2) {
            return fallback;
        }
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return fallback;
            }
            return hour * 60 + minute;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String formatMinute(int minute) {
        int normalized = clamp(minute, 0, 23 * 60 + 59);
        return String.format(Locale.CHINA, "%02d:%02d", normalized / 60, normalized % 60);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static class CourseInfo {
        final String id;
        final String title;
        final String room;
        final String teacher;
        final int day;
        final int startSlot;
        final int span;

        CourseInfo(String id, String title, String room, String teacher,
                   int day, int startSlot, int span) {
            this.id = id;
            this.title = title;
            this.room = room;
            this.teacher = teacher;
            this.day = day;
            this.startSlot = startSlot;
            this.span = span;
        }
    }
}
