package in.smartattendance.caller;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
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

    static final String[] DAYS = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
    static final int[] DAY_CONSTANTS = {
        Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY
    };
    static final String[] SLOT_TYPES = {"Lecture", "Practical"};
    static final int[] REMIND_OPTIONS = {0, 5, 10, 15, 30};

    DB db;
    TextView statStudents, statAbsentees, statCalled;
    ArrayList<Student> queue = new ArrayList<>();
    int index = 0;
    Student current;
    boolean parentStage = false;
    String pendingExport = "";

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

        // Header Banner
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(COLOR_PRIMARY);
        header.setPadding(dp(20), dp(28), dp(20), dp(24));

        TextView title = new TextView(this);
        title.setText("Smart Attendance Caller");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Offline attendance • Parent follow-up • Reason tracking");
        subtitle.setTextColor(Color.parseColor("#CBD5E1"));
        subtitle.setTextSize(13);
        subtitle.setPadding(0, dp(4), 0, dp(10));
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

        // Card 4: Timetable & Reminders
        LinearLayout ttCard = createSectionCard(content, "TIMETABLE & ALERTS");
        addStyledButton(ttCard, "Add Lecture / Practical", COLOR_PRIMARY, Color.WHITE, v -> showAddTimetableDialog());
        addStyledButton(ttCard, "View / Manage Timetable", Color.parseColor("#EDF2F7"), COLOR_TEXT, v -> showTimetableList());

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
        infoBody.setText("• Students: roll, name, student_phone, parent_phone\n• Attendance: roll, status (P/A or Present/Absent)\n\nCalls use your device SIM. Return to the app after each call to log the outcome and reason.");
        infoBody.setTextColor(Color.parseColor("#2A4365"));
        infoBody.setTextSize(12);
        infoBody.setPadding(0, dp(4), 0, 0);
        infoCard.addView(infoBody);

        content.addView(infoCard);

        setContentView(scrollView);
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

    void ensureNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 14);
            }
        }
    }

    void showAddTimetableDialog() {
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
        timeBtn.setOnClickListener(v -> new android.app.TimePickerDialog(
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
        remindSpinner.setSelection(2); // Default: 10 min before
        layout.addView(remindSpinner);

        new AlertDialog.Builder(this)
            .setTitle("Add Lecture / Practical")
            .setView(layout)
            .setPositiveButton("Save & Set Alert", (d, w) -> {
                String subj = subjInput.getText().toString().trim();
                if (subj.isEmpty()) { msg("Please enter a subject name."); return; }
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
                msg("Reminder set for " + DAYS[dayPos] + " • " + type + ": " + subj + " at " + timeStr);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void showTimetableList() {
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT id,day_of_week,hour,minute,remind_before,subject,type,room FROM timetable ORDER BY day_of_week, hour, minute",
            null
        );
        ArrayList<Long> ids = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        while (c.moveToNext()) {
            ids.add(c.getLong(0));
            int dow = c.getInt(1);
            String dayName = "Day";
            for (int i = 0; i < DAY_CONSTANTS.length; i++) if (DAY_CONSTANTS[i] == dow) dayName = DAYS[i];
            String timeStr = String.format(Locale.US, "%02d:%02d", c.getInt(2), c.getInt(3));
            String room = c.getString(7);
            labels.add(dayName + " " + timeStr + "  [" + c.getString(6) + "] " + c.getString(5)
                + (room != null && !room.isEmpty() ? " (" + room + ")" : "")
                + "\nAlert: " + (c.getInt(4) > 0 ? c.getInt(4) + " min before" : "At start time"));
        }
        c.close();

        if (ids.isEmpty()) {
            msg("No timetable entries added yet.");
            return;
        }

        new AlertDialog.Builder(this)
            .setTitle("Your Timetable (tap to delete)")
            .setItems(labels.toArray(new String[0]), (d, pos) -> {
                long delId = ids.get(pos);
                TimetableAlarmReceiver.cancelEntry(this, delId);
                db.getWritableDatabase().delete("timetable", "id=?", new String[]{String.valueOf(delId)});
                msg("Removed entry and cancelled alert.");
            })
            .setPositiveButton("Close", null)
            .show();
    }

    static class DB extends SQLiteOpenHelper {
        DB(android.content.Context ctx) { super(ctx, "attendance.db", null, 3); }

        public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE students(id INTEGER PRIMARY KEY,roll TEXT UNIQUE,name TEXT,student TEXT,parent TEXT)");
            d.execSQL("CREATE TABLE attendance(id INTEGER PRIMARY KEY,roll TEXT,day TEXT,present INTEGER,UNIQUE(roll,day))");
            d.execSQL("CREATE TABLE call_log(id INTEGER PRIMARY KEY,roll TEXT,day TEXT,result TEXT,reason TEXT,remarks TEXT)");
            d.execSQL("CREATE TABLE timetable(id INTEGER PRIMARY KEY AUTOINCREMENT,day_of_week INTEGER,hour INTEGER,minute INTEGER,remind_before INTEGER,subject TEXT,type TEXT,room TEXT)");
        }

        public void onUpgrade(SQLiteDatabase d, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                d.execSQL("ALTER TABLE call_log ADD COLUMN reason TEXT DEFAULT 'Not obtained'");
                d.execSQL("ALTER TABLE call_log ADD COLUMN remarks TEXT DEFAULT ''");
            }
            if (oldVersion < 3) {
                d.execSQL("CREATE TABLE IF NOT EXISTS timetable(id INTEGER PRIMARY KEY AUTOINCREMENT,day_of_week INTEGER,hour INTEGER,minute INTEGER,remind_before INTEGER,subject TEXT,type TEXT,room TEXT)");
            }
        }
    }
}
