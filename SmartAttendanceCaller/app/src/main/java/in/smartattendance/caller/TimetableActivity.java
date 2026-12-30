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
            lp.setMargins(0
