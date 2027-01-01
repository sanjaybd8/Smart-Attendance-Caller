package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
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
import android.widget.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.*;

public class DayWiseAttendanceActivity extends Activity {
    static final int SAVE_MONTHLY_CSV = 90;
    static final int PICK_STUDENTS_CLASS = 91;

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
    Calendar monthCal = Calendar.getInstance();

    Spinner classSpinner;
    Button addClassBtn, importStuBtn, showStuBtn;
    TextView monthTv;
    LinearLayout listContainer;
    String pendingCsv = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        buildUI();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Reload classes every time this screen opens so newly added classes appear immediately
        loadClassList();
        if (classAdapter != null) classAdapter.notifyDataSetChanged();
        refreshClassUI();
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

    String monthPrefix() {
        return new SimpleDateFormat("yyyy-MM", Locale.US).format(monthCal.getTime());
    }

    String monthLabel() {
        return new SimpleDateFormat("MMMM yyyy", Locale.US).format(monthCal.getTime());
    }

    void loadClassList() {
        classList.clear();
        String saved = prefs.getString(KEY_CLASSES, "");
        if (!saved.isEmpty()) {
            for (String s : saved.split(",")) {
                String trimmed = s.trim();
                if (!trimmed.isEmpty() && !classList.contains(trimmed)) {
                    classList.add(trimmed);
                }
            }
        }
        String last = prefs.getString(KEY_SELECTED_CLASS, "");
        if (!last.isEmpty() && classList.contains(last)) {
            selectedClass = last;
        } else if (!classList.isEmpty()) {
            selectedClass = classList.get(0);
        } else {
            selectedClass = "";
        }
    }

    void saveClassList() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < classList.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(classList.get(i));
        }
        prefs.edit()
            .putString(KEY_CLASSES, sb.toString())
            .putString(KEY_SELECTED_CLASS, selectedClass)
            .apply();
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
        sub.setText("All Custom Classes • Monthly Excel Export");
        sub.setTextColor(Color.parseColor("#CBD5E1"));
        sub.setTextSize(11);
        titleBox.addView(sub);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button exportBtn = new Button(this);
        exportBtn.setText("Export Excel");
        exportBtn.setAllCaps(false);
        exportBtn.setTextColor(Color.WHITE);
        exportBtn.setTextSize(12);
        exportBtn.setTypeface(Typeface.DEFAULT_BOLD);
        exportBtn.setBackground(roundedBg(COLOR_SUCCESS, 8, 0));
        exportBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
        exportBtn.setStateListAnimator(null);
        exportBtn.setOnClickListener(v -> {
            if (ensureClassSelected()) exportMonthlyExcel();
        });
        header.addView(exportBtn);

        root.addView(header);

        // Dynamic Class Selector Bar (Dropdown + "+ Add Class")
        LinearLayout classBar = new LinearLayout(this);
        classBar.setOrientation(LinearLayout.HORIZONTAL);
        classBar.setBackgroundColor(Color.WHITE);
        classBar.setGravity(Gravity.CENTER_VERTICAL);
        classBar.setPadding(dp(12), dp(10), dp(12), dp(6));

        classSpinner = new Spinner(this);
        classSpinner.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 8, COLOR_BORDER));
        classAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, classList);
        classSpinner.setAdapter(classAdapter);
        classSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos >= 0 && pos < classList.size()) {
                    String chosen = classList.get(pos);
                    if (!chosen.equals(selectedClass)) {
                        selectedClass = chosen;
                        prefs.edit().putString(KEY_SELECTED_CLASS, selectedClass).apply();
                        refreshClassUI();
                    }
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        spLp.setMargins(0, 0, dp(8), 0);
        classBar.addView(classSpinner, spLp);

        addClassBtn = new Button(this);
        addClassBtn.setText("+ Add Class");
        addClassBtn.setAllCaps(false);
        addClassBtn.setTextColor(Color.WHITE);
        addClassBtn.setTextSize(12);
        addClassBtn.setTypeface(Typeface.DEFAULT_BOLD);
        addClassBtn.setBackground(roundedBg(COLOR_PRIMARY, 8, 0));
        addClassBtn.setPadding(dp(12), 0, dp(12), 0);
        addClassBtn.setStateListAnimator(null);
        addClassBtn.setOnClickListener(v -> showAddClassDialog());
        classBar.addView(addClassBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));

        root.addView(classBar);

        // Student Actions Row: Import & Show Students List
        LinearLayout stuBar = new LinearLayout(this);
        stuBar.setOrientation(LinearLayout.HORIZONTAL);
        stuBar.setBackgroundColor(Color.WHITE);
        stuBar.setPadding(dp(12), dp(4), dp(12), dp(8));
        stuBar.setWeightSum(2f);

        importStuBtn = new Button(this);
        importStuBtn.setText("Import Student List");
        importStuBtn.setAllCaps(false);
        importStuBtn.setTextColor(COLOR_ACCENT);
        importStuBtn.setTextSize(12);
        importStuBtn.setTypeface(Typeface.DEFAULT_BOLD);
        importStuBtn.setBackground(roundedBg(Color.parseColor("#EBF8FF"), 8, Color.parseColor("#BEE3F8")));
        importStuBtn.setStateListAnimator(null);
        importStuBtn.setOnClickListener(v -> {
            if (ensureClassSelected()) pickStudentsCsv();
        });
        LinearLayout.LayoutParams sp1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        sp1.setMargins(0, 0, dp(6), 0);
        stuBar.addView(importStuBtn, sp1);

        showStuBtn = new Button(this);
        showStuBtn.setText("Show Student List");
        showStuBtn.setAllCaps(false);
        showStuBtn.setTextColor(COLOR_TEXT);
        showStuBtn.setTextSize(12);
        showStuBtn.setTypeface(Typeface.DEFAULT_BOLD);
        showStuBtn.setBackground(roundedBg(Color.parseColor("#EDF2F7"), 8, COLOR_BORDER));
        showStuBtn.setStateListAnimator(null);
        showStuBtn.setOnClickListener(v -> {
            if (ensureClassSelected()) showStudentsList();
        });
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        sp2.setMargins(dp(6), 0, 0, 0);
        stuBar.addView(showStuBtn, sp2);

        root.addView(stuBar);

        // Month Navigator
        LinearLayout monthBar = new LinearLayout(this);
        monthBar.setOrientation(LinearLayout.HORIZONTAL);
        monthBar.setBackgroundColor(Color.WHITE);
        monthBar.setGravity(Gravity.CENTER_VERTICAL);
        monthBar.setPadding(dp(12), dp(2), dp(12), dp(10));

        Button prevBtn = new Button(this);
        prevBtn.setText("‹ Prev");
        prevBtn.setAllCaps(false);
        prevBtn.setTextColor(COLOR_ACCENT);
        prevBtn.setBackgroundColor(Color.TRANSPARENT);
        prevBtn.setOnClickListener(v -> { monthCal.add(Calendar.MONTH, -1); loadDayWiseList(); });
        monthBar.addView(prevBtn);

        monthTv = new TextView(this);
        monthTv.setText(monthLabel());
        monthTv.setTextColor(COLOR_TEXT);
        monthTv.setTextSize(15);
        monthTv.setTypeface(Typeface.DEFAULT_BOLD);
        monthTv.setGravity(Gravity.CENTER);
        monthBar.addView(monthTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button nextBtn = new Button(this);
        nextBtn.setText("Next ›");
        nextBtn.setAllCaps(false);
        nextBtn.setTextColor(COLOR_ACCENT);
        nextBtn.setBackgroundColor(Color.TRANSPARENT);
        nextBtn.setOnClickListener(v -> { monthCal.add(Calendar.MONTH, 1); loadDayWiseList(); });
        monthBar.addView(nextBtn);

        root.addView(monthBar);

        View div = new View(this);
        div.setBackgroundColor(COLOR_BORDER);
        root.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        // Day-wise list
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(14), dp(12), dp(14), dp(24));
        scroll.addView(listContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        setContentView(root);
    }

    boolean ensureClassSelected() {
        if (selectedClass.isEmpty()) {
            Toast.makeText(this, "Tap '+ Add Class' first to create a class.", Toast.LENGTH_SHORT).show();
            showAddClassDialog();
            return false;
        }
        return true;
    }

    void showAddClassDialog() {
        EditText input = new EditText(this);
        input.setHint("e.g. SY-CSE, BTech-ECE, Division A");
        input.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        box.addView(input, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        new AlertDialog.Builder(this)
            .setTitle("Add New Class")
            .setView(box)
            .setPositiveButton("Add", (d, w) -> {
                String name = input.getText().toString().replace(",", "").trim();
                if (name.isEmpty()) {
                    Toast.makeText(this, "Please enter a valid class name.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!classList.contains(name)) {
                    classList.add(name);
                    classAdapter.notifyDataSetChanged();
                }
                selectedClass = name;
                saveClassList();
                classSpinner.setSelection(classList.indexOf(name));
                refreshClassUI();
                Toast.makeText(this, "Added class: " + name, Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void refreshClassUI() {
        if (selectedClass.isEmpty()) {
            importStuBtn.setText("Import Student List");
            showStuBtn.setText("Show Student List");
            listContainer.removeAllViews();
            TextView empty = new TextView(this);
            empty.setText("No classes added yet. Tap '+ Add Class' above to get started.");
            empty.setTextColor(COLOR_MUTED);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(48), dp(20), dp(20));
            listContainer.addView(empty);
            return;
        }

        int idx = classList.indexOf(selectedClass);
        if (idx >= 0) classSpinner.setSelection(idx);

        importStuBtn.setText("Import " + selectedClass + " List");
        showStuBtn.setText("Show " + selectedClass + " List");
        loadDayWiseList();
    }

    void pickStudentsCsv() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_STUDENTS_CLASS);
    }

    void importStudentsForClass(Uri uri) {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), "UTF-8"));
            String line;
            int n = 0;
            boolean first = true;
            SQLiteDatabase w = db.getWritableDatabase();

            while ((line = br.readLine()) != null) {
                if (first) line = line.replace("\uFEFF", "");
                if (line.trim().isEmpty()) continue;
                String[] a = line.split(",", -1);
                if (first && a[0].toLowerCase(Locale.ROOT).contains("roll")) { first = false; continue; }
                first = false;
                if (a.length < 2) continue;

                String roll = a[0].trim();
                String name = a[1].trim();
                String sp = a.length >= 3 ? a[2].trim() : "";
                String pp = a.length >= 4 ? a[3].trim() : "";
                if (roll.isEmpty() || name.isEmpty()) continue;

                ContentValues v = new ContentValues();
                v.put("roll", roll);
                v.put("name", name);
                v.put("student", sp);
                v.put("parent", pp);
                v.put("class_name", selectedClass);
                w.insertWithOnConflict("students", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                n++;
            }
            br.close();
            Toast.makeText(this, n + " students imported into " + selectedClass, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    void showStudentsList() {
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT roll, name, student, parent FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        StringBuilder sb = new StringBuilder();
        int count = 0;
        while (c.moveToNext()) {
            count++;
            String roll = c.getString(0);
            String name = c.getString(1);
            String sp = c.getString(2) != null ? c.getString(2) : "";
            String pp = c.getString(3) != null ? c.getString(3) : "";
            sb.append(roll).append("  —  ").append(name);
            if (!sp.isEmpty() || !pp.isEmpty()) {
                sb.append("\nS: ").append(sp).append("  |  P: ").append(pp);
            }
            sb.append("\n\n");
        }
        c.close();

        new AlertDialog.Builder(this)
            .setTitle(selectedClass + " Students (" + count + ")")
            .setMessage(count == 0
                ? "No students found in " + selectedClass + ". Tap 'Import " + selectedClass + " List' first."
                : sb.toString())
            .setPositiveButton("OK", null)
            .show();
    }

    void loadDayWiseList() {
        monthTv.setText(monthLabel());
        listContainer.removeAllViews();

        if (selectedClass.isEmpty()) return;

        String prefix = monthPrefix() + "%";
        SQLiteDatabase r = db.getReadableDatabase();
        Cursor c = r.rawQuery(
            "SELECT day, SUM(CASE WHEN present=1 THEN 1 ELSE 0 END), SUM(CASE WHEN present=0 THEN 1 ELSE 0 END) " +
            "FROM attendance WHERE class_name=? AND day LIKE ? GROUP BY day ORDER BY day DESC",
            new String[]{selectedClass, prefix}
        );

        int count = 0;
        while (c.moveToNext()) {
            count++;
            String day = c.getString(0);
            int p = c.getInt(1);
            int a = c.getInt(2);
            listContainer.addView(buildDayCard(day, p, a));
        }
        c.close();

        if (count == 0) {
            TextView empty = new TextView(this);
            empty.setText("No attendance recorded for " + selectedClass + " in " + monthLabel() + ".");
            empty.setTextColor(COLOR_MUTED);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(48), dp(20), dp(20));
            listContainer.addView(empty);
        }
    }

    View buildDayCard(String day, int present, int absent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(roundedBg(COLOR_CARD, 12, COLOR_BORDER));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(lp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);

        TextView dateTv = new TextView(this);
        dateTv.setText(day + "  •  " + selectedClass);
        dateTv.setTextColor(COLOR_PRIMARY);
        dateTv.setTextSize(15);
        dateTv.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(dateTv);

        TextView subTv = new TextView(this);
        subTv.setText("Tap to view absent roll numbers");
        subTv.setTextColor(COLOR_MUTED);
        subTv.setTextSize(11);
        left.addView(subTv);
        card.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pBadge = new TextView(this);
        pBadge.setText("P: " + present);
        pBadge.setTextColor(COLOR_SUCCESS);
        pBadge.setTextSize(12);
        pBadge.setTypeface(Typeface.DEFAULT_BOLD);
        pBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
        pBadge.setBackground(roundedBg(Color.parseColor("#E6FFFA"), 8, 0));
        card.addView(pBadge);

        TextView aBadge = new TextView(this);
        aBadge.setText("A: " + absent);
        aBadge.setTextColor(COLOR_DANGER);
        aBadge.setTextSize(12);
        aBadge.setTypeface(Typeface.DEFAULT_BOLD);
        aBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
        aBadge.setBackground(roundedBg(Color.parseColor("#FFF5F5"), 8, 0));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ap.setMargins(dp(6), 0, 0, 0);
        card.addView(aBadge, ap);

        card.setOnClickListener(v -> showDayAbsentees(day));
        return card;
    }

    void showDayAbsentees(String day) {
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT s.roll, s.name FROM attendance a JOIN students s ON a.roll=s.roll AND a.class_name=s.class_name " +
            "WHERE a.class_name=? AND a.day=? AND a.present=0 ORDER BY CAST(s.roll AS INTEGER), s.roll",
            new String[]{selectedClass, day}
        );
        StringBuilder sb = new StringBuilder();
        int count = 0;
        while (c.moveToNext()) {
            count++;
            sb.append(c.getString(0)).append("  —  ").append(c.getString(1)).append("\n");
        }
        c.close();

        new AlertDialog.Builder(this)
            .setTitle(selectedClass + " Absentees (" + day + ")")
            .setMessage(count == 0 ? "All students were Present!" : count + " Absent:\n\n" + sb)
            .setPositiveButton("OK", null)
            .show();
    }

    void exportMonthlyExcel() {
        SQLiteDatabase r = db.getReadableDatabase();
        String prefix = monthPrefix() + "%";

        ArrayList<String> days = new ArrayList<>();
        Cursor dc = r.rawQuery(
            "SELECT DISTINCT day FROM attendance WHERE class_name=? AND day LIKE ? ORDER BY day",
            new String[]{selectedClass, prefix}
        );
        while (dc.moveToNext()) days.add(dc.getString(0));
        dc.close();

        if (days.isEmpty()) {
            Toast.makeText(this, "No attendance data in " + monthLabel() + " for " + selectedClass, Toast.LENGTH_LONG).show();
            return;
        }

        HashMap<String, HashMap<String, Integer>> map = new HashMap<>();
        Cursor ac = r.rawQuery(
            "SELECT roll, day, present FROM attendance WHERE class_name=? AND day LIKE ?",
            new String[]{selectedClass, prefix}
        );
        while (ac.moveToNext()) {
            String roll = ac.getString(0);
            String d = ac.getString(1);
            int pres = ac.getInt(2);
            map.computeIfAbsent(roll, k -> new HashMap<>()).put(d, pres);
        }
        ac.close();

        StringBuilder csv = new StringBuilder("Roll No.,Student Name");
        for (String d : days) csv.append(",").append(d.substring(8));
        csv.append(",Total Present,Total Lectures,Attendance %\n");

        Cursor sc = r.rawQuery(
            "SELECT roll, name FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        while (sc.moveToNext()) {
            String roll = sc.getString(0);
            String name = sc.getString(1);
            HashMap<String, Integer> stuDays = map.getOrDefault(roll, new HashMap<>());

            int pCount = 0;
            int total = 0;
            csv.append(q(roll)).append(",").append(q(name));
            for (String d : days) {
                if (stuDays.containsKey(d)) {
                    total++;
                    int val = stuDays.get(d);
                    if (val == 1) { pCount++; csv.append(",P"); }
                    else csv.append(",A");
                } else {
                    csv.append(",-");
                }
            }
            double pct = total > 0 ? (pCount * 100.0 / total) : 0.0;
            csv.append(",").append(pCount)
               .append(",").append(total)
               .append(",").append(String.format(Locale.US, "%.1f%%", pct))
               .append("\n");
        }
        sc.close();

        pendingCsv = csv.toString();
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, selectedClass + "_Attendance_" + monthPrefix() + ".csv");
        startActivityForResult(i, SAVE_MONTHLY_CSV);
    }

    String q(String s) {
        return "\"" + (s == null ? "" : s.replace("\"", "\"\"")) + "\"";
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;

        if (req == PICK_STUDENTS_CLASS) {
            importStudentsForClass(data.getData());
        } else if (req == SAVE_MONTHLY_CSV) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(pendingCsv.getBytes("UTF-8"));
                Toast.makeText(this, "Monthly Excel sheet saved!", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }
}
