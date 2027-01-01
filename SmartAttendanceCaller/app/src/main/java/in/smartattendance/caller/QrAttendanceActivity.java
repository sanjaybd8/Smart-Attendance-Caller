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
import android.os.CountDownTimer;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;

public class QrAttendanceActivity extends Activity {
    static final int REQ_PICK_FORM_CSV = 80;
    static final int REQ_PICK_STUDENTS_CSV = 81;
    static final int REQ_SAVE_CSV = 82;
    static final int REQ_SAVE_FORM_RESPONSES_CSV = 83;
    static final long SESSION_DURATION_MS = 2 * 60 * 1000L; // 2 minutes

    static final String PREFS_NAME = "qr_attendance_prefs";
    static final String KEY_FORM_URL_PREFIX = "google_form_url_";
    static final String KEY_ENTRY_ID_PREFIX = "entry_id_";
    static final String KEY_SCRIPT_URL_PREFIX = "script_url_";
    static final String KEY_SESSION_CODE_PREFIX = "session_code_";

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
    String selectedClass = "TYA";
    String activeSessionCode = "";
    String pendingExportCsv = "";
    CountDownTimer sessionTimer;

    Button tyaBtn, tybBtn, importStuBtn, showStuBtn, startBtn, stopBtn;
    EditText urlInput, entryIdInput, scriptUrlInput;
    ImageView qrImage;
    TextView codeTv, timerTv, statusTv;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        buildUI();
        loadClassSettings();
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
        sub.setText("Rotating Code • 2-Min Timer • CSV Import/Export");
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
        tyaBtn.setOnClickListener(v -> switchClass("TYA"));
        LinearLayout.LayoutParams tp1 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        tp1.setMargins(0, 0, dp(6), 0);
        classBar.addView(tyaBtn, tp1);

        tybBtn = new Button(this);
        tybBtn.setText("TYB");
        tybBtn.setAllCaps(false);
        tybBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tybBtn.setStateListAnimator(null);
        tybBtn.setOnClickListener(v -> switchClass("TYB"));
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

        // Card 1: Form & Automation Config
        LinearLayout cfgCard = new LinearLayout(this);
        cfgCard.setOrientation(LinearLayout.VERTICAL);
        cfgCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        cfgCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        cfgCard.addView(makeLabel("GOOGLE FORM URL"));
        urlInput = makeInput("https://docs.google.com/forms/d/e/.../viewform");
        cfgCard.addView(urlInput, makeInputLp());

        cfgCard.addView(makeLabel("SESSION CODE FIELD ID (OPTIONAL, e.g. entry.123456)"));
        entryIdInput = makeInput("entry.123456789");
        cfgCard.addView(entryIdInput, makeInputLp());

        cfgCard.addView(makeLabel("APPS SCRIPT WEB APP URL (OPTIONAL, AUTO OPEN/CLOSE/CSV)"));
        scriptUrlInput = makeInput("https://script.google.com/macros/s/.../exec");
        cfgCard.addView(scriptUrlInput, makeInputLp());

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setWeightSum(2f);

        startBtn = new Button(this);
        startBtn.setText("Start 2-Min QR");
        startBtn.setAllCaps(false);
        startBtn.setTextColor(Color.WHITE);
        startBtn.setTextSize(13);
        startBtn.setTypeface(Typeface.DEFAULT_BOLD);
        startBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        startBtn.setStateListAnimator(null);
        startBtn.setOnClickListener(v -> startAttendanceSession());
        LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp1.setMargins(0, 0, dp(6), 0);
        btnRow.addView(startBtn, bp1);

        stopBtn = new Button(this);
        stopBtn.setText("Close Session");
        stopBtn.setAllCaps(false);
        stopBtn.setTextColor(Color.WHITE);
        stopBtn.setTextSize(13);
        stopBtn.setTypeface(Typeface.DEFAULT_BOLD);
        stopBtn.setBackground(roundedBg(COLOR_DANGER, 10, 0));
        stopBtn.setStateListAnimator(null);
        stopBtn.setOnClickListener(v -> stopAttendanceSession(true));
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp2.setMargins(dp(6), 0, 0, 0);
        btnRow.addView(stopBtn, bp2);

        cfgCard.addView(btnRow);
        LinearLayout.LayoutParams cardLp1 = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp1.setMargins(0, 0, 0, dp(12));
        body.addView(cfgCard, cardLp1);

        // Card 2: Live QR Code + Rotating Code + Timer
        LinearLayout qrCard = new LinearLayout(this);
        qrCard.setOrientation(LinearLayout.VERTICAL);
        qrCard.setGravity(Gravity.CENTER_HORIZONTAL);
        qrCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        qrCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        codeTv = new TextView(this);
        codeTv.setText("Session Code: ----");
        codeTv.setTextColor(COLOR_PRIMARY);
        codeTv.setTextSize(18);
        codeTv.setTypeface(Typeface.DEFAULT_BOLD);
        qrCard.addView(codeTv);

        timerTv = new TextView(this);
        timerTv.setText("Ready (2:00 window)");
        timerTv.setTextColor(COLOR_SUCCESS);
        timerTv.setTextSize(14);
        timerTv.setTypeface(Typeface.DEFAULT_BOLD);
        timerTv.setPadding(0, dp(4), 0, dp(10));
        qrCard.addView(timerTv);

        qrImage = new ImageView(this);
        qrImage.setBackground(roundedBg(Color.WHITE, 10, COLOR_BORDER));
        qrImage.setPadding(dp(8), dp(8), dp(8), dp(8));
        qrCard.addView(qrImage, new LinearLayout.LayoutParams(dp(230), dp(230)));

        statusTv = new TextView(this);
        statusTv.setText("Tap 'Start 2-Min QR' to generate a fresh code & QR.");
        statusTv.setTextColor(COLOR_MUTED);
        statusTv.setTextSize(12);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, dp(8), 0, 0);
        qrCard.addView(statusTv);

        LinearLayout.LayoutParams cardLp2 = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp2.setMargins(0, 0, 0, dp(12));
        body.addView(qrCard, cardLp2);

        // Card 3: CSV Import, Verification & Downloads
        LinearLayout markCard = new LinearLayout(this);
        markCard.setOrientation(LinearLayout.VERTICAL);
        markCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        markCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        markCard.addView(makeLabel("VERIFY, IMPORT & DOWNLOAD CSV"));

        TextView mDesc = new TextView(this);
        mDesc.setText("Import the Google Form CSV (handles quoted fields & duplicate emails/rolls automatically). Rows with a wrong Session Code are rejected.");
        mDesc.setTextColor(COLOR_TEXT);
        mDesc.setTextSize(12);
        mDesc.setPadding(0, dp(6), 0, dp(10));
        markCard.addView(mDesc);

        Button importBtn = new Button(this);
        importBtn.setText("Import & Verify Google Form CSV");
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

        Button downloadBtn = new Button(this);
        downloadBtn.setText("Download Today's Attendance CSV");
        downloadBtn.setAllCaps(false);
        downloadBtn.setTextColor(COLOR_PRIMARY);
        downloadBtn.setTextSize(13);
        downloadBtn.setTypeface(Typeface.DEFAULT_BOLD);
        downloadBtn.setBackground(roundedBg(Color.parseColor("#EBF8FF"), 10, Color.parseColor("#BEE3F8")));
        downloadBtn.setStateListAnimator(null);
        downloadBtn.setOnClickListener(v -> downloadTodayCsv());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dlp.setMargins(0, dp(10), 0, 0);
        markCard.addView(downloadBtn, dlp);

        Button downloadFormBtn = new Button(this);
        downloadFormBtn.setText("Download Google Form Responses CSV");
        downloadFormBtn.setAllCaps(false);
        downloadFormBtn.setTextColor(Color.WHITE);
        downloadFormBtn.setTextSize(13);
        downloadFormBtn.setTypeface(Typeface.DEFAULT_BOLD);
        downloadFormBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        downloadFormBtn.setStateListAnimator(null);
        downloadFormBtn.setOnClickListener(v -> downloadGoogleFormResponsesCsv());
        LinearLayout.LayoutParams dfrp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dfrp.setMargins(0, dp(10), 0, 0);
        markCard.addView(downloadFormBtn, dfrp);

        body.addView(markCard);
        setContentView(root);
        updateClassTabs();
    }

    TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_MUTED);
        tv.setTextSize(10);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    EditText makeInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setTextSize(12);
        et.setSingleLine(true);
        et.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 8, COLOR_BORDER));
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        return et;
    }

    LinearLayout.LayoutParams makeInputLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, dp(4), 0, dp(10));
        return lp;
    }

    void switchClass(String cls) {
        stopAttendanceSession(false);
        selectedClass = cls;
        updateClassTabs();
        loadClassSettings();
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

    void loadClassSettings() {
        urlInput.setText(prefs.getString(KEY_FORM_URL_PREFIX + selectedClass, ""));
        entryIdInput.setText(prefs.getString(KEY_ENTRY_ID_PREFIX + selectedClass, ""));
        scriptUrlInput.setText(prefs.getString(KEY_SCRIPT_URL_PREFIX + selectedClass, ""));
        activeSessionCode = prefs.getString(KEY_SESSION_CODE_PREFIX + selectedClass, "");

        codeTv.setText(activeSessionCode.isEmpty() ? "Session Code: ----" : "Last Code: " + activeSessionCode);
        timerTv.setText("Ready (2:00 window)");
        timerTv.setTextColor(COLOR_MUTED);
        qrImage.setImageDrawable(null);
        statusTv.setText("Tap 'Start 2-Min QR' to start a new " + selectedClass + " session.");
    }

    void startAttendanceSession() {
        String formUrl = urlInput.getText().toString().trim();
        String entryId = entryIdInput.getText().toString().trim();
        String scriptUrl = scriptUrlInput.getText().toString().trim();

        if (formUrl.isEmpty()) {
            Toast.makeText(this, "Paste your Google Form URL first.", Toast.LENGTH_SHORT).show();
            return;
        }

        activeSessionCode = String.format(Locale.US, "%04d", new Random().nextInt(10000));
        prefs.edit()
            .putString(KEY_FORM_URL_PREFIX + selectedClass, formUrl)
            .putString(KEY_ENTRY_ID_PREFIX + selectedClass, entryId)
            .putString(KEY_SCRIPT_URL_PREFIX + selectedClass, scriptUrl)
            .putString(KEY_SESSION_CODE_PREFIX + selectedClass, activeSessionCode)
            .apply();

        String finalQrUrl = formUrl;
        try {
            if (!entryId.isEmpty()) {
                String sep = formUrl.contains("?") ? "&" : "?";
                finalQrUrl = formUrl + sep + "usp=pp_url&" + entryId + "=" + URLEncoder.encode(activeSessionCode, "UTF-8");
            }
        } catch (Exception ignored) {}

        generateQr(finalQrUrl);
        codeTv.setText("Session Code: " + activeSessionCode);
        statusTv.setText("Show this QR to " + selectedClass + " (" + today() + ")");

        if (!scriptUrl.isEmpty()) {
            callScriptAsync(scriptUrl, "open");
        }

        if (sessionTimer != null) sessionTimer.cancel();
        timerTv.setTextColor(COLOR_SUCCESS);
        sessionTimer = new CountDownTimer(SESSION_DURATION_MS, 1000) {
            @Override
            public void onTick(long ms) {
                long sec = ms / 1000;
                timerTv.setText(String.format(Locale.US, "Time left: %02d:%02d", sec / 60, sec % 60));
                if (sec <= 30) timerTv.setTextColor(COLOR_DANGER);
            }

            @Override
            public void onFinish() {
                stopAttendanceSession(true);
            }
        }.start();
    }

    void stopAttendanceSession(boolean closeRemoteForm) {
        if (sessionTimer != null) {
            sessionTimer.cancel();
            sessionTimer = null;
        }
        qrImage.setImageDrawable(null);
        timerTv.setText("Session Closed");
        timerTv.setTextColor(COLOR_DANGER);
        statusTv.setText("QR hidden. Import the CSV to verify code " + (activeSessionCode.isEmpty() ? "----" : activeSessionCode) + ".");

        if (closeRemoteForm) {
            String scriptUrl = scriptUrlInput.getText().toString().trim();
            if (!scriptUrl.isEmpty()) {
                callScriptAsync(scriptUrl, "close");
            }
        }
    }

    void callScriptAsync(String scriptUrl, String action) {
        new Thread(() -> {
            try {
                String sep = scriptUrl.contains("?") ? "&" : "?";
                URL url = new URL(scriptUrl + sep + "action=" + action);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();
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
        } catch (Exception e) {
            statusTv.setText("QR error: " + e.getMessage());
        }
    }

    ArrayList<String> parseCsvLine(String line) {
        ArrayList<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == ',' && !inQuotes) {
                result.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        result.add(current.toString().trim());
        return result;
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
                if (first) line = line.replace("\uFEFF", "");
                if (line.trim().isEmpty()) continue;
                ArrayList<String> cols = parseCsvLine(line);
                if (first && !cols.isEmpty() && cols.get(0).toLowerCase(Locale.ROOT).contains("roll")) {
                    first = false;
                    continue;
                }
                first = false;
                if (cols.size() < 2) continue;

                String roll = cols.get(0).trim();
                String name = cols.get(1).trim();
                String sp = cols.size() >= 3 ? cols.get(2).trim() : "";
                String pp = cols.size() >= 4 ? cols.get(3).trim() : "";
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

    void pickFormCsv() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PICK_FORM_CSV);
    }

    void downloadTodayCsv() {
        String day = today();
        SQLiteDatabase r = db.getReadableDatabase();
        Cursor c = r.rawQuery(
            "SELECT s.roll, s.name, COALESCE(a.present, 0) " +
            "FROM students s LEFT JOIN attendance a " +
            "ON s.roll=a.roll AND s.class_name=a.class_name AND a.day=? " +
            "WHERE s.class_name=? ORDER BY CAST(s.roll AS INTEGER), s.roll",
            new String[]{day, selectedClass}
        );

        StringBuilder csv = new StringBuilder("Roll No.,Student Name,Status,Date,Class\n");
        int count = 0;
        while (c.moveToNext()) {
            count++;
            String roll = c.getString(0).replace("\"", "\"\"");
            String name = c.getString(1).replace("\"", "\"\"");
            String status = c.getInt(2) == 1 ? "Present" : "Absent";
            csv.append("\"").append(roll).append("\",")
               .append("\"").append(name).append("\",")
               .append(status).append(",")
               .append(day).append(",")
               .append(selectedClass).append("\n");
        }
        c.close();

        if (count == 0) {
            Toast.makeText(this, "No students in " + selectedClass + " to export.", Toast.LENGTH_SHORT).show();
            return;
        }

        pendingExportCsv = csv.toString();
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, selectedClass + "_Attendance_" + day + ".csv");
        startActivityForResult(i, REQ_SAVE_CSV);
    }

    void downloadGoogleFormResponsesCsv() {
        String scriptUrl = scriptUrlInput.getText().toString().trim();
        if (scriptUrl.isEmpty()) {
            Toast.makeText(this, "Paste your Apps Script Web App URL first.", Toast.LENGTH_LONG).show();
            return;
        }
        statusTv.setText("Fetching Google Form responses...");
        new Thread(() -> {
            try {
                String sep = scriptUrl.contains("?") ? "&" : "?";
                URL url = new URL(scriptUrl + sep + "action=csv");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);

                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append("\n");
                }
                br.close();
                conn.disconnect();

                String result = sb.toString();
                if (result.startsWith("ERROR:")) {
                    runOnUiThread(() -> Toast.makeText(this, result, Toast.LENGTH_LONG).show());
                    return;
                }

                pendingExportCsv = result;
                runOnUiThread(() -> {
                    statusTv.setText("Responses fetched. Choose where to save the CSV.");
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.setType("text/csv");
                    i.putExtra(Intent.EXTRA_TITLE, selectedClass + "_Form_Responses_" + today() + ".csv");
                    startActivityForResult(i, REQ_SAVE_FORM_RESPONSES_CSV);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;

        if (req == REQ_PICK_STUDENTS_CSV) {
            importStudentsForClass(data.getData());
        } else if (req == REQ_PICK_FORM_CSV) {
            processGoogleFormCsv(data.getData());
        } else if (req == REQ_SAVE_CSV || req == REQ_SAVE_FORM_RESPONSES_CSV) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(pendingExportCsv.getBytes("UTF-8"));
                Toast.makeText(this, "CSV saved successfully!", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    void processGoogleFormCsv(Uri uri) {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), "UTF-8"));
            String line;
            boolean header = true;
            int rollCol = 1;
            int codeCol = -1;
            int emailCol = -1;
            HashSet<String> presentRolls = new HashSet<>();
            HashSet<String> seenEmails = new HashSet<>();
            int rejectedCount = 0;
            int duplicateCount = 0;
            String expectedCode = activeSessionCode.trim();

            while ((line = br.readLine()) != null) {
                if (header) line = line.replace("\uFEFF", "");
                if (line.trim().isEmpty()) continue;
                ArrayList<String> cols = parseCsvLine(line);
                if (header) {
                    header = false;
                    for (int idx = 0; idx < cols.size(); idx++) {
                        String h = cols.get(idx).toLowerCase(Locale.ROOT).trim();
                        if (h.contains("roll")) rollCol = idx;
                        if (h.contains("code") || h.contains("session")) codeCol = idx;
                        if (h.contains("email")) emailCol = idx;
                    }
                    continue;
                }
                if (cols.size() <= rollCol) continue;

                // Reject duplicate submissions from the same email
                if (emailCol >= 0 && emailCol < cols.size()) {
                    String email = cols.get(emailCol).toLowerCase(Locale.ROOT).trim();
                    if (!email.isEmpty() && !seenEmails.add(email)) {
                        duplicateCount++;
                        continue;
                    }
                }

                // Verify Session Code if both column and active code exist
                if (codeCol >= 0 && !expectedCode.isEmpty()) {
                    String rowCode = codeCol < cols.size() ? cols.get(codeCol).trim() : "";
                    if (!expectedCode.equals(rowCode)) {
                        rejectedCount++;
                        continue;
                    }
                }

                String rawRoll = cols.get(rollCol).trim();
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
                .setTitle(selectedClass + " Attendance Verified")
                .setMessage(
                    "Date: " + day +
                    "\nVerified Code: " + (expectedCode.isEmpty() ? "(none)" : expectedCode) +
                    "\nTotal students: " + total +
                    "\nPresent: " + presentCount +
                    "\nAbsent: " + absentCount +
                    "\nRejected (wrong/old code): " + rejectedCount +
                    "\nDuplicates ignored: " + duplicateCount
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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (sessionTimer != null) sessionTimer.cancel();
    }
}
