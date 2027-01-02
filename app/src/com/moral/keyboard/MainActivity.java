package com.moral.keyboard;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * First run: setup steps. Once setup is complete (keyboard enabled + mic
 * allowed), this screen becomes Settings and the setup home never shows again
 * (unless re-run from Settings).
 */
public class MainActivity extends Activity {

    private TextView status;
    private boolean showingSettings = false;
    private boolean uiBuilt = false;

    private SharedPreferences prefs() {
        return getSharedPreferences("moral_keyboard", MODE_PRIVATE);
    }

    private boolean keyboardEnabled() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_INPUT_METHODS);
        return enabled != null && enabled.contains(getPackageName());
    }

    private boolean micAllowed() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean setupComplete() {
        return keyboardEnabled() && micAllowed();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean forceSetup = getIntent() != null
                && getIntent().getBooleanExtra("force_setup", false);
        buildUi(setupComplete() && !forceSetup);
        if (getIntent() != null && getIntent().getBooleanExtra("ask_mic", false)) {
            askMic();
        }
        if (getIntent() != null && getIntent().getBooleanExtra("screenshot_setup", false)) {
            openAccessibilitySettings();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Setup just finished (e.g. returning from system settings):
        // swap the setup home for Settings, permanently.
        if (uiBuilt && !showingSettings && setupComplete()) {
            prefs().edit().putBoolean("setup_done", true).apply();
            buildUi(true);
        } else {
            updateStatus();
        }
    }

    private void buildUi(boolean settingsMode) {
        showingSettings = settingsMode;
        uiBuilt = true;

        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(Color.parseColor("#14161A"));
        scroll.addView(col);

        if (!settingsMode) {
            col.addView(title("Morals Keyboard"));
            col.addView(body("Your own keyboard: English QWERTY + Avro Phonetic Bangla, "
                    + "with offline voice typing by TinyASR (Telegram). "
                    + "Swipe the spacebar to switch language. Voice follows the layout — "
                    + "English layout hears English, Avro layout hears Bangla. "
                    + "Nothing you type or say leaves the phone."));
            col.addView(button("1 · Enable Morals Keyboard", new View.OnClickListener() {
                public void onClick(View v) {
                    startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
                }
            }));
            col.addView(button("2 · Switch to Morals Keyboard", new View.OnClickListener() {
                public void onClick(View v) { showPicker(); }
            }));
            col.addView(button("3 · Allow microphone (for voice typing)", new View.OnClickListener() {
                public void onClick(View v) { askMic(); }
            }));
            col.addView(button("4 · Download English voice model (~33 MB, once)", new View.OnClickListener() {
                public void onClick(View v) { download("en"); }
            }));
            col.addView(button("5 · Download Bangla voice model (~36 MB, once)", new View.OnClickListener() {
                public void onClick(View v) { download("bn"); }
            }));
            col.addView(body("When steps 1 and 3 are done, this setup screen goes away "
                    + "and the app opens straight to Settings from then on."));
        } else {
            col.addView(title("Settings"));
            col.addView(button("Switch keyboard", new View.OnClickListener() {
                public void onClick(View v) { showPicker(); }
            }));
        }

        status = body("");
        col.addView(status);
        updateStatus();

        // ---- haptic feedback controls ----
        col.addView(body("\nVibration (haptic feedback)"));
        final Switch hapticSwitch = new Switch(this);
        hapticSwitch.setText("Vibrate on key press");
        hapticSwitch.setTextColor(Color.WHITE);
        hapticSwitch.setChecked(prefs().getBoolean("haptic_enabled", true));
        hapticSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                prefs().edit().putBoolean("haptic_enabled", checked).apply();
                if (checked) testVibrate();
            }
        });
        col.addView(hapticSwitch);

        final TextView strengthLabel = body(
                "Vibration strength: " + prefs().getInt("haptic_strength", 50) + "%");
        col.addView(strengthLabel);
        SeekBar strength = new SeekBar(this);
        strength.setMax(100);
        strength.setProgress(prefs().getInt("haptic_strength", 50));
        strength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                strengthLabel.setText("Vibration strength: " + progress + "%");
                prefs().edit().putInt("haptic_strength", progress).apply();
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) { testVibrate(); }
        });
        col.addView(strength);

        if (settingsMode) {
            col.addView(body("\nVoice models (offline after download)"));
            col.addView(button("Download / check English voice model", new View.OnClickListener() {
                public void onClick(View v) { download("en"); }
            }));
            col.addView(button("Download / check Bangla voice model", new View.OnClickListener() {
                public void onClick(View v) { download("bn"); }
            }));
            if (!micAllowed()) {
                col.addView(button("Allow microphone", new View.OnClickListener() {
                    public void onClick(View v) { askMic(); }
                }));
            }
            col.addView(body("\nScreenshot to clipboard (from the clipboard panel 📸). "
                    + "One-time: enable \"Morals Keyboard Screenshot\" in Accessibility settings. "
                    + "It only takes the screenshot — it does not read your screen or typing."));
            col.addView(button(screenshotEnabled()
                    ? "✓ Screenshot service is on"
                    : "Enable screenshot service", new View.OnClickListener() {
                public void onClick(View v) { openAccessibilitySettings(); }
            }));
            col.addView(body("\nGoogle emoji artwork for the emoji panel "
                    + "(long-press the enter key to open it)."));
            col.addView(button(emojiFontReady()
                    ? "✓ Google emoji font downloaded"
                    : "Download Google emoji font (~25 MB, once)", new View.OnClickListener() {
                public void onClick(View v) { downloadEmojiFont(); }
            }));
        }

        col.addView(body("\nTest here — swipe the spacebar to switch language, "
                + "type Banglish like \"ami banglay gan gai\", or tap 🎤 and speak:"));
        EditText test = new EditText(this);
        test.setHint("Type or speak here…");
        test.setTextColor(Color.WHITE);
        test.setHintTextColor(Color.parseColor("#9AA3AF"));
        test.setMinLines(3);
        col.addView(test);

        col.addView(body("\nAvro quick reference:\n"
                + "a আ/া · i ই/ি · I ঈ/ী · u উ/ু · U ঊ/ূ · e এ/ে · O ও/ো · oi ঐ/ৈ · ou ঔ/ৌ\n"
                + "k ক kh খ g গ gh ঘ · c চ ch ছ j জ jh ঝ · T ট Th ঠ D ড Dh ঢ N ণ\n"
                + "t ত th থ d দ dh ধ n ন · p প ph/f ফ b ব bh/v ভ m ম\n"
                + "z য r র l ল sh শ Sh ষ s স h হ R ড় y য় · ng ং · : ঃ\n"
                + "Shift matters for T D N S I U O R. Example: Dhaka → ঢাকা, bhalO → ভালো.\n"
                + "Long-press a letter for its small symbol (like q → %)."));

        if (settingsMode) {
            col.addView(button("Re-run setup", new View.OnClickListener() {
                public void onClick(View v) { buildUi(false); }
            }));
        }
        col.addView(body("\nBuilt with TinyASR by Telegram (Apache-2.0) and the Avro Phonetic "
                + "grammar via avro.py (MIT/Apache-2.0)."));

        setContentView(scroll);
    }

    private void testVibrate() {
        if (!prefs().getBoolean("haptic_enabled", true)) return;
        int strength = prefs().getInt("haptic_strength", 50);
        if (strength <= 0) return;
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null) return;
        long duration = 5 + (long) (strength * 0.35f);
        int amplitude = Math.min(255, 40 + (int) (strength * 2.15f));
        if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createOneShot(duration, amplitude));
        } else {
            v.vibrate(duration);
        }
    }

    private void showPicker() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    private void askMic() {
        if (!micAllowed()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        } else if (status != null) {
            status.setText("✓ Microphone already allowed.");
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (!showingSettings && setupComplete()) {
            prefs().edit().putBoolean("setup_done", true).apply();
            buildUi(true);
        } else {
            updateStatus();
        }
    }

    private void download(final String lang) {
        status.setText("⬇ Downloading " + (lang.equals("bn") ? "Bangla" : "English") + " voice model…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    TinyAsr.ensureModels(MainActivity.this, lang, new TinyAsr.Progress() {
                        public void onProgress(final String what, final int percent) {
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    status.setText("⬇ " + what + "  " + percent + "%");
                                }
                            });
                        }
                    });
                    runOnUiThread(new Runnable() {
                        public void run() { updateStatus(); }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() { status.setText("⚠ " + e.getMessage()); }
                    });
                }
            }
        }).start();
    }

    private boolean screenshotEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.contains(getPackageName());
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception ignored) {}
    }

    private boolean emojiFontReady() {
        java.io.File f = new java.io.File(getFilesDir(), "NotoColorEmoji.ttf");
        return f.exists() && f.length() > 1000000;
    }

    private void downloadEmojiFont() {
        if (emojiFontReady()) { updateStatus(); return; }
        status.setText("⬇ Downloading Google emoji font (~25 MB, once)…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                            new java.net.URL("https://fonts.gstatic.com/s/notocoloremoji/v50/Yq6P-KqIXTD0t4D9z1ESnKM3-HpFab4.ttf")
                                    .openConnection();
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(60000);
                    java.io.InputStream in = conn.getInputStream();
                    java.io.File tmp = new java.io.File(getFilesDir(), "emoji-font.tmp");
                    java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
                    byte[] buf = new byte[65536];
                    long total = conn.getContentLength();
                    long done = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (total > 0 && done % (1024 * 1024) < 65536) {
                            final int pct = (int) (done * 100 / total);
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    status.setText("⬇ Google emoji font  " + pct + "%");
                                }
                            });
                        }
                    }
                    out.close();
                    in.close();
                    tmp.renameTo(new java.io.File(getFilesDir(), "NotoColorEmoji.ttf"));
                    runOnUiThread(new Runnable() {
                        public void run() { buildUi(showingSettings); }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() { status.setText("⚠ " + e.getMessage()); }
                    });
                }
            }
        }).start();
    }

    private void updateStatus() {
        if (status == null) return;
        status.setText("Keyboard enabled: " + (keyboardEnabled() ? "✓" : "✗ not yet")
                + "\nMicrophone: " + (micAllowed() ? "✓ allowed" : "✗ not allowed yet")
                + "\nEnglish voice model: " + (TinyAsr.modelsReady(this, "en") ? "✓ downloaded" : "not yet")
                + "\nBangla voice model: " + (TinyAsr.modelsReady(this, "bn") ? "✓ downloaded" : "not yet")
                + "\nScreenshot service: " + (screenshotEnabled() ? "✓ on" : "off")
                + "\nGoogle emoji font: " + (emojiFontReady() ? "✓ downloaded" : "not yet"));
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(28);
        t.setTextColor(Color.WHITE);
        t.setPadding(0, 0, 0, dp(10));
        return t;
    }

    private TextView body(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setTextColor(Color.parseColor("#C9D1D9"));
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private Button button(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }
}
