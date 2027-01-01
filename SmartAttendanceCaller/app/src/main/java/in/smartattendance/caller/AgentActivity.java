package in.smartattendance.caller;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AgentActivity extends Activity {
    static final int REQ_VOICE = 50, REQ_CONTACTS = 51, REQ_CALL = 52;

    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");
    static final int COLOR_BG = Color.parseColor("#F4F6F9");
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");

    EditText cmdInput;
    TextView logView;
    String pendingCommand = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUI();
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
        header.setPadding(dp(12), dp(24), dp(14), dp(16));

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
        title.setText("AI Phone Agent");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Voice & text orders • WhatsApp • Calls • Apps");
        subtitle.setTextColor(Color.parseColor("#CBD5E1"));
        subtitle.setTextSize(11);
        titleBox.addView(subtitle);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        // Command Card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedBg(COLOR_CARD, 14, COLOR_BORDER));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView label = new TextView(this);
        label.setText("GIVE AN ORDER");
        label.setTextColor(COLOR_MUTED);
        label.setTextSize(11);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(label);

        cmdInput = new EditText(this);
        cmdInput.setHint("e.g., WhatsApp Pooja coming in 10 min");
        cmdInput.setBackground(roundedBg(Color.parseColor("#F8FAFC"), 10, COLOR_BORDER));
        cmdInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        cmdInput.setMinLines(2);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ip.setMargins(0, dp(8), 0, dp(12));
        card.addView(cmdInput, ip);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setWeightSum(2f);

        Button voiceBtn = new Button(this);
        voiceBtn.setText("🎤 Speak Order");
        voiceBtn.setAllCaps(false);
        voiceBtn.setTextColor(Color.WHITE);
        voiceBtn.setTypeface(Typeface.DEFAULT_BOLD);
        voiceBtn.setBackground(roundedBg(COLOR_SUCCESS, 10, 0));
        voiceBtn.setStateListAnimator(null);
        voiceBtn.setOnClickListener(v -> startVoiceOrder());
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        vp.setMargins(0, 0, dp(6), 0);
        btnRow.addView(voiceBtn, vp);

        Button runBtn = new Button(this);
        runBtn.setText("Run Order");
        runBtn.setAllCaps(false);
        runBtn.setTextColor(Color.WHITE);
        runBtn.setTypeface(Typeface.DEFAULT_BOLD);
        runBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        runBtn.setStateListAnimator(null);
        runBtn.setOnClickListener(v -> executeCommand(cmdInput.getText().toString().trim()));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rp.setMargins(dp(6), 0, 0, 0);
        btnRow.addView(runBtn, rp);

        card.addView(btnRow);
        body.addView(card);

        // Auto-Send Accessibility Setup Button
        Button accBtn = new Button(this);
        accBtn.setText("Enable WhatsApp Auto-Send (Accessibility)");
        accBtn.setAllCaps(false);
        accBtn.setTextColor(COLOR_PRIMARY);
        accBtn.setTextSize(13);
        accBtn.setTypeface(Typeface.DEFAULT_BOLD);
        accBtn.setBackground(roundedBg(Color.parseColor("#EBF8FF"), 10, Color.parseColor("#BEE3F8")));
        accBtn.setStateListAnimator(null);
        accBtn.setOnClickListener(v -> {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(this, "Turn ON 'Faculty Companion' to auto-tap Send", Toast.LENGTH_LONG).show();
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ap.setMargins(0, dp(12), 0, dp(12));
        body.addView(accBtn, ap);

        // Examples & Status Log
        TextView help = new TextView(this);
        help.setText(
            "Supported Commands:\n" +
            "• WhatsApp <name/number> <message>\n" +
            "• Call <name/number>\n" +
            "• SMS <name/number> <message>\n" +
            "• Set alarm for 6:30\n" +
            "• Open <YouTube / Camera / Settings / Timetable / Notes>"
        );
        help.setTextColor(COLOR_MUTED);
        help.setTextSize(12);
        help.setPadding(dp(4), dp(4), dp(4), dp(12));
        body.addView(help);

        logView = new TextView(this);
        logView.setText("Agent ready. Tap Speak Order or type a command.");
        logView.setTextColor(COLOR_TEXT);
        logView.setTextSize(13);
        logView.setBackground(roundedBg(Color.WHITE, 10, COLOR_BORDER));
        logView.setPadding(dp(12), dp(12), dp(12), dp(12));
        body.addView(logView);

        setContentView(root);
    }

    void appendLog(String msg) {
        logView.setText(msg + "\n\n" + logView.getText().toString());
    }

    void startVoiceOrder() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Give your order (e.g. WhatsApp Pooja hi)");
        try {
            startActivityForResult(intent, REQ_VOICE);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Speech recognition not available.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                String spoken = results.get(0).trim();
                cmdInput.setText(spoken);
                executeCommand(spoken);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] grants) {
        super.onRequestPermissionsResult(req, perms, grants);
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED && !pendingCommand.isEmpty()) {
            String cmd = pendingCommand;
            pendingCommand = "";
            executeCommand(cmd);
        }
    }

    void executeCommand(String raw) {
        if (raw.isEmpty()) {
            Toast.makeText(this, "Please type or speak an order.", Toast.LENGTH_SHORT).show();
            return;
        }
        String lower = raw.toLowerCase(Locale.ROOT).trim();

        // 1. WhatsApp message
        if (lower.startsWith("whatsapp ") || lower.startsWith("send whatsapp ") || lower.startsWith("message ")) {
            String rest = raw.replaceFirst("(?i)^(send\\s+whatsapp|whatsapp|message)\\s+(to\\s+)?", "").trim();
            String[] parts = rest.split("\\s+", 2);
            String target = parts[0];
            String msg = parts.length > 1 ? parts[1] : "";
            handleWhatsApp(target, msg, raw);
            return;
        }

        // 2. Call
        if (lower.startsWith("call ")) {
            String target = raw.replaceFirst("(?i)^call\\s+", "").trim();
            handleCall(target, raw);
            return;
        }

        // 3. SMS
        if (lower.startsWith("sms ")) {
            String rest = raw.replaceFirst("(?i)^sms\\s+(to\\s+)?", "").trim();
            String[] parts = rest.split("\\s+", 2);
            String target = parts[0];
            String msg = parts.length > 1 ? parts[1] : "";
            handleSms(target, msg, raw);
            return;
        }

        // 4. Set Alarm
        if (lower.contains("alarm")) {
            Matcher m = Pattern.compile("(\\d{1,2})[:.]?(\\d{2})?").matcher(lower);
            if (m.find()) {
                int hr = Integer.parseInt(m.group(1));
                int min = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
                if (lower.contains("pm") && hr < 12) hr += 12;
                if (lower.contains("am") && hr == 12) hr = 0;
                Intent alarm = new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hr)
                    .putExtra(AlarmClock.EXTRA_MINUTES, min)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false);
                startActivity(alarm);
                appendLog("✓ Alarm set for " + String.format(Locale.US, "%02d:%02d", hr, min));
                return;
            }
        }

        // 5. Open apps / screens
        if (lower.startsWith("open ")) {
            String app = lower.replaceFirst("^open\\s+", "").trim();
            if (app.contains("timetable")) {
                startActivity(new Intent(this, TimetableActivity.class));
                appendLog("✓ Opened Timetable");
            } else if (app.contains("note")) {
                startActivity(new Intent(this, NotesActivity.class));
                appendLog("✓ Opened Notes");
            } else if (app.contains("camera")) {
                startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                appendLog("✓ Opened Camera");
            } else if (app.contains("setting")) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
                appendLog("✓ Opened Settings");
            } else if (app.contains("whatsapp")) {
                launchPackage("com.whatsapp", "WhatsApp");
            } else if (app.contains("youtube")) {
                launchPackage("com.google.android.youtube", "YouTube");
            } else if (app.contains("chrome")) {
                launchPackage("com.android.chrome", "Chrome");
            } else {
                appendLog("App not mapped yet: " + app);
            }
            return;
        }

        appendLog("Could not understand: \"" + raw + "\"\nTry: WhatsApp Pooja hi / Call Rahul / Set alarm for 6:30");
    }

    void handleWhatsApp(String target, String message, String originalCmd) {
        String phone = resolvePhoneNumber(target, originalCmd);
        if (phone == null) return;

        // Normalize Indian 10-digit numbers to 91xxxxxxxxxx
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() == 10) digits = "91" + digits;

        try {
            // Arm the Accessibility Service to auto-tap Send once WhatsApp opens
            AgentAccessibilityService.pendingAutoSend = true;
            AgentAccessibilityService.armedAtMillis = System.currentTimeMillis();

            String url = "https://api.whatsapp.com/send?phone=" + digits
                + "&text=" + URLEncoder.encode(message, "UTF-8");
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
            appendLog("✓ Opening WhatsApp to " + target + " (" + digits + "): \"" + message + "\"");
        } catch (Exception e) {
            AgentAccessibilityService.pendingAutoSend = false;
            appendLog("WhatsApp error: " + e.getMessage());
        }
    }

    void handleCall(String target, String originalCmd) {
        String phone = resolvePhoneNumber(target, originalCmd);
        if (phone == null) return;
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingCommand = originalCmd;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
            return;
        }
        startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + phone)));
        appendLog("✓ Calling " + target + " (" + phone + ")");
    }

    void handleSms(String target, String message, String originalCmd) {
        String phone = resolvePhoneNumber(target, originalCmd);
        if (phone == null) return;
        Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phone));
        sms.putExtra("sms_body", message);
        startActivity(sms);
        appendLog("✓ Opened SMS to " + target + ": \"" + message + "\"");
    }

    void launchPackage(String pkg, String label) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            startActivity(launch);
            appendLog("✓ Opened " + label);
        } else {
            appendLog(label + " is not installed.");
        }
    }

    String resolvePhoneNumber(String target, String originalCmd) {
        String cleaned = target.replaceAll("[^0-9+]", "");
        if (cleaned.length() >= 10) return cleaned;

        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingCommand = originalCmd;
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
            return null;
        }

        Cursor c = getContentResolver().query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            new String[]{"%" + target + "%"},
            null
        );
        if (c != null) {
            if (c.moveToFirst()) {
                String num = c.getString(1);
                c.close();
                return num;
            }
            c.close();
        }
        appendLog("Contact not found: " + target);
        return null;
    }
}
