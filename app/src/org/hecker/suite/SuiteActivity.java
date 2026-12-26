// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemProperties;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

public final class SuiteActivity extends Activity {
    // Android's @hide Settings.Global.DISABLE_WINDOW_BLURS is not exported by
    // every android-system.jar host SDK. Use its framework-defined key directly.
    private static final String WINDOW_BLUR_DISABLED_SETTING = "disable_window_blurs";
    private final SuiteTerminal terminal = new SuiteTerminal();
    private final List<View> reveal = new ArrayList<>();
    private LinearLayout content;
    private Switch systemBlurToggle;
    private boolean refreshingSystemBlurToggle;
    private int message;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null && "themes".equals(getIntent().getStringExtra("org.hecker.suite.PAGE"))) {
            open("StatusBarSettingsActivity"); finish(); return;
        }
        // Support, community and donation details now live in Settings > About phone.
        if (state == null && getIntent().getBooleanExtra("org.hecker.suite.SHOW_ABOUT", false)) {
            startActivity(new Intent(this, SupportActivity.class)); finish(); return;
        }
        message = state == null ? SuiteGreetings.next(this) : state.getInt("message");
        LinearLayout page = Ui.page(this, R.string.suite_title);
        page.addView(terminalWindow(state == null));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        page.addView(content, new LinearLayout.LayoutParams(-1, -2));
        build();
        Ui.scroll(this, page);
        if (state == null) terminal.reveal(reveal, 55);
    }

    private TextView mono(CharSequence text, int sp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextColor(getColor(R.color.hecker_foreground));
        view.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        return view;
    }

    /** The greeting is a small terminal session that types itself in the first time the page opens. */
    private LinearLayout terminalWindow(boolean animate) {
        LinearLayout window = SuiteTerminal.window(this, "hecker@" + android.os.Build.DEVICE + ":~/lab");
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 12), 0);
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView command = mono("", 13);
        TextView greeting = Ui.text(this, "", 20, true);
        TextView summary = Ui.text(this, getString(R.string.suite_hero_summary), 12, false);
        LinearLayout input = new LinearLayout(this);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.addView(mono(SuiteTerminal.prompt(this, ""), 13));
        input.addView(terminal.cursor(this, getColor(R.color.hecker_accent)));
        copy.addView(command);
        copy.addView(greeting);
        copy.addView(summary);
        copy.addView(input);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView mascot = new ImageView(this);
        mascot.setImageResource(R.drawable.hecker_mascot);
        mascot.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mascot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(mascot, new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 100)));
        window.addView(row);
        Button shuffle = Ui.button(this);
        shuffle.setText("\u21bb  " + getString(R.string.greeting_shuffle));
        shuffle.setTypeface(Typeface.MONOSPACE);
        shuffle.setTextSize(12);
        shuffle.setOnClickListener(v -> {
            message = SuiteGreetings.next(this);
            shuffle.setEnabled(false);
            terminal.type(greeting, SuiteGreetings.text(this, message), 14, () -> shuffle.setEnabled(true));
        });
        LinearLayout.LayoutParams shuffleSize = new LinearLayout.LayoutParams(-1, -2);
        shuffleSize.setMargins(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        window.addView(shuffle, shuffleSize);
        CharSequence typed = SuiteTerminal.prompt(this, "./lab --greet");
        CharSequence hello = SuiteGreetings.text(this, message);
        if (animate && SuiteTerminal.animated()) {
            summary.setAlpha(0f);
            terminal.type(command, typed, 24, () -> terminal.type(greeting, hello, 16,
                    () -> summary.animate().alpha(1f).setDuration(300).start()));
        } else {
            command.setText(typed);
            greeting.setText(hello);
        }
        return window;
    }

    private void section(int name) {
        LinearLayout row = Ui.section(this, getString(name));
        reveal.add(row);
        content.addView(row);
    }

    private void build() {
        addSystemBlurToggle();
        section(R.string.lab_section_personalize);
        addRow(tile(R.string.qs_title, R.string.qs_summary, R.drawable.ic_qs, v -> open("QuickSettingsActivity")),
                tile(R.string.lock_screen_title, R.string.lock_screen_summary, R.drawable.ic_lock, v -> open("LockScreenSettingsActivity")));
        addRow(tile(R.string.status_bar_title, R.string.status_bar_summary, R.drawable.ic_signal, v -> open("StatusBarSettingsActivity")),
                tile(R.string.emoji_styles_title, R.string.emoji_styles_summary, R.drawable.ic_palette, v -> open("EmojiStylesActivity")));
        section(R.string.lab_section_hardware);
        addRow(tile(R.string.gaming_title, R.string.gaming_summary, R.drawable.ic_gaming, v -> open("GamingActivity")),
                tile(R.string.motion_sense_title, R.string.motion_sense_summary, R.drawable.ic_motion_sense, v -> openMotionSense()));
        addRow(tile(R.string.ir_title, R.string.ir_summary, R.drawable.ic_face_unlock, v -> open("InfraredCameraActivity")),
                tile(R.string.headphones_title, R.string.headphones_summary, R.drawable.ic_headphones, v -> open("HeadphonesActivity")));
        boolean sensors = "coral".equals(android.os.Build.DEVICE) || "flame".equals(android.os.Build.DEVICE);
        addRow(tile(R.string.capture_title, R.string.capture_summary, R.drawable.ic_qs, v -> open("CaptureSettingsActivity")),
                sensors ? tile(R.string.sensor_recovery_title, R.string.sensor_recovery_summary, R.drawable.ic_motion_sense,
                        v -> open("SensorRecoveryActivity")) : null);
        section(R.string.lab_section_privacy);
        addRow(tile(R.string.app_lock_title, R.string.app_lock_summary, R.drawable.ic_lock, v -> open("AppLockActivity")),
                tile(R.string.sandbox_title, R.string.sandbox_summary, R.drawable.ic_sandbox, v -> open("SandboxActivity")));
        addRow(tile(R.string.spoofing_title, R.string.spoofing_summary, R.drawable.ic_spoofing, v -> openSpoofing()),
                tile(R.string.vault_title, R.string.vault_summary, R.drawable.ic_vault, v -> open("HeckerVault")));
        if ("coral".equals(android.os.Build.DEVICE)) {
            addRow(tile(R.string.root_privacy_title, R.string.root_privacy_summary, R.drawable.ic_spoofing,
                    v -> open("RootPrivacyActivity")), null);
        }
        section(R.string.lab_section_network);
        addRow(tile(R.string.netlab_title, R.string.netlab_summary, R.drawable.ic_netlab, v -> open("NetworkLabActivity")),
                tile(R.string.vpn_title, R.string.vpn_summary, R.drawable.ic_vpn, v -> open("HeckerVpnActivity")));
        LinearLayout footer = Ui.card(this);
        footer.addView(mono(SuiteTerminal.prompt(this, "echo \"" + getString(R.string.suite_footer) + "\""), 12));
        reveal.add(footer);
        content.addView(footer);
    }

    private LinearLayout tile(int title, int summary, int icon, View.OnClickListener click) {
        LinearLayout card = Ui.card(this);
        card.setMinimumHeight(Ui.dp(this, 154));
        ImageView image = new ImageView(this);
        image.setImageResource(icon);
        image.setImageTintList(ColorStateList.valueOf(getColor(R.color.hecker_accent)));
        GradientDrawable square = new GradientDrawable();
        square.setCornerRadius(Ui.dp(this, 12));
        square.setColor(getColor(R.color.hecker_icon_background));
        image.setBackground(square);
        int pad = Ui.dp(this, 10);
        image.setPadding(pad, pad, pad, pad);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(image, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        SpannableString label = new SpannableString("> " + getString(title));
        label.setSpan(new ForegroundColorSpan(getColor(R.color.hecker_accent)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        card.addView(Ui.text(this, label, 14, true));
        card.addView(Ui.text(this, getString(summary), 11, false));
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(click);
        android.util.TypedValue selectable = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true);
        if (selectable.resourceId != 0) card.setForeground(getDrawable(selectable.resourceId));
        reveal.add(card);
        return card;
    }

    private void addSystemBlurToggle() {
        LinearLayout card = Ui.card(this);
        Switch toggle = new Switch(this);
        toggle.setText(R.string.system_blur_title);
        toggle.setEnabled(SystemProperties.getBoolean(
                "ro.surface_flinger.supports_background_blur", false));
        systemBlurToggle = toggle;
        refreshSystemBlurToggle();
        toggle.setOnCheckedChangeListener((button, enabled) -> {
            if (refreshingSystemBlurToggle) return;
            try {
                if (!Settings.Global.putInt(getContentResolver(),
                        WINDOW_BLUR_DISABLED_SETTING, enabled ? 0 : 1)) {
                    Toast.makeText(this, R.string.system_blur_write_failed,
                            Toast.LENGTH_SHORT).show();
                }
            } catch (SecurityException error) {
                Toast.makeText(this, R.string.system_blur_write_failed,
                        Toast.LENGTH_SHORT).show();
            }
            // Read back the framework setting, including when another surface
            // (Developer options/Accessibility) changed it or a write failed.
            refreshSystemBlurToggle();
        });
        card.addView(toggle);
        card.addView(Ui.text(this, getString(toggle.isEnabled()
                ? R.string.system_blur_summary
                : R.string.system_blur_unsupported), 12, false));
        reveal.add(card);
        content.addView(card);
    }

    private void refreshSystemBlurToggle() {
        if (systemBlurToggle == null) return;
        refreshingSystemBlurToggle = true;
        try {
            systemBlurToggle.setChecked(Settings.Global.getInt(getContentResolver(),
                    WINDOW_BLUR_DISABLED_SETTING, 0) == 0);
        } finally {
            refreshingSystemBlurToggle = false;
        }
    }

    private void addRow(LinearLayout left,LinearLayout right) {
        LinearLayout row=new LinearLayout(this);row.setBaselineAligned(false);
        LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,-2,1),b=new LinearLayout.LayoutParams(0,-2,1);
        a.setMarginEnd(Ui.dp(this,5));b.setMarginStart(Ui.dp(this,5));a.bottomMargin=b.bottomMargin=Ui.dp(this,10);
        row.addView(left,a);row.addView(right != null ? right : new android.widget.Space(this),b);content.addView(row);
    }
    private void open(String page) {
        try {
            startActivity(new Intent().setClassName("org.hecker.suite", "org.hecker.suite.SuiteRouterActivity")
                    .putExtra("org.hecker.suite.PAGE", page)
                    .putExtra("category", getIntent().getIntExtra("category", -1)));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, R.string.native_page_unavailable, Toast.LENGTH_LONG).show();
        }
    }
    private void openSpoofing(){
        try{startActivity(new Intent().setClassName("com.android.settings","com.android.settings.hecker.HeckerIntegrityActivity"));}
        catch(ActivityNotFoundException|SecurityException unavailable){Toast.makeText(this,R.string.native_page_unavailable,Toast.LENGTH_LONG).show();}
    }
    private void openFace(){settings("android.settings.FACE_SETTINGS");}
    private void settings(String action) {
        try { startActivity(new Intent(action).setPackage("com.android.settings")); }
        catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, R.string.native_page_unavailable, Toast.LENGTH_LONG).show();
        }
    }
    private void openMotionSense(){
        try{startActivity(new Intent().setClassName("com.android.settings","org.hecker.floral.motionsense.motionsense.MotionSenseActivity"));}
        catch(ActivityNotFoundException|SecurityException unavailable){Toast.makeText(this,R.string.motion_sense_unavailable,Toast.LENGTH_LONG).show();}
    }

    @Override protected void onSaveInstanceState(Bundle state){state.putInt("message",message);super.onSaveInstanceState(state);}
    @Override protected void onResume(){super.onResume();refreshSystemBlurToggle();}
    @Override protected void onStart(){super.onStart();terminal.resume();}
    @Override protected void onStop(){terminal.pause();super.onStop();}
    @Override protected void onDestroy(){terminal.cancel();super.onDestroy();}
    @Override public boolean onOptionsItemSelected(MenuItem item){if(item.getItemId()==android.R.id.home){finish();return true;}return super.onOptionsItemSelected(item);}
}
