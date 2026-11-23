package talk.cipher.preview;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Static UI preview for Cipher Talk. It has no network, database or crypto:
 * the real client is Stage 8 (see docs/05-plan.md).
 */
public final class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int BG = Color.parseColor("#0B0F14");
    private static final int CARD = Color.parseColor("#121A22");
    private static final int BUBBLE_IN = Color.parseColor("#16212B");
    private static final int BUBBLE_OUT = Color.parseColor("#173D2B");
    private static final int TEXT = Color.parseColor("#E6EDF3");
    private static final int MUTED = Color.parseColor("#8B98A5");
    private static final int ACCENT = Color.parseColor("#4ADE80");
    private static final int WARN = Color.parseColor("#FBBF24");
    private static final int STROKE = Color.parseColor("#1F2B36");

    private FrameLayout content;
    private View chatsScreen;
    private View chatScreen;
    private View settingsScreen;
    private TextView chatsTab;
    private TextView settingsTab;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);
        root.addView(buildHeader());

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        root.addView(buildTabs());

        chatsScreen = buildChatsScreen();
        chatScreen = buildChatScreen();
        settingsScreen = buildSettingsScreen();

        showChats();
        setContentView(root);
    }

    @Override
    public void onBackPressed() {
        if (content.getChildCount() > 0 && content.getChildAt(0) != chatsScreen) {
            showChats();
            return;
        }
        super.onBackPressed();
    }

    // ---------------------------------------------------------------- helpers

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(int res, float size, int color, boolean medium) {
        return text(getString(res), size, color, medium);
    }

    private TextView text(String value, float size, int color, boolean medium) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        if (medium) {
            view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = rounded(CARD, 18);
        background.setStroke(dp(1), STROKE);
        box.setBackground(background);
        return box;
    }

    private TextView circle(int sizeDp, int fill, String value, int color) {
        TextView view = text(value, 15, color, true);
        view.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(fill);
        view.setBackground(background);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return view;
    }

    private View spacer(int heightDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(heightDp)));
        return view;
    }

    private LinearLayout.LayoutParams margins(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    // ----------------------------------------------------------------- header

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(20), dp(18), dp(20), dp(10));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text(R.string.app_title, 26, TEXT, true));
        TextView subtitle = text(R.string.app_subtitle, 12, MUTED, false);
        subtitle.setPadding(0, dp(4), 0, 0);
        titles.addView(subtitle);
        bar.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView chip = text(R.string.badge_e2e, 11, ACCENT, true);
        chip.setLetterSpacing(0.08f);
        chip.setGravity(Gravity.CENTER);
        GradientDrawable background = rounded(Color.parseColor("#12251B"), 20);
        background.setStroke(dp(1), Color.parseColor("#255C3B"));
        chip.setBackground(background);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        bar.addView(chip);
        return bar;
    }

    private View buildTabs() {
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(8), dp(12), dp(12));

        chatsTab = text(R.string.tab_chats, 14, MUTED, true);
        chatsTab.setGravity(Gravity.CENTER);
        chatsTab.setClickable(true);
        chatsTab.setFocusable(true);
        chatsTab.setOnClickListener(v -> showChats());

        settingsTab = text(R.string.tab_settings, 14, MUTED, true);
        settingsTab.setGravity(Gravity.CENTER);
        settingsTab.setClickable(true);
        settingsTab.setFocusable(true);
        settingsTab.setOnClickListener(v -> showSettings());

        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, dp(48), 1f);
        first.setMargins(dp(4), 0, dp(4), 0);
        tabs.addView(chatsTab, first);

        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, dp(48), 1f);
        second.setMargins(dp(4), 0, dp(4), 0);
        tabs.addView(settingsTab, second);
        return tabs;
    }

    // ------------------------------------------------------------------ chats

    private View buildChatsScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(list, new FrameLayout.LayoutParams(MATCH, WRAP));

        LinearLayout notice = card();
        notice.setPadding(dp(16), dp(14), dp(16), dp(14));
        notice.addView(text(R.string.preview_title, 14, WARN, true));
        TextView body = text(R.string.preview_body, 12, MUTED, false);
        body.setPadding(0, dp(6), 0, 0);
        body.setLineSpacing(dp(3), 1f);
        notice.addView(body);
        list.addView(notice, margins(0, 0, 0, 18));

        list.addView(chatRow(R.string.alice_name, R.string.alice_msg, R.string.time_now, "A",
                v -> showChat()));
        list.addView(chatRow(R.string.team_name, R.string.team_msg, R.string.time_short, "T",
                v -> showChat()));
        list.addView(chatRow(R.string.saved_name, R.string.saved_msg, R.string.time_short, "S",
                v -> showChat()));

        LinearLayout safety = card();
        safety.setOrientation(LinearLayout.HORIZONTAL);
        safety.setGravity(Gravity.CENTER_VERTICAL);
        safety.setPadding(dp(14), dp(14), dp(14), dp(14));
        safety.addView(circle(36, Color.parseColor("#2A2412"), "!", WARN));
        LinearLayout safetyText = new LinearLayout(this);
        safetyText.setOrientation(LinearLayout.VERTICAL);
        safetyText.setPadding(dp(12), 0, 0, 0);
        safetyText.addView(text(R.string.settings_safety, 14, TEXT, true));
        safetyText.addView(text(R.string.settings_safety_value, 12, WARN, false));
        safety.addView(safetyText, new LinearLayout.LayoutParams(0, WRAP, 1f));
        list.addView(safety, margins(0, 16, 0, 0));

        TextView footer = text(R.string.footer, 11, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(22), 0, 0);
        list.addView(footer);
        return scroll;
    }

    private View chatRow(int name, int message, int time, String initial, View.OnClickListener click) {
        LinearLayout row = card();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(click);

        row.addView(circle(44, Color.parseColor("#163024"), initial, ACCENT));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, dp(8), 0);
        texts.addView(text(name, 15, TEXT, true));
        TextView preview = text(message, 12, MUTED, false);
        preview.setPadding(0, dp(3), 0, 0);
        preview.setMaxLines(1);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(preview);
        row.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));

        row.addView(text(time, 11, MUTED, false));
        row.setLayoutParams(margins(0, 0, 0, 8));
        return row;
    }

    // ------------------------------------------------------------------- chat

    private View buildChatScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(8), dp(16), dp(8));

        TextView back = text("\u2039", 32, TEXT, false);
        back.setPadding(dp(4), 0, dp(14), dp(4));
        back.setClickable(true);
        back.setOnClickListener(v -> showChats());
        bar.addView(back);

        bar.addView(circle(38, Color.parseColor("#163024"), "A", ACCENT));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, 0, 0);
        titles.addView(text(R.string.alice_name, 16, TEXT, true));
        titles.addView(text(R.string.chat_status, 11, ACCENT, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1f));
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(dp(16), dp(8), dp(16), dp(16));
        scroll.addView(messages, new FrameLayout.LayoutParams(MATCH, WRAP));

        addSystem(messages, R.string.chat_system);
        addBubble(messages, R.string.chat_in_1, false, R.string.time_short);
        addBubble(messages, R.string.chat_in_2, false, R.string.time_short);
        addBubble(messages, R.string.chat_out_1, true, R.string.time_short);
        addBubble(messages, R.string.chat_out_2, true, R.string.time_short);
        addFile(messages, R.string.file_name, R.string.file_meta);

        root.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout input = card();
        input.setOrientation(LinearLayout.HORIZONTAL);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(14), dp(6), dp(6), dp(6));
        TextView hint = text(R.string.chat_input, 13, MUTED, false);
        input.addView(hint, new LinearLayout.LayoutParams(0, WRAP, 1f));
        input.addView(circle(40, Color.parseColor("#1B2A22"), "\u2191", MUTED));

        LinearLayout.LayoutParams inputParams = margins(12, 0, 12, 12);
        root.addView(input, inputParams);

        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        return root;
    }

    private void addSystem(LinearLayout parent, int res) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setGravity(Gravity.CENTER);
        TextView pill = text(res, 11, MUTED, false);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(rounded(Color.parseColor("#101820"), 20));
        pill.setPadding(dp(12), dp(6), dp(12), dp(6));
        wrapper.addView(pill);
        parent.addView(wrapper, margins(0, 4, 0, 12));
    }

    private void addBubble(LinearLayout parent, int res, boolean mine, int timeRes) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setGravity(mine ? Gravity.END : Gravity.START);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setBackground(rounded(mine ? BUBBLE_OUT : BUBBLE_IN, 16));
        bubble.setPadding(dp(12), dp(9), dp(12), dp(7));

        TextView body = text(res, 14, TEXT, false);
        body.setMaxWidth(dp(250));
        body.setLineSpacing(dp(2), 1f);
        bubble.addView(body);

        TextView time = text(timeRes, 10, MUTED, false);
        time.setGravity(Gravity.END);
        time.setPadding(0, dp(4), 0, 0);
        bubble.addView(time);

        wrapper.addView(bubble, new LinearLayout.LayoutParams(WRAP, WRAP));
        parent.addView(wrapper, margins(0, 0, 0, 8));
    }

    private void addFile(LinearLayout parent, int name, int meta) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setGravity(Gravity.END);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.HORIZONTAL);
        bubble.setGravity(Gravity.CENTER_VERTICAL);
        bubble.setBackground(rounded(BUBBLE_OUT, 16));
        bubble.setPadding(dp(12), dp(10), dp(14), dp(10));

        bubble.addView(circle(36, Color.parseColor("#1E3A2B"), "\u25A4", ACCENT));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(10), 0, 0, 0);
        texts.addView(text(name, 13, TEXT, true));
        texts.addView(text(meta, 11, MUTED, false));
        bubble.addView(texts);

        wrapper.addView(bubble, new LinearLayout.LayoutParams(WRAP, WRAP));
        parent.addView(wrapper, margins(0, 0, 0, 8));
    }

    // --------------------------------------------------------------- settings

    private View buildSettingsScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(list, new FrameLayout.LayoutParams(MATCH, WRAP));

        TextView title = text(R.string.settings_title, 20, TEXT, true);
        title.setPadding(dp(2), 0, 0, dp(10));
        list.addView(title);

        TextView section = text(R.string.settings_privacy, 11, MUTED, true);
        section.setLetterSpacing(0.1f);
        section.setPadding(dp(2), 0, 0, dp(8));
        list.addView(section);

        list.addView(settingRow(R.string.settings_crypto, R.string.settings_crypto_value, false));
        list.addView(settingRow(R.string.settings_safety, R.string.settings_safety_value, true));
        list.addView(settingRow(R.string.settings_files, R.string.settings_files_value, false));
        list.addView(settingRow(R.string.settings_storage, R.string.settings_storage_value, false));
        list.addView(settingRow(R.string.settings_guest, R.string.settings_guest_value, false));
        list.addView(settingRow(R.string.settings_version, R.string.settings_version_value, false));

        LinearLayout note = card();
        note.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView noteText = text(R.string.settings_note, 12, MUTED, false);
        noteText.setLineSpacing(dp(3), 1f);
        note.addView(noteText);
        list.addView(note, margins(0, 16, 0, 0));

        TextView footer = text(R.string.footer, 11, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(22), 0, 0);
        list.addView(footer);
        return scroll;
    }

    private View settingRow(int title, int value, boolean warn) {
        LinearLayout row = card();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));

        row.addView(text(title, 13, MUTED, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(text(value, 13, warn ? WARN : TEXT, true));
        row.setLayoutParams(margins(0, 0, 0, 8));
        return row;
    }

    // ------------------------------------------------------------- navigation

    private void showChats() {
        content.removeAllViews();
        content.addView(chatsScreen);
        selectTab(chatsTab, settingsTab);
    }

    private void showChat() {
        content.removeAllViews();
        content.addView(chatScreen);
        selectTab(chatsTab, settingsTab);
    }

    private void showSettings() {
        content.removeAllViews();
        content.addView(settingsScreen);
        selectTab(settingsTab, chatsTab);
    }

    private void selectTab(TextView active, TextView inactive) {
        active.setTextColor(ACCENT);
        active.setBackground(rounded(CARD, 14));
        inactive.setTextColor(MUTED);
        inactive.setBackground(null);
    }
}
