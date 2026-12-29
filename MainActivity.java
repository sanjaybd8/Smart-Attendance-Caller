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
import android.net.Uri;
import android.os.Bundle;
import android.telephony.PhoneNumberUtils;
import android.text.InputType;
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

    DB db; LinearLayout page; TextView status; ArrayList<Student> queue = new ArrayList<>();
    int index = 0; Student current; boolean parentStage = false;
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
        build();
    }

    String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    void build() {
        ScrollView sc = new ScrollView(this);
        page = new LinearLayout(this);
        page.setPadding(22, 22, 22, 22);
        page.setOrientation(LinearLayout.VERTICAL);
        sc.addView(page);
        setContentView(sc);

        TextView title = new TextView(this);
        title.setText("Smart Attendance Caller");
        title.setTextSize(25);
        title.setPadding(0, 0, 0, 14);
        page.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Offline attendance • Student-first calling • Parent follow-up • Reason tracking");
        page.addView(sub);

        addButton("Import student list (CSV)", v -> pick(PICK_STUDENTS));
        addButton("Import today's attendance (CSV)", v -> pick(PICK_ATTENDANCE));
        addButton("View students", v -> showStudents());
        addButton("Show today's absentees", v -> showAbsentees());
        addButton("Start calling absentees", v -> startQueue());
        addButton("Export today's report (CSV)", v -> exportReport());

        status = new TextView(this);
        status.setText("\nCSV formats:\nStudents: roll,name,student_phone,parent_phone\nAttendance: roll,status (P/A or Present/Absent)\n\nCalls are placed using your SIM. After each answered call, select the absentee reason and add optional remarks. Android may require you to grant phone permission.");
        status.setTextSize(14);
        status.setPadding(0, 20, 0, 10);
        page.addView(status);
    }

    void addButton(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        page.addView(b);
        b.setOnClickListener(l);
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
                    msg("Report exported.");
                }
            }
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
            ? "SELECT s.id,s.roll,s.name,s.student,s.parent FROM students s JOIN attendance a ON s.roll=a.roll WHERE a.day=? AND a.present=0 ORDER BY s.roll"
            : "SELECT id,roll,name,student,parent FROM students ORDER BY roll";
        Cursor c = absent ? r.rawQuery(sql, new String[]{today()}) : r.rawQuery(sql, null);
        while (c.moveToNext()) out.add(new Student(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)));
        c.close();
        return out;
    }

    void showStudents() {
        ArrayList<Student> a = getStudents(false);
        StringBuilder s = new StringBuilder();
        for (Student x : a) s.append(x.roll).append("  ").append(x.name).append("\n").append(x.student).append(" / Parent: ").append(x.parent).append("\n\n");
        msg(a.size() + " students\n\n" + s);
    }

    void showAbsentees() {
        ArrayList<Student> a = getStudents(true);
        StringBuilder s = new StringBuilder();
        for (Student x : a) s.append(x.roll).append("  ").append(x.name).append("\n");
        msg(a.size() + " absentees today\n\n" + s);
    }

    void startQueue() {
        queue = getStudents(true);
        index = 0;
        parentStage = false;
        if (queue.isEmpty()) { msg("No absentees found. Import attendance first."); return; }
        nextStudent();
    }

    void nextStudent() {
        if (index >= queue.size()) { msg("Calling list completed."); return; }
        current = queue.get(index);
        parentStage = false;
        showCallCard();
    }

    void showCallCard() {
        new AlertDialog.Builder(this)
            .setTitle((index + 1) + " of " + queue.size() + ": " + current.name + " (" + current.roll + ")")
            .setMessage("Student: " + current.student + "\nParent: " + current.parent + "\n\nCall the student first. If unanswered, choose Parent call. After speaking, record the outcome and reason.")
            .setPositiveButton("Call student", (x, w) -> placeCall(current.student))
            .setNeutralButton("Call parent", (x, w) -> { parentStage = true; placeCall(current.parent); })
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
                .setTitle("Call outcome")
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
        layout.setPadding(48, 24, 48, 12);

        TextView label = new TextView(this);
        label.setText("Select reason for absence:");
        layout.addView(label);

        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ABSENTEE_REASONS);
        spinner.setAdapter(adapter);
        layout.addView(spinner);

        EditText otherInput = new EditText(this);
        otherInput.setHint("Enter reason manually");
        otherInput.setVisibility(View.GONE);
        layout.addView(otherInput);

        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                otherInput.setVisibility("Other (enter manually)".equals(ABSENTEE_REASONS[pos]) ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        TextView remarksLabel = new TextView(this);
        remarksLabel.setText("Remarks (optional):");
        remarksLabel.setPadding(0, 20, 0, 0);
        layout.addView(remarksLabel);

        EditText remarksInput = new EditText(this);
        remarksInput.setHint("Additional details (optional)");
        remarksInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        layout.addView(remarksInput);

        new AlertDialog.Builder(this)
            .setTitle(callResult + " - " + current.name)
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
            .setNegativeButton("Skip reason", (d, w) -> {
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
        DB(Activity a) { super(a, "attendance.db", null, 2); }

        public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE students(id INTEGER PRIMARY KEY,roll TEXT UNIQUE,name TEXT,student TEXT,parent TEXT)");
            d.execSQL("CREATE TABLE attendance(id INTEGER PRIMARY KEY,roll TEXT,day TEXT,present INTEGER,UNIQUE(roll,day))");
            d.execSQL("CREATE TABLE call_log(id INTEGER PRIMARY KEY,roll TEXT,day TEXT,result TEXT,reason TEXT,remarks TEXT)");
        }

        public void onUpgrade(SQLiteDatabase d, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                d.execSQL("ALTER TABLE call_log ADD COLUMN reason TEXT DEFAULT 'Not obtained'");
                d.execSQL("ALTER TABLE call_log ADD COLUMN remarks TEXT DEFAULT ''");
            }
        }
    }
}
