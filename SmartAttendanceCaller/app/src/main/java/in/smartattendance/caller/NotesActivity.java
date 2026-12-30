package in.smartattendance.caller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class NotesActivity extends Activity {
    static final int REQ_VOICE_INPUT = 40;

    static final int COLOR_PRIMARY = Color.parseColor("#1A365D");
    static final int COLOR_ACCENT = Color.parseColor("#2B6CB0");
    static final int COLOR_SUCCESS = Color.parseColor("#2F855A");
    static final int COLOR_BG = Color.parseColor("#F4F6F9");
    static final int COLOR_CARD = Color.WHITE;
    static final int COLOR_TEXT = Color.parseColor("#1A202C");
    static final int COLOR_MUTED = Color.parseColor("#64748B");
    static final int COLOR_BORDER = Color.parseColor("#E2E8F0");
    static final int COLOR_DANGER = Color.parseColor("#C53030");

    MainActivity.DB db;
    LinearLayout listContainer;
    EditText activeBodyInput; // holds reference while voice dialog is open

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MainActivity.DB(this);
        buildUI();
        loadNotes();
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

    String nowStamp() {
        return new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(new Date());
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
        title.setText("Faculty Notes");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Quick notes • Voice-to-text");
        subtitle.setTextColor(Color.parseColor("#CBD5E1"));
        subtitle.setTextSize(11);
        titleBox.addView(subtitle);

        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button addBtn = new Button(this);
        addBtn.setText("+ New Note");
        addBtn.setAllCaps(false);
        addBtn.setTextColor(Color.WHITE);
        addBtn.setTypeface(Typeface.DEFAULT_BOLD);
        addBtn.setTextSize(12);
        addBtn.setBackground(roundedBg(COLOR_ACCENT, 10, 0));
        addBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        addBtn.setStateListAnimator(null);
        addBtn.setOnClickListener(v -> showNoteDialog(-1, "", ""));
        header.addView(addBtn);

        root.addView(header);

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
    }

    void loadNotes() {
        listContainer.removeAllViews();
        Cursor c = db.getReadableDatabase().rawQuery(
            "SELECT id, title, content, updated_at FROM notes ORDER BY id DESC", null
        );

        int count = 0;
        while (c.moveToNext()) {
            count++;
            long id = c.getLong(0);
            String title = c.getString(1);
            String content = c.getString(2);
            String updatedAt = c.getString(3);
            listContainer.addView(buildNoteCard(id, title, content, updatedAt));
        }
        c.close();

        if (count == 0) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(48), dp(20), dp(20));

            TextView t1 = new TextView(this);
            t1.setText("No notes yet");
            t1.setTextColor(COLOR_TEXT);
            t1.setTextSize(15);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setGravity(Gravity.CENTER);
            empty.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText("Tap '+ New Note' and type or use Voice-to-Text to record lecture memos, reminders, or follow-ups.");
            t2.setTextColor(COLOR_MUTED);
            t2.setTextSize(13);
            t2.setGravity(Gravity.CENTER);
            t2.setPadding(0, dp(6), 0, 0);
            empty.addView(t2);

            listContainer.addView(empty);
        }
    }

    View buildNoteCard(long id, String title, String content, String updatedAt) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackground(roundedBg(COLOR_CARD, 12, COLOR_BORDER));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(cardLp);

        View stripe = new View(this);
        stripe.setBackground(roundedBg(COLOR_SUCCESS, 12, 0));
        card.addView(stripe, new LinearLayout.LayoutParams(dp(6), LinearLayout.LayoutParams.MATCH_PARENT));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(8), dp(12));
        body.setOnClickListener(v -> showNoteDialog(id, title, content));

        TextView titleTv = new TextView(this);
        titleTv.setText(title.isEmpty() ? "Untitled Note" : title);
        titleTv.setTextColor(COLOR_TEXT);
        titleTv.setTextSize(16);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        body.addView(titleTv);

        if (content != null && !content.isEmpty()) {
            TextView contentTv = new TextView(this);
            contentTv.setText(content);
            contentTv.setTextColor(Color.parseColor("#334155"));
            contentTv.setTextSize(13);
            contentTv.setMaxLines(4);
            contentTv.setPadding(0, dp(4), 0, dp(4));
            body.addView(contentTv);
        }

        TextView timeTv = new TextView(this);
        timeTv.setText(updatedAt != null ? updatedAt : "");
        timeTv.setTextColor(COLOR_MUTED);
        timeTv.setTextSize(11);
        body.addView(timeTv);

        card.addView(body, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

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
        editBtn.setOnClickListener(v -> showNoteDialog(id, title, content));
        actions.addView(editBtn);

        Button delBtn = new Button(this);
        delBtn.setText("Delete");
        delBtn.setAllCaps(false);
        delBtn.setTextSize(12);
        delBtn.setTextColor(COLOR_DANGER);
        delBtn.setBackgroundColor(Color.TRANSPARENT);
        delBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        delBtn.setOnClickListener(v -> confirmDelete(id, title));
        actions.addView(delBtn);

        card.addView(actions, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
        ));

        return card;
    }

    void confirmDelete(long id, String title) {
        new AlertDialog.Builder(this)
            .setTitle("Delete Note")
            .setMessage("Remove \"" + (title.isEmpty() ? "Untitled Note" : title) + "\"?")
            .setPositiveButton("Delete", (d, w) -> {
                db.getWritableDatabase().delete("notes", "id=?", new String[]{String.valueOf(id)});
                loadNotes();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void showNoteDialog(long editId, String initTitle, String initContent) {
        boolean isEdit = (editId != -1);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(8));

        EditText titleInput = new EditText(this);
        titleInput.setHint("Title (e.g., TY-A Java Unit 3 Plan)");
        titleInput.setText(initTitle != null ? initTitle : "");
        titleInput.setBackground(roundedBg(Color.WHITE, 8, COLOR_BORDER));
        titleInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tp.setMargins(0, 0, 0, dp(10));
        layout.addView(titleInput, tp);

        EditText bodyInput = new EditText(this);
        bodyInput.setHint("Type note or tap Voice-to-Text below...");
        bodyInput.setText(initContent != null ? initContent : "");
        bodyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        bodyInput.setMinLines(4);
        bodyInput.setGravity(Gravity.TOP | Gravity.START);
        bodyInput.setBackground(roundedBg(Color.WHITE, 8, COLOR_BORDER));
        bodyInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bp.setMargins(0, 0, 0, dp(10));
        layout.addView(bodyInput, bp);

        activeBodyInput = bodyInput;

        Button voiceBtn = new Button(this);
        voiceBtn.setText("🎤  Voice to Text (Speak)");
        voiceBtn.setAllCaps(false);
        voiceBtn.setTextColor(Color.WHITE);
        voiceBtn.setTextSize(13);
        voiceBtn.setTypeface(Typeface.DEFAULT_BOLD);
        voiceBtn.setBackground(roundedBg(COLOR_SUCCESS, 10, 0));
        voiceBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        voiceBtn.setStateListAnimator(null);
        voiceBtn.setOnClickListener(v -> startVoiceInput());
        layout.addView(voiceBtn);

        new AlertDialog.Builder(this)
            .setTitle(isEdit ? "Edit Note" : "New Note")
            .setView(layout)
            .setPositiveButton(isEdit ? "Update" : "Save Note", (d, w) -> {
                String t = titleInput.getText().toString().trim();
                String b = bodyInput.getText().toString().trim();
                if (t.isEmpty() && b.isEmpty()) {
                    Toast.makeText(this, "Note is empty.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (t.isEmpty()) t = "Quick Note";

                ContentValues cv = new ContentValues();
                cv.put("title", t);
                cv.put("content", b);
                cv.put("updated_at", nowStamp());

                if (isEdit) {
                    db.getWritableDatabase().update("notes", cv, "id=?", new String[]{String.valueOf(editId)});
                } else {
                    db.getWritableDatabase().insert("notes", null, cv);
                }
                activeBodyInput = null;
                loadNotes();
            })
            .setNegativeButton("Cancel", (d, w) -> activeBodyInput = null)
            .show();
    }

    void startVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your note...");
        try {
            startActivityForResult(intent, REQ_VOICE_INPUT);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Speech recognition is not available on this device.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE_INPUT && resultCode == RESULT_OK && data != null && activeBodyInput != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                String spoken = results.get(0).trim();
                String current = activeBodyInput.getText().toString();
                String updated = current.isEmpty() ? spoken : (current + (current.endsWith(" ") ? "" : " ") + spoken);
                activeBodyInput.setText(updated);
                activeBodyInput.setSelection(updated.length());
            }
        }
    }
}
