package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TimetableActivity extends Activity {
    static final int REQ_PICK_PDF = 30;
    static final int DEFAULT_REMIND_MIN = 5;

    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_PRACTICAL = Color.parseColor("#6B46C1");
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");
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
    int selectedDayFilter = -1;

    static class DayRow {
        int dayOfWeek;
        float centerY;
        DayRow(int d, float y) { dayOfWeek = d; centerY = y; }
    }

    static class TimeCol {
        int hour, minute;
        float centerX;
        TimeCol(int h, int m, float x) { hour = h; minute = m; centerX = x; }
    }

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
        backBtn.setPadding(0, 0, dp(6), 0);
        backBtn.setOnClickListener(v -> finish());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Weekly Timetable");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Lectures • Practicals • Auto Reminders");
        subtitle.setTextColor(Color.parseColor("#CBD5E1"));
        subtitle.setTextSize(11);
        titleBox.addView(subtitle);

        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button pdfBtn = new Button(this);
        pdfBtn.setText("Import Scan / PDF");
        pdfBtn.setAllCaps(false);
        pdfBtn.setTextColor(Color.WHITE);
        pdfBtn.setTypeface(Typeface.DEFAULT_BOLD);
        pdfBtn.setTextSize(11);
        pdfBtn.setBackground(roundedBg(COLOR_SUCCESS, 10, 0));
        pdfBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        pdfBtn.setStateListAnimator(null);
        pdfBtn.setOnClickListener(v -> pickPdf());
        LinearLayout.LayoutParams pdfLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        pdfLp.setMargins(0, 0, dp(8), 0);
        header.addView(pdfBtn, pdfLp);

        Button addBtn = new Button(this);
        addBtn.setText("+ Add");
        addBtn.setAllCaps(false);
        addBtn.setTextColor(Color.WHITE);
        addBtn.setTypeface(Typeface.DEFAULT_BOLD);
        addBtn.setTextSize(12);
        addBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        addBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        addBtn.setStateListAnimator(null);
        addBtn.setOnClickListener(v -> showAddOrEditDialog(-1, Calendar.MONDAY, 9, 0, DEFAULT_REMIND_MIN, "", "Lecture", ""));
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
            t2.setText("Tap 'Import Scan / PDF' to auto-generate from a photo or PDF, or '+ Add' to enter manually.");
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

        View stripe = new View(this);
        stripe.setBackground(roundedBg(stripeColor, 12, 0));
        card.addView(stripe, new LinearLayout.LayoutParams(dp(6), LinearLayout.LayoutParams.MATCH_PARENT));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(8), dp(12));
        body.setOnClickListener(v -> showAddOrEditDialog(id, dow, hr, min, remind, subject, type, room));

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

        TextView subjTv = new TextView(this);
        subjTv.setText(subject);
        subjTv.setTextColor(COLOR_TEXT);
        subjTv.setTextSize(16);
        subjTv.setTypeface(Typeface.DEFAULT_BOLD);
        subjTv.setPadding(0, dp(6), 0, dp(2));
        body.addView(subjTv);

        String details = (room != null && !room.isEmpty() ? "Room/Lab: " + room + "   •   " : "")
            + "Alert: " + (remind > 0 ? remind + " min before" : "At start time");
        TextView detTv = new TextView(this);
        detTv.setText(details);
        detTv.setTextColor(COLOR_MUTED);
        detTv.setTextSize(12);
        body.addView(detTv);

        card.addView(body, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Right-side Action Buttons (Edit & Delete)
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(dp(4), dp(4), dp(8), dp(4));

        Button editBtn = new Button(this);
        editBtn.setText("Edit");
        editBtn.setAllCaps(false);
        editBtn.setTextSize(12);
        editBtn.setTypeface(Typeface.DEFAULT_BOLD);
        editBtn.setTextColor(COLOR_ACCENT);
        editBtn.setBackgroundColor(Color.TRANSPARENT);
        editBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        editBtn.setOnClickListener(v -> showAddOrEditDialog(id, dow, hr, min, remind, subject, type, room));
        actions.addView(editBtn);

        Button delBtn = new Button(this);
        delBtn.setText("Delete");
        delBtn.setAllCaps(false);
        delBtn.setTextSize(12);
        delBtn.setTextColor(COLOR_DANGER);
        delBtn.setBackgroundColor(Color.TRANSPARENT);
        delBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        delBtn.setOnClickListener(v -> confirmDelete(id, subject));
        actions.addView(delBtn);

        card.addView(actions, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
        ));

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

    void pickPdf() {
        ensureNotificationPermission();
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PICK_PDF);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_PDF && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            String mime = getContentResolver().getType(uri);
            if (mime != null && mime.startsWith("image/")) {
                importFromImageUri(uri);
            } else {
                importFromPdfUri(uri);
            }
        }
    }

    void importFromImageUri(Uri uri) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            if (is == null) return;
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            is.close();
            if (bitmap == null) {
                Toast.makeText(this, "Could not read image.", Toast.LENGTH_LONG).show();
                return;
            }
            runOcrOnBitmaps(Collections.singletonList(bitmap));
        } catch (Exception e) {
            Toast.makeText(this, "Image error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    void importFromPdfUri(Uri uri) {
        try {
            ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r");
            if (pfd == null) return;
            PdfRenderer renderer = new PdfRenderer(pfd);
            ArrayList<Bitmap> pages = new ArrayList<>();
            int pageCount = Math.min(renderer.getPageCount(), 5);
            for (int i = 0; i < pageCount; i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                int width = page.getWidth() * 2;
                int height = page.getHeight() * 2;
                Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                bmp.eraseColor(Color.WHITE);
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                pages.add(bmp);
                page.close();
            }
            renderer.close();
            pfd.close();
            runOcrOnBitmaps(pages);
        } catch (Exception e) {
            Toast.makeText(this, "PDF render error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    void runOcrOnBitmaps(List<Bitmap> bitmaps) {
        if (bitmaps.isEmpty()) return;
        Toast.makeText(this, "Reading timetable grid with OCR...", Toast.LENGTH_SHORT).show();

        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        final int[] remaining = {bitmaps.size()};
        final int[] totalAdded = {0};
        final StringBuilder debugText = new StringBuilder();

        for (Bitmap bmp : bitmaps) {
            InputImage image = InputImage.fromBitmap(bmp, 0);
            recognizer.process(image)
                .addOnSuccessListener(visionText -> {
                    debugText.append(visionText.getText()).append("\n");
                    int added = parseGridFromVisionText(visionText);
                    if (added == 0) {
                        added = parseAndSaveTimetable(visionText.getText());
                    }
                    totalAdded[0] += added;
                    finishGridOcr(totalAdded[0], debugText.toString(), remaining);
                })
                .addOnFailureListener(e -> finishGridOcr(totalAdded[0], debugText.toString(), remaining));
        }
    }

    void finishGridOcr(int totalAdded, String fullText, int[] remaining) {
        remaining[0]--;
        if (remaining[0] > 0) return;

        loadTimetable();
        if (totalAdded > 0) {
            new AlertDialog.Builder(this)
                .setTitle("Timetable Generated")
                .setMessage("Extracted " + totalAdded + " lecture/practical slots from the grid and scheduled reminders (5 min before each).\n\nTap 'Edit' on any card to adjust details.")
                .setPositiveButton("OK", null)
                .show();
        } else {
            new AlertDialog.Builder(this)
                .setTitle("No Entries Detected")
                .setMessage("Could not match the grid rows/columns.\n\nPreview of text read:\n" +
                    (fullText.length() > 300 ? fullText.substring(0, 300) + "..." : fullText))
                .setPositiveButton("OK", null)
                .show();
        }
    }

    int parseGridFromVisionText(Text visionText) {
        ArrayList<DayRow> dayRows = new ArrayList<>();
        ArrayList<TimeCol> timeCols = new ArrayList<>();
        ArrayList<Text.TextBlock> blocks = new ArrayList<>(visionText.getTextBlocks());

        Pattern timePat = Pattern.compile("\\b(\\d{1,2})[:.](\\d{2})\\s*(AM|PM|am|pm)?");

        // Pass 1: Locate Day row headers and Time column headers by coordinates
        for (Text.TextBlock block : blocks) {
            for (Text.Line line : block.getLines()) {
                Rect box = line.getBoundingBox();
                if (box == null) continue;
                String txt = line.getText().trim();

                int day = detectDayExact(txt);
                if (day != -1) {
                    dayRows.add(new DayRow(day, box.exactCenterY()));
                }

                Matcher m = timePat.matcher(txt);
                if (m.find() && (txt.toLowerCase(Locale.ROOT).contains("to") || txt.contains("-") || txt.length() <= 14)) {
                    int hr = Integer.parseInt(m.group(1));
                    int min = Integer.parseInt(m.group(2));
                    String ampm = m.group(3);
                    if (ampm != null) {
                        if (ampm.equalsIgnoreCase("PM") && hr < 12) hr += 12;
                        if (ampm.equalsIgnoreCase("AM") && hr == 12) hr = 0;
                    } else if (hr >= 1 && hr <= 6) {
                        hr += 12;
                    }
                    if (hr >= 7 && hr <= 20 && min >= 0 && min <= 59) {
                        timeCols.add(new TimeCol(hr, min, box.exactCenterX()));
                    }
                }
            }
        }

        if (dayRows.isEmpty() || timeCols.isEmpty()) return 0;

        // Pass 2: Vertical bounds of the timetable grid
        float minY = Float.MAX_VALUE, maxY = Float.MIN_VALUE;
        for (DayRow dr : dayRows) {
            if (dr.centerY < minY) minY = dr.centerY;
            if (dr.centerY > maxY) maxY = dr.centerY;
        }
        float rowTolerance = (dayRows.size() > 1) ? ((maxY - minY) / dayRows.size()) * 0.7f : 80f;

        // Pass 3: Group cell blocks by (nearest DayRow, nearest TimeCol)
        LinkedHashMap<String, StringBuilder> cellMap = new LinkedHashMap<>();
        HashMap<String, int[]> cellMeta = new HashMap<>();
        Pattern roomPat = Pattern.compile("\\b(B\\d{3}|[A-Z]\\d{3}|Room\\s*\\w+|Lab\\s*\\w+)\\b", Pattern.CASE_INSENSITIVE);

        for (Text.TextBlock block : blocks) {
            Rect box = block.getBoundingBox();
            if (box == null) continue;
            float cy = box.exactCenterY();
            float cx = box.exactCenterX();

            if (cy < minY - rowTolerance || cy > maxY + rowTolerance) continue;

            String text = block.getText().replace("\n", " ").replaceAll("\\s+", " ").trim();
            if (text.isEmpty()) continue;
            String upper = text.toUpperCase(Locale.ROOT);
            if (upper.equals("BREAK") || upper.equals("DAY") || detectDayExact(text) != -1) continue;
            if (timePat.matcher(text).find() && text.length() <= 18) continue;

            DayRow bestDay = findNearestDay(dayRows, cy);
            TimeCol bestCol = findNearestTime(timeCols, cx);
            if (bestDay == null || bestCol == null) continue;

            String key = bestDay.dayOfWeek + "_" + bestCol.hour + "_" + bestCol.minute;
            if (!cellMap.containsKey(key)) {
                cellMap.put(key, new StringBuilder(text));
                cellMeta.put(key, new int[]{bestDay.dayOfWeek, bestCol.hour, bestCol.minute});
            } else {
                cellMap.get(key).append(" ").append(text);
            }
        }

        // Pass 4: Save each combined grid cell into SQLite & schedule alarms
        int added = 0;
        for (String key : cellMap.keySet()) {
            String cellText = cellMap.get(key).toString().trim();
            if (cellText.isEmpty() || cellText.equalsIgnoreCase("BREAK")) continue;

            int[] meta = cellMeta.get(key);
            int dow = meta[0], hr = meta[1], min = meta[2];

            String lower = cellText.toLowerCase(Locale.ROOT);
            String type = (lower.contains("lab") || lower.contains("practical") || lower.contains("batch") || lower.contains("internship"))
                ? "Practical" : "Lecture";

            String room = "";
            Matcher rm = roomPat.matcher(cellText);
            if (rm.find()) room = rm.group(1).trim();

            String subject = cellText
                .replace("(" + room + ")", "")
                .replace(room, "")
                .replaceAll("\\s+", " ")
                .trim();
            if (subject.isEmpty()) subject = type;

            int remindBefore = DEFAULT_REMIND_MIN;
            ContentValues cv = new ContentValues();
            cv.put("day_of_week", dow);
            cv.put("hour", hr);
            cv.put("minute", min);
            cv.put("remind_before", remindBefore);
            cv.put("subject", subject);
            cv.put("type", type);
            cv.put("room", room);
            long id = db.getWritableDatabase().insert("timetable", null, cv);

            String timeStr = String.format(Locale.US, "%02d:%02d", hr, min);
            TimetableAlarmReceiver.scheduleEntry(this, id, dow, hr, min, remindBefore, subject, type, room, timeStr);
            added++;
        }
        return added;
    }

    int detectDayExact(String s) {
        String u = s.toUpperCase(Locale.ROOT).trim();
        if (u.equals("MON") || u.equals("MONDAY")) return Calendar.MONDAY;
        if (u.equals("TUE") || u.equals("TUESDAY")) return Calendar.TUESDAY;
        if (u.equals("WED") || u.equals("WEDNESDAY")) return Calendar.WEDNESDAY;
        if (u.equals("THU") || u.equals("THURSDAY")) return Calendar.THURSDAY;
        if (u.equals("FRI") || u.equals("FRIDAY")) return Calendar.FRIDAY;
        if (u.equals("SAT") || u.equals("SATURDAY")) return Calendar.SATURDAY;
        return -1;
    }

    DayRow findNearestDay(ArrayList<DayRow> rows, float y) {
        DayRow best = null;
        float minDist = Float.MAX_VALUE;
        for (DayRow r : rows) {
            float d = Math.abs(r.centerY - y);
            if (d < minDist) { minDist = d; best = r; }
        }
        return best;
    }

    TimeCol findNearestTime(ArrayList<TimeCol> cols, float x) {
        TimeCol best = null;
        float minDist = Float.MAX_VALUE;
        for (TimeCol c : cols) {
            float d = Math.abs(c.centerX - x);
            if (d < minDist) { minDist = d; best = c; }
        }
        return best;
    }

    // Fallback line-by-line parser
    int parseAndSaveTimetable(String text) {
        String[] lines = text.split("\\r?\\n");
        Pattern timePattern = Pattern.compile("\\b(\\d{1,2})[:.](\\d{2})\\s*(AM|PM|am|pm)?\\b");
        Pattern roomPattern = Pattern.compile("\\b((?:Room|Lab|Hall|CR|R)[\\s\\-]*[A-Za-z0-9]+)\\b", Pattern.CASE_INSENSITIVE);

        int currentDay = -1;
        int added = 0;

        for (String rawLine : lines) {
            String line = rawLine.trim().replaceAll("\\s+", " ");
            if (line.isEmpty()) continue;

            int foundDay = detectDay(line);
            if (foundDay != -1) currentDay = foundDay;

            Matcher tm = timePattern.matcher(line);
            if (tm.find() && currentDay != -1) {
                int hour = Integer.parseInt(tm.group(1));
                int minute = Integer.parseInt(tm.group(2));
                String ampm = tm.group(3);
                if (ampm != null) {
                    if (ampm.equalsIgnoreCase("PM") && hour < 12) hour += 12;
                    if (ampm.equalsIgnoreCase("AM") && hour == 12) hour = 0;
                } else if (hour >= 1 && hour <= 6) {
                    hour += 12;
                }
                if (hour < 0 || hour > 23 || minute < 0 || minute > 59) continue;

                String lower = line.toLowerCase(Locale.ROOT);
                String type = (lower.contains("practical") || lower.contains("lab") || lower.contains("prac"))
                    ? "Practical" : "Lecture";

                String room = "";
                Matcher rm = roomPattern.matcher(line);
                if (rm.find()) room = rm.group(1).trim();

                String subject = line
                    .replaceAll("(?i)\\b(monday|tuesday|wednesday|thursday|friday|saturday|mon|tue|wed|thu|fri|sat)\\b", "")
                    .replaceAll("\\b\\d{1,2}[:.]\\d{2}\\s*(?:AM|PM|am|pm)?\\b", "")
                    .replaceAll("(?i)\\b(lecture|practical|prac)\\b", "")
                    .replace(room, "")
                    .replaceAll("[-–—|•:,]+", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
                if (subject.isEmpty()) subject = type;

                int remindBefore = DEFAULT_REMIND_MIN;
                ContentValues cv = new ContentValues();
                cv.put("day_of_week", currentDay);
                cv.put("hour", hour);
                cv.put("minute", minute);
                cv.put("remind_before", remindBefore);
                cv.put("subject", subject);
                cv.put("type", type);
                cv.put("room", room);
                long id = db.getWritableDatabase().insert("timetable", null, cv);

                String timeStr = String.format(Locale.US, "%02d:%02d", hour, minute);
                TimetableAlarmReceiver.scheduleEntry(this, id, currentDay, hour, minute, remindBefore, subject, type, room, timeStr);
                added++;
            }
        }
        return added;
    }

    int detectDay(String line) {
        String l = line.toLowerCase(Locale.ROOT);
        if (l.contains("monday") || l.matches(".*\\bmon\\b.*")) return Calendar.MONDAY;
        if (l.contains("tuesday") || l.matches(".*\\btue\\b.*")) return Calendar.TUESDAY;
        if (l.contains("wednesday") || l.matches(".*\\bwed\\b.*")) return Calendar.WEDNESDAY;
        if (l.contains("thursday") || l.matches(".*\\bthu\\b.*")) return Calendar.THURSDAY;
        if (l.contains("friday") || l.matches(".*\\bfri\\b.*")) return Calendar.FRIDAY;
        if (l.contains("saturday") || l.matches(".*\\bsat\\b.*")) return Calendar.SATURDAY;
        return -1;
    }

    // Unified Add / Edit Dialog (pass editId == -1 for Add, or row id for Edit)
    void showAddOrEditDialog(long editId, int initDow, int initHr, int initMin,
                             int initRemind, String initSubj, String initType, String initRoom) {
        ensureNotificationPermission();
        boolean isEdit = (editId != -1);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(8));

        Spinner daySpinner = new Spinner(this);
        daySpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, DAYS));
        int dayIdx = 0;
        for (int i = 0; i < DAY_CONSTANTS.length; i++) {
            if (DAY_CONSTANTS[i] == initDow) { dayIdx = i; break; }
        }
        daySpinner.setSelection(dayIdx);
        layout.addView(daySpinner);

        Spinner typeSpinner = new Spinner(this);
        typeSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, SLOT_TYPES));
        typeSpinner.setSelection("Practical".equalsIgnoreCase(initType) ? 1 : 0);
        layout.addView(typeSpinner);

        EditText subjInput = new EditText(this);
        subjInput.setHint("Subject (e.g., Java, MAD Lab)");
        subjInput.setText(initSubj != null ? initSubj : "");
        layout.addView(subjInput);

        EditText roomInput = new EditText(this);
        roomInput.setHint("Room / Lab (optional)");
        roomInput.setText(initRoom != null ? initRoom : "");
        layout.addView(roomInput);

        final int[] pickedTime = {initHr, initMin};
        Button timeBtn = new Button(this);
        timeBtn.setText(String.format(Locale.US, "Start Time: %02d:%02d", pickedTime[0], pickedTime[1]));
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
        int remindIdx = 1; // default 5 min
        for (int i = 0; i < REMIND_OPTIONS.length; i++) {
            if (REMIND_OPTIONS[i] == initRemind) { remindIdx = i; break; }
        }
        remindSpinner.setSelection(remindIdx);
        layout.addView(remindSpinner);

        new AlertDialog.Builder(this)
            .setTitle(isEdit ? "Edit Lecture / Practical" : "Add Lecture / Practical")
            .setView(layout)
            .setPositiveButton(isEdit ? "Update & Reset Alert" : "Save & Set Alert", (d, w) -> {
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

                long targetId;
                if (isEdit) {
                    TimetableAlarmReceiver.cancelEntry(this, editId);
                    db.getWritableDatabase().update("timetable", cv, "id=?", new String[]{String.valueOf(editId)});
                    targetId = editId;
                } else {
                    targetId = db.getWritableDatabase().insert("timetable", null, cv);
                }

                String timeStr = String.format(Locale.US, "%02d:%02d", pickedTime[0], pickedTime[1]);
                TimetableAlarmReceiver.scheduleEntry(this, targetId, dow, pickedTime[0], pickedTime[1], rb, subj, type, room, timeStr);
                Toast.makeText(this,
                    (isEdit ? "Updated " : "Reminder set for ") + subj + " (" + timeStr + ")",
                    Toast.LENGTH_SHORT).show();
                loadTimetable();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
