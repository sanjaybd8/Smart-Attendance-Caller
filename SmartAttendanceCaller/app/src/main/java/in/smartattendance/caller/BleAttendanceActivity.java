package in.smartattendance.caller;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class BleAttendanceActivity extends Activity {
    private static final int REQ_PERMISSIONS = 301;
    private static final int REQ_ENABLE_BT = 302;
    private static final int REQ_PICK_STUDENTS_CSV = 303;

    private static final long ROTATE_INTERVAL_MS = 15_000L;
    private static final long UI_TICK_MS = 1_000L;

    static final String PREFS_NAME = "qr_attendance_prefs";
    static final String KEY_CLASSES = "class_list";
    static final String KEY_SELECTED_CLASS = "last_selected_class";

    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");
    static final int COLOR_DANGER = Color.parseColor("#C53030");
    static final int COLOR_WARNING = Color.parseColor("#B7791F");
    static final int COLOR_BG = Color.parseColor("#F4F6F9");
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");

    MainActivity.DB db;
    SharedPreferences prefs;
    BleAdvertiserHelper bleAdvertiser;
    BleGattServerHelper gattServer;
    Handler mainHandler = new Handler(Looper.getMainLooper());
    Random random = new Random();

    ArrayList<String> classList = new ArrayList<>();
    ArrayAdapter<String> classAdapter;
    String selectedClass = "";

    boolean sessionActive = false;
    boolean destroyed = false;
    String currentToken = "";
    String previousToken = "";
    long sessionStartMs = 0L;
    long nextRotateAtMs = 0L;
    int totalRosterCount = 0;

    HashMap<String, BleGattServerHelper.CheckInPayload> bleCheckIns = new HashMap<>();
    HashSet<String> manualPresentRolls = new HashSet<>();
    HashSet<String> manualAbsentRolls = new HashSet<>();
    HashMap<String, String> rosterNames = new HashMap<>();

    Spinner classSpinner;
    Button addClassBtn, importStuBtn, showStuBtn, startBtn, stopBtn, overrideBtn;
    TextView tokenTv, prevTokenTv, timerTv, bleStatusTv, countTv, liveEmptyTv;
    LinearLayout liveListContainer;

    Runnable rotateRunnable = new Runnable() {
        @Override
        public void run() {
            if (!sessionActive || destroyed) return;
            previousToken = currentToken;
            currentToken = generateNewToken(previousToken);
            updateTokenViews();
            startBleBroadcast(currentToken);
            if (gattServer != null) {
                gattServer.updateTokens(currentToken, previousToken, true);
            }
            nextRotateAtMs = System.currentTimeMillis() + ROTATE_INTERVAL_MS;
            mainHandler.postDelayed(this, ROTATE_INTERVAL_MS);
        }
    };

    Runnable uiTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!sessionActive || destroyed) return;
            long now = System.currentTimeMillis();
            long elapsedSec = Math.max(0L, (now - sessionStartMs) / 1000L);
            long rotateInSec = Math.max(0L, (nextRotateAtMs - now + 999L) / 1000L);
            timerTv.setText(String.format(
                Locale.US,
                "Elapsed %02d:%02d  •  Next code in %ds",
                elapsedSec / 60, elapsedSec % 60, rotateInSec
            ));
            mainHandler.postDelayed(this, UI_TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        bleAdvertiser = new BleAdvertiserHelper(this);
        gattServer = new BleGattServerHelper(this);
        gattServer.setListener(new BleGattServerHelper.ServerListener() {
            @Override
            public void onServerReady() {
                if (!destroyed && sessionActive) {
                    bleStatusTv.setText("GATT server ready — broadcasting " + currentToken);
                    bleStatusTv.setTextColor(COLOR_SUCCESS);
                }
            }

            @Override
            public void onServerError(String message) {
                if (!destroyed) {
                    bleStatusTv.setText(message);
                    bleStatusTv.setTextColor(COLOR_DANGER);
                }
            }

            @Override
            public void onCheckInAccepted(BleGattServerHelper.CheckInPayload payload) {
                if (destroyed || !sessionActive) return;
                String norm = BleGattServerHelper.normalizeRoll(payload.roll);
                bleCheckIns.put(norm, payload);
                manualAbsentRolls.remove(norm);
                renderLiveList();
            }

            @Override
            public void onCheckInRejected(String reason, String roll, String deviceId) {
                if (destroyed || !sessionActive) return;
                bleStatusTv.setText("Rejected roll " + roll + ": " + reason);
                bleStatusTv.setTextColor(COLOR_WARNING);
            }
        });

        loadClassList();
        buildUI();
        refreshClassUI();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        if (bleAdvertiser != null) bleAdvertiser.stopAdvertising();
        if (gattServer != null) gattServer.stopServer();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (sessionActive) {
            new AlertDialog.Builder(this)
                .setTitle("Active BLE Session")
                .setMessage("Stop and save attendance for " + selectedClass + " before leaving?")
                .setPositiveButton("Stop & Save", (d, w) -> stopAndSaveSession(true))
                .setNegativeButton("Stay", null)
                .show();
        } else {
            super.onBackPressed();
        }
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

    void loadClassList() {
        classList.clear();
        String saved = prefs.getString(KEY_CLASSES, "");
        if (!saved.isEmpty()) {
            for (String s : saved.split(",")) {
                String trimmed = s.trim();
                if (!trimmed.isEmpty() && !classList.contains(trimmed)) classList.add(trimmed);
            }
        }
        String last = prefs.getString(KEY_SELECTED_CLASS, "");
        if (!last.isEmpty() && classList.contains(last)) selectedClass = last;
        else if (!classList.isEmpty()) selectedClass = classList.get(0);
        else selectedClass = "";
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
        backBtn.setOnClickListener(v -> onBackPressed());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("BLE Attendance (Offline)");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Direct GATT Server • Zero Internet");
        sub.setTextColor(Color.parseColor("#CBD5E1"));
        sub.setTextSize(11);
        titleBox.addView(sub);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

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
                        if (sessionActive) {
                            classSpinner.setSelection(classList.indexOf(selectedClass));
                            return;
                        }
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

        LinearLayout stuBar = new LinearLayout(this);
        stuBar.setOrientation(LinearLayout.HORIZONTAL);
        stuBar.setBackgroundColor(Color.WHITE);
        stuBar.setPadding(dp(12), dp(4), dp(12), dp(10));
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

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(14), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout ctrlCard = new LinearLayout(this);
        ctrlCard.setOrientation(LinearLayout.HORIZONTAL);
        ctrlCard.setWeightSum(2f);
        ctrlCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        ctrlCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        startBtn = new Button(this);
        startBtn.setText("Start BLE Session");
        startBtn.setAllCaps(false);
        startBtn.setTextColor(Color.WHITE);
        startBtn.setTypeface(Typeface.DEFAULT_BOLD);
        startBtn.setBackground(roundedBg(COLOR_SUCCESS, 10, 0));
        startBtn.setStateListAnimator(null);
        startBtn.setOnClickListener(v -> {
            if (ensureClassSelected()) attemptStartSession();
        });
        LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        bp1.setMargins(0, 0, dp(6), 0);
        ctrlCard.addView(startBtn, bp1);

        stopBtn = new Button(this);
        stopBtn.setText("Stop & Save");
        stopBtn.setAllCaps(false);
        stopBtn.setTextColor(Color.WHITE);
        stopBtn.setTypeface(Typeface.DEFAULT_BOLD);
        stopBtn.setBackground(roundedBg(COLOR_DANGER, 10, 0));
        stopBtn.setStateListAnimator(null);
        stopBtn.setEnabled(false);
        stopBtn.setAlpha(0.45f);
        stopBtn.setOnClickListener(v -> stopAndSaveSession(false));
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        bp2.setMargins(dp(6), 0, 0, 0);
        ctrlCard.addView(stopBtn, bp2);

        LinearLayout.LayoutParams cLp1 = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cLp1.setMargins(0, 0, 0, dp(12));
        body.addView(ctrlCard, cLp1);

        LinearLayout beaconCard = new LinearLayout(this);
        beaconCard.setOrientation(LinearLayout.VERTICAL);
        beaconCard.setGravity(Gravity.CENTER_HORIZONTAL);
        beaconCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        beaconCard.setPadding(dp(16), dp(16), dp(16), dp(16));

        tokenTv = new TextView(this);
        tokenTv.setText("----");
        tokenTv.setTextColor(COLOR_PRIMARY);
        tokenTv.setTextSize(34);
        tokenTv.setTypeface(Typeface.DEFAULT_BOLD);
        beaconCard.addView(tokenTv);

        prevTokenTv = new TextView(this);
        prevTokenTv.setText("Previous code: --");
        prevTokenTv.setTextColor(COLOR_MUTED);
        prevTokenTv.setTextSize(11);
        beaconCard.addView(prevTokenTv);

        timerTv = new TextView(this);
        timerTv.setText("Ready (rotates every 15s)");
        timerTv.setTextColor(COLOR_MUTED);
        timerTv.setTextSize(13);
        timerTv.setTypeface(Typeface.DEFAULT_BOLD);
        timerTv.setPadding(0, dp(8), 0, dp(4));
        beaconCard.addView(timerTv);

        bleStatusTv = new TextView(this);
        bleStatusTv.setText("Tap 'Start BLE Session' to broadcast offline.");
        bleStatusTv.setTextColor(COLOR_MUTED);
        bleStatusTv.setTextSize(12);
        bleStatusTv.setGravity(Gravity.CENTER);
        bleStatusTv.setPadding(0, 0, 0, dp(10));
        beaconCard.addView(bleStatusTv);

        countTv = new TextView(this);
        countTv.setText("Present: 0 / 0");
        countTv.setTextColor(COLOR_SUCCESS);
        countTv.setTextSize(15);
        countTv.setTypeface(Typeface.DEFAULT_BOLD);
        countTv.setBackground(roundedBg(Color.parseColor("#E6FFFA"), 10, Color.parseColor("#B2F5EA")));
        countTv.setPadding(dp(18), dp(8), dp(18), dp(8));
        beaconCard.addView(countTv);

        LinearLayout.LayoutParams cLp2 = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cLp2.setMargins(0, 0, 0, dp(12));
        body.addView(beaconCard, cLp2);

        LinearLayout liveCard = new LinearLayout(this);
        liveCard.setOrientation(LinearLayout.VERTICAL);
        liveCard.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        liveCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        overrideBtn = new Button(this);
        overrideBtn.setText("Manual Override");
        overrideBtn.setAllCaps(false);
        overrideBtn.setTextColor(COLOR_PRIMARY);
        overrideBtn.setTextSize(12);
        overrideBtn.setTypeface(Typeface.DEFAULT_BOLD);
        overrideBtn.setBackground(roundedBg(Color.parseColor("#EDF2F7"), 8, COLOR_BORDER));
        overrideBtn.setStateListAnimator(null);
        overrideBtn.setOnClickListener(v -> {
            if (ensureClassSelected()) showManualOverrideDialog();
        });
        liveCard.addView(overrideBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));

        liveEmptyTv = new TextView(this);
        liveEmptyTv.setText("No students checked in yet.");
        liveEmptyTv.setTextColor(COLOR_MUTED);
        liveEmptyTv.setTextSize(12);
        liveEmptyTv.setGravity(Gravity.CENTER);
        liveEmptyTv.setPadding(0, dp(10), 0, dp(6));
        liveCard.addView(liveEmptyTv);

        liveListContainer = new LinearLayout(this);
        liveListContainer.setOrientation(LinearLayout.VERTICAL);
        liveCard.addView(liveListContainer);

        body.addView(liveCard);
        setContentView(root);
    }

    boolean ensureClassSelected() {
        if (selectedClass.isEmpty()) {
            showAddClassDialog();
            return false;
        }
        return true;
    }

    void showAddClassDialog() {
        EditText input = new EditText(this);
        input.setHint("e.g. TYA, SY-CSE");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
            .setTitle("Add New Class")
            .setView(input)
            .setPositiveButton("Add", (d, w) -> {
                String name = input.getText().toString().replace(",", "").trim();
                if (name.isEmpty()) return;
                if (!classList.contains(name)) {
                    classList.add(name);
                    classAdapter.notifyDataSetChanged();
                }
                selectedClass = name;
                saveClassList();
                classSpinner.setSelection(classList.indexOf(name));
                refreshClassUI();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void loadRosterForSelectedClass() {
        rosterNames.clear();
        totalRosterCount = 0;
        if (selectedClass.isEmpty()) return;
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT roll, name FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        while (c.moveToNext()) {
            rosterNames.put(BleGattServerHelper.normalizeRoll(c.getString(0)), c.getString(1));
            totalRosterCount++;
        }
        c.close();
    }

    void refreshClassUI() {
        loadRosterForSelectedClass();
        if (selectedClass.isEmpty()) {
            countTv.setText("Present: 0 / 0");
            return;
        }
        int idx = classList.indexOf(selectedClass);
        if (idx >= 0) classSpinner.setSelection(idx);
        importStuBtn.setText("Import " + selectedClass + " List");
        showStuBtn.setText("Show " + selectedClass + " List");
        renderLiveList();
    }

    boolean hasAdvertisePermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    void requestAdvertisePermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            List<String> needed = new ArrayList<>();
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    @SuppressLint("MissingPermission")
    void attemptStartSession() {
        if (!hasAdvertisePermissions()) {
            requestAdvertisePermissions();
            return;
        }
        if (!bleAdvertiser.isBluetoothSupported()) {
            Toast.makeText(this, "No Bluetooth.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!bleAdvertiser.isBluetoothEnabled()) {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE_BT);
            return;
        }
        if (!bleAdvertiser.isAdvertisingSupported()) {
            Toast.makeText(this, "BLE advertising unsupported.", Toast.LENGTH_SHORT).show();
            return;
        }

        loadRosterForSelectedClass();
        bleCheckIns.clear();
        manualPresentRolls.clear();
        manualAbsentRolls.clear();

        previousToken = "";
        currentToken = generateNewToken("");
        sessionStartMs = System.currentTimeMillis();
        nextRotateAtMs = sessionStartMs + ROTATE_INTERVAL_MS;

        boolean serverOk = gattServer.startServer(selectedClass, currentToken, previousToken);
        if (!serverOk) return;

        sessionActive = true;
        setControlsRunning(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updateTokenViews();
        startBleBroadcast(currentToken);
        renderLiveList();

        mainHandler.removeCallbacks(rotateRunnable);
        mainHandler.removeCallbacks(uiTickRunnable);
        mainHandler.postDelayed(rotateRunnable, ROTATE_INTERVAL_MS);
        mainHandler.postDelayed(uiTickRunnable, UI_TICK_MS);
    }

    String generateNewToken(String avoid) {
        String next;
        do {
            next = String.format(Locale.US, "%04d", random.nextInt(10000));
        } while (next.equals(avoid));
        return next;
    }

    void startBleBroadcast(String token) {
        bleAdvertiser.startAdvertising(token, new BleAdvertiserHelper.StatusListener() {
            @Override
            public void onStarted(String activeTok) {
                runOnUiThread(() -> {
                    if (!destroyed && sessionActive) {
                        bleStatusTv.setText("Broadcasting code " + activeTok + " to " + selectedClass + "...");
                        bleStatusTv.setTextColor(COLOR_SUCCESS);
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (!destroyed) {
                        bleStatusTv.setText(message);
                        bleStatusTv.setTextColor(COLOR_DANGER);
                    }
                });
            }
        });
    }

    void updateTokenViews() {
        tokenTv.setText(currentToken.isEmpty() ? "----" : currentToken);
        prevTokenTv.setText("Previous code: " + (previousToken.isEmpty() ? "--" : previousToken));
    }

    void setControlsRunning(boolean running) {
        startBtn.setEnabled(!running);
        startBtn.setAlpha(running ? 0.45f : 1.0f);
        stopBtn.setEnabled(running);
        stopBtn.setAlpha(running ? 1.0f : 0.45f);
        classSpinner.setEnabled(!running);
        addClassBtn.setEnabled(!running);
    }

    boolean isRollEffectivelyPresent(String normRoll) {
        if (manualAbsentRolls.contains(normRoll)) return false;
        if (manualPresentRolls.contains(normRoll)) return true;
        return bleCheckIns.containsKey(normRoll);
    }

    void renderLiveList() {
        liveListContainer.removeAllViews();
        HashSet<String> allNorms = new HashSet<>(bleCheckIns.keySet());
        allNorms.addAll(manualPresentRolls);

        ArrayList<String> present = new ArrayList<>();
        int inRosterCount = 0;
        for (String norm : allNorms) {
            if (isRollEffectivelyPresent(norm)) {
                present.add(norm);
                if (rosterNames.containsKey(norm)) inRosterCount++;
            }
        }
        Collections.sort(present, (a, b) -> {
            if (a.matches("\\d+") && b.matches("\\d+")) {
                return Long.compare(Long.parseLong(a), Long.parseLong(b));
            }
            return a.compareTo(b);
        });

        int displayCount = totalRosterCount > 0 ? inRosterCount : present.size();
        countTv.setText("Present: " + displayCount + " / " + totalRosterCount);
        liveEmptyTv.setVisibility(present.isEmpty() ? View.VISIBLE : View.GONE);

        for (String norm : present) {
            BleGattServerHelper.CheckInPayload ci = bleCheckIns.get(norm);
            boolean isManual = manualPresentRolls.contains(norm) && ci == null;
            String name = rosterNames.containsKey(norm) ? rosterNames.get(norm)
                : (ci != null && !ci.name.isEmpty() ? ci.name : "Unknown");

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 8, COLOR_BORDER));
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rLp.setMargins(0, 0, 0, dp(6));
            row.setLayoutParams(rLp);

            TextView tv = new TextView(this);
            tv.setText(norm + " — " + name + (isManual ? " (Manual)" : " (" + ci.rssi + " dBm)"));
            tv.setTextColor(COLOR_TEXT);
            tv.setTextSize(13);
            row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(v -> {
                manualPresentRolls.remove(norm);
                manualAbsentRolls.add(norm);
                gattServer.removeManualRoll(norm);
                renderLiveList();
            });
            liveListContainer.addView(row);
        }
    }

    void showManualOverrideDialog() {
        loadRosterForSelectedClass();
        ArrayList<String> rolls = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT roll, name FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        while (c.moveToNext()) {
            rolls.add(c.getString(0));
            labels.add(c.getString(0) + " — " + c.getString(1));
        }
        c.close();
        if (rolls.isEmpty()) {
            Toast.makeText(this, "Import students first.", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean[] checked = new boolean[rolls.size()];
        for (int i = 0; i < rolls.size(); i++) {
            checked[i] = isRollEffectivelyPresent(BleGattServerHelper.normalizeRoll(rolls.get(i)));
        }
        new AlertDialog.Builder(this)
            .setTitle("Manual Override (" + selectedClass + ")")
            .setMultiChoiceItems(labels.toArray(new String[0]), checked, (d, which, isChecked) -> checked[which] = isChecked)
            .setPositiveButton("Apply", (d, w) -> {
                for (int i = 0; i < rolls.size(); i++) {
                    String roll = rolls.get(i);
                    String norm = BleGattServerHelper.normalizeRoll(roll);
                    if (checked[i]) {
                        manualAbsentRolls.remove(norm);
                        if (!bleCheckIns.containsKey(norm)) {
                            manualPresentRolls.add(norm);
                            gattServer.recordManualRoll(roll, rosterNames.get(norm), selectedClass);
                        }
                    } else {
                        manualPresentRolls.remove(norm);
                        if (bleCheckIns.containsKey(norm)) manualAbsentRolls.add(norm);
                    }
                }
                renderLiveList();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void stopAndSaveSession(boolean finishAfter) {
        sessionActive = false;
        mainHandler.removeCallbacks(rotateRunnable);
        mainHandler.removeCallbacks(uiTickRunnable);
        if (bleAdvertiser != null) bleAdvertiser.stopAdvertising();
        if (gattServer != null) {
            gattServer.updateTokens("", "", false);
            bleCheckIns = gattServer.getSnapshotCopy();
            gattServer.stopServer();
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setControlsRunning(false);
        tokenTv.setText("CLOSED");

        SQLiteDatabase w = db.getWritableDatabase();
        Cursor c = w.rawQuery("SELECT roll FROM students WHERE class_name=?", new String[]{selectedClass});
        int total = 0, presentCount = 0, absentCount = 0;
        String day = today();
        while (c.moveToNext()) {
            total++;
            String roll = c.getString(0);
            String norm = BleGattServerHelper.normalizeRoll(roll);
            boolean isPresent = isRollEffectivelyPresent(norm);
            ContentValues cv = new ContentValues();
            cv.put("roll", roll);
            cv.put("class_name", selectedClass);
            cv.put("day", day);
            cv.put("present", isPresent ? 1 : 0);
            w.insertWithOnConflict("attendance", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            if (isPresent) presentCount++; else absentCount++;
        }
        c.close();
        renderLiveList();

        new AlertDialog.Builder(this)
            .setTitle(selectedClass + " Attendance Saved")
            .setMessage("Date: " + day + "\nTotal: " + total + "\nPresent: " + presentCount + "\nAbsent: " + absentCount)
            .setPositiveButton("OK", (d, w1) -> {
                if (finishAfter) finish();
            })
            .setNeutralButton("View Day-Wise", (d, w1) -> {
                Intent i = new Intent(BleAttendanceActivity.this, DayWiseAttendanceActivity.class);
                startActivity(i);
                if (finishAfter) finish();
            })
            .setCancelable(!finishAfter)
            .show();
    }

    void pickStudentsCsv() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PICK_STUDENTS_CSV);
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

    void importStudentsForClass(Uri uri) {
        try (BufferedReader br = new BufferedReader(
            new InputStreamReader(getContentResolver().openInputStream(uri), StandardCharsets.UTF_8)
        )) {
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
                ContentValues v = new ContentValues();
                v.put("roll", cols.get(0).trim());
                v.put("name", cols.get(1).trim());
                v.put("student", cols.size() >= 3 ? cols.get(2).trim() : "");
                v.put("parent", cols.size() >= 4 ? cols.get(3).trim() : "");
                v.put("class_name", selectedClass);
                w.insertWithOnConflict("students", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                n++;
            }
            refreshClassUI();
            Toast.makeText(this, n + " students imported into " + selectedClass, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    void showStudentsList() {
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT roll, name FROM students WHERE class_name=? ORDER BY CAST(roll AS INTEGER), roll",
            new String[]{selectedClass}
        );
        StringBuilder sb = new StringBuilder();
        while (c.moveToNext()) sb.append(c.getString(0)).append(" — ").append(c.getString(1)).append("\n");
        c.close();
        new AlertDialog.Builder(this)
            .setTitle(selectedClass + " Students")
            .setMessage(sb.length() == 0 ? "No students imported." : sb.toString())
            .setPositiveButton("OK", null)
            .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS && hasAdvertisePermissions()) attemptStartSession();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_ENABLE_BT && res == RESULT_OK) attemptStartSession();
        else if (req == REQ_PICK_STUDENTS_CSV && res == RESULT_OK && data != null && data.getData() != null)
            importStudentsForClass(data.getData());
    }
}
