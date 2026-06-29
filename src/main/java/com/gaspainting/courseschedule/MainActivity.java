package com.gaspainting.courseschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final String PREFS = "course_schedule_state";
    private static final int REQUEST_IMPORT_IMAGE = 4301;
    private static final int OCR_MAX_IMAGE_SIDE = 1800;

    private static final int BG = Color.rgb(247, 250, 248);
    private static final int PANEL = Color.WHITE;
    private static final int PANEL_ALT = Color.rgb(241, 246, 244);
    private static final int INK = Color.rgb(20, 28, 33);
    private static final int MUTED = Color.rgb(91, 107, 116);
    private static final int LINE = Color.rgb(220, 229, 226);
    private static final int BLUE = Color.rgb(37, 99, 235);
    private static final int GREEN = Color.rgb(22, 163, 74);
    private static final int ORANGE = Color.rgb(234, 88, 12);
    private static final int PURPLE = Color.rgb(124, 58, 237);
    private static final int RED = Color.rgb(220, 38, 38);
    private static final int TEAL = Color.rgb(13, 148, 136);

    private static final String[] DAY_NAMES = {
            "周一", "周二", "周三", "周四", "周五", "周六", "周日"
    };
    private static final int MAX_SLOT_COUNT = 16;
    private static final int DEFAULT_SLOT_COUNT = 10;
    private static final int DEFAULT_FIRST_START_MINUTE = 8 * 60;
    private static final int DEFAULT_CLASS_MINUTES = 45;
    private static final int DEFAULT_BREAK_MINUTES = 10;
    private static final String[] COLOR_NAMES = {
            "蓝色", "绿色", "橙色", "紫色", "红色", "青色"
    };
    private static final int[] COURSE_COLORS = {
            BLUE, GREEN, ORANGE, PURPLE, RED, TEAL
    };

    private SharedPreferences prefs;
    private final List<Course> courses = new ArrayList<>();
    private final List<LinearLayout> dayButtons = new ArrayList<>();
    private final String[] slotTimes = new String[MAX_SLOT_COUNT];
    private final int[][] slotMinutes = new int[MAX_SLOT_COUNT][2];

    private int activeSlotCount = DEFAULT_SLOT_COUNT;
    private int classMinutes = DEFAULT_CLASS_MINUTES;
    private int breakMinutes = DEFAULT_BREAK_MINUTES;
    private int selectedDay;
    private TextView dateLabel;
    private TextView todayCountLabel;
    private TextView nextCourseLabel;
    private TextView reminderStatusLabel;
    private TextView selectedDayTitle;
    private LinearLayout dayList;
    private LinearLayout tableHolder;
    private boolean tabletLayout;
    private boolean wideLayout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        loadSlotTimes();
        ensureInitialCourses();
        loadCourses();
        selectedDay = todayDay();
        buildUi();
        render();
        ReminderScheduler.scheduleAll(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMPORT_IMAGE && resultCode == RESULT_OK && data != null) {
            Uri imageUri = data.getData();
            if (imageUri != null) {
                startOcrFromImage(imageUri);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 4302 &&
                grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            ReminderScheduler.scheduleAll(this);
        }
    }

    private void ensureInitialCourses() {
        if (prefs.getBoolean("initialized", false)) {
            return;
        }
        courses.clear();
        courses.add(new Course("sample_math", "高等数学", "李老师", "A101", "函数与极限", 1, 1, 2, BLUE));
        courses.add(new Course("sample_english", "大学英语", "Anna", "B203", "听力训练", 1, 5, 2, GREEN));
        courses.add(new Course("sample_computer", "计算机基础", "王老师", "机房 2", "上机课", 2, 3, 2, PURPLE));
        courses.add(new Course("sample_sport", "体育", "赵老师", "操场", "带运动鞋", 2, 7, 2, ORANGE));
        courses.add(new Course("sample_psychology", "心理学导论", "陈老师", "C305", "课前阅读", 3, 1, 2, TEAL));
        courses.add(new Course("sample_lab", "物理实验", "刘老师", "实验楼 4F", "分组实验", 4, 5, 3, RED));
        courses.add(new Course("sample_history", "中国近现代史", "周老师", "D201", "", 5, 3, 2, BLUE));
        saveCourses();
        prefs.edit().putBoolean("initialized", true).apply();
    }

    private void loadSlotTimes() {
        activeSlotCount = clamp(prefs.getInt("slot_count", DEFAULT_SLOT_COUNT), 1, MAX_SLOT_COUNT);
        classMinutes = clamp(prefs.getInt("class_minutes", DEFAULT_CLASS_MINUTES), 20, 120);
        breakMinutes = clamp(prefs.getInt("break_minutes", DEFAULT_BREAK_MINUTES), 0, 60);
        copyDefaultSlotTimes();
        String saved = prefs.getString("slot_times", "");
        if (saved == null || saved.trim().isEmpty()) {
            return;
        }
        try {
            JSONArray array = new JSONArray(saved);
            for (int i = 0; i < MAX_SLOT_COUNT && i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                int start = parseClockMinute(object.optString("start"), slotMinutes[i][0]);
                int end = parseClockMinute(object.optString("end"), slotMinutes[i][1]);
                if (end > start) {
                    setSlotTime(i, start, end);
                }
            }
        } catch (JSONException ignored) {
            copyDefaultSlotTimes();
        }
    }

    private void copyDefaultSlotTimes() {
        generateSlotTimes(DEFAULT_FIRST_START_MINUTE, classMinutes, breakMinutes);
    }

    private void saveSlotTimes() {
        JSONArray array = new JSONArray();
        for (int i = 0; i < MAX_SLOT_COUNT; i++) {
            JSONObject object = new JSONObject();
            try {
                object.put("start", formatMinute(slotMinutes[i][0]));
                object.put("end", formatMinute(slotMinutes[i][1]));
                array.put(object);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit()
                .putInt("slot_count", activeSlotCount)
                .putInt("class_minutes", classMinutes)
                .putInt("break_minutes", breakMinutes)
                .putString("slot_times", array.toString())
                .apply();
        ReminderScheduler.scheduleAll(this);
    }

    private void setSlotTime(int index, int startMinute, int endMinute) {
        slotMinutes[index][0] = startMinute;
        slotMinutes[index][1] = endMinute;
        slotTimes[index] = formatMinute(startMinute) + "-" + formatMinute(endMinute);
    }

    private void generateSlotTimes(int firstStartMinute, int durationMinutes, int breakDurationMinutes) {
        int start = clamp(firstStartMinute, 0, 23 * 60 + 59);
        int duration = clamp(durationMinutes, 1, 240);
        int rest = clamp(breakDurationMinutes, 0, 180);
        for (int i = 0; i < MAX_SLOT_COUNT; i++) {
            int end = Math.min(23 * 60 + 59, start + duration);
            if (end <= start) {
                end = Math.min(23 * 60 + 59, start + 1);
            }
            setSlotTime(i, start, end);
            start = Math.min(23 * 60 + 59, end + rest);
        }
    }

    private void buildUi() {
        tabletLayout = isTabletLayout();
        wideLayout = isWideTabletLayout();
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 21) {
            window.setStatusBarColor(BG);
            window.setNavigationBarColor(BG);
        }

        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(BG);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(BG);
        scrollView.setAlpha(0f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int edge = tabletLayout ? 28 : 16;
        root.setPadding(dp(edge), dp(tabletLayout ? 24 : 18), dp(edge), dp(24));
        scrollView.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout header = row();
        header.setPadding(0, 0, 0, dp(14));
        root.addView(header, matchWrap());

        LinearLayout titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        header.addView(titleBlock, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView title = label("课程表", tabletLayout ? 34 : 30, INK, true);
        titleBlock.addView(title);
        dateLabel = label("", tabletLayout ? 15 : 14, MUTED, false);
        dateLabel.setPadding(0, dp(2), 0, 0);
        titleBlock.addView(dateLabel);

        Button addButton = actionButton("+ 课程", BLUE, Color.WHITE);
        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(dp(tabletLayout ? 96 : 76), dp(48));
        importParams.setMargins(0, 0, dp(tabletLayout ? 10 : 8), 0);
        Button importButton = actionButton("导入", ORANGE, Color.WHITE);
        importButton.setContentDescription("导入课程表图片");
        header.addView(importButton, importParams);
        importButton.setOnClickListener(view -> openImagePicker());

        addButton.setContentDescription("添加课程");
        header.addView(addButton, new LinearLayout.LayoutParams(dp(tabletLayout ? 108 : 88), dp(48)));
        addButton.setOnClickListener(view -> openCourseEditor(null, selectedDay, 1));

        LinearLayout todayPanel = panel();
        root.addView(todayPanel, matchWrapWithBottom(14));
        todayCountLabel = label("", tabletLayout ? 20 : 18, INK, true);
        todayPanel.addView(todayCountLabel);
        nextCourseLabel = label("", tabletLayout ? 15 : 14, MUTED, false);
        nextCourseLabel.setPadding(0, dp(8), 0, 0);
        todayPanel.addView(nextCourseLabel);
        LinearLayout reminderRow = row();
        reminderRow.setPadding(0, dp(10), 0, 0);
        reminderStatusLabel = label("", 13, MUTED, false);
        reminderRow.addView(reminderStatusLabel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button reminderButton = actionButton("提醒", PANEL_ALT, INK);
        reminderButton.setContentDescription("设置上课提醒");
        reminderRow.addView(reminderButton, new LinearLayout.LayoutParams(dp(76), dp(42)));
        reminderButton.setOnClickListener(view -> openReminderSettings());
        todayPanel.addView(reminderRow, matchWrap());

        HorizontalScrollView dayScroll = new HorizontalScrollView(this);
        dayScroll.setHorizontalScrollBarEnabled(false);
        dayScroll.setClipChildren(false);
        dayScroll.setClipToPadding(false);
        LinearLayout dayStrip = new LinearLayout(this);
        dayStrip.setOrientation(LinearLayout.HORIZONTAL);
        dayStrip.setGravity(Gravity.CENTER_VERTICAL);
        dayStrip.setClipChildren(false);
        dayStrip.setClipToPadding(false);
        dayScroll.addView(dayStrip);
        root.addView(dayScroll, matchWrapWithBottom(14));

        dayButtons.clear();
        for (int i = 0; i < DAY_NAMES.length; i++) {
            final int day = i + 1;
            LinearLayout button = tabButton(DAY_NAMES[i], PANEL, INK);
            button.setContentDescription("查看" + DAY_NAMES[i] + "课程");
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(dayTabWidth()), dp(52));
            params.setMargins(0, 0, dp(tabletLayout ? 10 : 8), 0);
            dayStrip.addView(button, params);
            button.setOnClickListener(view -> {
                selectedDay = day;
                render();
            });
            dayButtons.add(button);
        }

        LinearLayout mainArea = null;
        if (wideLayout) {
            mainArea = row();
            mainArea.setGravity(Gravity.TOP);
            root.addView(mainArea, matchWrap());
        }

        LinearLayout selectedPanel = panel();
        if (wideLayout) {
            LinearLayout.LayoutParams selectedParams = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 42);
            selectedParams.setMargins(0, 0, dp(14), 0);
            mainArea.addView(selectedPanel, selectedParams);
        } else {
            root.addView(selectedPanel, matchWrapWithBottom(14));
        }
        selectedDayTitle = label("", tabletLayout ? 22 : 20, INK, true);
        selectedPanel.addView(selectedDayTitle);
        dayList = new LinearLayout(this);
        dayList.setOrientation(LinearLayout.VERTICAL);
        dayList.setPadding(0, dp(10), 0, 0);
        selectedPanel.addView(dayList, matchWrap());

        LinearLayout weekPanel = panel();
        if (wideLayout) {
            mainArea.addView(weekPanel, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 58));
        } else {
            root.addView(weekPanel, matchWrap());
        }
        LinearLayout weekHeader = row();
        TextView weekTitle = label("周视图", tabletLayout ? 22 : 20, INK, true);
        weekHeader.addView(weekTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button timeButton = actionButton("时间", PANEL_ALT, INK);
        timeButton.setContentDescription("调整课程时间设置");
        weekHeader.addView(timeButton, new LinearLayout.LayoutParams(dp(76), dp(42)));
        timeButton.setOnClickListener(view -> openSlotTimeEditor());
        weekPanel.addView(weekHeader, matchWrap());
        HorizontalScrollView tableScroll = new HorizontalScrollView(this);
        tableScroll.setHorizontalScrollBarEnabled(true);
        tableScroll.setPadding(0, dp(10), 0, 0);
        tableHolder = new LinearLayout(this);
        tableHolder.setOrientation(LinearLayout.VERTICAL);
        tableScroll.addView(tableHolder);
        weekPanel.addView(tableScroll, matchWrap());

        screen.addView(scrollView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(screen);
        showLaunchAnimation(screen, scrollView);
    }

    private void render() {
        dateLabel.setText(todayDateText());
        renderTodaySummary();
        renderDayTabs();
        renderSelectedDay();
        renderWeekTable();
        renderReminderStatus();
    }

    private void showLaunchAnimation(FrameLayout screen, View content) {
        if (!animationsEnabled()) {
            content.setAlpha(1f);
            return;
        }

        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setPadding(dp(24), dp(24), dp(24), dp(24));
        overlay.setBackgroundColor(BG);

        TextView mark = label("课程表", 32, BLUE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setPadding(dp(24), dp(16), dp(24), dp(16));
        mark.setBackground(rounded(Color.WHITE, LINE, 12));
        if (Build.VERSION.SDK_INT >= 21) {
            mark.setElevation(dp(4));
        }
        overlay.addView(mark, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView subtitle = label("整理今天的课程", 14, MUTED, false);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subtitleParams.setMargins(0, dp(14), 0, dp(18));
        overlay.addView(subtitle, subtitleParams);

        LinearLayout bars = row();
        bars.setGravity(Gravity.CENTER);
        int[] barColors = {BLUE, GREEN, ORANGE};
        for (int i = 0; i < barColors.length; i++) {
            TextView bar = label("", 1, Color.TRANSPARENT, false);
            bar.setBackground(rounded(barColors[i], barColors[i], 6));
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(dp(36), dp(8));
            barParams.setMargins(dp(3), 0, dp(3), 0);
            bars.addView(bar, barParams);
        }
        overlay.addView(bars);

        screen.addView(overlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        content.setTranslationY(dp(16));
        mark.setScaleX(0.92f);
        mark.setScaleY(0.92f);
        mark.setAlpha(0f);
        bars.setAlpha(0f);

        mark.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        bars.animate()
                .alpha(1f)
                .setStartDelay(140)
                .setDuration(220)
                .start();

        overlay.postDelayed(() -> {
            content.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            overlay.animate()
                    .alpha(0f)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> screen.removeView(overlay))
                    .start();
        }, 620);
    }

    private boolean animationsEnabled() {
        if (Build.VERSION.SDK_INT < 17) {
            return true;
        }
        try {
            float scale = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale > 0f;
        } catch (Exception ignored) {
            return true;
        }
    }

    private void renderTodaySummary() {
        int today = todayDay();
        List<Course> todayCourses = sortedCoursesForDay(today);
        todayCountLabel.setText("今天 " + todayCourses.size() + " 节课");
        if (todayCourses.isEmpty()) {
            nextCourseLabel.setText("没有排课，留给复习、作业和喘口气。");
            return;
        }

        int now = currentMinuteOfDay();
        Course current = null;
        Course next = null;
        for (Course course : todayCourses) {
            int start = slotMinutes[course.startSlot - 1][0];
            int end = slotMinutes[courseEndSlot(course) - 1][1];
            if (now >= start && now <= end) {
                current = course;
                break;
            }
            if (now < start && next == null) {
                next = course;
            }
        }

        if (current != null) {
            nextCourseLabel.setText("正在上：" + current.title + " · " + courseTime(current) + roomText(current));
        } else if (next != null) {
            nextCourseLabel.setText("下一节：" + next.title + " · " + courseTime(next) + roomText(next));
        } else {
            nextCourseLabel.setText("今天课程已结束 · 共 " + todayCourses.size() + " 节课");
        }
    }

    private void renderReminderStatus() {
        if (reminderStatusLabel == null) {
            return;
        }
        boolean enabled = prefs.getBoolean("reminder_enabled", false);
        int minutes = prefs.getInt("reminder_minutes", 10);
        reminderStatusLabel.setText(enabled ? "上课前 " + minutes + " 分钟提醒" : "上课提醒未开启");
        reminderStatusLabel.setTextColor(enabled ? BLUE : MUTED);
    }

    private void openReminderSettings() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(6), dp(2), dp(6), 0);

        Switch enabledSwitch = new Switch(this);
        enabledSwitch.setText("开启上课提醒");
        enabledSwitch.setTextColor(INK);
        enabledSwitch.setTextSize(15);
        enabledSwitch.setChecked(prefs.getBoolean("reminder_enabled", false));
        form.addView(enabledSwitch, matchWrapWithBottom(10));

        NumberPicker minutesPicker = numberPicker(0, 60,
                prefs.getInt("reminder_minutes", 10));
        form.addView(numberField("提前分钟", minutesPicker), matchWrapWithBottom(8));

        TextView hint = label("保存后会为未来两周课程安排本地提醒。修改课程或节次时间后，提醒会自动重排。", 13, MUTED, false);
        form.addView(hint, matchWrap());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("上课提醒")
                .setView(form)
                .setPositiveButton("保存", null)
                .setNeutralButton("关闭提醒", null)
                .setNegativeButton("取消", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveButton.setOnClickListener(view -> {
                boolean enabled = enabledSwitch.isChecked();
                prefs.edit()
                        .putBoolean("reminder_enabled", enabled)
                        .putInt("reminder_minutes", minutesPicker.getValue())
                        .apply();
                if (enabled) {
                    ensureNotificationPermission();
                    ReminderScheduler.scheduleAll(this);
                    Toast.makeText(this, "已开启上课提醒", Toast.LENGTH_SHORT).show();
                } else {
                    ReminderScheduler.cancelAll(this);
                    Toast.makeText(this, "已关闭上课提醒", Toast.LENGTH_SHORT).show();
                }
                renderReminderStatus();
                dialog.dismiss();
            });

            Button offButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            offButton.setTextColor(ORANGE);
            offButton.setOnClickListener(view -> {
                prefs.edit().putBoolean("reminder_enabled", false).apply();
                ReminderScheduler.cancelAll(this);
                renderReminderStatus();
                dialog.dismiss();
                Toast.makeText(this, "已关闭上课提醒", Toast.LENGTH_SHORT).show();
            });
        });
        dialog.show();
    }

    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 4302);
        }
    }

    private void renderDayTabs() {
        int today = todayDay();
        for (int i = 0; i < dayButtons.size(); i++) {
            LinearLayout button = dayButtons.get(i);
            TextView dayLabel = (TextView) button.getChildAt(0);
            TextView todayLabel = (TextView) button.getChildAt(1);
            int day = i + 1;
            boolean selected = day == selectedDay;
            int bg = selected ? BLUE : PANEL;
            int text = selected ? Color.WHITE : (day == today ? BLUE : INK);
            dayLabel.setText(DAY_NAMES[i]);
            dayLabel.setTextColor(text);
            dayLabel.setTextSize(14);
            todayLabel.setText(day == today ? "今天" : " ");
            todayLabel.setTextColor(selected ? Color.WHITE : (day == today ? BLUE : Color.TRANSPARENT));
            button.setContentDescription(DAY_NAMES[i] +
                    (day == today ? "，今天" : "") +
                    (selected ? "，已选中" : ""));
            button.setBackground(rounded(bg, selected ? BLUE : LINE, 8));
        }
    }

    private void renderSelectedDay() {
        List<Course> dayCourses = sortedCoursesForDay(selectedDay);
        boolean isToday = selectedDay == todayDay();
        selectedDayTitle.setText(DAY_NAMES[selectedDay - 1] + (isToday ? "（今天）" : "") + " · " + dayCourses.size() + " 节课");
        dayList.removeAllViews();

        if (dayCourses.isEmpty()) {
            TextView empty = label("这一天还没有课程", 15, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(16), 0, dp(16));
            dayList.addView(empty, matchWrap());
            return;
        }

        for (Course course : dayCourses) {
            dayList.addView(courseCard(course), matchWrapWithBottom(10));
        }
    }

    private View courseCard(Course course) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(0, 0, dp(12), 0);
        card.setBackground(rounded(Color.WHITE, LINE, 8));
        card.setMinimumHeight(dp(92));
        card.setOnClickListener(view -> openCourseEditor(course, course.day, course.startSlot));

        View colorBar = new View(this);
        colorBar.setBackgroundColor(course.color);
        card.addView(colorBar, new LinearLayout.LayoutParams(dp(6), LinearLayout.LayoutParams.MATCH_PARENT));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(10), dp(8), dp(10));
        card.addView(content, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView title = label(course.title, 17, INK, true);
        content.addView(title);

        TextView meta = label(courseTime(course) + roomText(course) + teacherText(course), 13, MUTED, false);
        meta.setPadding(0, dp(5), 0, 0);
        content.addView(meta);

        if (!course.note.trim().isEmpty()) {
            TextView note = label(course.note, 13, course.color, false);
            note.setPadding(0, dp(5), 0, 0);
            content.addView(note);
        }

        Button edit = actionButton("编辑", PANEL_ALT, INK);
        card.addView(edit, new LinearLayout.LayoutParams(dp(68), dp(42)));
        edit.setOnClickListener(view -> openCourseEditor(course, course.day, course.startSlot));

        return card;
    }

    private void renderWeekTable() {
        tableHolder.removeAllViews();
        TableLayout table = new TableLayout(this);
        table.setShrinkAllColumns(false);
        table.setStretchAllColumns(false);

        TableRow header = new TableRow(this);
        header.setBaselineAligned(false);
        header.addView(tableHeaderCell("节次", dp(periodColumnWidth())));
        for (int day = 1; day <= 7; day++) {
            TextView cell = tableHeaderCell(DAY_NAMES[day - 1], dp(dayColumnWidth()));
            if (day == todayDay()) {
                cell.setTextColor(BLUE);
            }
            header.addView(cell);
        }
        table.addView(header);

        for (int slot = 1; slot <= activeSlotCount; slot++) {
            TableRow row = new TableRow(this);
            row.setBaselineAligned(false);
            row.addView(periodCell(slot));
            for (int day = 1; day <= 7; day++) {
                row.addView(scheduleCell(day, slot));
            }
            table.addView(row);
        }
        tableHolder.addView(table);
    }

    private TextView tableHeaderCell(String text, int width) {
        TextView cell = label(text, 13, MUTED, true);
        cell.setGravity(Gravity.CENTER);
        cell.setIncludeFontPadding(false);
        cell.setBackground(rounded(PANEL_ALT, LINE, 6));
        TableRow.LayoutParams params = new TableRow.LayoutParams(width, dp(42));
        params.setMargins(0, 0, dp(weekGap()), dp(weekGap()));
        cell.setLayoutParams(params);
        return cell;
    }

    private TextView periodCell(int slot) {
        TextView cell = label("第" + slot + "节\n" + slotTimes[slot - 1], 11, MUTED, false);
        cell.setGravity(Gravity.CENTER);
        cell.setIncludeFontPadding(false);
        cell.setBackground(rounded(PANEL_ALT, LINE, 6));
        TableRow.LayoutParams params = new TableRow.LayoutParams(dp(periodColumnWidth()), dp(weekCellHeight()));
        params.setMargins(0, 0, dp(weekGap()), dp(weekGap()));
        cell.setLayoutParams(params);
        return cell;
    }

    private TextView scheduleCell(int day, int slot) {
        Course startCourse = courseStartingAt(day, slot);
        Course coveringCourse = courseCovering(day, slot);
        TextView cell = label("", 11, INK, false);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(4), dp(4), dp(4), dp(4));
        cell.setIncludeFontPadding(false);
        cell.setLines(3);

        if (startCourse != null) {
            boolean merged = courseEndSlot(startCourse) > slot;
            String slotLine = startCourse.span > 1 ? courseSlotText(startCourse) : courseSlotText(startCourse);
            cell.setText(startCourse.title + "\n" + shortRoom(startCourse) + "\n" + slotLine);
            cell.setTextColor(Color.WHITE);
            cell.setTypeface(Typeface.DEFAULT_BOLD);
            cell.setBackground(merged
                    ? roundedCorners(startCourse.color, startCourse.color, 6, true, true, false, false)
                    : rounded(startCourse.color, startCourse.color, 6));
            setWeekCellLayout(cell, merged);
            cell.setOnClickListener(view -> openCourseEditor(startCourse, day, slot));
        } else if (coveringCourse != null) {
            boolean endsHere = courseEndSlot(coveringCourse) == slot;
            cell.setText("");
            cell.setContentDescription(coveringCourse.title + "，" + courseSlotText(coveringCourse) + "，合并课程续节");
            cell.setTextColor(Color.WHITE);
            cell.setTypeface(Typeface.DEFAULT_BOLD);
            cell.setBackground(endsHere
                    ? roundedCorners(coveringCourse.color, coveringCourse.color, 6, false, false, true, true)
                    : roundedCorners(coveringCourse.color, coveringCourse.color, 0, false, false, false, false));
            setWeekCellLayout(cell, !endsHere);
            cell.setOnClickListener(view -> openCourseEditor(coveringCourse, day, coveringCourse.startSlot));
        } else {
            cell.setBackground(rounded(Color.WHITE, LINE, 6));
            setWeekCellLayout(cell, false);
            final int finalDay = day;
            final int finalSlot = slot;
            cell.setOnClickListener(view -> openCourseEditor(null, finalDay, finalSlot));
        }
        return cell;
    }

    private void setWeekCellLayout(TextView cell, boolean connectsToNextRow) {
        int height = connectsToNextRow ? dp(weekCellConnectedHeight()) : dp(weekCellHeight());
        TableRow.LayoutParams params = new TableRow.LayoutParams(dp(dayColumnWidth()), height);
        params.setMargins(0, 0, dp(weekGap()), connectsToNextRow ? 0 : dp(weekGap()));
        cell.setLayoutParams(params);
    }

    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "选择课程表图片"), REQUEST_IMPORT_IMAGE);
        } catch (Exception firstError) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(Intent.createChooser(fallback, "选择课程表图片"), REQUEST_IMPORT_IMAGE);
            } catch (Exception ignored) {
                Toast.makeText(this, "没有可用的图片选择器", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startOcrFromImage(Uri imageUri) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(6), dp(2), dp(6), 0);

        TextView status = label("正在准备图片...", 15, INK, true);
        content.addView(status, matchWrapWithBottom(8));

        WebView webView = new WebView(this);
        configureOcrWebView(webView);
        content.addView(webView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("识别课程表")
                .setView(content)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnDismissListener(d -> {
            webView.stopLoading();
            webView.destroy();
        });
        webView.addJavascriptInterface(new OcrBridge(status, dialog), "Android");
        dialog.show();

        new Thread(() -> {
            try {
                String dataUrl = imageUriToDataUrl(imageUri);
                runOnUiThread(() -> loadOcrPage(webView, status, dataUrl));
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (dialog.isShowing()) {
                        status.setText("图片读取失败：" + error.getMessage());
                    }
                    Toast.makeText(this, "图片读取失败", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void configureOcrWebView(WebView webView) {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccess(false);
        if (Build.VERSION.SDK_INT >= 21) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        }
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                Object tag = view.getTag();
                if (tag instanceof String) {
                    view.evaluateJavascript("startOcr(" + JSONObject.quote((String) tag) + ");", null);
                    view.setTag(null);
                }
            }
        });
    }

    private void loadOcrPage(WebView webView, TextView status, String dataUrl) {
        status.setText("正在加载 OCR 引擎...");
        webView.setTag(dataUrl);
        webView.loadDataWithBaseURL(
                "https://cdn.jsdelivr.net/npm/tesseract.js@5/dist/",
                ocrHtml(),
                "text/html",
                "UTF-8",
                null
        );
    }

    private String imageUriToDataUrl(Uri uri) throws Exception {
        byte[] source = readAllBytes(uri);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(source, 0, source.length, bounds);

        int sampleSize = 1;
        while ((bounds.outWidth / sampleSize > OCR_MAX_IMAGE_SIDE) ||
                (bounds.outHeight / sampleSize > OCR_MAX_IMAGE_SIDE)) {
            sampleSize *= 2;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        Bitmap bitmap = BitmapFactory.decodeByteArray(source, 0, source.length, options);
        byte[] imageBytes = source;
        String mime = getContentResolver().getType(uri);
        if (bitmap != null) {
            ByteArrayOutputStream compressed = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, compressed);
            bitmap.recycle();
            imageBytes = compressed.toByteArray();
            mime = "image/jpeg";
        }
        if (mime == null || !mime.startsWith("image/")) {
            mime = "image/jpeg";
        }
        return "data:" + mime + ";base64," +
                Base64.encodeToString(imageBytes, Base64.NO_WRAP);
    }

    private byte[] readAllBytes(Uri uri) throws Exception {
        InputStream input = getContentResolver().openInputStream(uri);
        if (input == null) {
            throw new IllegalArgumentException("无法打开图片");
        }
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        } finally {
            input.close();
        }
    }

    private String ocrHtml() {
        return "<!doctype html><html><head><meta charset=\"utf-8\">" +
                "<script src=\"https://cdn.jsdelivr.net/npm/tesseract.js@5/dist/tesseract.min.js\"></script>" +
                "</head><body><script>" +
                "function sendProgress(m){var p=Math.round((m.progress||0)*100);" +
                "Android.onOcrProgress(String(m.status||'working'),p);}" +
                "async function startOcr(dataUrl){" +
                "try{" +
                "if(!window.Tesseract){setTimeout(function(){startOcr(dataUrl);},300);return;}" +
                "Android.onOcrProgress('loading',0);" +
                "const worker=await Tesseract.createWorker('chi_sim+eng',1,{logger:sendProgress,langPath:'https://tessdata.projectnaptha.com/4.0.0'});" +
                "const result=await worker.recognize(dataUrl);" +
                "await worker.terminate();" +
                "Android.onOcrText((result&&result.data&&result.data.text)||'');" +
                "}catch(e){Android.onOcrError(String((e&&e.message)||e));}" +
                "}" +
                "</script></body></html>";
    }

    private class OcrBridge {
        private final TextView status;
        private final AlertDialog dialog;

        OcrBridge(TextView status, AlertDialog dialog) {
            this.status = status;
            this.dialog = dialog;
        }

        @JavascriptInterface
        public void onOcrProgress(String phase, int progress) {
            runOnUiThread(() -> {
                if (dialog.isShowing()) {
                    status.setText(ocrStatusText(phase, progress));
                }
            });
        }

        @JavascriptInterface
        public void onOcrText(String text) {
            runOnUiThread(() -> {
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
                showOcrResult(text == null ? "" : text);
            });
        }

        @JavascriptInterface
        public void onOcrError(String message) {
            runOnUiThread(() -> {
                if (dialog.isShowing()) {
                    status.setText("识别失败：" + message);
                }
                Toast.makeText(MainActivity.this, "识别失败，请检查网络或换一张更清晰的图片", Toast.LENGTH_LONG).show();
            });
        }
    }

    private String ocrStatusText(String phase, int progress) {
        String lower = phase == null ? "" : phase.toLowerCase(Locale.US);
        String label;
        if (lower.contains("load")) {
            label = "正在加载识别模型";
        } else if (lower.contains("recogniz")) {
            label = "正在识别文字";
        } else if (lower.contains("initial")) {
            label = "正在初始化";
        } else {
            label = "正在处理图片";
        }
        return progress > 0 ? label + " " + progress + "%" : label + "...";
    }

    private void showOcrResult(String text) {
        EditText editor = textInput("识别文本");
        editor.setSingleLine(false);
        editor.setGravity(Gravity.TOP);
        editor.setMinLines(8);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setText(text.trim());

        TextView summary = label("", 14, MUTED, false);
        updateImportSummary(summary, editor.getText().toString());

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(6), dp(2), dp(6), 0);
        content.addView(summary, matchWrapWithBottom(8));
        content.addView(editor, matchWrap());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("识别结果")
                .setView(content)
                .setPositiveButton("替换导入", null)
                .setNeutralButton("追加导入", null)
                .setNegativeButton("取消", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button replaceButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            replaceButton.setOnClickListener(view -> {
                List<Course> imported = parseCoursesFromText(editor.getText().toString());
                if (imported.isEmpty()) {
                    Toast.makeText(this, "没有解析到课程", Toast.LENGTH_SHORT).show();
                    updateImportSummary(summary, editor.getText().toString());
                    return;
                }
                applyImportedCourses(imported, true);
                dialog.dismiss();
            });

            Button appendButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            appendButton.setOnClickListener(view -> {
                List<Course> imported = parseCoursesFromText(editor.getText().toString());
                if (imported.isEmpty()) {
                    Toast.makeText(this, "没有解析到课程", Toast.LENGTH_SHORT).show();
                    updateImportSummary(summary, editor.getText().toString());
                    return;
                }
                applyImportedCourses(imported, false);
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    private void updateImportSummary(TextView summary, String text) {
        int count = parseCoursesFromText(text).size();
        summary.setText(count > 0 ? "识别到 " + count + " 节可导入课程" : "暂未解析到课程，可直接修正文本后再导入");
        summary.setTextColor(count > 0 ? GREEN : ORANGE);
    }

    private void applyImportedCourses(List<Course> imported, boolean replace) {
        int added = 0;
        int skipped = 0;
        if (replace) {
            courses.clear();
        }
        for (Course course : imported) {
            if (!replace && hasOverlap("", course.day, course.startSlot, course.span)) {
                skipped++;
                continue;
            }
            course.id = "import_" + System.currentTimeMillis() + "_" + added;
            courses.add(course);
            added++;
        }
        if (!imported.isEmpty()) {
            selectedDay = imported.get(0).day;
        }
        saveCourses();
        render();
        String message = replace ? "已导入 " + added + " 节课程" :
                "已追加 " + added + " 节课程" + (skipped > 0 ? "，跳过 " + skipped + " 个冲突时段" : "");
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private List<Course> parseCoursesFromText(String rawText) {
        List<Course> parsed = new ArrayList<>();
        if (rawText == null) {
            return parsed;
        }

        String normalized = normalizeOcrText(rawText);
        String[] lines = normalized.split("\\n");
        int currentDay = 0;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.length() < 3) {
                continue;
            }

            int explicitDay = detectDay(line);
            if (explicitDay > 0) {
                currentDay = explicitDay;
            }
            int day = explicitDay > 0 ? explicitDay : currentDay;
            if (day == 0) {
                continue;
            }

            int[] slot = detectSlot(line);
            if (slot == null) {
                continue;
            }

            String detail = cleanCourseDetail(line);
            String room = extractRoom(detail);
            String teacher = extractTeacher(detail);
            String title = extractTitle(detail, room, teacher);
            if (title.length() < 2 || title.matches("[0-9A-Za-z\\s\\-]+")) {
                continue;
            }

            String note = detail;
            note = removeOnce(note, title);
            note = removeOnce(note, room);
            note = removeOnce(note, teacher);
            note = note.replaceAll("[,，;；|｜]+", " ").trim().replaceAll("\\s+", " ");
            int color = COURSE_COLORS[parsed.size() % COURSE_COLORS.length];
            Course course = new Course(
                    "",
                    title,
                    teacher,
                    room,
                    note,
                    day,
                    slot[0],
                    slot[1],
                    color
            );
            if (!containsSameCourse(parsed, course)) {
                parsed.add(course);
            }
        }
        return parsed;
    }

    private String normalizeOcrText(String text) {
        String normalized = text
                .replace('：', ':')
                .replace('－', '-')
                .replace('—', '-')
                .replace('–', '-')
                .replace('～', '-')
                .replace('~', '-')
                .replace('／', '/')
                .replace('（', '(')
                .replace('）', ')');
        normalized = normalized.replaceAll("[\\t\\r]+", "\n");
        normalized = normalized.replaceAll("(?i)week", "周");
        normalized = normalized.replaceAll("星期", "周");
        normalized = normalized.replaceAll("礼拜", "周");
        normalized = normalized.replaceAll("周天", "周日");
        return normalized;
    }

    private int detectDay(String line) {
        String normalized = line
                .replace("星期", "周")
                .replace("礼拜", "周")
                .replace("周天", "周日");
        String[][] dayTokens = {
                {"周一", "周1", "Monday", "Mon"},
                {"周二", "周2", "Tuesday", "Tue"},
                {"周三", "周3", "Wednesday", "Wed"},
                {"周四", "周4", "Thursday", "Thu"},
                {"周五", "周5", "Friday", "Fri"},
                {"周六", "周6", "Saturday", "Sat"},
                {"周日", "周7", "Sunday", "Sun"}
        };
        for (int i = 0; i < dayTokens.length; i++) {
            for (String token : dayTokens[i]) {
                if (normalized.toLowerCase(Locale.US).contains(token.toLowerCase(Locale.US))) {
                    return i + 1;
                }
            }
        }
        return 0;
    }

    private int[] detectSlot(String line) {
        Matcher range = Pattern.compile("(?:第)?\\s*(1[0-6]|[1-9])\\s*(?:[-/至到,，、]|\\s+)\\s*(1[0-6]|[1-9])\\s*节?").matcher(line);
        while (range.find()) {
            int start = clamp(parseInt(range.group(1), 1), 1, activeSlotCount);
            int end = clamp(parseInt(range.group(2), start), 1, activeSlotCount);
            if (end >= start) {
                return new int[]{start, end - start + 1};
            }
        }

        Matcher single = Pattern.compile("(?:第\\s*)?(1[0-6]|[1-9])\\s*节").matcher(line);
        if (single.find()) {
            int start = clamp(parseInt(single.group(1), 1), 1, activeSlotCount);
            return new int[]{start, 1};
        }

        Matcher timeRange = Pattern.compile("([01]?\\d|2[0-3])[:：]([0-5]\\d)\\s*[-至到]\\s*([01]?\\d|2[0-3])[:：]([0-5]\\d)").matcher(line);
        if (timeRange.find()) {
            int startMinute = parseInt(timeRange.group(1), 8) * 60 + parseInt(timeRange.group(2), 0);
            int endMinute = parseInt(timeRange.group(3), 8) * 60 + parseInt(timeRange.group(4), 45);
            int startSlot = nearestStartSlot(startMinute);
            int endSlot = nearestEndSlot(endMinute);
            if (endSlot < startSlot) {
                endSlot = startSlot;
            }
            return new int[]{startSlot, endSlot - startSlot + 1};
        }
        return null;
    }

    private String cleanCourseDetail(String line) {
        String detail = line;
        detail = detail.replaceAll("(?i)(周一|周二|周三|周四|周五|周六|周日|周[1-7]|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday|Mon|Tue|Wed|Thu|Fri|Sat|Sun)", " ");
        detail = detail.replaceAll("(?:第)?\\s*(1[0-6]|[1-9])\\s*(?:[-/至到,，、]|\\s+)\\s*(1[0-6]|[1-9])\\s*节?", " ");
        detail = detail.replaceAll("(?:第\\s*)?(1[0-6]|[1-9])\\s*节", " ");
        detail = detail.replaceAll("([01]?\\d|2[0-3])[:：]([0-5]\\d)\\s*[-至到]\\s*([01]?\\d|2[0-3])[:：]([0-5]\\d)", " ");
        detail = detail.replaceAll("(课程|科目|名称|教室|地点|任课|教师|老师)[:：]", " ");
        detail = detail.replaceAll("[\\[\\]{}()]", " ");
        detail = detail.replaceAll("[|｜]+", " ");
        return detail.trim().replaceAll("\\s+", " ");
    }

    private String extractRoom(String detail) {
        Matcher labeled = Pattern.compile("(?:教室|地点)[:：]?\\s*([^\\s,，;；|｜]{2,16})").matcher(detail);
        if (labeled.find()) {
            return labeled.group(1).trim();
        }
        Matcher code = Pattern.compile("\\b[A-Za-z]\\s?-?\\d{2,4}\\b|\\b\\d{3,4}\\b").matcher(detail);
        if (code.find()) {
            return code.group().replace(" ", "").trim();
        }
        Matcher place = Pattern.compile("(?:教学楼|综合楼|实验楼|实验室|机房|操场|体育馆|图书馆|报告厅)[^\\s,，;；|｜]{0,10}").matcher(detail);
        if (place.find()) {
            return place.group().trim();
        }
        return "";
    }

    private String extractTeacher(String detail) {
        Matcher labeled = Pattern.compile("(?:教师|任课|老师)[:：]?\\s*([^\\s,，;；|｜]{2,8})").matcher(detail);
        if (labeled.find()) {
            String value = labeled.group(1).trim();
            return value.endsWith("老师") ? value : value + "老师";
        }
        Matcher named = Pattern.compile("([\\u4e00-\\u9fa5]{1,4})(老师|教授|讲师)").matcher(detail);
        if (named.find()) {
            return named.group().trim();
        }
        return "";
    }

    private String extractTitle(String detail, String room, String teacher) {
        String candidate = detail;
        candidate = removeOnce(candidate, room);
        candidate = removeOnce(candidate, teacher);
        candidate = candidate.replaceAll("(课程|科目|名称|教室|地点|任课|教师|老师|教授|讲师)[:：]?", " ");
        candidate = candidate.replaceAll("[,，;；|｜]+", " ").trim().replaceAll("\\s+", " ");
        if (candidate.isEmpty()) {
            return "";
        }

        String[] parts = candidate.split("\\s+");
        String best = "";
        for (String part : parts) {
            String cleaned = part.replaceAll("^[^\\u4e00-\\u9fa5A-Za-z]+|[^\\u4e00-\\u9fa5A-Za-z]+$", "");
            if (cleaned.length() > best.length() && !cleaned.matches("[0-9\\-:]+")) {
                best = cleaned;
            }
        }
        return best.trim();
    }

    private String removeOnce(String source, String target) {
        if (source == null || target == null || target.isEmpty()) {
            return source == null ? "" : source;
        }
        return source.replace(target, " ");
    }

    private boolean containsSameCourse(List<Course> list, Course candidate) {
        for (Course course : list) {
            if (course.day == candidate.day &&
                    course.startSlot == candidate.startSlot &&
                    course.span == candidate.span &&
                    course.title.equals(candidate.title)) {
                return true;
            }
        }
        return false;
    }

    private int nearestStartSlot(int minute) {
        int bestSlot = 1;
        int bestDelta = Integer.MAX_VALUE;
        for (int i = 0; i < activeSlotCount; i++) {
            int delta = Math.abs(slotMinutes[i][0] - minute);
            if (delta < bestDelta) {
                bestDelta = delta;
                bestSlot = i + 1;
            }
        }
        return bestSlot;
    }

    private int nearestEndSlot(int minute) {
        int bestSlot = 1;
        int bestDelta = Integer.MAX_VALUE;
        for (int i = 0; i < activeSlotCount; i++) {
            int delta = Math.abs(slotMinutes[i][1] - minute);
            if (delta < bestDelta) {
                bestDelta = delta;
                bestSlot = i + 1;
            }
        }
        return bestSlot;
    }

    private int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private void openSlotTimeEditor() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(6), dp(2), dp(6), 0);
        scrollView.addView(form);

        TextView hint = label("选择节数、单节时长和课间休息；也可以继续逐节微调时间。", 13, MUTED, false);
        form.addView(hint, matchWrapWithBottom(10));

        LinearLayout optionRow = row();
        optionRow.setPadding(0, 0, 0, dp(12));
        NumberPicker countPicker = numberPicker(1, MAX_SLOT_COUNT, activeSlotCount);
        NumberPicker durationPicker = numberPicker(20, 120, classMinutes);
        NumberPicker breakPicker = numberPicker(0, 60, breakMinutes);
        optionRow.addView(numberField("每天节数", countPicker), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        optionRow.addView(numberField("单节分钟", durationPicker), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        optionRow.addView(numberField("课间分钟", breakPicker), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        form.addView(optionRow, matchWrap());

        Button generateButton = actionButton("按规则生成", PANEL_ALT, INK);
        form.addView(generateButton, matchWrapWithBottom(12));

        final TextView[] startSelectors = new TextView[MAX_SLOT_COUNT];
        final TextView[] endSelectors = new TextView[MAX_SLOT_COUNT];
        final LinearLayout[] slotRows = new LinearLayout[MAX_SLOT_COUNT];
        for (int i = 0; i < MAX_SLOT_COUNT; i++) {
            LinearLayout line = row();
            line.setPadding(0, 0, 0, dp(8));

            TextView name = label("第" + (i + 1) + "节", 14, INK, true);
            line.addView(name, new LinearLayout.LayoutParams(dp(56),
                    LinearLayout.LayoutParams.WRAP_CONTENT));

            TextView start = timeSelector(slotMinutes[i][0]);
            TextView end = timeSelector(slotMinutes[i][1]);
            TextView separator = label("至", 13, MUTED, false);
            separator.setGravity(Gravity.CENTER);

            line.addView(start, new LinearLayout.LayoutParams(0, dp(44), 1));
            line.addView(separator, new LinearLayout.LayoutParams(dp(30),
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            line.addView(end, new LinearLayout.LayoutParams(0, dp(44), 1));
            form.addView(line, matchWrap());

            startSelectors[i] = start;
            endSelectors[i] = end;
            slotRows[i] = line;
        }
        updateSlotEditorRows(slotRows, countPicker.getValue());

        countPicker.setOnValueChangedListener((picker, oldValue, newValue) ->
                updateSlotEditorRows(slotRows, newValue));
        generateButton.setOnClickListener(view -> {
            int firstStart = selectedMinute(startSelectors[0]);
            int generatedStart = firstStart;
            int duration = durationPicker.getValue();
            int rest = breakPicker.getValue();
            for (int i = 0; i < MAX_SLOT_COUNT; i++) {
                int generatedEnd = Math.min(23 * 60 + 59, generatedStart + duration);
                if (generatedEnd <= generatedStart) {
                    generatedEnd = Math.min(23 * 60 + 59, generatedStart + 1);
                }
                setTimeSelector(startSelectors[i], generatedStart);
                setTimeSelector(endSelectors[i], generatedEnd);
                generatedStart = Math.min(23 * 60 + 59, generatedEnd + rest);
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("节次时间")
                .setView(scrollView)
                .setPositiveButton("保存", null)
                .setNeutralButton("恢复默认", null)
                .setNegativeButton("取消", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveButton.setOnClickListener(view -> {
                int nextCount = countPicker.getValue();
                int[] starts = new int[MAX_SLOT_COUNT];
                int[] ends = new int[MAX_SLOT_COUNT];
                for (int i = 0; i < nextCount; i++) {
                    starts[i] = selectedMinute(startSelectors[i]);
                    ends[i] = selectedMinute(endSelectors[i]);
                    if (starts[i] < 0 || ends[i] < 0 || ends[i] <= starts[i]) {
                        Toast.makeText(this, "请检查第" + (i + 1) + "节时间", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                activeSlotCount = nextCount;
                classMinutes = durationPicker.getValue();
                breakMinutes = breakPicker.getValue();
                for (int i = 0; i < MAX_SLOT_COUNT; i++) {
                    starts[i] = i < nextCount ? starts[i] : selectedMinute(startSelectors[i]);
                    ends[i] = i < nextCount ? ends[i] : selectedMinute(endSelectors[i]);
                    setSlotTime(i, starts[i], ends[i]);
                }
                saveSlotTimes();
                render();
                dialog.dismiss();
            });

            Button resetButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            resetButton.setTextColor(ORANGE);
            resetButton.setOnClickListener(view -> {
                activeSlotCount = DEFAULT_SLOT_COUNT;
                classMinutes = DEFAULT_CLASS_MINUTES;
                breakMinutes = DEFAULT_BREAK_MINUTES;
                copyDefaultSlotTimes();
                saveSlotTimes();
                render();
                dialog.dismiss();
                Toast.makeText(this, "已恢复默认节次时间", Toast.LENGTH_SHORT).show();
            });
        });
        dialog.show();
    }

    private TextView timeSelector(int minute) {
        TextView selector = label(formatMinute(minute), 15, INK, true);
        selector.setGravity(Gravity.CENTER);
        selector.setTag(minute);
        selector.setPadding(dp(8), 0, dp(8), 0);
        selector.setBackground(rounded(PANEL_ALT, LINE, 6));
        selector.setOnClickListener(view -> openTimePicker((TextView) view));
        return selector;
    }

    private void setTimeSelector(TextView selector, int minute) {
        selector.setTag(minute);
        selector.setText(formatMinute(minute));
    }

    private void updateSlotEditorRows(LinearLayout[] rows, int visibleCount) {
        for (int i = 0; i < rows.length; i++) {
            rows[i].setVisibility(i < visibleCount ? View.VISIBLE : View.GONE);
        }
    }

    private NumberPicker numberPicker(int min, int max, int value) {
        NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(clamp(value, min, max));
        picker.setWrapSelectorWheel(false);
        return picker;
    }

    private LinearLayout numberField(String title, NumberPicker picker) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(Gravity.CENTER);
        TextView label = label(title, 12, MUTED, true);
        label.setGravity(Gravity.CENTER);
        wrapper.addView(label, matchWrap());
        wrapper.addView(picker, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return wrapper;
    }

    private void openTimePicker(TextView selector) {
        int minute = selectedMinute(selector);
        TimePickerDialog dialog = new TimePickerDialog(
                this,
                (view, hourOfDay, selectedMinute) -> {
                    int nextMinute = hourOfDay * 60 + selectedMinute;
                    selector.setTag(nextMinute);
                    selector.setText(formatMinute(nextMinute));
                },
                minute / 60,
                minute % 60,
                true
        );
        dialog.show();
    }

    private int selectedMinute(TextView selector) {
        Object tag = selector.getTag();
        if (tag instanceof Integer) {
            return (Integer) tag;
        }
        return parseClockMinute(selector.getText().toString(), -1);
    }

    private int parseClockMinute(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        Matcher matcher = Pattern.compile("^\\s*([01]?\\d|2[0-3])[:：]([0-5]\\d)\\s*$").matcher(value);
        if (!matcher.find()) {
            return fallback;
        }
        return parseInt(matcher.group(1), 0) * 60 + parseInt(matcher.group(2), 0);
    }

    private String formatMinute(int minute) {
        int normalized = Math.max(0, Math.min(23 * 60 + 59, minute));
        return String.format(Locale.CHINA, "%02d:%02d", normalized / 60, normalized % 60);
    }

    private boolean isTabletLayout() {
        Configuration config = getResources().getConfiguration();
        return config.smallestScreenWidthDp >= 600;
    }

    private boolean isWideTabletLayout() {
        Configuration config = getResources().getConfiguration();
        return config.smallestScreenWidthDp >= 600 && config.screenWidthDp >= 900;
    }

    private int dayTabWidth() {
        if (wideLayout) {
            return 92;
        }
        return tabletLayout ? 84 : 72;
    }

    private int periodColumnWidth() {
        if (wideLayout) {
            return 96;
        }
        return tabletLayout ? 90 : 76;
    }

    private int dayColumnWidth() {
        if (wideLayout) {
            return 138;
        }
        return tabletLayout ? 124 : 104;
    }

    private int weekCellHeight() {
        return tabletLayout ? 86 : 74;
    }

    private int weekCellConnectedHeight() {
        return tabletLayout ? 92 : 80;
    }

    private int weekGap() {
        return tabletLayout ? 8 : 6;
    }

    private void openCourseEditor(final Course original, int defaultDay, int defaultSlot) {
        final boolean editing = original != null;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(6), dp(4), dp(6), 0);

        EditText titleInput = textInput("课程名称");
        titleInput.setText(editing ? original.title : "");
        form.addView(titleInput, matchWrapWithBottom(8));

        EditText roomInput = textInput("教室");
        roomInput.setText(editing ? original.room : "");
        form.addView(roomInput, matchWrapWithBottom(8));

        EditText teacherInput = textInput("老师");
        teacherInput.setText(editing ? original.teacher : "");
        form.addView(teacherInput, matchWrapWithBottom(8));

        EditText noteInput = textInput("备注");
        noteInput.setText(editing ? original.note : "");
        form.addView(noteInput, matchWrapWithBottom(8));

        Spinner daySpinner = spinner(DAY_NAMES);
        daySpinner.setSelection((editing ? original.day : defaultDay) - 1);
        form.addView(wrapField("星期", daySpinner), matchWrapWithBottom(8));

        String[] slotItems = new String[activeSlotCount];
        for (int i = 0; i < activeSlotCount; i++) {
            slotItems[i] = "第" + (i + 1) + "节 " + slotTimes[i];
        }
        Spinner startSpinner = spinner(slotItems);
        startSpinner.setSelection(clamp((editing ? original.startSlot : defaultSlot), 1, activeSlotCount) - 1);
        form.addView(wrapField("开始节次", startSpinner), matchWrapWithBottom(8));

        String[] spanItems = new String[activeSlotCount];
        for (int i = 0; i < activeSlotCount; i++) {
            spanItems[i] = (i + 1) + " 节" + (i == 0 ? "" : "（合并）");
        }
        Spinner spanSpinner = spinner(spanItems);
        spanSpinner.setSelection(Math.max(0, Math.min(activeSlotCount - 1, (editing ? original.span : 1) - 1)));
        form.addView(wrapField("合并节数", spanSpinner), matchWrapWithBottom(8));

        Spinner colorSpinner = spinner(COLOR_NAMES);
        colorSpinner.setSelection(editing ? colorIndex(original.color) : 0);
        form.addView(wrapField("颜色", colorSpinner), matchWrap());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(editing ? "编辑课程" : "添加课程")
                .setView(form)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .setNeutralButton(editing ? "删除" : "", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveButton.setOnClickListener(view -> {
                String title = titleInput.getText().toString().trim();
                if (title.isEmpty()) {
                    Toast.makeText(this, "请填写课程名称", Toast.LENGTH_SHORT).show();
                    return;
                }
                int day = daySpinner.getSelectedItemPosition() + 1;
                int start = startSpinner.getSelectedItemPosition() + 1;
                int span = spanSpinner.getSelectedItemPosition() + 1;
                span = Math.max(1, Math.min(span, activeSlotCount - start + 1));
                int color = COURSE_COLORS[colorSpinner.getSelectedItemPosition()];
                String selfId = editing ? original.id : "";
                if (hasOverlap(selfId, day, start, span)) {
                    Toast.makeText(this, "这个时段已有课程", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (editing) {
                    original.title = title;
                    original.room = roomInput.getText().toString().trim();
                    original.teacher = teacherInput.getText().toString().trim();
                    original.note = noteInput.getText().toString().trim();
                    original.day = day;
                    original.startSlot = start;
                    original.span = span;
                    original.color = color;
                } else {
                    courses.add(new Course(
                            "course_" + System.currentTimeMillis(),
                            title,
                            teacherInput.getText().toString().trim(),
                            roomInput.getText().toString().trim(),
                            noteInput.getText().toString().trim(),
                            day,
                            start,
                            span,
                            color
                    ));
                }
                selectedDay = day;
                saveCourses();
                render();
                dialog.dismiss();
            });

            Button deleteButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (editing) {
                deleteButton.setTextColor(RED);
                deleteButton.setOnClickListener(view -> confirmDelete(original, dialog));
            } else {
                deleteButton.setVisibility(View.GONE);
            }
        });
        dialog.show();
    }

    private void confirmDelete(final Course course, final AlertDialog editor) {
        new AlertDialog.Builder(this)
                .setTitle("删除课程")
                .setMessage("确定删除「" + course.title + "」吗？")
                .setPositiveButton("删除", (dialog, which) -> {
                    courses.remove(course);
                    saveCourses();
                    render();
                    editor.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private boolean hasOverlap(String selfId, int day, int start, int span) {
        int end = start + span - 1;
        for (Course course : courses) {
            if (course.day != day) {
                continue;
            }
            if (course.id.equals(selfId)) {
                continue;
            }
            int courseEnd = courseEndSlot(course);
            if (Math.max(start, course.startSlot) <= Math.min(end, courseEnd)) {
                return true;
            }
        }
        return false;
    }

    private List<Course> sortedCoursesForDay(int day) {
        List<Course> result = new ArrayList<>();
        for (Course course : courses) {
            if (course.day == day) {
                if (course.startSlot <= activeSlotCount) {
                    result.add(course);
                }
            }
        }
        Collections.sort(result, new Comparator<Course>() {
            @Override
            public int compare(Course left, Course right) {
                return left.startSlot - right.startSlot;
            }
        });
        return result;
    }

    private Course courseStartingAt(int day, int slot) {
        for (Course course : courses) {
            if (course.day == day && course.startSlot == slot) {
                return course;
            }
        }
        return null;
    }

    private Course courseCovering(int day, int slot) {
        for (Course course : courses) {
            if (course.day == day && course.startSlot < slot && courseEndSlot(course) >= slot) {
                return course;
            }
        }
        return null;
    }

    private int courseEndSlot(Course course) {
        return Math.min(activeSlotCount, course.startSlot + course.span - 1);
    }

    private String courseTime(Course course) {
        return "第" + course.startSlot + "-" + courseEndSlot(course) + "节 " +
                slotTimes[course.startSlot - 1] + " 至 " + slotTimes[courseEndSlot(course) - 1].substring(6);
    }

    private String courseSlotText(Course course) {
        return "第" + course.startSlot + "-" + courseEndSlot(course) + "节";
    }

    private String roomText(Course course) {
        return course.room.trim().isEmpty() ? "" : " · " + course.room.trim();
    }

    private String teacherText(Course course) {
        return course.teacher.trim().isEmpty() ? "" : " · " + course.teacher.trim();
    }

    private String shortRoom(Course course) {
        String room = course.room.trim();
        return room.isEmpty() ? "未填教室" : room;
    }

    private void loadCourses() {
        courses.clear();
        try {
            JSONArray array = new JSONArray(prefs.getString("courses", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                Course course = new Course(
                        object.optString("id", "course_" + i),
                        object.optString("title", ""),
                        object.optString("teacher", ""),
                        object.optString("room", ""),
                        object.optString("note", ""),
                        clamp(object.optInt("day", 1), 1, 7),
                        clamp(object.optInt("startSlot", 1), 1, MAX_SLOT_COUNT),
                        clamp(object.optInt("span", 1), 1, MAX_SLOT_COUNT),
                        object.optInt("color", BLUE)
                );
                if (!course.title.trim().isEmpty()) {
                    courses.add(course);
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private void saveCourses() {
        JSONArray array = new JSONArray();
        for (Course course : courses) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", course.id);
                object.put("title", course.title);
                object.put("teacher", course.teacher);
                object.put("room", course.room);
                object.put("note", course.note);
                object.put("day", course.day);
                object.put("startSlot", course.startSlot);
                object.put("span", course.span);
                object.put("color", course.color);
                array.put(object);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString("courses", array.toString()).apply();
        ReminderScheduler.scheduleAll(this);
    }

    private int todayDay() {
        Calendar calendar = Calendar.getInstance();
        int day = calendar.get(Calendar.DAY_OF_WEEK);
        return day == Calendar.SUNDAY ? 7 : day - 1;
    }

    private int currentMinuteOfDay() {
        Calendar calendar = Calendar.getInstance();
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
    }

    private String todayDateText() {
        Calendar calendar = Calendar.getInstance();
        String date = new SimpleDateFormat("M月d日", Locale.CHINA).format(calendar.getTime());
        return date + " · " + DAY_NAMES[todayDay() - 1];
    }

    private int colorIndex(int color) {
        for (int i = 0; i < COURSE_COLORS.length; i++) {
            if (COURSE_COLORS[i] == color) {
                return i;
            }
        }
        return 0;
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private EditText textInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setTextSize(15);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(rounded(PANEL_ALT, LINE, 6));
        input.setMinHeight(dp(48));
        return input;
    }

    private Spinner spinner(String[] items) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(dp(44));
        return spinner;
    }

    private LinearLayout wrapField(String title, View field) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        TextView label = label(title, 12, MUTED, true);
        label.setPadding(0, 0, 0, dp(4));
        wrapper.addView(label);
        wrapper.addView(field, matchWrap());
        return wrapper;
    }

    private LinearLayout panel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(14), dp(14), dp(14));
        panel.setBackground(rounded(PANEL, LINE, 8));
        if (Build.VERSION.SDK_INT >= 21) {
            panel.setElevation(dp(1));
        }
        return panel;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(sp);
        label.setTextColor(color);
        label.setIncludeFontPadding(true);
        if (bold) {
            label.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return label;
    }

    private Button actionButton(String text, int background, int textColor) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(textColor);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setBackground(rounded(background, background == PANEL ? LINE : background, 8));
        return button;
    }

    private LinearLayout tabButton(String text, int background, int textColor) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(dp(4), 0, dp(4), 0);
        tab.setBackground(rounded(background, background == PANEL ? LINE : background, 8));
        if (Build.VERSION.SDK_INT >= 21) {
            tab.setElevation(0);
        }

        TextView day = label(text, 14, textColor, true);
        day.setGravity(Gravity.CENTER);
        day.setIncludeFontPadding(false);
        TextView status = label(" ", 11, Color.TRANSPARENT, true);
        status.setGravity(Gravity.CENTER);
        status.setIncludeFontPadding(false);

        tab.addView(day, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(22)));
        tab.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(18)));
        return tab;
    }

    private GradientDrawable rounded(int fill, int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private GradientDrawable roundedCorners(int fill, int stroke, int radiusDp,
                                            boolean topLeft, boolean topRight,
                                            boolean bottomRight, boolean bottomLeft) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        float radius = dp(radiusDp);
        drawable.setCornerRadii(new float[]{
                topLeft ? radius : 0f, topLeft ? radius : 0f,
                topRight ? radius : 0f, topRight ? radius : 0f,
                bottomRight ? radius : 0f, bottomRight ? radius : 0f,
                bottomLeft ? radius : 0f, bottomLeft ? radius : 0f
        });
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int tint(int color, float amount) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        int nr = Math.round(r + (255 - r) * amount);
        int ng = Math.round(g + (255 - g) * amount);
        int nb = Math.round(b + (255 - b) * amount);
        return Color.rgb(nr, ng, nb);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout.LayoutParams matchWrapWithBottom(int bottomDp) {
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, 0, 0, dp(bottomDp));
        return params;
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private static class Course {
        String id;
        String title;
        String teacher;
        String room;
        String note;
        int day;
        int startSlot;
        int span;
        int color;

        Course(String id, String title, String teacher, String room, String note,
               int day, int startSlot, int span, int color) {
            this.id = id;
            this.title = title;
            this.teacher = teacher;
            this.room = room;
            this.note = note;
            this.day = day;
            this.startSlot = startSlot;
            this.span = span;
            this.color = color;
        }
    }
}
