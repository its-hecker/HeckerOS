// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Support, community, donation and credits; reached from Settings > About phone. */
final class SuiteAbout {
    private SuiteAbout() {}

    static void populate(Activity activity, LinearLayout page, SuiteTerminal terminal, boolean animate) {
        LinearLayout window = SuiteTerminal.window(activity, "hecker@" + android.os.Build.DEVICE + ":~/support");
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 14), Ui.dp(activity, 16), Ui.dp(activity, 14));
        TextView command = new TextView(activity);
        command.setTypeface(android.graphics.Typeface.MONOSPACE);
        command.setTextSize(13);
        command.setTextColor(activity.getColor(R.color.hecker_foreground));
        body.addView(command);
        body.addView(Ui.text(activity, activity.getString(R.string.support_hint), 13, false));
        window.addView(body);
        page.addView(window);
        CharSequence typed = SuiteTerminal.prompt(activity, "ls ~/community");
        if (animate) terminal.type(command, typed, 26, null); else command.setText(typed);
        page.addView(Ui.section(activity, activity.getString(R.string.about_community)));
        Ui.actionCard(activity, page, R.string.about_channel, R.string.about_channel_summary,
                v -> open(activity, "https://t.me/pixel4seriesupdates"));
        Ui.actionCard(activity, page, R.string.about_group, R.string.about_group_summary,
                v -> open(activity, "https://t.me/Pixel4Roms"));
        Ui.actionCard(activity, page, R.string.about_source, R.string.about_source_summary,
                v -> open(activity, "https://github.com/its-hecker/HeckerOS"));
        // Keep the page compact; reveal the exact original donation details only when requested,
        // with the existing selectable/copy actions.
        android.widget.Button support = Ui.button(activity);
        support.setText(R.string.about_donate);
        LinearLayout donations = new LinearLayout(activity);
        donations.setOrientation(LinearLayout.VERTICAL);
        donations.setVisibility(android.view.View.GONE);
        donations.addView(Ui.text(activity, activity.getString(R.string.about_donate_summary), 14, false));
        address(activity, donations, R.string.about_binance, R.string.about_binance_id);
        address(activity, donations, R.string.about_usdt, R.string.about_usdt_address);
        support.setOnClickListener(v -> donations.setVisibility(donations.getVisibility() == android.view.View.VISIBLE
                ? android.view.View.GONE : android.view.View.VISIBLE));
        page.addView(support);
        page.addView(donations);
        supporters(activity, page);
        LinearLayout credits = Ui.card(activity);
        credits.addView(Ui.text(activity, activity.getString(R.string.about_credits), 20, true));
        credits.addView(Ui.text(activity, activity.getString(R.string.about_credits_body), 14, false));
        page.addView(credits);
    }

    private static void supporters(Activity activity, LinearLayout page) {
        String[] names = activity.getResources().getStringArray(R.array.about_supporters_list);
        if (names.length == 0) return;
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.text(activity, activity.getString(R.string.about_supporters), 20, true));
        card.addView(Ui.text(activity, activity.getString(R.string.about_supporters_summary), 14, false));
        View divider = new View(activity);
        divider.setBackgroundColor(activity.getColor(R.color.hecker_border));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 1));
        dividerLp.topMargin = Ui.dp(activity, 8);
        dividerLp.bottomMargin = Ui.dp(activity, 8);
        card.addView(divider, dividerLp);
        // Display supporter names strictly as plain, non-interactive text so they remain private.
        int badgeSize = Ui.dp(activity, 28);
        int iconPad = Ui.dp(activity, 6);
        int rowPadV = Ui.dp(activity, 5);
        int accent = activity.getColor(R.color.hecker_accent);
        int badgeColor = activity.getColor(R.color.hecker_icon_background);
        int ink = activity.getColor(R.color.hecker_foreground);
        for (String name : names) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, rowPadV, 0, rowPadV);
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_telegram);
            icon.setImageTintList(ColorStateList.valueOf(accent));
            icon.setPadding(iconPad, iconPad, iconPad, iconPad);
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            badge.setColor(badgeColor);
            icon.setBackground(badge);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
            iconLp.setMarginEnd(Ui.dp(activity, 12));
            row.addView(icon, iconLp);
            TextView label = new TextView(activity);
            label.setText(name);
            label.setTextSize(15);
            label.setTypeface(Typeface.MONOSPACE);
            label.setTextColor(ink);
            label.setAutoLinkMask(0);
            label.setLinksClickable(false);
            label.setTextIsSelectable(false);
            label.setClickable(false);
            label.setLongClickable(false);
            label.setFocusable(false);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(row);
        }
        page.addView(card);
    }

    private static void address(Activity activity, LinearLayout page, int title, int value) {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.text(activity, activity.getString(title), 19, true));
        TextView address = Ui.text(activity, activity.getString(value), 15, false);
        address.setTextIsSelectable(true);
        card.addView(address);
        android.widget.Button copy = Ui.button(activity);
        copy.setText(R.string.about_copy);
        copy.setContentDescription(activity.getString(R.string.about_copy_address, activity.getString(title)));
        copy.setOnClickListener(v -> {
            activity.getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText(activity.getString(title), activity.getString(value)));
        });
        card.addView(copy);
        page.addView(card);
    }

    private static void open(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(activity, R.string.about_link_unavailable, Toast.LENGTH_LONG).show();
        }
    }
}
