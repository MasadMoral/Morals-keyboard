package com.moral.keyboard;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.content.ClipDescription;
import android.net.Uri;
import android.view.inputmethod.InputContentInfo;
import android.widget.ScrollView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioFormat;
import android.media.AudioManager;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Morals Keyboard v1.3 — layout matched to Moral's reference screenshots:
 * toolbar (language, emoji, cursor, grid, clipboard, gear, mic top-right),
 * number row, key hints, bottom row ?123 / comma / space / dot / enter,
 * in-keyboard customize panel, typing animation + key popup, swipe spacebar
 * to switch language, haptics, TinyASR offline voice (English / Bangla).
 */
public class KeyboardService extends InputMethodService {

    // theme colors (set in applyTheme)
    private int bgColor, keyBg, keyBgSpecial, keyBgPressed, keyText, keyBorder, muted;
    private static final int ACCENT = Color.parseColor("#FF5C5C");
    private static final int ENTER_BG = Color.parseColor("#F7D117");
    private static final int TILE_ACTIVE = Color.parseColor("#F7D117");

    private static final Map<String, String> HINTS_EN = new HashMap<>();
    private static final Map<String, String> HINTS_BN = new HashMap<>();
    static {
        String[][] en = {
            {"q","%"},{"w","\\"},{"e","|"},{"r","="},{"t","["},{"y","]"},
            {"u","<"},{"i",">"},{"o","{"},{"p","}"},
            {"a","☐"},{"s","#"},{"d","$"},{"f","%"},{"g","&"},{"h","-"},
            {"j","+"},{"k","("},{"l",")"},
            {"z","↩"},{"x","✂"},{"c","⧉"},{"v","⎘"},{"b",";"},{"n","!"},{"m","?"}
        };
        String[][] bn = {
            {"q","1"},{"w","2"},{"e","3"},{"r","4"},{"t","5"},{"y","6"},
            {"u","7"},{"i","8"},{"o","9"},{"p","0"},
            {"a","☐"},{"s","#"},{"d","৳"},{"f","%"},{"g","&"},{"h","-"},
            {"j","+"},{"k","("},{"l",")"},
            {"z","↩"},{"x","✂"},{"c","⧉"},{"v","⎘"},{"b",";"},{"n","!"},{"m","?"}
        };
        for (String[] p : en) HINTS_EN.put(p[0], p[1]);
        for (String[] p : bn) HINTS_BN.put(p[0], p[1]);
    }

    private static final int PANEL_NONE = 0, PANEL_CUSTOMIZE = 1, PANEL_EMOJI = 2,
            PANEL_CURSOR = 3, PANEL_CLIPBOARD = 4;
    private int panel = PANEL_NONE;

    private boolean banglaMode = false;
    private boolean symbolsMode = false;
    private boolean numpadMode = false;
    private boolean autoNumpad = false;
    private boolean featureBarOpen = false;
    private boolean symbols2 = false;
    private boolean shift = false;
    private boolean capsLock = false;
    private long lastShiftTap = 0;

    private AvroParser avro;
    private final StringBuilder roman = new StringBuilder();

    private InputFrame rootFrame;
    private RootLayout root;
    private LinearLayout toolbarIcons;
    private TextView statusText;
    private KeyView micKey;
    private TextView popup;
    private final List<KeyView> letterKeys = new ArrayList<>();
    private final List<KeyView> allKeys = new ArrayList<>();
    private final List<KeyView> specialKeys = new ArrayList<>();
    private KeyView specialPendingKey;
    private int specialPointerId = -1;
    private final Deque<String> undoStack = new ArrayDeque<>();
    private final Deque<String> redoStack = new ArrayDeque<>();

    // prefs
    private Vibrator vibrator;
    private boolean hapticEnabled = true;
    private int hapticStrength = 50;
    private boolean showNumberRow = true;
    private boolean showHints = true;
    private boolean keyPopup = true;
    private boolean emojiRow = false;
    private boolean oneHanded = false;
    private boolean floating = false;
    private int theme = 0; // 0 black (reference), 1 dark, 2 light
    private int heightScale = 100;

    private volatile boolean recording = false;
    private volatile boolean voiceBusy = false;
    private long nativeModel = 0;
    private String nativeModelLang = null;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Typeface emojiTypeface;
    private boolean emojiFontDownloading = false;
    private boolean autoCap = true;
    private boolean showSuggestions = true;
    private boolean keySound = false;
    private AudioManager audioManager;
    private final List<String> dictionary = new ArrayList<>();
    private LinearLayout suggestionRow;
    private long lastSpaceTime = 0;
    private boolean swipeEn = true;
    private boolean swipeBn = true;
    private final List<String> dictionaryBn = new ArrayList<>();
    private TrailView trailView;
    private int emojiTab = 0;
    private final List<String> emojiCatNames = new ArrayList<>();
    private final List<List<String>> emojiCats = new ArrayList<>();
    // swipe tracking
    private KeyView swipePendingKey;
    private StringBuilder swipeSeq;
    private float swipeDownX, swipeDownY;
    private boolean swipeActive = false;
    private boolean swipeLongFired = false;
    private Runnable swipeLongRunnable;
    private final List<float[]> swipePoints = new ArrayList<>();
    private int swipePointerId = -1;
    private static final String EMOJI_FONT_URL =
            "https://fonts.gstatic.com/s/notocoloremoji/v50/Yq6P-KqIXTD0t4D9z1ESnKM3-HpFab4.ttf";

    @Override
    public void onCreate() {
        super.onCreate();
        try { avro = new AvroParser(this); } catch (Exception e) { avro = null; }
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        loadPrefs();
        loadEmojiFont();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    getAssets().open("words_en.txt"), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) dictionary.add(line);
            }
            reader.close();
            BufferedReader readerBn = new BufferedReader(new InputStreamReader(
                    getAssets().open("words_bn_roman.txt"), "UTF-8"));
            while ((line = readerBn.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) dictionaryBn.add(line);
            }
            readerBn.close();
        } catch (Exception ignored) {}
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.addPrimaryClipChangedListener(new ClipboardManager.OnPrimaryClipChangedListener() {
                public void onPrimaryClipChanged() { captureClipboard(); }
            });
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("moral_keyboard", MODE_PRIVATE);
    }

    private void loadPrefs() {
        SharedPreferences p = prefs();
        hapticEnabled = p.getBoolean("haptic_enabled", true);
        hapticStrength = p.getInt("haptic_strength", 50);
        showNumberRow = p.getBoolean("show_number_row", true);
        showHints = p.getBoolean("show_hints", true);
        keyPopup = p.getBoolean("key_popup", true);
        emojiRow = p.getBoolean("emoji_row", false);
        oneHanded = p.getBoolean("one_handed", false);
        floating = p.getBoolean("floating", false);
        theme = p.getInt("theme", 0);
        heightScale = p.getInt("height_scale", 100);
        autoCap = p.getBoolean("auto_cap", true);
        showSuggestions = p.getBoolean("show_suggestions", true);
        keySound = p.getBoolean("key_sound", false);
        swipeEn = p.getBoolean("swipe_en", true);
        swipeBn = p.getBoolean("swipe_bn", true);
        applyTheme();
    }

    private void applyTheme() {
        if (theme == 2) { // light
            bgColor = Color.parseColor("#E9EBEF");
            keyBg = Color.WHITE;
            keyBgSpecial = Color.parseColor("#D6DAE1");
            keyBgPressed = Color.parseColor("#BFC6D1");
            keyText = Color.parseColor("#14161A");
            keyBorder = Color.parseColor("#C9CED8");
            muted = Color.parseColor("#6B7280");
        } else if (theme == 1) { // dark gray
            bgColor = Color.parseColor("#17191D");
            keyBg = Color.parseColor("#2B2F36");
            keyBgSpecial = Color.parseColor("#21242A");
            keyBgPressed = Color.parseColor("#3D434E");
            keyText = Color.parseColor("#F2F4F7");
            keyBorder = Color.parseColor("#343943");
            muted = Color.parseColor("#9AA3AF");
        } else { // black, like reference
            bgColor = Color.BLACK;
            keyBg = Color.parseColor("#262626");
            keyBgSpecial = Color.parseColor("#262626");
            keyBgPressed = Color.parseColor("#3D3D3D");
            keyText = Color.WHITE;
            keyBorder = Color.parseColor("#3A3A3A");
            muted = Color.parseColor("#A8A8A8");
        }
    }

    private void haptic() { haptic(0); }

    private void haptic(int level) {
        if (keySound && audioManager != null) {
            try {
                audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.6f);
            } catch (Exception ignored) {}
        }
        if (!hapticEnabled || hapticStrength <= 0 || vibrator == null) return;
        long duration = 5 + (long) (hapticStrength * 0.35f) + level * 18;
        int amplitude = Math.min(255, 40 + (int) (hapticStrength * 2.15f) + level * 35);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude));
            } else {
                vibrator.vibrate(duration);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public View onCreateInputView() {
        rootFrame = new InputFrame();
        root = new RootLayout();
        root.setOrientation(LinearLayout.VERTICAL);
        rootFrame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        popup = new TextView(this);
        popup.setTextColor(Color.WHITE);
        popup.setTextSize(26);
        popup.setGravity(Gravity.CENTER);
        GradientDrawable pd = new GradientDrawable();
        pd.setColor(Color.parseColor("#3D434E"));
        pd.setCornerRadius(dp(10));
        popup.setBackground(pd);
        popup.setVisibility(View.GONE);
        rootFrame.addView(popup, new FrameLayout.LayoutParams(dp(56), dp(64)));
        trailView = new TrailView();
        trailView.setVisibility(View.GONE);
        rootFrame.addView(trailView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        buildKeyboard();
        return rootFrame;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        loadPrefs();
        roman.setLength(0);
        shift = false; capsLock = false;
        panel = PANEL_NONE;
        int inputClass = info != null
                ? info.inputType & android.text.InputType.TYPE_MASK_CLASS : 0;
        boolean numberField = inputClass == android.text.InputType.TYPE_CLASS_NUMBER
                || inputClass == android.text.InputType.TYPE_CLASS_PHONE
                || inputClass == android.text.InputType.TYPE_CLASS_DATETIME;
        if (numberField) {
            numpadMode = true;
            autoNumpad = true;
        } else if (autoNumpad) {
            numpadMode = false;
            autoNumpad = false;
        }
        captureClipboard();
        if (root != null) buildKeyboard();
        maybeAutoCap();
        if (showSuggestions && !isPasswordField() && panel == PANEL_NONE && !numpadMode) {
            if (banglaMode) showAvroNextWords(); else updateSuggestions();
        }
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        if (recording) stopVoice();
        commitRoman();
        super.onFinishInputView(finishingInput);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int keyH(int base) {
        return dp(Math.round(base * heightScale / 100f));
    }

    // ---------- key view with typing animation ----------

    class KeyView extends View {
        String label;
        String hint;
        String icon; // toolbar icon type, or null
        int bg = -1; // -1 = theme keyBg
        int textColor = -1;
        float textSizeSp = 22;
        boolean circle = false;
        Typeface typeface;
        boolean noBorder = false;
        Runnable action;
        Runnable longAction;
        boolean repeat = false;
        boolean isSpace = false;
        boolean tapOnly = false; // fire on UP only if finger didn't scroll (emoji grid)
        int hapticLevel = 0;
        float downY = 0;
        boolean pressed = false;
        boolean longFired = false;
        boolean swiped = false;
        float downX = 0;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Handler handler = new Handler(Looper.getMainLooper());
        Runnable repeatRunnable;
        Runnable longRunnable;

        KeyView(String label) {
            super(KeyboardService.this);
            this.label = label;
        }

        void setLabel(String l) { label = l; invalidate(); }

        @Override
        protected void onDraw(Canvas canvas) {
            int fill = pressed ? keyBgPressed : (bg != -1 ? bg : keyBg);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            float inset = dp(3);
            if (circle) {
                float r = Math.min(getWidth(), getHeight()) / 2f - dp(2);
                canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, paint);
                if (!noBorder) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(1));
                    paint.setColor(keyBorder);
                    canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            } else {
                RectF rect = new RectF(inset, dp(4), getWidth() - inset, getHeight() - dp(4));
                canvas.drawRoundRect(rect, dp(13), dp(13), paint);
                if (!noBorder) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(1));
                    paint.setColor(keyBorder);
                    canvas.drawRoundRect(rect, dp(13), dp(13), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            float density = getResources().getDisplayMetrics().density;
            int tc = textColor != -1 ? textColor : keyText;
            if (icon != null) {
                drawIcon(canvas, tc, density);
            } else if (label != null && !label.isEmpty()) {
                paint.setColor(tc);
                paint.setTypeface(typeface);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(textSizeSp * density);
                Paint.FontMetrics fm = paint.getFontMetrics();
                float y = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
                canvas.drawText(label, getWidth() / 2f, y, paint);
            }
            if (hint != null && !hint.isEmpty() && showHints) {
                paint.setColor(muted);
                paint.setTextSize(12 * density);
                paint.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(hint, getWidth() - dp(8), dp(18), paint);
            }
        }

        private void drawIcon(Canvas canvas, int tc, float density) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setColor(tc);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            float s = 11 * density; // half-size
            if (icon.equals("mic")) {
                if (recording) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(ACCENT);
                    canvas.drawRect(cx - s * 0.55f, cy - s * 0.55f, cx + s * 0.55f, cy + s * 0.55f, paint);
                    return;
                }
                paint.setStyle(Paint.Style.FILL);
                RectF mic = new RectF(cx - s * 0.38f, cy - s, cx + s * 0.38f, cy + s * 0.25f);
                canvas.drawRoundRect(mic, s * 0.38f, s * 0.38f, paint);
                paint.setStyle(Paint.Style.STROKE);
                RectF arc = new RectF(cx - s * 0.75f, cy - s * 0.55f, cx + s * 0.75f, cy + s * 0.75f);
                canvas.drawArc(arc, 0, 180, false, paint);
                canvas.drawLine(cx, cy + s * 0.75f, cx, cy + s * 1.15f, paint);
                canvas.drawLine(cx - s * 0.5f, cy + s * 1.15f, cx + s * 0.5f, cy + s * 1.15f, paint);
            } else if (icon.equals("gear")) {
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    canvas.drawLine(cx + (float) Math.cos(a) * s * 0.72f,
                            cy + (float) Math.sin(a) * s * 0.72f,
                            cx + (float) Math.cos(a) * s * 1.05f,
                            cy + (float) Math.sin(a) * s * 1.05f, paint);
                }
                canvas.drawCircle(cx, cy, s * 0.72f, paint);
                canvas.drawCircle(cx, cy, s * 0.3f, paint);
            } else if (icon.equals("emoji")) {
                canvas.drawCircle(cx, cy, s, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx - s * 0.38f, cy - s * 0.3f, s * 0.13f, paint);
                canvas.drawCircle(cx + s * 0.38f, cy - s * 0.3f, s * 0.13f, paint);
                paint.setStyle(Paint.Style.STROKE);
                RectF smile = new RectF(cx - s * 0.55f, cy - s * 0.25f, cx + s * 0.55f, cy + s * 0.65f);
                canvas.drawArc(smile, 15, 150, false, paint);
            } else if (icon.equals("cursor")) {
                canvas.drawLine(cx, cy - s, cx, cy + s, paint);
                canvas.drawLine(cx - s * 0.35f, cy - s, cx + s * 0.35f, cy - s, paint);
                canvas.drawLine(cx - s * 0.35f, cy + s, cx + s * 0.35f, cy + s, paint);
                Path left = new Path();
                left.moveTo(cx - s * 1.25f, cy);
                left.lineTo(cx - s * 0.7f, cy - s * 0.45f);
                left.lineTo(cx - s * 0.7f, cy + s * 0.45f);
                left.close();
                Path right = new Path();
                right.moveTo(cx + s * 1.25f, cy);
                right.lineTo(cx + s * 0.7f, cy - s * 0.45f);
                right.lineTo(cx + s * 0.7f, cy + s * 0.45f);
                right.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(left, paint);
                canvas.drawPath(right, paint);
            } else if (icon.equals("grid")) {
                paint.setStyle(Paint.Style.FILL);
                for (int r = 0; r < 4; r++) {
                    for (int c = 0; c < 3; c++) {
                        float x = cx + (c - 1) * s * 0.72f;
                        float y = cy + (r - 1.5f) * s * 0.62f;
                        canvas.drawCircle(x, y, s * 0.16f, paint);
                    }
                }
            } else if (icon.equals("clipboard")) {
                RectF board = new RectF(cx - s * 0.75f, cy - s * 0.85f, cx + s * 0.75f, cy + s);
                canvas.drawRoundRect(board, s * 0.18f, s * 0.18f, paint);
                paint.setStyle(Paint.Style.FILL);
                RectF clip = new RectF(cx - s * 0.38f, cy - s * 1.15f, cx + s * 0.38f, cy - s * 0.62f);
                canvas.drawRoundRect(clip, s * 0.15f, s * 0.15f, paint);
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - s * 0.45f, cy - s * 0.25f, cx + s * 0.45f, cy - s * 0.25f, paint);
                canvas.drawLine(cx - s * 0.45f, cy + s * 0.18f, cx + s * 0.45f, cy + s * 0.18f, paint);
                canvas.drawLine(cx - s * 0.45f, cy + s * 0.6f, cx + s * 0.2f, cy + s * 0.6f, paint);
            } else if (icon.equals("numpad")) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(numpadMode ? 0xFFF5C518 : keyText);
                paint.setTextSize(dp(15));
                paint.setFakeBoldText(true);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("123", cx, cy + dp(5), paint);
                paint.setFakeBoldText(false);
            } else if (icon.equals("lang")) {
                // shield with ব
                Path shield = new Path();
                shield.moveTo(cx - s * 0.85f, cy - s);
                shield.lineTo(cx + s * 0.85f, cy - s);
                shield.lineTo(cx + s * 0.85f, cy + s * 0.25f);
                shield.quadTo(cx + s * 0.85f, cy + s * 0.9f, cx, cy + s * 1.2f);
                shield.quadTo(cx - s * 0.85f, cy + s * 0.9f, cx - s * 0.85f, cy + s * 0.25f);
                shield.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(shield, paint);
                paint.setColor(bgColor);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(17 * density);
                Paint.FontMetrics fm = paint.getFontMetrics();
                canvas.drawText("ব", cx, cy - (fm.ascent + fm.descent) / 2f - s * 0.1f, paint);
            } else if (icon.equals("back")) {
                canvas.drawLine(cx + s * 0.7f, cy, cx - s * 0.7f, cy, paint);
                canvas.drawLine(cx - s * 0.7f, cy, cx - s * 0.15f, cy - s * 0.55f, paint);
                canvas.drawLine(cx - s * 0.7f, cy, cx - s * 0.15f, cy + s * 0.55f, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_DOWN:
                    pressed = true; longFired = false; swiped = false;
                    downX = e.getX();
                    downY = e.getY();
                    if (tapOnly) {
                        invalidate();
                        return true;
                    }
                    invalidate();
                    haptic(hapticLevel);
                    // typing animation: quick shrink
                    animate().scaleX(0.92f).scaleY(0.92f).setDuration(55).start();
                    if (keyPopup && label != null && label.length() <= 2 && !isSpace) {
                        showPopup(this);
                    }
                    if (repeat) {
                        if (action != null) action.run();
                        repeatRunnable = new Runnable() {
                            public void run() {
                                if (action != null) action.run();
                                handler.postDelayed(this, 55);
                            }
                        };
                        handler.postDelayed(repeatRunnable, 380);
                    } else if (isSpace) {
                        // tap = space, swipe = switch language
                    } else if (longAction != null) {
                        longRunnable = new Runnable() {
                            public void run() {
                                longFired = true;
                                haptic(1);
                                longAction.run();
                            }
                        };
                        handler.postDelayed(longRunnable, 230);
                    } else if (action != null) {
                        action.run();
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (tapOnly) {
                        if (Math.hypot(e.getX() - downX, e.getY() - downY) > dp(14)) {
                            pressed = false;
                            invalidate();
                        }
                        return true;
                    }
                    if (isSpace && !swiped && Math.abs(e.getX() - downX) > dp(72)) {
                        swiped = true;
                        haptic();
                        toggleLanguage();
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pressed = false;
                    invalidate();
                    animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                    if (repeatRunnable != null) handler.removeCallbacks(repeatRunnable);
                    if (longRunnable != null) handler.removeCallbacks(longRunnable);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP
                            || e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) {
                        if (tapOnly) {
                            if (Math.hypot(e.getX() - downX, e.getY() - downY) <= dp(14)
                                    && action != null) {
                                haptic();
                                animate().scaleX(0.92f).scaleY(0.92f).setDuration(55)
                                        .withEndAction(new Runnable() {
                                            public void run() {
                                                animate().scaleX(1f).scaleY(1f)
                                                        .setDuration(90).start();
                                            }
                                        }).start();
                                action.run();
                            }
                        } else if (isSpace && !swiped && action != null) action.run();
                        else if (longAction != null && !longFired && action != null) action.run();
                    }
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }

    private void showPopup(KeyView key) {
        if (popup == null || rootFrame == null) return;
        popup.setText(key.label);
        int[] keyLoc = new int[2];
        int[] frameLoc = new int[2];
        key.getLocationOnScreen(keyLoc);
        rootFrame.getLocationOnScreen(frameLoc);
        int x = keyLoc[0] - frameLoc[0] + key.getWidth() / 2 - dp(28);
        int y = keyLoc[1] - frameLoc[1] - dp(70);
        if (y < 0) y = 0;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) popup.getLayoutParams();
        lp.leftMargin = x;
        lp.topMargin = y;
        popup.setLayoutParams(lp);
        popup.setVisibility(View.VISIBLE);
        popup.setAlpha(1f);
        popup.animate().cancel();
        popup.animate().alpha(0f).setStartDelay(140).setDuration(160)
                .withEndAction(new Runnable() {
                    public void run() { popup.setVisibility(View.GONE); }
                }).start();
    }

    private KeyView key(String label, float weight, int heightDp) {
        KeyView k = new KeyView(label);
        allKeys.add(k);
        k.setLayoutParams(new LinearLayout.LayoutParams(0, keyH(heightDp), weight));
        return k;
    }

    // ---------- layout ----------

    private void buildKeyboard() {
        applyTheme();
        root.removeAllViews();
        letterKeys.clear();
        allKeys.clear();
        specialKeys.clear();
        root.setBackgroundColor(bgColor);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int padL = dp(5), padR = dp(5), padB = dp(6);
        if (oneHanded) padR += (int) (screenW * 0.18f);
        if (floating) { padL += (int) (screenW * 0.10f); padB = dp(36); }
        root.setPadding(padL, dp(2), padR, padB);

        buildToolbar();

        if (panel == PANEL_CUSTOMIZE) { buildCustomizePanel(); return; }
        if (panel == PANEL_EMOJI) { buildEmojiPanel(); return; }
        if (panel == PANEL_CURSOR) { buildCursorPanel(); return; }
        if (panel == PANEL_CLIPBOARD) { buildClipboardPanel(); return; }
        if (numpadMode) { buildNumpad(); return; }

        if (emojiRow) {
            LinearLayout row = newRow();
            for (String em : new String[]{"😀","😂","❤️","👍","🙏","😢","😮","😡","🎉","🔥"}) {
                row.addView(emojiKey(em, 44));
            }
            root.addView(row);
        }

        if (showNumberRow) {
            LinearLayout numRow = newRow();
            String[] digits = banglaMode
                    ? new String[]{"১","২","৩","৪","৫","৬","৭","৮","৯","০"}
                    : new String[]{"1","2","3","4","5","6","7","8","9","0"};
            for (final String d : digits) {
                KeyView k = key(d, 1f, 52);
                k.action = new Runnable() { public void run() { onDigit(d); } };
                numRow.addView(k);
            }
            root.addView(numRow);
        }

        if (symbolsMode) {
            if (!symbols2) {
                addSymbolRow(new String[]{"@","#","৳","_","&","-","+","(",")","/"});
                addSymbolRow(new String[]{"*","\"", "'",":",";","!","?","<",">","="});
            } else {
                addSymbolRow(new String[]{"~","`","|","•","√","π","÷","×","§","∆"});
                addSymbolRow(new String[]{"£","€","$","¢","^","°","\\","{","}","[","]"});
            }
            LinearLayout row = newRow();
            KeyView page = key(symbols2 ? "1/2" : "2/2", 1.5f, 56);
            page.bg = keyBgSpecial; page.textSizeSp = 15;
            page.action = new Runnable() {
                public void run() { symbols2 = !symbols2; buildKeyboard(); }
            };
            row.addView(page);
            for (String s : new String[]{"%", "©", "®", "™", "✓", "…", "—"}) {
                row.addView(symbolKey(s));
            }
            row.addView(backspaceKey());
            root.addView(row);
        } else {
            addLetterRow(new String[]{"q","w","e","r","t","y","u","i","o","p"}, false);
            addLetterRow(new String[]{"a","s","d","f","g","h","j","k","l"}, true);
            LinearLayout row = newRow();
            KeyView shiftKey = key(capsLock ? "⇪" : "⇧", 1.5f, 56);
            shiftKey.bg = keyBgSpecial;
            shiftKey.hapticLevel = 2;
            specialKeys.add(shiftKey);
            shiftKey.action = new Runnable() { public void run() { onShift(); } };
            row.addView(shiftKey);
            for (String s : new String[]{"z","x","c","v","b","n","m"}) {
                row.addView(letterKey(s));
            }
            row.addView(backspaceKey());
            root.addView(row);
        }

        // bottom row, exact reference placement:
        // ?123 (circle) | comma | space | dot/dari | enter (yellow circle)
        LinearLayout bottom = newRow();
        KeyView sym = key(symbolsMode ? "ABC" : (banglaMode ? "?১২৩" : "?123"), 1.35f, 60);
        sym.circle = true;
        sym.textSizeSp = 17;
        sym.action = new Runnable() {
            public void run() {
                commitRoman();
                symbolsMode = !symbolsMode; symbols2 = false;
                buildKeyboard();
            }
        };
        specialKeys.add(sym);
        bottom.addView(sym);

        KeyView comma = key(",", 0.85f, 60);
        comma.textSizeSp = 22;
        comma.action = new Runnable() { public void run() { onPunctuation(","); } };
        specialKeys.add(comma);
        bottom.addView(comma);

        KeyView space = key(banglaMode ? "অভ্র ফোনেটিক" : "English", 4.6f, 60);
        space.isSpace = true;
        space.hapticLevel = 1;
        space.textSizeSp = 17;
        space.action = new Runnable() { public void run() { onSpace(); } };
        specialKeys.add(space);
        bottom.addView(space);

        final String dot = banglaMode ? "।" : ".";
        KeyView dotKey = key(dot, 0.85f, 60);
        dotKey.textSizeSp = 22;
        dotKey.action = new Runnable() { public void run() { onPunctuation(dot); } };
        specialKeys.add(dotKey);
        bottom.addView(dotKey);

        KeyView enter = key("←", 1.35f, 60);
        enter.circle = true;
        enter.hapticLevel = 1;
        enter.noBorder = true;
        enter.bg = ENTER_BG;
        enter.textColor = Color.BLACK;
        enter.textSizeSp = 24;
        enter.action = new Runnable() { public void run() { onEnter(); } };
        enter.longAction = new Runnable() { public void run() { openEmojiPanel(); } };
        specialKeys.add(enter);
        bottom.addView(enter);
        root.addView(bottom);
    }

    /** Gboard-style numeric keypad. */
    private void buildNumpad() {
        String[][] rows = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
        };
        String[] side = {"-", ".", ","};
        for (int r = 0; r < 3; r++) {
            LinearLayout row = newRow();
            for (final String d : rows[r]) {
                KeyView k = key(d, 1f, 64);
                k.textSizeSp = 26;
                k.action = new Runnable() { public void run() { commitTracked(d); } };
                row.addView(k);
            }
            if (r == 0) {
                row.addView(backspaceKey());
            } else {
                final String sym = side[r];
                KeyView k = key(sym, 0.9f, 64);
                k.textSizeSp = 24;
                if (".".equals(sym)) k.hint = ",";
                k.action = new Runnable() { public void run() { commitTracked(sym); } };
                if (".".equals(sym)) {
                    k.longAction = new Runnable() {
                        public void run() { commitTracked(","); }
                    };
                }
                row.addView(k);
            }
            root.addView(row);
        }
        LinearLayout bottom = newRow();
        KeyView abc = key("ABC", 0.9f, 64);
        abc.textSizeSp = 17;
        abc.action = new Runnable() {
            public void run() { numpadMode = false; autoNumpad = false; buildKeyboard(); }
        };
        bottom.addView(abc);
        KeyView plus = key("+", 1f, 64);
        plus.textSizeSp = 24;
        plus.hint = "#";
        plus.action = new Runnable() { public void run() { commitTracked("+"); } };
        plus.longAction = new Runnable() { public void run() { commitTracked("#"); } };
        bottom.addView(plus);
        KeyView zero = key("0", 1f, 64);
        zero.textSizeSp = 26;
        zero.hint = "*";
        zero.action = new Runnable() { public void run() { commitTracked("0"); } };
        zero.longAction = new Runnable() { public void run() { commitTracked("*"); } };
        bottom.addView(zero);
        KeyView enter = key("←", 0.9f, 64);
        enter.circle = true;
        enter.bg = ENTER_BG;
        enter.textColor = Color.BLACK; enter.noBorder = true;
        enter.hapticLevel = 1;
        enter.action = new Runnable() { public void run() { onEnter(); } };
        bottom.addView(enter);
        root.addView(bottom);
    }

    private void buildToolbar() {
        LinearLayout bar = newRow();
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));

        // Dedicated button, always visible at the far left: › opens the
        // feature bar, ‹ returns to suggestions.
        TextView toggle = new TextView(this);
        toggle.setText(featureBarOpen ? "‹" : "›");
        toggle.setTextColor(0xFF000000);
        toggle.setTextSize(24);
        toggle.setTypeface(null, android.graphics.Typeface.BOLD);
        toggle.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable circle =
                new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(ENTER_BG);
        toggle.setBackground(circle);
        LinearLayout.LayoutParams toggleLp =
                new LinearLayout.LayoutParams(dp(40), dp(40));
        toggleLp.gravity = Gravity.CENTER_VERTICAL;
        toggleLp.setMargins(dp(2), 0, dp(4), 0);
        toggle.setLayoutParams(toggleLp);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                featureBarOpen = !featureBarOpen;
                panel = PANEL_NONE;
                buildKeyboard();
                if (!featureBarOpen) {
                    if (banglaMode && roman.length() > 0) showAvroSuggestions();
                    else if (banglaMode) showAvroNextWords();
                    else updateSuggestions();
                }
            }
        });
        bar.addView(toggle);

        toolbarIcons = newRow();
        toolbarIcons.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));

        if (panel != PANEL_NONE) {
            toolbarIcons.addView(toolbarKey("back", new Runnable() {
                public void run() { panel = PANEL_NONE; buildKeyboard(); }
            }));
        }
        toolbarIcons.addView(toolbarKey("emoji", new Runnable() {
            public void run() { openEmojiPanel(); }
        }));
        toolbarIcons.addView(toolbarKey("numpad", new Runnable() {
            public void run() {
                numpadMode = !numpadMode;
                autoNumpad = false;
                panel = PANEL_NONE;
                buildKeyboard();
            }
        }));
        toolbarIcons.addView(toolbarKey("cursor", new Runnable() {
            public void run() { featureBarOpen = false; panel = PANEL_CURSOR; buildKeyboard(); }
        }));
        toolbarIcons.addView(toolbarKey("grid", new Runnable() {
            public void run() { featureBarOpen = false; panel = PANEL_CUSTOMIZE; buildKeyboard(); }
        }));
        toolbarIcons.addView(toolbarKey("clipboard", new Runnable() {
            public void run() { featureBarOpen = false; panel = PANEL_CLIPBOARD; buildKeyboard(); }
        }));
        toolbarIcons.addView(toolbarKey("gear", new Runnable() {
            public void run() { featureBarOpen = false; panel = PANEL_CUSTOMIZE; buildKeyboard(); }
        }));
        bar.addView(toolbarIcons);

        suggestionRow = newRow();
        suggestionRow.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
        suggestionRow.setVisibility(View.GONE);
        bar.addView(suggestionRow);

        statusText = new TextView(this);
        statusText.setTextColor(keyText);
        statusText.setTextSize(16);
        statusText.setSingleLine(true);
        statusText.setGravity(Gravity.CENTER_VERTICAL);
        statusText.setPadding(dp(10), 0, dp(6), 0);
        statusText.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
        statusText.setVisibility(View.GONE);
        bar.addView(statusText);

        micKey = new KeyView("");
        allKeys.add(micKey);
        micKey.icon = "mic";
        micKey.circle = true;
        micKey.noBorder = true;
        micKey.bg = keyBg;
        micKey.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        micKey.action = new Runnable() { public void run() { onMic(); } };
        bar.addView(micKey);

        root.addView(bar);
    }

    private KeyView toolbarKey(String icon, Runnable action) {
        KeyView k = new KeyView("");
        allKeys.add(k);
        k.icon = icon;
        k.bg = bgColor;
        k.noBorder = true;
        k.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
        k.action = action;
        return k;
    }

    // ---------- panels ----------

    private void buildCustomizePanel() {
        TextView hint = new TextView(this);
        hint.setText("Hold and drag to customize");
        hint.setTextColor(muted);
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(4), 0, dp(8));
        root.addView(hint);

        addTileRow(new Object[][]{
            {"⤢", "Resize " + heightScale + "%", false, new Runnable() {
                public void run() {
                    heightScale = heightScale >= 120 ? 90 : heightScale + 10;
                    prefs().edit().putInt("height_scale", heightScale).apply();
                    buildKeyboard();
                }}},
            {"▭", "Floating", floating, new Runnable() {
                public void run() {
                    floating = !floating;
                    prefs().edit().putBoolean("floating", floating).apply();
                    buildKeyboard();
                }}},
            {"123", "Number row", showNumberRow, new Runnable() {
                public void run() {
                    showNumberRow = !showNumberRow;
                    prefs().edit().putBoolean("show_number_row", showNumberRow).apply();
                    buildKeyboard();
                }}},
            {"A", "Key hints", showHints, new Runnable() {
                public void run() {
                    showHints = !showHints;
                    prefs().edit().putBoolean("show_hints", showHints).apply();
                    buildKeyboard();
                }}},
        });
        addTileRow(new Object[][]{
            {"à", "Key popup", keyPopup, new Runnable() {
                public void run() {
                    keyPopup = !keyPopup;
                    prefs().edit().putBoolean("key_popup", keyPopup).apply();
                    buildKeyboard();
                }}},
            {"▯", "One-handed", oneHanded, new Runnable() {
                public void run() {
                    oneHanded = !oneHanded;
                    prefs().edit().putBoolean("one_handed", oneHanded).apply();
                    buildKeyboard();
                }}},
            {"◐", "Theme", theme != 0, new Runnable() {
                public void run() {
                    theme = (theme + 1) % 3;
                    prefs().edit().putInt("theme", theme).apply();
                    buildKeyboard();
                }}},
            {"⌨", "Traditional", false, new Runnable() {
                public void run() { setStrip("Traditional layout — coming soon"); }
            }},
        });
        addTileRow(new Object[][]{
            {"↩", "Undo", false, new Runnable() { public void run() { undo(); } }},
            {"↪", "Redo", false, new Runnable() { public void run() { redo(); } }},
            {"☺", "Emoji row", emojiRow, new Runnable() {
                public void run() {
                    emojiRow = !emojiRow;
                    prefs().edit().putBoolean("emoji_row", emojiRow).apply();
                    buildKeyboard();
                }}},
            {"⤴", "Share", false, new Runnable() {
                public void run() {
                    Intent share = new Intent(Intent.ACTION_SEND);
                    share.setType("text/plain");
                    share.putExtra(Intent.EXTRA_TEXT,
                            "Morals Keyboard — Avro + English keyboard with offline TinyASR voice typing");
                    share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(Intent.createChooser(share, "Share Morals Keyboard")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }}},
        });

        // vibration quick control, same pref as app settings
        LinearLayout vibRow = newRow();
        vibRow.setPadding(dp(6), dp(10), dp(6), dp(4));
        TextView vibLabel = new TextView(this);
        vibLabel.setText("Vibration " + (hapticEnabled ? hapticStrength + "%" : "off"));
        vibLabel.setTextColor(keyText);
        vibLabel.setTextSize(15);
        vibLabel.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 2f));
        vibLabel.setGravity(Gravity.CENTER_VERTICAL);
        vibRow.addView(vibLabel);
        KeyView minus = key("−", 1f, 48);
        minus.action = new Runnable() {
            public void run() { setHapticStrength(hapticStrength - 10); }
        };
        vibRow.addView(minus);
        KeyView plus = key("+", 1f, 48);
        plus.action = new Runnable() {
            public void run() { setHapticStrength(hapticStrength + 10); }
        };
        vibRow.addView(plus);
        KeyView toggle = key(hapticEnabled ? "On" : "Off", 1f, 48);
        toggle.textSizeSp = 15;
        toggle.action = new Runnable() {
            public void run() {
                hapticEnabled = !hapticEnabled;
                prefs().edit().putBoolean("haptic_enabled", hapticEnabled).apply();
                buildKeyboard();
            }
        };
        vibRow.addView(toggle);
        root.addView(vibRow);

        LinearLayout toggleRow = newRow();
        toggleRow.setPadding(dp(6), dp(2), dp(6), dp(6));
        toggleRow.addView(toggleKey("Auto-cap " + (autoCap ? "on" : "off"), new Runnable() {
            public void run() {
                autoCap = !autoCap;
                prefs().edit().putBoolean("auto_cap", autoCap).apply();
                buildKeyboard();
            }
        }));
        toggleRow.addView(toggleKey("Suggestions " + (showSuggestions ? "on" : "off"), new Runnable() {
            public void run() {
                showSuggestions = !showSuggestions;
                prefs().edit().putBoolean("show_suggestions", showSuggestions).apply();
                buildKeyboard();
            }
        }));
        toggleRow.addView(toggleKey("Key sound " + (keySound ? "on" : "off"), new Runnable() {
            public void run() {
                keySound = !keySound;
                prefs().edit().putBoolean("key_sound", keySound).apply();
                buildKeyboard();
            }
        }));
        root.addView(toggleRow);

        LinearLayout swipeRow = newRow();
        swipeRow.setPadding(dp(6), dp(2), dp(6), dp(6));
        swipeRow.addView(toggleKey("Swipe English " + (swipeEn ? "on" : "off"), new Runnable() {
            public void run() {
                swipeEn = !swipeEn;
                prefs().edit().putBoolean("swipe_en", swipeEn).apply();
                buildKeyboard();
            }
        }));
        swipeRow.addView(toggleKey("Swipe Banglish " + (swipeBn ? "on" : "off"), new Runnable() {
            public void run() {
                swipeBn = !swipeBn;
                prefs().edit().putBoolean("swipe_bn", swipeBn).apply();
                buildKeyboard();
            }
        }));
        root.addView(swipeRow);
    }

    private void setHapticStrength(int v) {
        hapticStrength = Math.max(0, Math.min(100, v));
        prefs().edit().putInt("haptic_strength", hapticStrength).apply();
        haptic();
        buildKeyboard();
    }

    private KeyView toggleKey(String label, Runnable action) {
        KeyView k = key(label, 1f, 46);
        k.textSizeSp = 13;
        k.action = action;
        return k;
    }

    private void addTileRow(Object[][] tiles) {
        LinearLayout row = newRow();
        for (Object[] t : tiles) {
            final String icon = (String) t[0];
            final String label = (String) t[1];
            final boolean active = (Boolean) t[2];
            final Runnable action = (Runnable) t[3];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            KeyView tile = new KeyView(icon);
            tile.textSizeSp = icon.length() > 1 ? 15 : 24;
            tile.bg = keyBgSpecial;
            if (active) tile.textColor = TILE_ACTIVE;
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(66));
            tlp.setMargins(dp(5), dp(5), dp(5), dp(2));
            tile.setLayoutParams(tlp);
            tile.action = action;
            // yellow outline for active tiles via foreground drawable
            if (active) {
                GradientDrawable outline = new GradientDrawable();
                outline.setColor(Color.TRANSPARENT);
                outline.setCornerRadius(dp(13));
                outline.setStroke(dp(2), TILE_ACTIVE);
                tile.setForeground(outline);
            }
            cell.addView(tile);
            TextView tv = new TextView(this);
            tv.setText(label);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(active ? TILE_ACTIVE : keyText);
            tv.setPadding(0, dp(2), 0, dp(8));
            cell.addView(tv);
            row.addView(cell);
        }
        root.addView(row);
    }

    private void openEmojiPanel() {
        panel = PANEL_EMOJI;
        buildKeyboard();
        ensureEmojiFont();
    }

    private File emojiFontFile() {
        return new File(getFilesDir(), "NotoColorEmoji.ttf");
    }

    private void loadEmojiFont() {
        try {
            File f = emojiFontFile();
            if (f.exists() && f.length() > 1000000) {
                emojiTypeface = Typeface.createFromFile(f);
            }
        } catch (Exception ignored) {}
    }

    /** Google's emoji artwork (Noto Color Emoji), downloaded once like the voice models. */
    private void ensureEmojiFont() {
        if (emojiTypeface != null || emojiFontDownloading) return;
        emojiFontDownloading = true;
        setStrip("⬇ Downloading Google emoji font (~25 MB, once)…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(EMOJI_FONT_URL).openConnection();
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(60000);
                    InputStream in = conn.getInputStream();
                    File tmp = new File(getFilesDir(), "emoji-font.tmp");
                    FileOutputStream out = new FileOutputStream(tmp);
                    byte[] buf = new byte[65536];
                    long total = conn.getContentLength();
                    long done = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (total > 0 && done % (1024 * 1024) < 65536) {
                            setStrip("⬇ Google emoji font  " + (done * 100 / total) + "%");
                        }
                    }
                    out.close();
                    in.close();
                    if (!tmp.renameTo(emojiFontFile())) throw new Exception("Could not save font");
                    loadEmojiFont();
                    ui.post(new Runnable() {
                        public void run() {
                            clearStrip();
                            if (panel == PANEL_EMOJI) buildKeyboard();
                        }
                    });
                } catch (final Exception e) {
                    setStripTemp("⚠ Emoji font download failed — using phone emojis");
                } finally {
                    emojiFontDownloading = false;
                }
            }
        }, "emoji-font").start();
    }

    private void countEmojiUse(String emoji) {
        try {
            JSONObject counts = new JSONObject(prefs().getString("emoji_counts", "{}"));
            counts.put(emoji, counts.optInt(emoji, 0) + 1);
            prefs().edit().putString("emoji_counts", counts.toString()).apply();
        } catch (Exception ignored) {}
    }

    private List<String> frequentEmojis() {
        List<String> result = new ArrayList<>();
        try {
            JSONObject counts = new JSONObject(prefs().getString("emoji_counts", "{}"));
            List<String> keys = new ArrayList<>();
            Iterator<String> it = counts.keys();
            while (it.hasNext()) keys.add(it.next());
            Collections.sort(keys, new Comparator<String>() {
                public int compare(String a, String b) {
                    return counts.optInt(b, 0) - counts.optInt(a, 0);
                }
            });
            for (String k : keys) {
                if (result.size() >= 8) break;
                result.add(k);
            }
        } catch (Exception ignored) {}
        String[] defaults = {"😂","❤️","😍","👍","😭","🙏","😊","🔥"};
        for (String d : defaults) {
            if (result.size() >= 8) break;
            if (!result.contains(d)) result.add(d);
        }
        return result;
    }

    private void loadEmojiCategories() {
        if (!emojiCats.isEmpty()) return;
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    getAssets().open("emoji_categories.txt"), "UTF-8"));
            String line;
            List<String> current = null;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("CAT\t")) {
                    emojiCatNames.add(line.substring(4));
                    current = new ArrayList<>();
                    emojiCats.add(current);
                } else if (current != null && !line.trim().isEmpty()) {
                    for (String em : line.trim().split(" ")) {
                        if (!em.isEmpty()) current.add(em);
                    }
                }
            }
            reader.close();
        } catch (Exception ignored) {}
    }

    private List<String> frequentEmojisAll() {
        List<String> result = new ArrayList<>();
        try {
            final JSONObject counts = new JSONObject(prefs().getString("emoji_counts", "{}"));
            List<String> keys = new ArrayList<>();
            Iterator<String> it = counts.keys();
            while (it.hasNext()) keys.add(it.next());
            Collections.sort(keys, new Comparator<String>() {
                public int compare(String a, String b) {
                    return counts.optInt(b, 0) - counts.optInt(a, 0);
                }
            });
            for (String k : keys) {
                if (result.size() >= 64) break;
                result.add(k);
            }
        } catch (Exception ignored) {}
        String[] defaults = {"😂","❤️","😍","👍","😭","🙏","😊","🔥","😀","🥰",
                "😎","🤣","😢","😡","🎉","💯","👀","🫡","🌸","⭐"};
        for (String d : defaults) {
            if (!result.contains(d)) result.add(d);
        }
        return result;
    }

    private void buildEmojiPanel() {
        loadEmojiCategories();
        // category tabs like Gboard: frequently used, smileys, people, animals,
        // food, travel, activities, objects, symbols, flags
        String[] tabIcons = {"🕘","😀","🧑","🐶","🍔","🚗","⚽","💡","🔣","🏳️"};
        LinearLayout tabRow = newRow();
        tabRow.setPadding(dp(4), dp(2), dp(4), dp(2));
        for (int i = 0; i < tabIcons.length; i++) {
            final int tab = i;
            KeyView tabKey = key(tabIcons[i], 1f, 46);
            tabKey.typeface = emojiTypeface;
            tabKey.textSizeSp = 21;
            tabKey.tapOnly = true;
            if (emojiTab == i) {
                tabKey.bg = keyBgPressed;
            } else {
                tabKey.bg = bgColor;
                tabKey.noBorder = true;
            }
            tabKey.action = new Runnable() {
                public void run() {
                    emojiTab = tab;
                    buildKeyboard();
                }
            };
            tabRow.addView(tabKey);
        }
        root.addView(tabRow);

        List<String> emojis;
        if (emojiTab == 0 || emojiCats.isEmpty()) {
            emojis = frequentEmojisAll();
        } else {
            int idx = Math.min(emojiTab - 1, emojiCats.size() - 1);
            emojis = emojiCats.get(idx);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(248)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col);
        for (int i = 0; i < emojis.size(); i += 8) {
            LinearLayout row = newRow();
            for (int j = i; j < Math.min(i + 8, emojis.size()); j++) {
                row.addView(emojiKey(emojis.get(j), 52));
            }
            // pad short last row so keys keep their size
            for (int j = Math.min(i + 8, emojis.size()); j < i + 8; j++) {
                KeyView spacer = key("", 1f, 52);
                spacer.bg = bgColor;
                spacer.noBorder = true;
                row.addView(spacer);
            }
            col.addView(row);
        }
        root.addView(scroll);

        // bottom bar: back to letters, space, delete (hold to keep deleting)
        LinearLayout bar = newRow();
        bar.setPadding(dp(4), dp(2), dp(4), dp(4));
        KeyView abc = key("ABC", 1.2f, 54);
        abc.textSizeSp = 16;
        abc.action = new Runnable() {
            public void run() { panel = PANEL_NONE; buildKeyboard(); }
        };
        bar.addView(abc);
        KeyView space = key(banglaMode ? "অভ্র ফোনেটিক" : "English", 3.4f, 54);
        space.isSpace = true;
        space.hapticLevel = 1;
        space.textSizeSp = 16;
        space.action = new Runnable() { public void run() { onSpace(); } };
        bar.addView(space);
        KeyView delete = key("⌫", 1.6f, 54);
        delete.bg = keyBgSpecial;
        delete.hapticLevel = 1;
        delete.repeat = true;
        delete.action = new Runnable() { public void run() { onBackspace(); } };
        bar.addView(delete);
        root.addView(bar);
    }

    private KeyView emojiKey(final String emoji, int heightDp) {
        KeyView k = key(emoji, 1f, heightDp);
        k.bg = bgColor;
        k.noBorder = true;
        k.textSizeSp = 26;
        k.typeface = emojiTypeface;
        k.tapOnly = true;
        k.action = new Runnable() {
            public void run() {
                commitRoman();
                commitTracked(emoji);
                countEmojiUse(emoji);
            }
        };
        return k;
    }

    private void buildCursorPanel() {
        LinearLayout row1 = newRow();
        row1.addView(cursorKey("◀", KeyEvent.KEYCODE_DPAD_LEFT));
        row1.addView(cursorKey("▶", KeyEvent.KEYCODE_DPAD_RIGHT));
        row1.addView(cursorKey("▲", KeyEvent.KEYCODE_DPAD_UP));
        row1.addView(cursorKey("▼", KeyEvent.KEYCODE_DPAD_DOWN));
        root.addView(row1);
        LinearLayout row2 = newRow();
        row2.addView(editKey("Select all", android.R.id.selectAll));
        row2.addView(editKey("Copy", android.R.id.copy));
        row2.addView(editKey("Paste", android.R.id.paste));
        row2.addView(editKey("Cut", android.R.id.cut));
        root.addView(row2);
        LinearLayout row3 = newRow();
        KeyView home = key("⏮ Start", 1f, 56);
        home.textSizeSp = 15;
        home.action = new Runnable() {
            public void run() { sendDownUpKeyEvents(KeyEvent.KEYCODE_MOVE_HOME); }
        };
        row3.addView(home);
        KeyView end = key("End ⏭", 1f, 56);
        end.textSizeSp = 15;
        end.action = new Runnable() {
            public void run() { sendDownUpKeyEvents(KeyEvent.KEYCODE_MOVE_END); }
        };
        row3.addView(end);
        row3.addView(backspaceKey());
        root.addView(row3);
    }

    private KeyView cursorKey(String label, final int keyCode) {
        KeyView k = key(label, 1f, 56);
        k.repeat = true;
        k.action = new Runnable() {
            public void run() { sendDownUpKeyEvents(keyCode); }
        };
        return k;
    }

    private KeyView editKey(String label, final int actionId) {
        KeyView k = key(label, 1f, 56);
        k.textSizeSp = 15;
        k.action = new Runnable() {
            public void run() {
                InputConnection c = ic();
                if (c != null) c.performContextMenuAction(actionId);
            }
        };
        return k;
    }

    // ---------- clipboard history (last 20) ----------

    private List<String> clipboardHistory() {
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs().getString("clipboard_history", "[]"));
            for (int i = 0; i < arr.length(); i++) list.add(arr.getString(i));
        } catch (Exception ignored) {}
        return list;
    }

    private void saveClipboardHistory(List<String> list) {
        JSONArray arr = new JSONArray();
        for (String t : list) arr.put(t);
        prefs().edit().putString("clipboard_history", arr.toString()).apply();
    }

    private void captureClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            if (clip.getDescription() != null
                    && clip.getDescription().hasMimeType("image/png")) return;
            CharSequence cs = clip.getItemAt(0).coerceToText(this);
            if (cs == null) return;
            String text = cs.toString();
            if (text.trim().isEmpty()) return;
            List<String> history = clipboardHistory();
            if (!history.isEmpty() && history.get(0).equals(text)) return;
            history.remove(text);
            history.add(0, text);
            while (history.size() > 20) history.remove(history.size() - 1);
            saveClipboardHistory(history);
        } catch (Exception ignored) {}
    }

    private void buildClipboardPanel() {
        captureClipboard();

        LinearLayout topRow = newRow();
        topRow.setPadding(dp(6), dp(6), dp(6), dp(2));
        KeyView shot = key("📸 Screenshot to clipboard", 2.2f, 52);
        shot.textSizeSp = 15;
        shot.action = new Runnable() { public void run() { screenshotToClipboard(); } };
        topRow.addView(shot);
        KeyView clear = key("Clear history", 1f, 52);
        clear.textSizeSp = 14;
        clear.action = new Runnable() {
            public void run() {
                saveClipboardHistory(new ArrayList<String>());
                buildKeyboard();
            }
        };
        topRow.addView(clear);
        root.addView(topRow);

        List<String> history = clipboardHistory();
        if (history.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No copied text yet.\nYour last 20 copies will show here — tap one to paste.");
            empty.setTextColor(muted);
            empty.setTextSize(16);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(36), dp(20), dp(36));
            root.addView(empty);
            return;
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(280)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), dp(4), dp(8), dp(8));
        scroll.addView(col);
        for (final String text : history) {
            TextView entry = new TextView(this);
            entry.setText(text.length() > 140 ? text.substring(0, 140) + "…" : text);
            entry.setTextColor(keyText);
            entry.setTextSize(15);
            entry.setMaxLines(3);
            entry.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable bgd = new GradientDrawable();
            bgd.setColor(keyBg);
            bgd.setCornerRadius(dp(13));
            bgd.setStroke(dp(1), keyBorder);
            entry.setBackground(bgd);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, dp(4));
            entry.setLayoutParams(lp);
            entry.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    commitRoman();
                    commitTracked(text);
                    panel = PANEL_NONE;
                    buildKeyboard();
                }
            });
            entry.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    List<String> h = clipboardHistory();
                    h.remove(text);
                    saveClipboardHistory(h);
                    buildKeyboard();
                    return true;
                }
            });
            col.addView(entry);
        }
        root.addView(scroll);
        TextView hint = new TextView(this);
        hint.setText("Tap to paste · long-press to remove");
        hint.setTextColor(muted);
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(2), 0, dp(4));
        root.addView(hint);
    }

    /** Capture the screen (keyboard hidden) and put the image on the clipboard. */
    private void screenshotToClipboard() {
        final ScreenshotService service = ScreenshotService.instance;
        if (service == null) {
            setStripTemp("📸 One-time setup needed — opening settings…");
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("screenshot_setup", true);
            startActivity(i);
            return;
        }
        requestHideSelf(0);
        ui.postDelayed(new Runnable() {
            public void run() {
                service.capture(new ScreenshotService.Callback() {
                    public void onBitmap(final Bitmap bitmap) {
                        new Thread(new Runnable() {
                            public void run() {
                                try {
                                    File dir = new File(getFilesDir(), "screenshots");
                                    if (!dir.exists()) dir.mkdirs();
                                    String name = "shot_" + System.currentTimeMillis() + ".png";
                                    File file = new File(dir, name);
                                    FileOutputStream out = new FileOutputStream(file);
                                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                                    out.close();
                                    final Uri uri = Uri.parse("content://"
                                            + ScreenshotProvider.AUTHORITY + "/" + name);
                                    ui.post(new Runnable() {
                                        public void run() {
                                            ClipboardManager cm = (ClipboardManager)
                                                    getSystemService(Context.CLIPBOARD_SERVICE);
                                            if (cm != null) {
                                                cm.setPrimaryClip(ClipData.newUri(
                                                        getContentResolver(), "screenshot", uri));
                                            }
                                            requestShowSelf(0);
                                            panel = PANEL_NONE;
                                            buildKeyboard();
                                            setStripTemp("📸 Screenshot copied — paste it in the chat");
                                        }
                                    });
                                } catch (final Exception e) {
                                    ui.post(new Runnable() {
                                        public void run() {
                                            requestShowSelf(0);
                                            setStripTemp("⚠ Screenshot failed: " + e.getMessage());
                                        }
                                    });
                                }
                            }
                        }).start();
                    }

                    public void onError(final String message) {
                        ui.post(new Runnable() {
                            public void run() {
                                requestShowSelf(0);
                                setStripTemp("⚠ " + message);
                            }
                        });
                    }
                });
            }
        }, 450);
    }

    // ---------- rows / keys ----------

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        return row;
    }

    private void addLetterRow(String[] keys, boolean indent) {
        LinearLayout row = newRow();
        if (indent) row.setPadding(dp(18), 0, dp(18), 0);
        for (String k : keys) row.addView(letterKey(k));
        root.addView(row);
    }

    private void addSymbolRow(String[] keys) {
        LinearLayout row = newRow();
        for (String k : keys) row.addView(symbolKey(k));
        root.addView(row);
    }

    private KeyView letterKey(final String letter) {
        KeyView k = key((shift || capsLock) ? letter.toUpperCase() : letter, 1f, 56);
        k.hint = (banglaMode ? HINTS_BN : HINTS_EN).get(letter);
        k.setTag(letter);
        letterKeys.add(k);
        k.action = new Runnable() { public void run() { onLetter(letter); } };
        final String hint = k.hint;
        if (letter.equals("c")) {
            k.longAction = new Runnable() { public void run() { copyAll(); } };
        } else if (letter.equals("x")) {
            k.longAction = new Runnable() { public void run() { cutAll(); } };
        } else if (letter.equals("a")) {
            k.longAction = new Runnable() { public void run() { selectAllText(); } };
        } else if (letter.equals("z")) {
            k.longAction = new Runnable() { public void run() { undo(); } };
        } else if (letter.equals("v")) {
            k.longAction = new Runnable() { public void run() { pasteClipboard(); } };
        } else if (hint != null) {
            k.longAction = new Runnable() { public void run() { onHint(hint); } };
        }
        return k;
    }

    private KeyView symbolKey(final String symbol) {
        KeyView k = key(symbol, 1f, 56);
        k.textSizeSp = 19;
        k.action = new Runnable() { public void run() { onSymbol(symbol); } };
        return k;
    }

    private KeyView backspaceKey() {
        KeyView k = key("⌫", 1.5f, 56);
        k.bg = keyBgSpecial;
        k.hapticLevel = 1;
        specialKeys.add(k);
        k.repeat = true;
        k.action = new Runnable() { public void run() { onBackspace(); } };
        return k;
    }

    private void refreshLetterLabels() {
        for (KeyView k : letterKeys) {
            String letter = (String) k.getTag();
            if (letter != null) k.setLabel((shift || capsLock) ? letter.toUpperCase() : letter);
        }
    }

    // ---------- typing ----------

    private InputConnection ic() { return getCurrentInputConnection(); }

    private void commitTracked(String text) {
        InputConnection c = ic();
        if (c == null || text == null || text.isEmpty()) return;
        c.commitText(text, 1);
        undoStack.push(text);
        if (undoStack.size() > 50) undoStack.removeLast();
        redoStack.clear();
    }

    private void undo() {
        if (undoStack.isEmpty()) { setStrip("Nothing to undo"); return; }
        String chunk = undoStack.pop();
        InputConnection c = ic();
        if (c != null) c.deleteSurroundingText(chunk.length(), 0);
        redoStack.push(chunk);
    }

    private void redo() {
        if (redoStack.isEmpty()) { setStrip("Nothing to redo"); return; }
        String chunk = redoStack.pop();
        InputConnection c = ic();
        if (c != null) c.commitText(chunk, 1);
        undoStack.push(chunk);
    }

    private void onLetter(String letter) {
        if (recording) return;
        boolean upper = shift || capsLock;
        String ch = upper ? letter.toUpperCase() : letter;
        if (shift && !capsLock) { shift = false; refreshLetterLabels(); }
        if (banglaMode) {
            roman.append(ch);
            updateComposing();
        } else {
            commitTracked(ch);
            updateSuggestions();
        }
    }

    private void onHint(String hint) {
        if (recording) return;
        if (banglaMode && roman.length() > 0) {
            onPunctuation(hint);
        } else {
            commitTracked(hint);
        }
    }

    /** Long-press C: copy all text in the field. */
    private void copyAll() {
        if (recording) return;
        commitRoman();
        InputConnection c = ic();
        if (c == null) return;
        boolean selected = c.performContextMenuAction(android.R.id.selectAll);
        boolean copied = selected && c.performContextMenuAction(android.R.id.copy);
        if (copied) {
            // collapse selection to the end so the next keypress doesn't replace everything
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT);
            setStripTemp("⧉ Copied all text");
            ui.postDelayed(new Runnable() {
                public void run() { captureClipboard(); }
            }, 300);
        } else {
            setStripTemp("Nothing to copy");
        }
    }

    /** Long-press X: cut all text. */
    private void cutAll() {
        if (recording) return;
        commitRoman();
        InputConnection c = ic();
        if (c == null) return;
        boolean selected = c.performContextMenuAction(android.R.id.selectAll);
        boolean cut = selected && c.performContextMenuAction(android.R.id.cut);
        if (cut) {
            setStripTemp("✂ Cut all text");
            ui.postDelayed(new Runnable() {
                public void run() { captureClipboard(); }
            }, 300);
        } else {
            setStripTemp("Nothing to cut");
        }
    }

    /** Long-press A: select all text. */
    private void selectAllText() {
        if (recording) return;
        commitRoman();
        InputConnection c = ic();
        if (c != null && c.performContextMenuAction(android.R.id.selectAll)) {
            setStripTemp("☐ Selected all text");
        }
    }

    /** Long-press V: paste clipboard. */
    private void pasteClipboard() {
        if (recording) return;
        commitRoman();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        String text = null;
        if (cm != null && cm.hasPrimaryClip()) {
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence cs = clip.getItemAt(0).coerceToText(this);
                if (cs != null) text = cs.toString();
            }
        }
        if (text != null && !text.isEmpty()) {
            commitTracked(text);
            setStripTemp("⎘ Pasted");
        } else {
            InputConnection c = ic();
            if (c == null || !c.performContextMenuAction(android.R.id.paste)) {
                setStripTemp("Clipboard is empty");
            } else {
                setStripTemp("⎘ Pasted");
            }
        }
    }

    private void onSymbol(String symbol) {
        if (recording) return;
        commitRoman();
        commitTracked(symbol);
    }

    private void onDigit(String digit) {
        if (recording) return;
        if (banglaMode && roman.length() > 0) {
            commitTracked(converted() + digit);
            roman.setLength(0);
            clearStrip();
        } else {
            commitTracked(digit);
        }
    }

    private void onShift() {
        long now = System.currentTimeMillis();
        if (now - lastShiftTap < 350) {
            capsLock = !capsLock;
            shift = false;
        } else if (capsLock) {
            capsLock = false; shift = false;
        } else {
            shift = !shift;
        }
        lastShiftTap = now;
        buildKeyboard();
    }

    private void onSpace() {
        if (recording) return;
        if (!banglaMode) {
            String typed = currentPartialWord();
            if (typed.length() >= 3 && !isPasswordField()) {
                learnWord(false, typed.toLowerCase(), 1);
            }
        }
        if (banglaMode && roman.length() > 0) {
            learnWord(true, roman.toString().toLowerCase(), 1);
            commitTracked(converted() + " ");
            roman.setLength(0);
            clearStrip();
        } else if (!banglaMode && doubleSpacePeriod()) {
            // handled inside
        } else {
            commitTracked(" ");
        }
        maybeAutoCap();
        // Gboard keeps suggestions up after a word: show next-word predictions.
        if (showSuggestions && !isPasswordField()) {
            if (banglaMode) showAvroNextWords(); else updateSuggestions();
        } else {
            hideSuggestions();
        }
    }

    /** Double-tap space in English becomes ". " like Gboard. */
    private boolean doubleSpacePeriod() {
        long now = System.currentTimeMillis();
        boolean quick = now - lastSpaceTime < 400;
        lastSpaceTime = now;
        if (!quick || isPasswordField()) return false;
        InputConnection c = ic();
        if (c == null) return false;
        CharSequence before = c.getTextBeforeCursor(2, 0);
        if (before == null || before.length() < 2) return false;
        String text = before.toString();
        if (text.charAt(1) == ' ' && Character.isLetterOrDigit(text.charAt(0))) {
            c.deleteSurroundingText(1, 0);
            commitTracked(". ");
            lastSpaceTime = 0;
            return true;
        }
        return false;
    }

    private void onPunctuation(String p) {
        if (recording) return;
        if (banglaMode && roman.length() > 0) {
            commitTracked(converted() + p);
            roman.setLength(0);
            hideSuggestions();
            clearStrip();
        } else {
            commitTracked(p);
        }
    }

    private void onBackspace() {
        if (recording) return;
        InputConnection c = ic();
        if (c == null) return;
        if (banglaMode && roman.length() > 0) {
            roman.deleteCharAt(roman.length() - 1);
            if (roman.length() == 0) {
                c.finishComposingText();
                hideSuggestions();
                clearStrip();
            } else {
                updateComposing();
            }
        } else {
            // delete a whole grapheme so emojis (surrogate pairs / ZWJ) go in one tap
            int deleteCount = 1;
            CharSequence before = c.getTextBeforeCursor(32, 0);
            if (before != null && before.length() > 0) {
                java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance();
                it.setText(before.toString());
                int end = it.last();
                int start = it.previous();
                if (start != java.text.BreakIterator.DONE && end > start) {
                    deleteCount = end - start;
                }
            }
            c.deleteSurroundingText(deleteCount, 0);
            if (!banglaMode) updateSuggestions();
        }
    }

    private void onEnter() {
        if (recording) { stopVoice(); return; }
        commitRoman();
        InputConnection c = ic();
        if (c == null) return;
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei != null ? (ei.imeOptions & EditorInfo.IME_MASK_ACTION) : 0;
        if (action != 0 && action != EditorInfo.IME_ACTION_NONE
                && (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            c.performEditorAction(action);
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
        hideSuggestions();
        ui.postDelayed(new Runnable() {
            public void run() { maybeAutoCap(); }
        }, 60);
    }

    private void toggleLanguage() {
        if (recording) return;
        commitRoman();
        banglaMode = !banglaMode;
        symbolsMode = false;
        panel = PANEL_NONE;
        buildKeyboard();
    }

    private String converted() {
        return avro != null ? avro.parse(roman.toString()) : roman.toString();
    }

    private void updateComposing() {
        InputConnection c = ic();
        String conv = converted();
        if (c != null) c.setComposingText(conv, 1);
        if (showSuggestions && !isPasswordField() && !featureBarOpen) {
            showAvroSuggestions();
        } else {
            setStrip(roman.toString() + "  →  " + conv);
        }
    }

    /** Avro suggestions: first the exact roman as typed (English), then Bangla
     *  words — e.g. typing "ami" shows: ami | আমি | আমরা */
    private void showAvroSuggestions() {
        final String typed = roman.toString();
        if (typed.isEmpty()) { hideSuggestions(); return; }
        String lower = typed.toLowerCase();
        JSONObject learned = learnedCounts(true);
        List<Object[]> scored = new ArrayList<>();
        List<String> candidates = new ArrayList<>(dictionaryBn);
        Iterator<String> it = learned.keys();
        while (it.hasNext()) {
            String w = it.next();
            if (!candidates.contains(w)) candidates.add(w);
        }
        for (int rank = 0; rank < candidates.size(); rank++) {
            String word = candidates.get(rank);
            String wl = word.toLowerCase();
            int prefix = 0;
            while (prefix < Math.min(wl.length(), lower.length())
                    && wl.charAt(prefix) == lower.charAt(prefix)) prefix++;
            if (prefix < Math.min(2, lower.length())) continue;
            double score = prefix * 10.0 - rank / 200.0
                    + learned.optInt(wl, 0) * 5.0;
            if (wl.equals(lower)) score += 100;
            scored.add(new Object[]{score, word});
        }
        Collections.sort(scored, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Double.compare((Double) b[0], (Double) a[0]);
            }
        });
        // build display list: exact roman first, then up to 3 Bangla words
        final List<String> displays = new ArrayList<>();
        final List<String> romanWords = new ArrayList<>();
        displays.add(typed);
        romanWords.add(null); // null = commit exact roman
        String exactConv = converted();
        for (Object[] entry : scored) {
            if (displays.size() >= 4) break;
            String word = (String) entry[1];
            String conv = avro != null ? avro.parse(word) : word;
            if (!displays.contains(conv)) {
                displays.add(conv);
                romanWords.add(word);
            }
        }
        if (displays.size() < 2 || !displays.contains(exactConv)) {
            // always include the exact conversion of what was typed
            if (!displays.contains(exactConv)) {
                displays.add(Math.min(1, displays.size()), exactConv);
                romanWords.add(Math.min(1, romanWords.size()), typed);
            }
        }
        ui.post(new Runnable() {
            public void run() {
                if (suggestionRow == null || toolbarIcons == null) return;
                suggestionRow.removeAllViews();
                for (int i = 0; i < displays.size(); i++) {
                    final String display = displays.get(i);
                    final String romanWord = romanWords.get(i);
                    TextView tv = new TextView(KeyboardService.this);
                    tv.setText(display);
                    tv.setTextColor(i == 0 ? muted : keyText);
                    tv.setTextSize(17);
                    tv.setGravity(Gravity.CENTER);
                    tv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
                    tv.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            roman.setLength(0);
                            commitTracked(display + " ");
                            if (romanWord != null) {
                                learnWord(true, romanWord.toLowerCase(), 2);
                            }
                            clearStrip();
                            showAvroNextWords();
                        }
                    });
                    suggestionRow.addView(tv);
                }
                toolbarIcons.setVisibility(View.GONE);
                if (statusText != null) statusText.setVisibility(View.GONE);
                suggestionRow.setVisibility(View.VISIBLE);
            }
        });
    }

    private void commitRoman() {
        if (roman.length() == 0) return;
        commitTracked(converted());
        roman.setLength(0);
    }

    /** Status/preview replaces toolbar icons (mic stays), like a suggestion strip. */
    private void setStrip(final String text) {
        ui.post(new Runnable() {
            public void run() {
                if (statusText == null || toolbarIcons == null) return;
                statusText.setText(text);
                statusText.setVisibility(View.VISIBLE);
                toolbarIcons.setVisibility(View.GONE);
                if (suggestionRow != null) suggestionRow.setVisibility(View.GONE);
            }
        });
    }

    private void setStripTemp(final String text) {
        setStrip(text);
        ui.postDelayed(new Runnable() {
            public void run() {
                if (statusText != null && text.equals(statusText.getText().toString())) {
                    clearStrip();
                }
            }
        }, 1600);
    }

    private void clearStrip() {
        ui.post(new Runnable() {
            public void run() {
                if (statusText == null || toolbarIcons == null) return;
                statusText.setVisibility(View.GONE);
                toolbarIcons.setVisibility(View.VISIBLE);
            }
        });
    }

    // ---------- basic features: suggestions, auto-cap ----------

    private boolean isPasswordField() {
        EditorInfo ei = getCurrentInputEditorInfo();
        if (ei == null) return false;
        int variation = ei.inputType & android.text.InputType.TYPE_MASK_VARIATION;
        return variation == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }

    private String currentPartialWord() {
        InputConnection c = ic();
        if (c == null) return "";
        CharSequence before = c.getTextBeforeCursor(40, 0);
        if (before == null) return "";
        String text = before.toString();
        int i = text.length();
        while (i > 0 && Character.isLetter(text.charAt(i - 1))) i--;
        return text.substring(i);
    }

    /** Gboard-style suggestions: always on while typing. Exact typed word
     *  first, then completions; after a space, next-word predictions. */
    private void updateSuggestions() {
        if (featureBarOpen) return;
        if (banglaMode || !showSuggestions || panel != PANEL_NONE || isPasswordField()) {
            hideSuggestions();
            return;
        }
        final String partial = currentPartialWord();
        final List<String> displays = new ArrayList<>();
        final boolean replacePartial;
        if (partial.length() == 0) {
            replacePartial = false;
            for (String w : nextWordPredictions()) {
                if (displays.size() >= 4) break;
                if (!displays.contains(w)) displays.add(w);
            }
        } else {
            replacePartial = true;
            String lower = partial.toLowerCase();
            boolean capitalize = Character.isUpperCase(partial.charAt(0));
            displays.add(partial); // exact word as typed, always shown
            JSONObject learned = learnedCounts(false);
            List<Object[]> scored = new ArrayList<>();
            List<String> candidates = new ArrayList<>(dictionary);
            Iterator<String> it = learned.keys();
            while (it.hasNext()) {
                String w = it.next();
                if (!candidates.contains(w)) candidates.add(w);
            }
            for (int rank = 0; rank < candidates.size(); rank++) {
                String word = candidates.get(rank);
                if (word.equals(lower)) continue;
                if (word.startsWith(lower)) {
                    scored.add(new Object[]{rank - learned.optInt(word, 0) * 500, word});
                }
            }
            Collections.sort(scored, new Comparator<Object[]>() {
                public int compare(Object[] a, Object[] b) {
                    return Integer.compare((Integer) a[0], (Integer) b[0]);
                }
            });
            for (Object[] e : scored) {
                if (displays.size() >= 4) break;
                String word = (String) e[1];
                String display = capitalize
                        ? Character.toUpperCase(word.charAt(0)) + word.substring(1)
                        : word;
                if (!displays.contains(display)) displays.add(display);
            }
            // Correctly typed complete word with no completions: still show
            // next-word predictions beside it, like Gboard.
            if (displays.size() < 4 && dictionary.contains(lower)) {
                for (String w : predictionsAfter(lower)) {
                    if (displays.size() >= 4) break;
                    if (!displays.contains(w)) displays.add(w);
                }
            }
        }
        if (displays.isEmpty()) { hideSuggestions(); return; }
        showSuggestionStrip(displays, new SuggestionTap() {
            public void onTap(String display) {
                InputConnection c = ic();
                if (c == null) return;
                if (replacePartial) {
                    String now = currentPartialWord();
                    // Next-word predictions shown beside a complete word insert
                    // after it instead of replacing it.
                    boolean isCompletion = display.toLowerCase()
                            .startsWith(now.toLowerCase());
                    if (isCompletion) {
                        c.deleteSurroundingText(now.length(), 0);
                        commitTracked(display + " ");
                    } else {
                        commitTracked(" " + display + " ");
                    }
                } else {
                    commitTracked(display + " ");
                }
                learnWord(false, display.toLowerCase(), 2);
                maybeAutoCap();
                updateSuggestions();
            }
        });
    }

    interface SuggestionTap { void onTap(String display); }

    /** Dedicated left button: switch between suggestions and feature bar. */
    private TextView featureBarButton() {
        TextView tv = new TextView(this);
        tv.setText("›");
        tv.setTextColor(keyText);
        tv.setTextSize(26);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(52)));
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                featureBarOpen = true;
                buildKeyboard();
            }
        });
        return tv;
    }

    private void showSuggestionStrip(final List<String> displays,
                                     final SuggestionTap tap) {
        ui.post(new Runnable() {
            public void run() {
                if (suggestionRow == null || toolbarIcons == null) return;
                suggestionRow.removeAllViews();
                for (int i = 0; i < displays.size(); i++) {
                    final String display = displays.get(i);
                    TextView tv = new TextView(KeyboardService.this);
                    tv.setText(display);
                    tv.setTextColor(keyText);
                    tv.setTextSize(17);
                    if (i == 0) tv.setTypeface(null, android.graphics.Typeface.BOLD);
                    tv.setGravity(Gravity.CENTER);
                    tv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
                    tv.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) { tap.onTap(display); }
                    });
                    suggestionRow.addView(tv);
                }
                toolbarIcons.setVisibility(View.GONE);
                if (statusText != null) statusText.setVisibility(View.GONE);
                suggestionRow.setVisibility(View.VISIBLE);
            }
        });
    }

    private String lastWordBeforeCursor() {
        InputConnection c = ic();
        if (c == null) return "";
        CharSequence before = c.getTextBeforeCursor(60, 0);
        if (before == null) return "";
        String text = before.toString().trim();
        int i = text.length() - 1;
        while (i >= 0 && (Character.isLetter(text.charAt(i))
                || text.charAt(i) == '\'')) i--;
        return text.substring(i + 1).toLowerCase();
    }

    private List<String> nextWordPredictions() {
        return predictionsAfter(lastWordBeforeCursor());
    }

    private List<String> predictionsAfter(String word) {
        String[][] table = {
            {"i", "am|will|have|don't"},
            {"you", "are|can|will|know"},
            {"thank", "you|you so much|god"},
            {"thanks", "for|a lot|bro"},
            {"good", "morning|night|luck|job"},
            {"how", "are|is|much|many"},
            {"are", "you|we|they"},
            {"what", "is|are|do|time"},
            {"where", "are|is|do"},
            {"when", "are|is|will"},
            {"please", "send|let|help|wait"},
            {"let", "me|us|it"},
            {"going", "to|home|out"},
            {"want", "to|you|it"},
            {"need", "to|you|help"},
            {"will", "be|come|send|call"},
            {"can", "you|we|i"},
            {"do", "you|not|it"},
            {"did", "you|not"},
            {"happy", "birthday|new year"},
            {"see", "you|later|tomorrow"},
            {"call", "me|you|later"},
            {"send", "me|it|the"},
            {"come", "here|home|tomorrow"},
            {"the", "same|best|first|only"},
            {"a", "lot|little|good|new"},
            {"is", "it|that|there|good"},
            {"it", "is|was|will"},
            {"this", "is|will|one"},
            {"that", "is|was|one"},
            {"my", "name|phone|friend|brother"},
            {"your", "name|phone|message"},
            {"of", "the|course|my"},
            {"to", "be|the|you|go"},
            {"in", "the|a|my|dhaka"},
            {"on", "the|my|time"},
            {"for", "you|me|the|that"},
            {"and", "then|also|you|i"},
            {"but", "i|you|it"},
            {"so", "much|good|happy"},
            {"very", "good|much|happy|soon"},
            {"right", "now|here|away"},
            {"tomorrow", "morning|night|i"},
            {"today", "is|i|we"},
            {"now", "i|we|it"},
        };
        List<String> out = new ArrayList<>();
        for (String[] row : table) {
            if (row[0].equals(word)) {
                for (String w : row[1].split("\\|")) out.add(w);
                return out;
            }
        }
        // Frequent starters / learned words as fallback, like Gboard.
        JSONObject learned = learnedCounts(false);
        List<Object[]> scored = new ArrayList<>();
        Iterator<String> it = learned.keys();
        while (it.hasNext()) {
            String w = it.next();
            scored.add(new Object[]{learned.optInt(w, 0), w});
        }
        Collections.sort(scored, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Integer.compare((Integer) b[0], (Integer) a[0]);
            }
        });
        for (Object[] e : scored) {
            if (out.size() >= 4) break;
            out.add((String) e[1]);
        }
        for (String w : new String[]{"the", "i", "you", "and", "thanks"}) {
            if (out.size() >= 4) break;
            if (!out.contains(w)) out.add(w);
        }
        return out;
    }

    /** After a Bangla word, keep showing next-word suggestions like Gboard. */
    private void showAvroNextWords() {
        if (featureBarOpen) return;
        if (!showSuggestions || isPasswordField() || panel != PANEL_NONE) {
            hideSuggestions();
            return;
        }
        String[] common = {"ami", "tumi", "ajke", "ekhon", "bhalo", "dhonnobad",
                "kemon", "ache", "hobe", "kore", "theke", "jonno"};
        JSONObject learned = learnedCounts(true);
        List<Object[]> scored = new ArrayList<>();
        for (int i = 0; i < common.length; i++) {
            scored.add(new Object[]{learned.optInt(common[i], 0) * 10 - i, common[i]});
        }
        Iterator<String> it = learned.keys();
        while (it.hasNext()) {
            String w = it.next();
            boolean known = false;
            for (String cword : common) if (cword.equals(w)) known = true;
            if (!known) scored.add(new Object[]{learned.optInt(w, 0) * 10, w});
        }
        Collections.sort(scored, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Integer.compare((Integer) b[0], (Integer) a[0]);
            }
        });
        final List<String> displays = new ArrayList<>();
        final List<String> romans = new ArrayList<>();
        for (Object[] e : scored) {
            if (displays.size() >= 4) break;
            String word = (String) e[1];
            String conv = avro != null ? avro.parse(word) : word;
            if (!displays.contains(conv)) {
                displays.add(conv);
                romans.add(word);
            }
        }
        showSuggestionStrip(displays, new SuggestionTap() {
            public void onTap(String display) {
                commitTracked(display + " ");
                int idx = displays.indexOf(display);
                if (idx >= 0) learnWord(true, romans.get(idx), 2);
                showAvroNextWords();
            }
        });
    }

    private void hideSuggestions() {
        ui.post(new Runnable() {
            public void run() {
                if (suggestionRow == null) return;
                if (suggestionRow.getVisibility() == View.VISIBLE) {
                    suggestionRow.setVisibility(View.GONE);
                    if (toolbarIcons != null
                            && (statusText == null || statusText.getVisibility() != View.VISIBLE)) {
                        toolbarIcons.setVisibility(View.VISIBLE);
                    }
                }
            }
        });
    }

    private void maybeAutoCap() {
        if (banglaMode || !autoCap || capsLock || isPasswordField()) return;
        InputConnection c = ic();
        if (c == null) return;
        CharSequence before = c.getTextBeforeCursor(3, 0);
        String text = before == null ? "" : before.toString();
        boolean sentenceStart = text.isEmpty()
                || text.endsWith(". ") || text.endsWith("! ") || text.endsWith("? ")
                || text.endsWith("\n");
        if (sentenceStart && !shift) {
            shift = true;
            refreshLetterLabels();
        }
    }

    // ---------- swipe typing ----------

    /** Frame that sizes itself to the keyboard only — overlays (trail/popup)
     *  must not stretch the input window to full screen. */
    class InputFrame extends FrameLayout {
        InputFrame() { super(KeyboardService.this); }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            View keyboard = getChildAt(0);
            if (keyboard == null) {
                super.onMeasure(widthSpec, heightSpec);
                return;
            }
            measureChild(keyboard, widthSpec,
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = keyboard.getMeasuredWidth();
            int h = keyboard.getMeasuredHeight();
            for (int i = 1; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child == trailView) {
                    child.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                } else {
                    measureChild(child, widthSpec, heightSpec);
                }
            }
            setMeasuredDimension(w, h);
        }
    }

    class TrailView extends View {
        final android.graphics.Path path = new android.graphics.Path();
        final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        TrailView() {
            super(KeyboardService.this);
            trailPaint.setStyle(Paint.Style.STROKE);
            trailPaint.setStrokeWidth(dp(4));
            trailPaint.setStrokeCap(Paint.Cap.ROUND);
            trailPaint.setStrokeJoin(Paint.Join.ROUND);
            trailPaint.setColor(Color.parseColor("#B3F7D117"));
        }
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(path, trailPaint);
        }
    }

    class RootLayout extends LinearLayout {
        RootLayout() { super(KeyboardService.this); }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            boolean swipeEnabled = banglaMode ? swipeBn : swipeEn;
            if (!swipeEnabled || panel != PANEL_NONE || symbolsMode || recording) {
                return super.dispatchTouchEvent(e);
            }
            int action = e.getActionMasked();
            int index = e.getActionIndex();
            int pointerId = e.getPointerId(index);
            float rawX = e.getRawX(index);
            float rawY = e.getRawY(index);
            // Special keys (shift/delete/space/comma/enter) get priority with a
            // slightly expanded touch zone, in both English and Avro layouts.
            if (action == MotionEvent.ACTION_DOWN
                    || action == MotionEvent.ACTION_POINTER_DOWN) {
                KeyView special = specialKeyAt(rawX, rawY);
                if (special != null) {
                    if (swipePendingKey != null && !swipeActive) finishPendingTap();
                    specialPendingKey = special;
                    specialPointerId = pointerId;
                    forwardToKey(special, e, rawX, rawY);
                    return true;
                }
            }
            if (specialPendingKey != null && pointerId == specialPointerId) {
                forwardToKey(specialPendingKey, e, rawX, rawY);
                if (action == MotionEvent.ACTION_UP
                        || action == MotionEvent.ACTION_POINTER_UP
                        || action == MotionEvent.ACTION_CANCEL) {
                    specialPendingKey = null;
                    specialPointerId = -1;
                }
                return true;
            }
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    KeyView key = nearestLetterKeyAt(rawX, rawY);
                    if (key == null) return super.dispatchTouchEvent(e);
                    if (swipePendingKey != null) {
                        if (swipeActive) return true; // ignore extra fingers mid-swipe
                        // rollover: fast typing, previous finger still down.
                        // Commit the previous key as a tap, start fresh with this one.
                        finishPendingTap();
                    }
                    swipePointerId = pointerId;
                    swipePendingKey = key;
                    swipeSeq = new StringBuilder();
                    swipeSeq.append((String) key.getTag());
                    swipeDownX = rawX;
                    swipeDownY = rawY;
                    swipeActive = false;
                    swipeLongFired = false;
                    key.pressed = true;
                    key.invalidate();
                    key.animate().scaleX(0.92f).scaleY(0.92f).setDuration(55).start();
                    haptic();
                    swipePoints.clear();
                    swipePoints.add(toFrame(rawX, rawY));
                    if (trailView != null) {
                        trailView.path.reset();
                        float[] p = toFrame(rawX, rawY);
                        trailView.path.moveTo(p[0], p[1]);
                    }
                    swipeLongRunnable = new Runnable() {
                        public void run() {
                            if (!swipeActive && swipePendingKey != null
                                    && swipePendingKey.longAction != null) {
                                swipeLongFired = true;
                                haptic(1);
                                swipePendingKey.longAction.run();
                            }
                        }
                    };
                    ui.postDelayed(swipeLongRunnable, 230);
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (swipePendingKey == null) return super.dispatchTouchEvent(e);
                    int primaryIndex = e.findPointerIndex(swipePointerId);
                    if (primaryIndex < 0) return true;
                    float px = e.getRawX(primaryIndex);
                    float py = e.getRawY(primaryIndex);
                    float dx = px - swipeDownX;
                    float dy = py - swipeDownY;
                    if (!swipeActive && Math.hypot(dx, dy) > dp(30)) {
                        swipeActive = true;
                        if (swipeLongRunnable != null) ui.removeCallbacks(swipeLongRunnable);
                        if (trailView != null) trailView.setVisibility(View.VISIBLE);
                    }
                    if (swipeActive) {
                        swipePoints.add(toFrame(px, py));
                        KeyView key = letterKeyAt(px, py);
                        if (key != null) {
                            String letter = (String) key.getTag();
                            if (swipeSeq.length() == 0
                                    || swipeSeq.charAt(swipeSeq.length() - 1) != letter.charAt(0)) {
                                swipeSeq.append(letter);
                            }
                        }
                        if (trailView != null) {
                            float[] p = toFrame(px, py);
                            trailView.path.lineTo(p[0], p[1]);
                            trailView.invalidate();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (swipePendingKey == null) return super.dispatchTouchEvent(e);
                    if (pointerId != swipePointerId
                            && action != MotionEvent.ACTION_CANCEL) {
                        return true; // a rollover finger lifting; primary still tracked
                    }
                    if (swipeLongRunnable != null) ui.removeCallbacks(swipeLongRunnable);
                    KeyView key = swipePendingKey;
                    boolean wasSwipe = swipeActive;
                    boolean wasLong = swipeLongFired;
                    String seq = swipeSeq != null ? swipeSeq.toString() : "";
                    swipePendingKey = null;
                    swipePointerId = -1;
                    swipeActive = false;
                    key.pressed = false;
                    key.invalidate();
                    key.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                    if (trailView != null) {
                        trailView.setVisibility(View.GONE);
                        trailView.path.reset();
                    }
                    if (action != MotionEvent.ACTION_CANCEL && !wasLong) {
                        if (wasSwipe && seq.length() >= 2) {
                            swipePoints.add(toFrame(rawX, rawY));
                            commitSwipe(seq);
                        } else if (!wasSwipe && key.action != null) {
                            key.action.run();
                        }
                    }
                    return true;
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }

    private KeyView specialKeyAt(float rawX, float rawY) {
        int[] loc = new int[2];
        int expand = dp(10);
        for (KeyView k : specialKeys) {
            k.getLocationOnScreen(loc);
            if (rawX >= loc[0] - expand && rawX <= loc[0] + k.getWidth() + expand
                    && rawY >= loc[1] - expand && rawY <= loc[1] + k.getHeight() + expand) {
                return k;
            }
        }
        return null;
    }

    private void forwardToKey(KeyView key, MotionEvent e, float rawX, float rawY) {
        int[] loc = new int[2];
        key.getLocationOnScreen(loc);
        MotionEvent copy = MotionEvent.obtain(e);
        copy.setLocation(rawX - loc[0], rawY - loc[1]);
        key.onTouchEvent(copy);
        copy.recycle();
    }

    /** Commit the pending letter as a tap (rollover fast typing). */
    private void finishPendingTap() {
        if (swipeLongRunnable != null) ui.removeCallbacks(swipeLongRunnable);
        KeyView key = swipePendingKey;
        boolean wasLong = swipeLongFired;
        swipePendingKey = null;
        swipePointerId = -1;
        swipeActive = false;
        if (key != null) {
            key.pressed = false;
            key.invalidate();
            key.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
            if (!wasLong && key.action != null) key.action.run();
        }
        if (trailView != null) {
            trailView.setVisibility(View.GONE);
            trailView.path.reset();
        }
    }

    /** Nearest letter key to the touch point (proximity correction like Gboard). */
    private KeyView nearestLetterKeyAt(float rawX, float rawY) {
        KeyView exact = letterKeyAt(rawX, rawY);
        if (exact != null) return exact;
        // If the tap is actually on another key (shift, comma, delete, space,
        // enter, numbers...), it belongs to that key — never steal it.
        int[] loc0 = new int[2];
        for (KeyView k : allKeys) {
            if (letterKeys.contains(k)) continue;
            k.getLocationOnScreen(loc0);
            if (rawX >= loc0[0] && rawX <= loc0[0] + k.getWidth()
                    && rawY >= loc0[1] && rawY <= loc0[1] + k.getHeight()) {
                return null;
            }
        }
        KeyView best = null;
        double bestDist = Double.MAX_VALUE;
        int[] loc = new int[2];
        for (KeyView k : letterKeys) {
            k.getLocationOnScreen(loc);
            float cx = loc[0] + k.getWidth() / 2f;
            float cy = loc[1] + k.getHeight() / 2f;
            double dist = Math.hypot(rawX - cx, rawY - cy);
            if (dist < bestDist) {
                bestDist = dist;
                best = k;
            }
        }
        if (best != null && bestDist <= Math.max(best.getWidth(), best.getHeight()) * 0.7) {
            return best;
        }
        return null;
    }

    private float[] toFrame(float rawX, float rawY) {
        int[] loc = new int[2];
        if (rootFrame != null) rootFrame.getLocationOnScreen(loc);
        return new float[]{rawX - loc[0], rawY - loc[1]};
    }

    private KeyView letterKeyAt(float rawX, float rawY) {
        int[] loc = new int[2];
        for (KeyView k : letterKeys) {
            k.getLocationOnScreen(loc);
            if (rawX >= loc[0] && rawX <= loc[0] + k.getWidth()
                    && rawY >= loc[1] && rawY <= loc[1] + k.getHeight()) {
                return k;
            }
        }
        return null;
    }

    private JSONObject learnedCounts(boolean bangla) {
        try {
            return new JSONObject(prefs().getString(
                    bangla ? "swipe_learned_bn" : "swipe_learned_en", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** Learning: words you swipe, pick, or type by hand get easier to swipe next time. */
    private void learnWord(boolean bangla, String word, int weight) {
        if (word == null || word.length() < 2) return;
        try {
            JSONObject counts = learnedCounts(bangla);
            counts.put(word, counts.optInt(word, 0) + weight);
            prefs().edit().putString(
                    bangla ? "swipe_learned_bn" : "swipe_learned_en",
                    counts.toString()).apply();
        } catch (Exception ignored) {}
    }

    private int lcs(String a, String b) {
        int[] dp = new int[b.length() + 1];
        for (int i = 0; i < a.length(); i++) {
            int prev = 0;
            for (int j = 0; j < b.length(); j++) {
                int t = dp[j + 1];
                dp[j + 1] = a.charAt(i) == b.charAt(j)
                        ? prev + 1 : Math.max(dp[j + 1], dp[j]);
                prev = t;
            }
        }
        return dp[b.length()];
    }

    private List<String> decodeSwipe(String seq, boolean bangla) {
        List<String> words = bangla ? dictionaryBn : dictionary;
        JSONObject learned = learnedCounts(bangla);
        List<String> candidates = new ArrayList<>(words);
        Iterator<String> it = learned.keys();
        while (it.hasNext()) {
            String w = it.next();
            if (!candidates.contains(w)) candidates.add(w);
        }
        List<Object[]> scored = new ArrayList<>();
        for (int rank = 0; rank < candidates.size(); rank++) {
            String word = candidates.get(rank);
            String lower = word.toLowerCase();
            if (lower.isEmpty() || lower.charAt(0) != seq.charAt(0)) continue;
            int match = lcs(lower, seq);
            if (match < Math.min(lower.length(), seq.length()) * 0.6) continue;
            double score = match * 2.0
                    - Math.abs(lower.length() - seq.length()) * 0.7
                    - rank / 1500.0
                    + learned.optInt(lower, 0) * 3.0;
            if (lower.charAt(lower.length() - 1) == seq.charAt(seq.length() - 1)) score += 1.5;
            scored.add(new Object[]{score, word});
        }
        Collections.sort(scored, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Double.compare((Double) b[0], (Double) a[0]);
            }
        });
        List<String> result = new ArrayList<>();
        for (Object[] entry : scored) {
            if (result.size() >= 3) break;
            result.add((String) entry[1]);
        }
        return result;
    }

    private List<float[]> resamplePath(List<float[]> pts, int n) {
        List<float[]> out = new ArrayList<>();
        if (pts.isEmpty()) return out;
        if (pts.size() == 1) {
            for (int i = 0; i < n; i++) out.add(pts.get(0));
            return out;
        }
        double[] seg = new double[pts.size() - 1];
        double total = 0;
        for (int i = 0; i < seg.length; i++) {
            seg[i] = Math.hypot(pts.get(i + 1)[0] - pts.get(i)[0],
                    pts.get(i + 1)[1] - pts.get(i)[1]);
            total += seg[i];
        }
        if (total == 0) {
            for (int i = 0; i < n; i++) out.add(pts.get(0));
            return out;
        }
        int idx = 0;
        double acc = 0;
        for (int k = 0; k < n; k++) {
            double target = total * k / (n - 1);
            while (idx < seg.length - 1 && acc + seg[idx] < target) {
                acc += seg[idx];
                idx++;
            }
            double t = seg[idx] == 0 ? 0 : (target - acc) / seg[idx];
            out.add(new float[]{
                    (float) (pts.get(idx)[0] + (pts.get(idx + 1)[0] - pts.get(idx)[0]) * t),
                    (float) (pts.get(idx)[1] + (pts.get(idx + 1)[1] - pts.get(idx)[1]) * t)});
        }
        return out;
    }

    /** Proper glide decoding: match the finger path shape against each word's ideal path. */
    private List<String> decodeSwipePath(boolean bangla) {
        List<String> result = new ArrayList<>();
        if (swipePoints.size() < 3 || letterKeys.isEmpty()) return result;
        java.util.Map<Character, float[]> centers = new java.util.HashMap<>();
        float keyWidth = 0;
        int[] loc = new int[2];
        int[] frameLoc = new int[2];
        if (rootFrame != null) rootFrame.getLocationOnScreen(frameLoc);
        for (KeyView k : letterKeys) {
            String letter = (String) k.getTag();
            if (letter == null) continue;
            k.getLocationOnScreen(loc);
            centers.put(letter.charAt(0), new float[]{
                    loc[0] - frameLoc[0] + k.getWidth() / 2f,
                    loc[1] - frameLoc[1] + k.getHeight() / 2f});
            keyWidth = k.getWidth();
        }
        if (keyWidth == 0) return result;
        List<float[]> path = resamplePath(swipePoints, 24);
        float[] start = swipePoints.get(0);
        float[] end = swipePoints.get(swipePoints.size() - 1);
        List<String> words = bangla ? dictionaryBn : dictionary;
        JSONObject learned = learnedCounts(bangla);
        List<String> candidates = new ArrayList<>(words);
        Iterator<String> it = learned.keys();
        while (it.hasNext()) {
            String w = it.next();
            if (!candidates.contains(w)) candidates.add(w);
        }
        List<Object[]> scored = new ArrayList<>();
        for (int rank = 0; rank < candidates.size(); rank++) {
            String word = candidates.get(rank);
            String lower = word.toLowerCase();
            if (lower.length() < 2) continue;
            boolean ok = true;
            List<float[]> ideal = new ArrayList<>();
            for (int i = 0; i < lower.length(); i++) {
                float[] c = centers.get(lower.charAt(i));
                if (c == null) { ok = false; break; }
                if (ideal.isEmpty() || ideal.get(ideal.size() - 1) != c) ideal.add(c);
            }
            if (!ok || ideal.size() < 2) continue;
            if (Math.hypot(start[0] - ideal.get(0)[0], start[1] - ideal.get(0)[1])
                    > keyWidth * 1.7) continue;
            float[] lastCenter = ideal.get(ideal.size() - 1);
            if (Math.hypot(end[0] - lastCenter[0], end[1] - lastCenter[1])
                    > keyWidth * 1.7) continue;
            List<float[]> idealPath = resamplePath(ideal, 24);
            double mean = 0;
            for (int i = 0; i < 24; i++) {
                mean += Math.hypot(path.get(i)[0] - idealPath.get(i)[0],
                        path.get(i)[1] - idealPath.get(i)[1]);
            }
            mean /= 24;
            if (mean > keyWidth * 1.25) continue;
            double score = -mean / keyWidth * 3.0 - rank / 8000.0
                    + learned.optInt(lower, 0) * 0.35;
            scored.add(new Object[]{score, word});
        }
        Collections.sort(scored, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Double.compare((Double) b[0], (Double) a[0]);
            }
        });
        for (Object[] entry : scored) {
            if (result.size() >= 3) break;
            result.add((String) entry[1]);
        }
        return result;
    }

    private void commitSwipe(String seq) {
        final boolean bangla = banglaMode;
        if (bangla) commitRoman();
        List<String> options = decodeSwipePath(bangla);
        if (options.isEmpty()) options = decodeSwipe(seq, bangla);
        if (options.isEmpty()) {
            // fallback: type the crossed letters (converted for Banglish)
            String fallback = bangla
                    ? (avro != null ? avro.parse(seq) : seq) : seq;
            commitTracked(fallback + " ");
            learnWord(bangla, seq, 1);
            return;
        }
        String best = options.get(0);
        learnWord(bangla, best.toLowerCase(), 1);
        final String committed = swipeDisplay(best, bangla) + " ";
        commitTracked(committed);
        maybeAutoCap();
        showSwipeAlternatives(options, committed, bangla);
    }

    private String swipeDisplay(String word, boolean bangla) {
        if (bangla) {
            return avro != null ? avro.parse(word) : word;
        }
        if (shift || capsLock) {
            if (shift && !capsLock) { shift = false; refreshLetterLabels(); }
            return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        }
        return word;
    }

    private void showSwipeAlternatives(final List<String> options,
                                       final String committed, final boolean bangla) {
        if (options.size() < 2) { hideSuggestions(); return; }
        ui.post(new Runnable() {
            public void run() {
                if (suggestionRow == null || toolbarIcons == null) return;
                suggestionRow.removeAllViews();
                for (final String option : options) {
                    final String display = bangla
                            ? (avro != null ? avro.parse(option) : option) : option;
                    TextView tv = new TextView(KeyboardService.this);
                    tv.setText(display);
                    tv.setTextColor(keyText);
                    tv.setTextSize(17);
                    tv.setGravity(Gravity.CENTER);
                    tv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
                    tv.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            InputConnection c = ic();
                            if (c == null) return;
                            c.deleteSurroundingText(committed.length(), 0);
                            commitTracked(display + " ");
                            learnWord(bangla, option.toLowerCase(), 3);
                            hideSuggestions();
                        }
                    });
                    suggestionRow.addView(tv);
                }
                toolbarIcons.setVisibility(View.GONE);
                if (statusText != null) statusText.setVisibility(View.GONE);
                suggestionRow.setVisibility(View.VISIBLE);
            }
        });
    }

    // ---------- voice (TinyASR) ----------

    private void onMic() {
        if (recording) { stopVoice(); return; }
        if (voiceBusy) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setStrip("🎤 Microphone permission needed — opening settings…");
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("ask_mic", true);
            startActivity(i);
            return;
        }
        commitRoman();
        panel = PANEL_NONE;
        final String lang = banglaMode ? "bn" : "en";
        voiceBusy = true;
        setStrip(TinyAsr.modelsReady(this, lang)
                ? "🎤 Loading " + (lang.equals("bn") ? "Bangla" : "English") + " voice model…"
                : "⬇ First use: downloading voice model (one time)…");
        new Thread(new Runnable() {
            public void run() { voiceSession(lang); }
        }, "tinyasr-voice").start();
    }

    private void stopVoice() {
        recording = false;
    }

    private void voiceSession(final String lang) {
        AudioRecord recorder = null;
        long session = 0;
        final StringBuilder committed = new StringBuilder();
        try {
            TinyAsr.ensureModels(this, lang, new TinyAsr.Progress() {
                public void onProgress(String what, int percent) {
                    setStrip("⬇ Downloading " + what + "  " + percent + "%");
                }
            });
            if (nativeModel == 0 || !lang.equals(nativeModelLang)) {
                if (nativeModel != 0) { TinyAsr.nativeFree(nativeModel); nativeModel = 0; }
                setStrip("🎤 Loading voice model…");
                nativeModel = TinyAsr.nativeLoad(
                        TinyAsr.asrFile(this, lang).getAbsolutePath(),
                        TinyAsr.vadFile(this).getAbsolutePath());
                if (nativeModel == 0) {
                    throw new Exception("Model load failed: " + TinyAsr.nativeLastError());
                }
                nativeModelLang = lang;
            }
            session = TinyAsr.nativeSessionNew(nativeModel, lang);
            if (session == 0) throw new Exception("Session failed: " + TinyAsr.nativeLastError());

            int minBuf = AudioRecord.getMinBufferSize(16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT);
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
                    Math.max(minBuf, 16000 * 4));
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new Exception("Microphone unavailable");
            }
            recorder.startRecording();
            recording = true;
            ui.post(new Runnable() { public void run() { buildKeyboard(); } });
            setStrip("🔴 Listening (" + (lang.equals("bn") ? "বাংলা" : "English") + ") — tap ■ to finish");

            float[] buf = new float[1600];
            while (recording) {
                int n = recorder.read(buf, 0, buf.length, AudioRecord.READ_BLOCKING);
                if (n <= 0) continue;
                float[] chunk = buf;
                if (n != buf.length) {
                    chunk = new float[n];
                    System.arraycopy(buf, 0, chunk, 0, n);
                }
                handleEvents(TinyAsr.nativeSessionPush(session, chunk), committed);
            }
            recorder.stop();
            handleEvents(TinyAsr.nativeSessionFinish(session), committed);

            final String finalText = committed.toString().trim();
            ui.post(new Runnable() {
                public void run() {
                    InputConnection c = ic();
                    if (!finalText.isEmpty()) {
                        commitTracked(finalText + " ");
                    } else if (c != null) {
                        c.finishComposingText();
                    }
                    if (finalText.isEmpty()) setStrip("🎤 Heard nothing — try again");
                    else clearStrip();
                }
            });
        } catch (final Exception e) {
            ui.post(new Runnable() {
                public void run() {
                    InputConnection c = ic();
                    if (c != null) c.finishComposingText();
                    setStrip("⚠ " + e.getMessage());
                }
            });
        } finally {
            recording = false;
            voiceBusy = false;
            if (recorder != null) recorder.release();
            if (session != 0) TinyAsr.nativeSessionFree(session);
            ui.post(new Runnable() {
                public void run() { if (micKey != null) micKey.invalidate(); }
            });
        }
    }

    private void handleEvents(String json, StringBuilder committed) {
        if (json == null || json.isEmpty() || json.equals("[]")) return;
        try {
            JSONArray events = new JSONArray(json);
            String partial = null;
            for (int i = 0; i < events.length(); i++) {
                JSONObject ev = events.getJSONObject(i);
                String type = ev.optString("type");
                if (type.equals("commit")) {
                    appendWords(committed, ev.optJSONArray("words"));
                } else if (type.equals("replace")) {
                    committed.setLength(0);
                    appendWords(committed, ev.optJSONArray("words"));
                } else if (type.equals("partial")) {
                    StringBuilder p = new StringBuilder();
                    appendWords(p, ev.optJSONArray("open"));
                    appendWords(p, ev.optJSONArray("tail"));
                    partial = p.toString();
                }
            }
            final String display = (committed.toString()
                    + (partial != null && !partial.isEmpty()
                        ? (committed.length() > 0 ? " " : "") + partial : "")).trim();
            if (!display.isEmpty()) {
                ui.post(new Runnable() {
                    public void run() {
                        InputConnection c = ic();
                        if (c != null) c.setComposingText(display, 1);
                        setStrip("🔴 " + display);
                    }
                });
            }
        } catch (Exception ignored) {
        }
    }

    private void appendWords(StringBuilder sb, JSONArray words) throws Exception {
        if (words == null) return;
        for (int i = 0; i < words.length(); i++) {
            JSONObject w = words.getJSONObject(i);
            String text = w.optString("text");
            boolean join = w.optBoolean("join", false);
            if (sb.length() > 0 && !join) sb.append(' ');
            sb.append(text);
        }
    }
}
