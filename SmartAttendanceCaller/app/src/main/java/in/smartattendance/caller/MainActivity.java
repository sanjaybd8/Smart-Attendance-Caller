package in.smartattendance.caller;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.telephony.PhoneNumberUtils;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final int PICK_STUDENTS = 10, PICK_ATTENDANCE = 11, REQ_CALL = 12, REQ_PERMISSION = 13, SAVE_REPORT = 20;
    static final String[] ABSENTEE_REASONS = {
        "Medical reason",
        "Fever / illness",
        "Family function",
        "Personal reason",
        "Transportation problem",
        "Financial problem",
        "Not informed",
        "Other (enter manually)",
        "Not obtained"
    };

    // Theme Palette
    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");     // Deep Navy
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");      // Royal Blue
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");     // Emerald Green
    static final int COLOR_BG = Color.parseColor("#F4F6F9");          // Soft Gray Background
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");

    DB db;
    TextView statStudents, statAbsentees, statCalled;
    ArrayList<Student> queue = new ArrayList<>();
    int index = 0;
    Student current;
    boolean parentStage = false;
    String pendingExport = "";

    // Navigation Drawer views
    LinearLayout drawerPanel;
    View drawerOverlay;
    boolean drawerOpen = false;

    static class Student {
        long id; String roll, name, student, parent;
        Student(long i, String r, String n, String s, String p) {
            id = i; roll = r; name = n; student = s; parent = p;
        }
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        db = new DB(this);
        buildUI();
        refreshStats();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStats();
    }

    String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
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
        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(COLOR_BG);
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);
        scrollView.addView(root);

        // Header Banner with Hamburger Menu Button
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(COLOR_PRIMARY);
        header.setPadding(dp(14), dp(22), dp(20), dp(22));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        Button menuBtn = new Button(this);
        menuBtn.setText("☰");
        menuBtn.setTextColor(Color.WHITE);
        menuBtn.setTextSize(22);
        menuBtn.setBackgroundColor(Color.TRANSPARENT);
        menuBtn.setPadding(0, 0, dp(8), 0);
        menuBtn.setOnClickListener(v -> toggleDrawer(true));
        topBar.addView(menuBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = new TextView(this);
        title.setText("Smart Attendance Caller");
        title.setTextColor(Color.WHITE);
        title.setTextSize(21);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title);

        header.addView(topBar);

        TextView subtitle = new TextView(this);
        subtitle.setText("Offline attendance • Parent follow-up • Reason tracking");
        subtitle.setTextColor(Color.parseColor("#CBD5E1"));
        subtitle.setTextSize(13);
        subtitle.setPadding(dp(6), dp(4), 0, dp(10));
        header.addView(subtitle);

        TextView dateBadge = new TextView(this);
        dateBadge.setText("Today: " + today());
        dateBadge.setTextColor(Color.WHITE);
        dateBadge.setTextSize(12);
        dateBadge.setTypeface(Typeface.DEFAULT_BOLD);
        dateBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        dateBadge.setBackground(roundedBg(Color.parseColor("#2C5282"), 12, 0));
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        badgeParams.setMargins(dp(6), 0, 0, 0);
        header.addView(dateBadge, badgeParams);
        root.addView(header);

        // Main Content Container
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        root.addView(content);

        // Dashboard Stats Row
        LinearLayout statsRow = new LinearLayout(this);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setWeightSum(3f);

        statStudents = createStatCard(statsRow, "Students", COLOR_ACCENT, true);
        statAbsentees = createStatCard(statsRow, "Absentees", Color.parseColor("#C53030"), true);
        statCalled = createStatCard(statsRow, "Called Today", COLOR_SUCCESS, false);

        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statsParams.setMargins(0, 0, 0, dp(16));
        content.addView(statsRow, statsParams);

        // Card 1: Daily Calling
        LinearLayout callCard = createSectionCard(content, "DAILY CALLING");
        addStyledButton(callCard, "Start Calling Absentees", COLOR_ACCENT, Color.WHITE, v -> startQueue());
        addStyledButton(callCard, "Show Today's Absentees", Color.parseColor("#EDF2F7"), COLOR_TEXT, v -> showAbsentees());
        addStyledButton(callCard, "View All Students", Color.parseColor("#EDF2F7"), COLOR_TEXT, v -> showStudents());

        // Card 2: Data Import
        LinearLayout importCard = createSectionCard(content, "DATA IMPORT (CSV)");
        addStyledButton(importCard, "Import Student List", Color.parseColor("#EDF2F7"), COLOR_TEXT, v -> pick(PICK_STUDENTS));
        addStyledButton(importCard, "Import Today's Attendance", Color.parseColor("#EDF2F7"), COLOR_TEXT, v -> pick(PICK_ATTENDANCE));

        // Card 3: Reports
        LinearLayout reportCard = createSectionCard(content, "REPORTS & EXPORT");
        addStyledButton(reportCard, "Export Today's Report (CSV)", COLOR_SUCCESS, Color.WHITE, v -> exportReport());

        // Footer Format Reference Card
        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setBackground(roundedBg(Color.parseColor("#EBF8FF"), 12, Color.parseColor("#BEE3F8")));
        infoCard.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView infoTitle = new TextView(this);
        infoTitle.setText("CSV Format Guide");
        infoTitle.setTextColor(COLOR_PRIMARY);
        infoTitle.setTextSize(13);
        infoTitle.setTypeface(Typeface.DEFAULT_BOLD);
        infoCard.addView(infoTitle);

        TextView infoBody = new TextView(this);
        infoBody.setText("• Students: roll, name, student_phone, parent_phone\n• Attendance: roll, status (P/A or Present/Absent)\n\nUse the ☰ menu for Timetable & Reminders and Voice-to-Text Notes.");
        infoBody.setTextColor(Color.parseColor("#2A4365"));
        infoBody.setTextSize(12);
        infoBody.setPadding(0, dp(4), 0, 0);
        infoCard.addView(infoBody);

        content.addView(infoCard);

        // Wrap main screen + Navigation Drawer in FrameLayout
        FrameLayout container = new FrameLayout(this);
        container.addView(scrollView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // Dim overlay behind drawer
        drawerOverlay = new View(this);
        drawerOverlay.setBackgroundColor(Color.parseColor("#88000000"));
        drawerOverlay.setVisibility(View.GONE);
        drawerOverlay.setOnClickListener(v -> toggleDrawer(false));
        container.addView(drawerOverlay, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // Slide-out Navigation Drawer Panel
        int drawerWidth = dp(265);
        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setBackgroundColor(Color.WHITE);
        drawerPanel.setTranslationX(-drawerWidth);
        drawerPanel.setVisibility(View.GONE);

        // Drawer Header
        LinearLayout dHeader = new LinearLayout(this);
        dHeader.setOrientation(LinearLayout.VERTICAL);
        dHeader.setBackgroundColor(COLOR_PRIMARY);
        dHeader.setPadding(dp(20), dp(36), dp(20), dp(20));

        TextView dTitle = new TextView(this);
        dTitle.setText("Smart Attendance");
        dTitle.setTextColor(Color.WHITE);
        dTitle.setTextSize(19);
        dTitle.setTypeface(Typeface.DEFAULT_BOLD);
        dHeader.addView(dTitle);

        TextView dSub = new TextView(this);
        dSub.setText("Faculty Menu");
        dSub.setTextColor(Color.parseColor("#CBD5E1"));
        dSub.setTextSize(12);
        dHeader.addView(dSub);
        drawerPanel.addView(dHeader);

        // Drawer Navigation Items
        addDrawerItem("Home / Dashboard", () -> toggleDrawer(false));
        addDrawerItem("Timetable & Reminders", () -> {
            toggleDrawer(false);
            startActivity(new Intent(this, TimetableActivity.class));
        });
        addDrawerItem("Notes (Voice-to-Text)", () -> {
            toggleDrawer(false);
            startActivity(new Intent(this, NotesActivity.class));
        });

        addDrawerItem("AI Phone Agent", () -> {
            toggleDrawer(false);
            startActivity(new Intent(this, AgentActivity.class));
        });

        addDrawerItem("Smart Attendance", () -> {
            toggleDrawer(false);
            startActivity(new Intent(this, BleAttendanceActivity.class));
        });

        addDrawerItem("Daywise Attendance", () -> {
            toggleDrawer(false);
            startActivity(new Intent(this, DayWiseAttendanceActivity.class));
        });
     
        container.addView(drawerPanel, new FrameLayout.LayoutParams(
            drawerWidth, FrameLayout.LayoutParams.MATCH_PARENT
        ));

        setContentView(container);
    }

    void addDrawerItem(String label, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(20), dp(14), dp(16), dp(14));
        tv.setOnClickListener(v -> action.run());
        drawerPanel.addView(tv);

        View line = new View(this);
        line.setBackgroundColor(COLOR_BORDER);
        drawerPanel.addView(line, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        ));
    }

    void toggleDrawer(boolean open) {
        if (drawerPanel == null || drawerOverlay == null) return;
        drawerOpen = open;
        if (open) {
            drawerOverlay.setVisibility(View.VISIBLE);
            drawerPanel.setVisibility(View.VISIBLE);
            drawerPanel.animate().translationX(0).setDuration(200).start();
        } else {
            drawerOverlay.setVisibility(View.GONE);
            drawerPanel.animate().translationX(-drawerPanel.getWidth()).setDuration(180)
                .withEndAction(() -> drawerPanel.setVisibility(View.GONE)).start();
        }
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) {
            toggleDrawer(false);
        } else {
            super.onBackPressed();
        }
    }

    TextView createStatCard(LinearLayout parent, String label, int accentColor, boolean rightMargin) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(roundedBg(COLOR_CARD, 12, COLOR_BORDER));
        card.setPadding(dp(8), dp(14), dp(8), dp(14));

        TextView valueView = new TextView(this);
        valueView.setText("0");
        valueView.setTextColor(accentColor);
        valueView.setTextSize(22);
        valueView.setTypeface(Typeface.DEFAULT_BOLD);
        valueView.setGravity(Gravity.CENTER);
        card.addView(valueView);

        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextColor(COLOR_MUTED);
        labelView.setTextSize(11);
        labelView.setPadding(0, dp(2), 0, 0);
        labelView.setGravity(Gravity.CENTER);
        card.addView(labelView);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (rightMargin) lp.setMargins(0, 0, dp(8), 0);
        parent.addView(card, lp);
        return valueView;
    }

    LinearLayout createSectionCard(LinearLayout parent, String titleText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        card.setPadding(dp(16), dp(14), dp(16), dp(12));

        TextView header = new TextView(this);
        header.setText(titleText);
        header.setTextColor(COLOR_MUTED);
        header.setTextSize(11);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(0, 0, 0, dp(10));
        card.addView(header);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dp(14));
        parent.addView(card, lp);
        return card;
    }

    void addStyledButton(LinearLayout parent, String text, int bgColor, int textColor, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(textColor);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(roundedBg(bgColor, 10, bgColor == COLOR_CARD ? COLOR_BORDER : 0));
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setStateListAnimator(null);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dp(8));
        parent.addView(b, lp);
        b.setOnClickListener(listener);
    }

    void refreshStats() {
        if (db == null || statStudents == null) return;
        SQLiteDatabase r = db.getReadableDatabase();

        statStudents.setText(String.valueOf(queryCount(r, "SELECT COUNT(*) FROM students", null)));
        statAbsentees.setText(String.valueOf(queryCount(
            r,
            "SELECT COUNT(*) FROM attendance WHERE day=? AND present=0",
            new String[]{today()}
        )));
        statCalled.setText(String.valueOf(queryCount(
            r,
            "SELECT COUNT(DISTINCT roll) FROM call_log WHERE day=?",
            new String[]{today()}
        )));
    }

    int queryCount(SQLiteDatabase r, String sql, String[] args) {
        Cursor c = r.rawQuery(sql, args);
        int count = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        return count;
    }

    void pick(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, req);
    }

    @Override protected void onActivityResult(int r, int c, Intent d) {
        super.onActivityResult(r, c, d);
        if (c != RESULT_OK || d == null) return;
        try {
            if (r == PICK_STUDENTS) importStudents(d.getData());
            else if (r == PICK_ATTENDANCE) importAttendance(d.getData());
            else if (r == SAVE_REPORT) {
                try (OutputStream os = getContentResolver().openOutputStream(d.getData())) {
                    os.write(pendingExport.getBytes("UTF-8"));
                    msg("Report exported successfully.");
                }
            }
            refreshStats();
        } catch (Exception e) {
            msg("Import failed: " + e.getMessage());
        }
    }

    BufferedReader reader(Uri u) throws Exception {
        return new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(u), "UTF-8"));
    }

    String[] cols(String line) {
        return line.split(",", -1);
    }

    void importStudents(Uri u) throws Exception {
        BufferedReader br = reader(u); String line; int n = 0; boolean first = true;
        SQLiteDatabase w = db.getWritableDatabase();
        while ((line = br.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] a = cols(line);
            if (first && a[0].toLowerCase(Locale.ROOT).contains("roll")) { first = false; continue; }
            first = false;
            if (a.length < 4) continue;
            String roll = a[0].trim(), name = a[1].trim(), sp = a[2].trim(), pp = a[3].trim();
            if (roll.isEmpty() || name.isEmpty()) continue;
            ContentValues v = new ContentValues();
            v.put("roll", roll); v.put("name", name); v.put("student", sp); v.put("parent", pp);
            w.insertWithOnConflict("students", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            n++;
        }
        br.close();
        msg(n + " student records imported.");
    }

    void importAttendance(Uri u) throws Exception {
        BufferedReader br = reader(u); String line; int n = 0; boolean first = true;
        SQLiteDatabase w = db.getWritableDatabase();
        while ((line = br.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] a = cols(line);
            if (first && a[0].toLowerCase(Locale.ROOT).contains("roll")) { first = false; continue; }
            first = false;
            if (a.length < 2) continue;
            String roll = a[0].trim(), s = a[1].trim().toLowerCase(Locale.ROOT);
            int present = (s.equals("p") || s.startsWith("present") || s.equals("1")) ? 1 : 0;
            Cursor c = w.rawQuery("SELECT id FROM students WHERE roll=?", new String[]{roll});
            if (c.moveToFirst()) {
                ContentValues v = new ContentValues();
                v.put("roll", roll); v.put("day", today()); v.put("present", present);
                w.insertWithOnConflict("attendance", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                n++;
            }
            c.close();
        }
        br.close();
        msg(n + " attendance records imported for " + today() + ".");
    }

    ArrayList<Student> getStudents(boolean absent) {
        ArrayList<Student> out = new ArrayList<>();
        SQLiteDatabase r = db.getReadableDatabase();
        String sql = absent
            ? "SELECT s.id,s.roll,s.name,s.student,s.parent FROM students s JOIN attendance a ON s.roll=a.roll WHERE a.day=? AND a.present=0 ORDER BY CAST(s.roll AS INTEGER), s.roll"
            : "SELECT id,roll,name,student,parent FROM students ORDER BY CAST(roll AS INTEGER), roll";
        Cursor c = absent ? r.rawQuery(sql, new String[]{today()}) : r.rawQuery(sql, null);
        while (c.moveToNext()) out.add(new Student(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)));
        c.close();
        return out;
    }

    void showStudents() {
        ArrayList<Student> a = getStudents(false);
        if (a.isEmpty()) { msg("No students found. Import a student list CSV first."); return; }
        StringBuilder s = new StringBuilder();
        for (Student x : a) {
            s.append(x.roll).append("  ").append(x.name).append("\n")
             .append("Student: ").append(x.student).append("  |  Parent: ").append(x.parent).append("\n\n");
        }
        msg(a.size() + " Students\n\n" + s);
    }

    void showAbsentees() {
        ArrayList<Student> a = getStudents(true);
        if (a.isEmpty()) { msg("No absentees found for " + today() + "."); return; }
        StringBuilder s = new StringBuilder();
        for (Student x : a) s.append(x.roll).append("  ").append(x.name).append("\n");
        msg(a.size() + " Absentees Today (" + today() + ")\n\n" + s);
    }

    void startQueue() {
        queue = getStudents(true);
        index = 0;
        parentStage = false;
        if (queue.isEmpty()) { msg("No absentees found. Import today's attendance first."); return; }
        nextStudent();
    }

    void nextStudent() {
        refreshStats();
        if (index >= queue.size()) { msg("Calling list completed."); return; }
        current = queue.get(index);
        parentStage = false;
        showCallCard();
    }

    void showCallCard() {
        new AlertDialog.Builder(this)
            .setTitle((index + 1) + " of " + queue.size() + "  •  " + current.name + " (" + current.roll + ")")
            .setMessage("Student: " + current.student + "\nParent: " + current.parent + "\n\nCall the student first. If unanswered, call the parent and log the reason.")
            .setPositiveButton("Call Student", (x, w) -> placeCall(current.student))
            .setNeutralButton("Call Parent", (x, w) -> { parentStage = true; placeCall(current.parent); })
            .setNegativeButton("Skip", (x, w) -> { log("Skipped", "Not obtained", ""); index++; nextStudent(); })
            .show();
    }

    void placeCall(String number) {
        if (number == null || number.trim().isEmpty()) { msg("Phone number is missing."); return; }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_PERMISSION);
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + PhoneNumberUtils.stripSeparators(number)));
            startActivity(i);
            new AlertDialog.Builder(this)
                .setTitle("Call Outcome")
                .setMessage("When the call ends, return here and select the result.")
                .setCancelable(false)
                .setPositiveButton("Answered", (d, w) -> showReasonDialog(parentStage ? "Parent answered" : "Student answered"))
                .setNeutralButton("No answer", (d, w) -> {
                    if (!parentStage) {
                        parentStage = true;
                        placeCall(current.parent);
                    } else {
                        log("No answer", "Not obtained", "");
                        index++;
                        nextStudent();
                    }
                })
                .setNegativeButton("Busy / failed", (d, w) -> { log("Busy / failed", "Not obtained", ""); index++; nextStudent(); })
                .show();
        } catch (Exception e) {
            msg("Unable to start call: " + e.getMessage());
        }
    }

    void showReasonDialog(String callResult) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(8));

        TextView label = new TextView(this);
        label.setText("Absentee Reason");
        label.setTextColor(COLOR_PRIMARY);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextSize(13);
        layout.addView(label);

        Spinner spinner = new Spinner(this);
        spinner.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 8, COLOR_BORDER));
        spinner.setPadding(dp(6), dp(6), dp(6), dp(6));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ABSENTEE_REASONS);
        spinner.setAdapter(adapter);
        LinearLayout.LayoutParams spParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        spParams.setMargins(0, dp(6), 0, dp(10));
        layout.addView(spinner, spParams);

        EditText otherInput = new EditText(this);
        otherInput.setHint("Enter reason manually");
        otherInput.setBackground(roundedBg(Color.WHITE, 8, COLOR_BORDER));
        otherInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        otherInput.setVisibility(View.GONE);
        LinearLayout.LayoutParams otParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        otParams.setMargins(0, 0, 0, dp(10));
        layout.addView(otherInput, otParams);

        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                otherInput.setVisibility("Other (enter manually)".equals(ABSENTEE_REASONS[pos]) ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        TextView remarksLabel = new TextView(this);
        remarksLabel.setText("Remarks (Optional)");
        remarksLabel.setTextColor(COLOR_PRIMARY);
        remarksLabel.setTypeface(Typeface.DEFAULT_BOLD);
        remarksLabel.setTextSize(13);
        layout.addView(remarksLabel);

        EditText remarksInput = new EditText(this);
        remarksInput.setHint("Additional notes...");
        remarksInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        remarksInput.setBackground(roundedBg(Color.WHITE, 8, COLOR_BORDER));
        remarksInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams rmParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rmParams.setMargins(0, dp(6), 0, 0);
        layout.addView(remarksInput, rmParams);

        new AlertDialog.Builder(this)
            .setTitle(callResult + " • " + current.name)
            .setView(layout)
            .setCancelable(false)
            .setPositiveButton("Save", (d, w) -> {
                String selected = spinner.getSelectedItem().toString();
                if ("Other (enter manually)".equals(selected)) {
                    String custom = otherInput.getText().toString().trim();
                    selected = custom.isEmpty() ? "Other" : custom;
                }
                String remarks = remarksInput.getText().toString().trim();
                log(callResult, selected, remarks);
                index++;
                nextStudent();
            })
            .setNegativeButton("Skip Reason", (d, w) -> {
                log(callResult, "Not obtained", "");
                index++;
                nextStudent();
            })
            .show();
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r, p, g);
        if (r == REQ_PERMISSION && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED && current != null) {
            placeCall(parentStage ? current.parent : current.student);
        }
    }

    void log(String result, String reason, String remarks) {
        ContentValues v = new ContentValues();
        v.put("roll", current.roll);
        v.put("day", today());
        v.put("result", result);
        v.put("reason", reason);
        v.put("remarks", remarks);
        db.getWritableDatabase().insert("call_log", null, v);
    }

    void exportReport() {
        ArrayList<Student> a = getStudents(true);
        StringBuilder csv = new StringBuilder("Roll No.,Student,Student Phone,Parent Phone,Call result,Absentee reason,Remarks\n");
        for (Student s : a) {
            String res = "Not called";
            String reason = "Not obtained";
            String remarks = "";
            Cursor c = db.getReadableDatabase().rawQuery(
                "SELECT result, reason, remarks FROM call_log WHERE roll=? AND day=? ORDER BY id DESC LIMIT 1",
                new String[]{s.roll, today()}
            );
            if (c.moveToFirst()) {
                res = c.getString(0);
                reason = c.getString(1) != null ? c.getString(1) : "Not obtained";
                remarks = c.getString(2) != null ? c.getString(2) : "";
            }
            c.close();
            csv.append(q(s.roll)).append(",")
               .append(q(s.name)).append(",")
               .append(q(s.student)).append(",")
               .append(q(s.parent)).append(",")
               .append(q(res)).append(",")
               .append(q(reason)).append(",")
               .append(q(remarks)).append("\n");
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, "attendance_call_report_" + today() + ".csv");
        startActivityForResult(i, SAVE_REPORT);
        pendingExport = csv.toString();
    }

    String q(String s) {
        return "\"" + (s == null ? "" : s.replace("\"", "\"\"")) + "\"";
    }

    void msg(String s) {
        new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK", null).show();
    }

    static class DB extends SQLiteOpenHelper {
        DB(Context ctx) { super(ctx, "attendance.db", null, 5); }

        public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE students(id INTEGER PRIMARY KEY,roll TEXT,name TEXT,student TEXT,parent TEXT,class_name TEXT DEFAULT 'TYA',UNIQUE(roll,class_name))");
            d.execSQL("CREATE TABLE attendance(id INTEGER PRIMARY KEY,roll TEXT,class_name TEXT DEFAULT 'TYA',day TEXT,present INTEGER,UNIQUE(roll,class_name,day))");
            d.execSQL("CREATE TABLE call_log(id INTEGER PRIMARY KEY,roll TEXT,class_name TEXT DEFAULT 'TYA',day TEXT,result TEXT,reason TEXT,remarks TEXT)");
            d.execSQL("CREATE TABLE timetable(id INTEGER PRIMARY KEY AUTOINCREMENT,day_of_week INTEGER,hour INTEGER,minute INTEGER,remind_before INTEGER,subject TEXT,type TEXT,room TEXT)");
            d.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT,content TEXT,updated_at TEXT)");
        }

        public void onUpgrade(SQLiteDatabase d, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                d.execSQL("ALTER TABLE call_log ADD COLUMN reason TEXT DEFAULT 'Not obtained'");
                d.execSQL("ALTER TABLE call_log ADD COLUMN remarks TEXT DEFAULT ''");
            }
            if (oldVersion < 3) {
                d.execSQL("CREATE TABLE IF NOT EXISTS timetable(id INTEGER PRIMARY KEY AUTOINCREMENT,day_of_week INTEGER,hour INTEGER,minute INTEGER,remind_before INTEGER,subject TEXT,type TEXT,room TEXT)");
            }
            if (oldVersion < 4) {
                d.execSQL("CREATE TABLE IF NOT EXISTS notes(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT,content TEXT,updated_at TEXT)");
            }
            if (oldVersion < 5) {
                d.execSQL("ALTER TABLE students ADD COLUMN class_name TEXT DEFAULT 'TYA'");
                d.execSQL("ALTER TABLE attendance ADD COLUMN class_name TEXT DEFAULT 'TYA'");
                d.execSQL("ALTER TABLE call_log ADD COLUMN class_name TEXT DEFAULT 'TYA'");
            }
        }
    }
}
