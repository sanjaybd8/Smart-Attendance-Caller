package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.TreeSet;

public class DayWiseAttendanceActivity extends Activity {
    static final String PREFS_NAME = "qr_attendance_prefs";
    static final String KEY_CLASSES = "class_list";
    static final String KEY_SELECTED_CLASS = "last_selected_class";

    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");
    static final int COLOR_DANGER = Color.parseColor("#C53030");
    static final int COLOR_BG = Color.parseColor("#F4F6F9");
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");

    MainActivity.DB db;
    SharedPreferences prefs;

    ArrayList<String> classList = new ArrayList<>();
    ArrayAdapter<String> classAdapter;
    String selectedClass = "";
    String selectedDay = "";

    Spinner classSpinner;
    Button dateBtn, exportMonthBtn;
    TextView summaryTv, emptyTv;
    LinearLayout listContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        selectedDay = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        loadClassList();
        buildUI();
        refreshAttendance();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadClassList();
        if (classAdapter != null) classAdapter.notifyDataSetChanged();
        if (!selectedClass.isEmpty() && classList.contains(selectedClass)) {
            classSpinner.setSelection(classList.indexOf(selectedClass));
        }
        refreshAttendance();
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

    void loadClassList() {
        classList.clear();
        String saved = prefs.getString(KEY_CLASSES, "");
        if (!saved.isEmpty()) {
            for (String s : saved.split(",")) {
                String trimmed = s.trim();
                if (!trimmed.isEmpty() && !classList.contains(trimmed)) classList.add(trimmed);
            }
        }
        // Also discover any classes already stored in SQLite
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT DISTINCT class_name FROM students WHERE class_name IS NOT NULL AND class_name != '' ORDER BY class_name",
            null
        );
        while (c.moveToNext()) {
            String cls = c.getString(0).trim();
            if (!cls.isEmpty() && !classList.contains(cls)) classList.add(cls);
        }
        c.close();

        String last = prefs.getString(KEY_SELECTED_CLASS, "");
        if (!last.isEmpty() && classList.contains(last)) selectedClass = last;
        else if (!classList.isEmpty()) selectedClass = classList.get(0);
        else selectedClass = "";
    }

    void buildUI() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(COLOR_PRIMARY);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(24), dp(14), dp(14));

        Button backBtn = new Button(this);
        backBtn.setText("←");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(20);
        backBtn.setBackgroundColor(Color.TRANSPARENT);
        backBtn.setOnClickListener(v -> finish());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Day-Wise Attendance");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Inspect, Toggle & Export Monthly CSV");
        sub.setTextColor(Color.parseColor("#CBD5E1"));
        sub.setTextSize(11);
        titleBox.addView(sub);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        // Filter Bar (Class + Date)
        LinearLayout filterBar = new LinearLayout(this);
        filterBar.setOrientation(LinearLayout.HORIZONTAL);
        filterBar.setBackgroundColor(Color.WHITE);
        filterBar.setGravity(Gravity.CENTER_VERTICAL);
        filterBar.setPadding(dp(12), dp(10), dp(12), dp(10));

        classSpinner = new Spinner(this);
        classSpinner.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 8, COLOR_BORDER));
        classAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, classList);
        classSpinner.setAdapter(classAdapter);
        classSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos >= 0 && pos < classList.size()) {
                    selectedClass = classList.get(pos);
                    prefs.edit().putString(KEY_SELECTED_CLASS, selectedClass).apply();
                    refreshAttendance();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        spLp.setMargins(0, 0, dp(8), 0);
        filterBar.addView(classSpinner, spLp);

        dateBtn = new Button(this);
        dateBtn.setText(selectedDay);
        dateBtn.setAllCaps(false);
        dateBtn.setTextColor(COLOR_PRIMARY);
        dateBtn.setTextSize(12);
        dateBtn.setTypeface(Typeface.DEFAULT_BOLD);
        dateBtn.setBackground(roundedBg(Color.parseColor("#EBF8FF"), 8, Color.parseColor("#BEE3F8")));
        dateBtn.setPadding(dp(12), 0, dp(12), 0);
        dateBtn.setStateListAnimator(null);
        dateBtn.setOnClickListener(v -> showDatePicker());
        filterBar.addView(dateBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));
        root.addView(filterBar);

        // Summary + Monthly Export Bar
        LinearLayout actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setGravity(Gravity.CENTER_VERTICAL);
        actionBar.setPadding(dp(16), dp(10), dp(16), dp(8));

        summaryTv = new TextView(this);
        summaryTv.setText("Present: 0 / 0");
        summaryTv.setTextColor(COLOR_PRIMARY);
        summaryTv.setTextSize(13);
        summaryTv.setTypeface(Typeface.DEFAULT_BOLD);
        actionBar.addView(summaryTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        exportMonthBtn = new Button(this);
        exportMonthBtn.setText("Export Monthly CSV");
        exportMonthBtn.setAllCaps(false);
        exportMonthBtn.setTextColor(Color.WHITE);
        exportMonthBtn.setTextSize(12);
        exportMonthBtn.setTypeface(Typeface.DEFAULT_BOLD);
        exportMonthBtn.setBackground(roundedBg(COLOR_ACCENT, 8, 0));
        exportMonthBtn.setPadding(dp(12), 0, dp(12), 0);
        exportMonthBtn.setStateListAnimator(null);
        exportMonthBtn.setOnClickListener(v -> exportMonthlyCsv());
        actionBar.addView(exportMonthBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)));
        root.addView(actionBar);

        // Scrollable Student List
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(4), dp(16), dp(24));

        emptyTv = new TextView(this);
        emptyTv.setText("No students found for this class.");
        emptyTv.setTextColor(COLOR_MUTED);
        emptyTv.setTextSize(13);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(0, dp(32), 0, 0);
        body.addView(emptyTv);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(listContainer);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    void showDatePicker() {
        Calendar cal = Calendar.getInstance();
        try {
            String[] parts = selectedDay.split("-");
            cal.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, Integer.parseInt(parts[2]));
        } catch (Exception ignored) {}

        new DatePickerDialog(
            this,
            (view, year, month, dayOfMonth) -> {
                selectedDay = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
                dateBtn.setText(selectedDay);
                refreshAttendance();
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show();
    }

    void refreshAttendance() {
        listContainer.removeAllViews();
        if (selectedClass.isEmpty()) {
            summaryTv.setText("No class selected");
            emptyTv.setVisibility(View.VISIBLE);
            return;
        }

        SQLiteDatabase r = db.getReadableDatabase();

        // Load day's attendance status map (roll -> present 0/1)
        HashMap<String, Integer> statusMap = new HashMap<>();
        Cursor ac = r.rawQuery(
            "SELECT roll, present FROM attendance WHERE class_name=? AND day=?",
            new String[]{selectedClass, selectedDay}
        );
        while (ac.moveToNext()) {
            statusMap.put(ac.getString(0).trim(), ac.getInt(1));
        }
        ac.close();

        // Load roster
        Cursor sc = r.rawQuery(
            "SELECT roll, name FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        int total = 0, presentCount = 0;
        while (sc.moveToNext()) {
            total++;
            String roll = sc.getString(0).trim();
            String name = sc.getString(1).trim();
            Integer val = statusMap.get(roll);
            boolean isPresent = (val != null && val == 1);
            if (isPresent) presentCount++;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(roundedBg(COLOR_CARD, 10, COLOR_BORDER));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rLp.setMargins(0, 0, 0, dp(8));
            row.setLayoutParams(rLp);

            TextView nameTv = new TextView(this);
            nameTv.setText(roll + "  —  " + name);
            nameTv.setTextColor(COLOR_TEXT);
            nameTv.setTextSize(13);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(nameTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(this);
            badge.setText(isPresent ? "Present" : (val == null ? "Not Marked" : "Absent"));
            badge.setTextColor(isPresent ? COLOR_SUCCESS : COLOR_DANGER);
            badge.setTextSize(11);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setPadding(dp(10), dp(4), dp(10), dp(4));
            badge.setBackground(roundedBg(
                isPresent ? Color.parseColor("#E6FFFA") : Color.parseColor("#FFF5F5"), 8, 0
            ));
            row.addView(badge);

            row.setOnClickListener(v -> toggleStudentAttendance(roll, !isPresent));
            listContainer.addView(row);
        }
        sc.close();

        emptyTv.setVisibility(total == 0 ? View.VISIBLE : View.GONE);
        int absentCount = total - presentCount;
        summaryTv.setText("Present: " + presentCount + "  |  Absent: " + absentCount + "  (" + total + ")");
    }

    void toggleStudentAttendance(String roll, boolean markPresent) {
        ContentValues cv = new ContentValues();
        cv.put("roll", roll);
        cv.put("class_name", selectedClass);
        cv.put("day", selectedDay);
        cv.put("present", markPresent ? 1 : 0);
        db.getWritableDatabase().insertWithOnConflict("attendance", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        refreshAttendance();
    }

    void exportMonthlyCsv() {
        if (selectedClass.isEmpty()) {
            Toast.makeText(this, "Select a class first.", Toast.LENGTH_SHORT).show();
            return;
        }
        String monthPrefix = selectedDay.length() >= 7 ? selectedDay.substring(0, 7) : selectedDay; // YYYY-MM
        SQLiteDatabase r = db.getReadableDatabase();

        TreeSet<String> days = new TreeSet<>();
        HashMap<String, HashMap<String, Integer>> matrix = new HashMap<>();

        Cursor ac = r.rawQuery(
            "SELECT day, roll, present FROM attendance WHERE class_name=? AND day LIKE ? ORDER BY day",
            new String[]{selectedClass, monthPrefix + "%"}
        );
        while (ac.moveToNext()) {
            String day = ac.getString(0);
            String roll = ac.getString(1).trim();
            int present = ac.getInt(2);
            days.add(day);
            matrix.computeIfAbsent(roll, k -> new HashMap<>()).put(day, present);
        }
        ac.close();

        if (days.isEmpty()) {
            Toast.makeText(this, "No attendance recorded for " + selectedClass + " in " + monthPrefix, Toast.LENGTH_LONG).show();
            return;
        }

        StringBuilder csv = new StringBuilder();
        csv.append("\uFEFF"); // UTF-8 BOM for Excel
        csv.append("Roll,Name");
        for (String d : days) csv.append(",").append(d);
        csv.append(",Total Present,Total Lectures,Percentage\n");

        Cursor sc = r.rawQuery(
            "SELECT roll, name FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        while (sc.moveToNext()) {
            String roll = sc.getString(0).trim();
            String name = sc.getString(1).trim().replace("\"", "\"\"");
            csv.append(roll).append(",\"").append(name).append("\"");

            HashMap<String, Integer> stuDays = matrix.getOrDefault(roll, new HashMap<>());
            int pCount = 0;
            for (String d : days) {
                Integer p = stuDays.get(d);
                if (p != null && p == 1) {
                    csv.append(",P");
                    pCount++;
                } else {
                    csv.append(",A");
                }
            }
            double pct = days.isEmpty() ? 0.0 : (pCount * 100.0 / days.size());
            csv.append(",").append(pCount).append(",").append(days.size())
               .append(",").append(String.format(Locale.US, "%.1f%%", pct)).append("\n");
        }
        sc.close();

        try {
            File outDir = new File(getCacheDir(), "exports");
            if (!outDir.exists()) outDir.mkdirs();
            String safeCls = selectedClass.replaceAll("[^a-zA-Z0-9_-]", "_");
            File outFile = new File(outDir, safeCls + "_" + monthPrefix + "_Attendance.csv");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(csv.toString().getBytes(StandardCharsets.UTF_8));
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", outFile);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/csv");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share Monthly Attendance CSV"));
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
