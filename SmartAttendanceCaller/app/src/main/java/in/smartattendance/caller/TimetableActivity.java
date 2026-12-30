package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

public class TimetableActivity extends Activity {
    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_PRACTICAL = Color.parseColor("#6B46C1");
    static final int COLOR_BG = Color.parseColor("#F4F6F9");
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");
    static final int COLOR_DANGER = Color.parseColor("#C53030");

    static final String[] DAYS = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
    static final String[] DAY_TABS = {"All", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    static final int[] DAY_CONSTANTS = {
        Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY
    };
    static final String[] SLOT_TYPES = {"Lecture", "Practical"};
    static final int[] REMIND_OPTIONS = {0, 5, 10, 15, 30};

    MainActivity.DB db;
    LinearLayout listContainer;
    LinearLayout tabsContainer;
    int selectedDayFilter = -1; // -1 = All

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        buildUI();
        loadTimetable();
    }

    int dp(int value) {
        return (int) TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    GradientDrawable roundedBg(int fillColor, int radiusDp, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) gd.setStroke(dp(1), strokeColor);
        return gd;
    }

    void buildUI() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        // Header Bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(COLOR_PRIMARY);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(24), dp(14), dp(16));

        Button backBtn = new Button(this);
        backBtn.setText("←");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(20);
        backBtn.setBackgroundColor(Color.TRANSPARENT);
        backBtn.setMinWidth(dp(40));
        backBtn.setPadding(0, 0, dp(8), 0);
        backBtn.setOnClickListener(v -> finish());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Weekly Timetable");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Lectures • Practicals • Auto Reminders");
        subtitle.setTextColor(Color.parseColor("#CBD5E1"));
        subtitle.setTextSize(12);
        titleBox.addView(subtitle);

        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button addBtn = new Button(this);
        addBtn.setText("+ Add");
        addBtn.setAllCaps(false);
        addBtn.setTextColor(Color.WHITE);
        addBtn.setTypeface(Typeface.DEFAULT_BOLD);
        addBtn.setTextSize(13);
        addBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        addBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        addBtn.setStateListAnimator(null);
        addBtn.setOnClickListener(v -> showAddDialog());
        header.addView(addBtn);

        root.addView(header);

        // Horizontal Day Tabs
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setBackgroundColor(Color.WHITE);
        tabScroll.setPadding(dp(10), dp(10), dp(10), dp(10));

        tabsContainer = new LinearLayout(this);
        tabsContainer.setOrientation(LinearLayout.HORIZONTAL);
        tabScroll.addView(tabsContainer);
        root.addView(tabScroll);

        // Divider
        View divider = new View(this);
        divider.setBackgroundColor(COLOR_BORDER);
        root.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        // Scrollable Cards Container
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(14), dp(14), dp(14), dp(24));
        scroll.addView(listContainer);

        root.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        setContentView(root);
        renderTabs();
    }

    void renderTabs() {
        tabsContainer.removeAllViews();
        for (int i = 0; i < DAY_TABS.length; i++) {
            final int filterVal = (i == 0) ? -1 : DAY_CONSTANTS[i - 1];
            boolean isActive = (selectedDayFilter == filterVal);

            TextView tab = new TextView(this);
            tab.setText(DAY_TABS[i]);
            tab.setTextSize(13);
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setTextColor(isActive ? Color.WHITE : COLOR_MUTED);
            tab.setBackground(roundedBg(isActive ? COLOR_PRIMARY : Color.parseColor("#EDF2F7"), 18, 0));
            tab.setPadding(dp(16), dp(8), dp(16), dp(8));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMargins(0, 0, dp(8), 0);
            tab.setOnClickListener(v -> {
                selectedDayFilter = filterVal;
                renderTabs();
                loadTimetable();
            });
            tabsContainer.addView(tab, lp);
        }
    }

    void loadTimetable() {
        listContainer.removeAllViews();
        Cursor c;
        if (selectedDayFilter == -1) {
            c = db.getReadableDatabase().rawQuery(
                "SELECT id,day_of_week,hour,minute,remind_before,subject,type,room FROM timetable ORDER BY day_of_week, hour, minute",
                null
            );
        } else {
            c = db.getReadableDatabase().rawQuery(
                "SELECT id,day_of_week,hour,minute,remind_before,subject,type,room FROM timetable WHERE day_of_week=? ORDER BY hour, minute",
                new String[]{String.valueOf(selectedDayFilter)}
            );
        }

        int count = 0;
        while (c.moveToNext()) {
            count++;
            long id = c.getLong(0);
            int dow = c.getInt(1);
            int hr = c.getInt(2);
            int min = c.getInt(3);
            int remind = c.getInt(4);
            String subject = c.getString(5);
            String type = c.getString(6);
            String room = c.getString(7);

            listContainer.addView(buildSlotCard(id, dow, hr, min, remind, subject, type, room));
        }
        c.close();

        if (count == 0) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(48), dp(20), dp(20));

            TextView t1 = new TextView(this);
            t1.setText("No lectures or practicals scheduled");
            t1.setTextColor(COLOR_TEXT);
            t1.setTextSize(15);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setGravity(Gravity.CENTER);
            empty.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText("Tap '+ Add' at the top right to create a reminder with alert tone.");
            t2.setTextColor(COLOR_MUTED);
            t2.setTextSize(13);
            t2.setGravity(Gravity.CENTER);
            t2.setPadding(0, dp(6), 0, 0);
            empty.addView(t2);

            listContainer.addView(empty);
        }
    }

    View buildSlotCard(long id, int dow, int hr, int min, int remind, String subject, String type, String room) {
        boolean isPractical = "Practical".equalsIgnoreCase(type);
        int stripeColor = isPractical ? COLOR_PRACTICAL : COLOR_ACCENT;
        String dayName = "Day";
        for (int i = 0; i < DAY_CONSTANTS.length; i++) {
            if (DAY_CONSTANTS[i] == dow) { dayName = DAYS[i]; break; }
        }
        String timeStr = String.format(Locale.US, "%02d:%02d", hr, min);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackground(roundedBg(COLOR_CARD, 12, COLOR_BORDER));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(cardLp);

        // Left accent stripe
        View stripe = new View(this);
        stripe.setBackground(roundedBg(stripeColor, 12, 0));
        card.addView(stripe, new LinearLayout.LayoutParams(dp(6), LinearLayout.LayoutParams.MATCH_PARENT));

        // Main card content
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(10), dp(12));

        // Top row: Day + Time + Badge
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText(type.toUpperCase(Locale.ROOT));
        badge.setTextSize(10);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(stripeColor);
        badge.setBackground(roundedBg(isPractical ? Color.parseColor("#FAF5FF") : Color.parseColor("#EBF8FF"), 6, 0));
        badge.setPadding(dp(8), dp(2), dp(8), dp(2));
        topRow.addView(badge);

        TextView meta = new TextView(this);
        meta.setText("   " + dayName + "  •  " + timeStr);
        meta.setTextColor(COLOR_MUTED);
        meta.setTextSize(12);
        meta.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(meta);

        body.addView(topRow);

        // Subject
        TextView subjTv = new TextView(this);
        subjTv.setText(subject);
        subjTv.setTextColor(COLOR_TEXT);
        subjTv.setTextSize(16);
        subjTv.setTypeface(Typeface.DEFAULT_BOLD);
        subjTv.setPadding(0, dp(6), 0, dp(2));
        body.addView(subjTv);

        // Room & Reminder
        String details = (room != null && !room.isEmpty() ? "Room/Lab: " + room + "   •   " : "")
            + "Alert: " + (remind > 0 ? remind + " min before" : "At start time");
        TextView detTv = new TextView(this);
        detTv.setText(details);
        detTv.setTextColor(COLOR_MUTED);
        detTv.setTextSize(12);
        body.addView(detTv);

        card.addView(body, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Delete button
        Button delBtn = new Button(this);
        delBtn.setText("Delete");
        delBtn.setAllCaps(false);
        delBtn.setTextSize(12);
        delBtn.setTextColor(COLOR_DANGER);
        delBtn.setBackgroundColor(Color.TRANSPARENT);
        delBtn.setPadding(dp(8), dp(8), dp(12), dp(8));
        delBtn.setOnClickListener(v -> confirmDelete(id, subject));

        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
        );
        card.addView(delBtn, delLp);

        return card;
    }

    void confirmDelete(long id, String subject) {
        new AlertDialog.Builder(this)
            .setTitle("Delete Entry")
            .setMessage("Remove \"" + subject + "\" and cancel its reminder?")
            .setPositiveButton("Delete", (d, w) -> {
                TimetableAlarmReceiver.cancelEntry(this, id);
                db.getWritableDatabase().delete("timetable", "id=?", new String[]{String.valueOf(id)});
                loadTimetable();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 14);
            }
        }
    }

    void showAddDialog() {
        ensureNotificationPermission();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(8));

        Spinner daySpinner = new Spinner(this);
        daySpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, DAYS));
        layout.addView(daySpinner);

        Spinner typeSpinner = new Spinner(this);
        typeSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, SLOT_TYPES));
        layout.addView(typeSpinner);

        EditText subjInput = new EditText(this);
        subjInput.setHint("Subject (e.g., Java, MAD Lab)");
        layout.addView(subjInput);

        EditText roomInput = new EditText(this);
        roomInput.setHint("Room / Lab (optional)");
        layout.addView(roomInput);

        final int[] pickedTime = {9, 0};
        Button timeBtn = new Button(this);
        timeBtn.setText("Start Time: 09:00");
        timeBtn.setAllCaps(false);
        timeBtn.setOnClickListener(v -> new TimePickerDialog(
            this,
            (tp, h, m) -> {
                pickedTime[0] = h;
                pickedTime[1] = m;
                timeBtn.setText(String.format(Locale.US, "Start Time: %02d:%02d", h, m));
            },
            pickedTime[0], pickedTime[1], false
        ).show());
        layout.addView(timeBtn);

        String[] remindLabels = {"At start time", "5 min before", "10 min before", "15 min before", "30 min before"};
        Spinner remindSpinner = new Spinner(this);
        remindSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, remindLabels));
        remindSpinner.setSelection(2);
        layout.addView(remindSpinner);

        new AlertDialog.Builder(this)
            .setTitle("Add Lecture / Practical")
            .setView(layout)
            .setPositiveButton("Save & Set Alert", (d, w) -> {
                String subj = subjInput.getText().toString().trim();
                if (subj.isEmpty()) {
                    Toast.makeText(this, "Please enter a subject name.", Toast.LENGTH_SHORT).show();
                    return;
                }
                String room = roomInput.getText().toString().trim();
                int dayPos = daySpinner.getSelectedItemPosition();
                int dow = DAY_CONSTANTS[dayPos];
                String type = SLOT_TYPES[typeSpinner.getSelectedItemPosition()];
                int rb = REMIND_OPTIONS[remindSpinner.getSelectedItemPosition()];

                ContentValues cv = new ContentValues();
                cv.put("day_of_week", dow);
                cv.put("hour", pickedTime[0]);
                cv.put("minute", pickedTime[1]);
                cv.put("remind_before", rb);
                cv.put("subject", subj);
                cv.put("type", type);
                cv.put("room", room);
                long id = db.getWritableDatabase().insert("timetable", null, cv);

                String timeStr = String.format(Locale.US, "%02d:%02d", pickedTime[0], pickedTime[1]);
                TimetableAlarmReceiver.scheduleEntry(this, id, dow, pickedTime[0], pickedTime[1], rb, subj, type, room, timeStr);
                Toast.makeText(this, "Reminder set for " + subj + " (" + timeStr + ")", Toast.LENGTH_SHORT).show();
                loadTimetable();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
