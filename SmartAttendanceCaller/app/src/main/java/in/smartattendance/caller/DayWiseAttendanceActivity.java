package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.*;

public class DayWiseAttendanceActivity extends Activity {
    static final int SAVE_MONTHLY_CSV = 90;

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
    String selectedClass = "TYA";
    Calendar monthCal = Calendar.getInstance();

    Button tyaBtn, tybBtn;
    TextView monthTv;
    LinearLayout listContainer;
    String pendingCsv = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        buildUI();
        loadDayWiseList();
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
        sub.setText("TYA & TYB • Monthly Excel Export");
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
        exportBtn.setOnClickListener(v -> exportMonthlyExcel());
        header.addView(exportBtn);

        root.addView(header);

        // Class Toggle Bar (TYA / TYB)
        LinearLayout classBar = new LinearLayout(this);
        classBar.setOrientation(LinearLayout.HORIZONTAL);
        classBar.setBackgroundColor(Color.WHITE);
        classBar.setPadding(dp(12), dp(10), dp(12), dp(6));
        classBar.setWeightSum(2f);

        tyaBtn = new Button(this);
        tyaBtn.setText("TYA");
        tyaBtn.setAllCaps(false);
        tyaBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tyaBtn.setStateListAnimator(null);
        tyaBtn.setOnClickListener(v -> { selectedClass = "TYA"; updateTabs(); loadDayWiseList(); });
        LinearLayout.LayoutParams tp1 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        tp1.setMargins(0, 0, dp(6), 0);
        classBar.addView(tyaBtn, tp1);

        tybBtn = new Button(this);
        tybBtn.setText("TYB");
        tybBtn.setAllCaps(false);
        tybBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tybBtn.setStateListAnimator(null);
        tybBtn.setOnClickListener(v -> { selectedClass = "TYB"; updateTabs(); loadDayWiseList(); });
        LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        tp2.setMargins(dp(6), 0, 0, 0);
        classBar.addView(tybBtn, tp2);

        root.addView(classBar);

        // Month Navigator
        LinearLayout monthBar = new LinearLayout(this);
        monthBar.setOrientation(LinearLayout.HORIZONTAL);
        monthBar.setBackgroundColor(Color.WHITE);
        monthBar.setGravity(Gravity.CENTER_VERTICAL);
        monthBar.setPadding(dp(12), dp(4), dp(12), dp(10));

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
        updateTabs();
    }

    void updateTabs() {
        boolean isA = "TYA".equals(selectedClass);
        tyaBtn.setTextColor(isA ? Color.WHITE : COLOR_MUTED);
        tyaBtn.setBackground(roundedBg(isA ? COLOR_PRIMARY : Color.parseColor("#EDF2F7"), 10, 0));
        tybBtn.setTextColor(!isA ? Color.WHITE : COLOR_MUTED);
        tybBtn.setBackground(roundedBg(!isA ? COLOR_PRIMARY : Color.parseColor("#EDF2F7"), 10, 0));
    }

    void loadDayWiseList() {
        monthTv.setText(monthLabel());
        listContainer.removeAllViews();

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

        // 1. Get sorted unique dates recorded this month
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

        // 2. Load attendance lookup map: roll -> (day -> present)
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

        // 3. Build Excel-compatible CSV header
        StringBuilder csv = new StringBuilder("Roll No.,Student Name");
        for (String d : days) csv.append(",").append(d.substring(8));
        csv.append(",Total Present,Total Lectures,Attendance %\n");

        // 4. Fill each student row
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
        if (req == SAVE_MONTHLY_CSV && res == RESULT_OK && data != null && data.getData() != null) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(pendingCsv.getBytes("UTF-8"));
                Toast.makeText(this, "Monthly Excel sheet saved!", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }
}
