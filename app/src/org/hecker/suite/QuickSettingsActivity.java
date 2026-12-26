// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.app.Activity;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;

/** Hecker's dashboard is the only Quick Settings layout; the native tile editor still owns tiles. */
public final class QuickSettingsActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.page(this, R.string.qs_title);
        page.addView(Ui.text(this, getString(R.string.qs_description), 15, false));
        LinearLayout preview = Ui.card(this);
        android.widget.ImageView art = new android.widget.ImageView(this);
        art.setImageResource(R.drawable.qs_hecker_preview);
        art.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        art.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        preview.addView(art, new LinearLayout.LayoutParams(-1, Ui.dp(this, 156)));
        preview.addView(Ui.text(this, getString(R.string.qs_dashboard), 16, true));
        page.addView(preview);
        LinearLayout blur = Ui.card(this);
        android.widget.TextView label = Ui.text(this, getString(R.string.qs_blur_strength), 16, true);
        blur.addView(label);
        android.widget.SeekBar strength = new android.widget.SeekBar(this);
        strength.setMax(100);
        strength.setProgress(Math.max(0, Math.min(100, Settings.Secure.getInt(
                getContentResolver(), "hecker_qs_blur_strength", 85))));
        label.setText(getString(R.string.qs_blur_strength) + " · " + strength.getProgress() + "%");
        strength.setContentDescription(getString(R.string.qs_blur_strength));
        strength.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(android.widget.SeekBar bar) { }
            public void onStopTrackingTouch(android.widget.SeekBar bar) { }
            public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                label.setText(getString(R.string.qs_blur_strength) + " · " + value + "%");
                if (user && !Settings.Secure.putInt(getContentResolver(), "hecker_qs_blur_strength", value))
                    bar.setProgress(Settings.Secure.getInt(getContentResolver(), "hecker_qs_blur_strength", 85));
            }
        });
        blur.addView(strength);
        blur.addView(Ui.text(this, getString(R.string.qs_blur_strength_summary), 14, false));
        page.addView(blur);
        Ui.scroll(this, page);
    }
}
