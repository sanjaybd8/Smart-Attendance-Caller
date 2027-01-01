package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.*;

public class QrAttendanceActivity extends Activity {
    static final int REQ_PICK_FORM_CSV = 80;
    static final int REQ_PICK_STUDENTS_CSV = 81;
    static final String PREFS_NAME = "qr_attendance_prefs";
    static final String KEY_FORM_URL_PREFIX = "google_form_url_";

    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");
    static final int COLOR_BG = Color.parseColor("#F4F6F9");
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");

    MainActivity.DB db;
    SharedPreferences prefs;
    String selectedClass = "TYA";

    Button tyaBtn, tybBtn, importStuBtn, showStuBtn;
    EditText urlInput;
    ImageView qrImage;
    TextView statusTv;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        buildUI();
        loadClassFormUrl();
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
        title.setText("QR Attendance");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("TYA & TYB • Google Form QR • Auto Present / Absent");
        sub.setTextColor(Color.parseColor("#CBD5E1"));
        sub.setTextSize(11);
        titleBox.addView(sub);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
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
        tyaBtn.setOnClickListener(v -> {
            selectedClass = "TYA";
            updateClassTabs();
            loadClassFormUrl();
        });
        LinearLayout.LayoutParams tp1 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        tp1.setMargins(0, 0, dp(6), 0);
        classBar.addView(tyaBtn, tp1);

        tybBtn = new Button(this);
        tybBtn.setText("TYB");
        tybBtn.setAllCaps(false);
        tybBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tybBtn.setStateListAnimator(null);
        tybBtn.setOnClickListener(v -> {
            selectedClass = "TYB";
            updateClassTabs();
            loadClassFormUrl();
        });
        LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        tp2.setMargins(dp(6), 0, 0, 0);
        classBar.addView(tybBtn, tp2);

        root.addView(classBar);

        // Student Actions Row: Import & Show Students List
        LinearLayout stuBar = new LinearLayout(this);
        stuBar.setOrientation(LinearLayout.HORIZONTAL);
        stuBar.setBackgroundColor(Color.WHITE);
        stuBar.setPadding(dp(12), dp(4), dp(12), dp(10));
        stuBar.setWeightSum(2f);

        importStuBtn = new Button(this);
        importStuBtn.setText("Import TYA List");
        importStuBtn.setAllCaps(false);
        importStuBtn.setTextColor(COLOR_ACCENT);
        importStuBtn.setTextSize(12);
        importStuBtn.setTypeface(Typeface.DEFAULT_BOLD);
        importStuBtn.setBackground(roundedBg(Color.parseColor("#EBF8FF"), 8, Color.parseColor("#BEE3F8")));
        importStuBtn.setStateListAnimator(null);
        importStuBtn.setOnClickListener(v -> pickStudentsCsv());
        LinearLayout.LayoutParams sp1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        sp1.setMargins(0, 0, dp(6), 0);
        stuBar.addView(importStuBtn, sp1);

        showStuBtn = new Button(this);
        showStuBtn.setText("Show TYA List");
        showStuBtn.setAllCaps(false);
        showStuBtn.setTextColor(COLOR_TEXT);
        showStuBtn.setTextSize(12);
        showStuBtn.setTypeface(Typeface.DEFAULT_BOLD);
        showStuBtn.setBackground(roundedBg(Color.parseColor("#EDF2F7"), 8, COLOR_BORDER));
        showStuBtn.setStateListAnimator(null);
        showStuBtn.setOnClickListener(v -> showStudentsList());
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        sp2.setMargins(dp(6), 0, 0, 0);
        stuBar.addView(showStuBtn, sp2);

        root.addView(stuBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(14), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        // Card 1: Form Link & QR Generator
        LinearLayout qrCard = new LinearLayout(this);
        qrCard.setOrientation(LinearLayout.VERTICAL);
        qrCard.setGravity(Gravity.CENTER_HORIZONTAL);
        qrCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        qrCard.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView label = new TextView(this);
        label.setText("GOOGLE FORM LINK");
        label.setTextColor(COLOR_MUTED);
        label.setTextSize(11);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        qrCard.addView(label, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        urlInput = new EditText(this);
        urlInput.setHint("Paste Google Form link here...");
        urlInput.setTextSize(13);
        urlInput.setSingleLine(true);
        urlInput.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 8, COLOR_BORDER));
        urlInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ip.setMargins(0, dp(6), 0, dp(10));
        qrCard.addView(urlInput, ip);

        Button genBtn = new Button(this);
        genBtn.setText("Save Link & Generate QR");
        genBtn.setAllCaps(false);
        genBtn.setTextColor(Color.WHITE);
        genBtn.setTextSize(13);
        genBtn.setTypeface(Typeface.DEFAULT_BOLD);
        genBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        genBtn.setStateListAnimator(null);
        genBtn.setOnClickListener(v -> {
            String url = urlInput.getText().toString().trim();
            if (url.isEmpty()) {
                Toast.makeText(this, "Please paste the Google Form URL for " + selectedClass, Toast.LENGTH_SHORT).show();
                return;
            }
            prefs.edit().putString(KEY_FORM_URL_PREFIX + selectedClass, url).apply();
            generateQr(url);
        });
        qrCard.addView(genBtn, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        // QR Code Display
        qrImage = new ImageView(this);
        qrImage.setBackground(roundedBg(Color.WHITE, 10, COLOR_BORDER));
        qrImage.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams qrp = new LinearLayout.LayoutParams(dp(240), dp(240));
        qrp.setMargins(0, dp(16), 0, dp(8));
        qrCard.addView(qrImage, qrp);

        statusTv = new TextView(this);
        statusTv.setTextColor(COLOR_MUTED);
        statusTv.setTextSize(12);
        statusTv.setGravity(Gravity.CENTER);
        qrCard.addView(statusTv);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.setMargins(0, 0, 0, dp(14));
        body.addView(qrCard, cardLp);

        // Card 2: Auto-Mark Present & Absent from Google Form CSV
        LinearLayout markCard = new LinearLayout(this);
        markCard.setOrientation(LinearLayout.VERTICAL);
        markCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        markCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView mTitle = new TextView(this);
        mTitle.setText("AUTO MARK PRESENT / ABSENT");
        mTitle.setTextColor(COLOR_MUTED);
        mTitle.setTextSize(11);
        mTitle.setTypeface(Typeface.DEFAULT_BOLD);
        markCard.addView(mTitle);

        TextView mDesc = new TextView(this);
        mDesc.setText("Download the Google Form responses Sheet as CSV and import it here. Anyone in your selected class list who submitted is marked PRESENT; everyone else is marked ABSENT.");
        mDesc.setTextColor(COLOR_TEXT);
        mDesc.setTextSize(12);
        mDesc.setPadding(0, dp(6), 0, dp(10));
        markCard.addView(mDesc);

        Button importBtn = new Button(this);
        importBtn.setText("Import Google Form CSV");
        importBtn.setAllCaps(false);
        importBtn.setTextColor(Color.WHITE);
        importBtn.setTextSize(13);
        importBtn.setTypeface(Typeface.DEFAULT_BOLD);
        importBtn.setBackground(roundedBg(COLOR_SUCCESS, 10, 0));
        importBtn.setStateListAnimator(null);
        importBtn.setOnClickListener(v -> pickFormCsv());
        markCard.addView(importBtn, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        body.addView(markCard);
        setContentView(root);
        updateClassTabs();
    }

    void updateClassTabs() {
        boolean isA = "TYA".equals(selectedClass);
        tyaBtn.setTextColor(isA ? Color.WHITE : COLOR_MUTED);
        tyaBtn.setBackground(roundedBg(isA ? COLOR_PRIMARY : Color.parseColor("#EDF2F7"), 10, 0));
        tybBtn.setTextColor(!isA ? Color.WHITE : COLOR_MUTED);
        tybBtn.setBackground(roundedBg(!isA ? COLOR_PRIMARY : Color.parseColor("#EDF2F7"), 10, 0));

        if (importStuBtn != null) importStuBtn.setText("Import " + selectedClass + " List");
        if (showStuBtn != null) showStuBtn.setText("Show " + selectedClass + " List");
    }

    void pickStudentsCsv() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PICK_STUDENTS_CSV);
    }

    void importStudentsForClass(Uri uri) {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), "UTF-8"));
            String line;
            int n = 0;
            boolean first = true;
            SQLiteDatabase w = db.getWritableDatabase();

            while ((line = br.readLine()) != null) {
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

    void loadClassFormUrl() {
        String savedUrl = prefs.getString(KEY_FORM_URL_PREFIX + selectedClass, "");
        urlInput.setText(savedUrl);
        if (!savedUrl.isEmpty()) {
            generateQr(savedUrl);
        } else {
            qrImage.setImageDrawable(null);
            statusTv.setText("Paste the Google Form link for " + selectedClass + " above to generate its QR code.");
        }
    }

    void generateQr(String url) {
        try {
            int size = 600;
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(url, BarcodeFormat.QR_CODE, size, size);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
            for (int x = 0; x < size; x++) {
                for (int y = 0; y < size; y++) {
                    bmp.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
            qrImage.setImageBitmap(bmp);
            statusTv.setText("Show this QR to " + selectedClass + " students (" + today() + ")");
        } catch (Exception e) {
            statusTv.setText("QR error: " + e.getMessage());
        }
    }

    void pickFormCsv() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PICK_FORM_CSV);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;

        if (req == REQ_PICK_STUDENTS_CSV) {
            importStudentsForClass(data.getData());
        } else if (req == REQ_PICK_FORM_CSV) {
            processGoogleFormCsv(data.getData());
        }
    }

    void processGoogleFormCsv(Uri uri) {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), "UTF-8"));
            String line;
            boolean header = true;
            HashSet<String> presentRolls = new HashSet<>();

            // Google Form CSV default format: Timestamp, Roll Number, Student Name
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                String[] cols = line.split(",", -1);
                if (header) { header = false; continue; }
                if (cols.length < 2) continue;
                String rawRoll = cols[1].replace("\"", "").trim();
                if (!rawRoll.isEmpty()) {
                    presentRolls.add(normalizeRoll(rawRoll));
                }
            }
            br.close();

            SQLiteDatabase w = db.getWritableDatabase();
            Cursor c = w.rawQuery("SELECT roll FROM students WHERE class_name=?", new String[]{selectedClass});
            int total = 0, presentCount = 0, absentCount = 0;
            String day = today();

            while (c.moveToNext()) {
                total++;
                String roll = c.getString(0);
                boolean isPresent = presentRolls.contains(normalizeRoll(roll));
                ContentValues cv = new ContentValues();
                cv.put("roll", roll);
                cv.put("class_name", selectedClass);
                cv.put("day", day);
                cv.put("present", isPresent ? 1 : 0);
                w.insertWithOnConflict("attendance", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                if (isPresent) presentCount++; else absentCount++;
            }
            c.close();

            new AlertDialog.Builder(this)
                .setTitle(selectedClass + " Attendance Updated")
                .setMessage(
                    "Date: " + day +
                    "\nTotal students: " + total +
                    "\nPresent (submitted Form): " + presentCount +
                    "\nAbsent (auto-marked): " + absentCount +
                    "\n\nOpen Day-Wise Attendance to review or export the monthly sheet."
                )
                .setPositiveButton("OK", null)
                .show();
        } catch (Exception e) {
            Toast.makeText(this, "CSV error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    String normalizeRoll(String r) {
        String digits = r.replaceAll("[^0-9]", "");
        if (!digits.isEmpty()) return String.valueOf(Integer.parseInt(digits));
        return r.trim().toLowerCase(Locale.ROOT);
    }
}
