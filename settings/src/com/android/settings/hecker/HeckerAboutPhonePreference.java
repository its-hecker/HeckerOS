// SPDX-License-Identifier: Apache-2.0
package com.android.settings.hecker;

import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.database.ContentObserver;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

import java.util.function.IntConsumer;

/** Reference About home. Native controllers own editing and all detail destinations. */
public final class HeckerAboutPhonePreference extends Preference {
    public static final String KEY = "hecker_about_phone";
    public static final int NAME = 0, ANDROID = 1, PROCESSOR = 2, SOFTWARE = 3, DEVICE = 4, LEGAL = 5;
    private View mCard;
    private IntConsumer mNavigate;
    private boolean mActive, mObserving, mNameEditable = true;
    private final ContentObserver mName = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { render(); }
    };

    public HeckerAboutPhonePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.hecker_about_phone);
        setSelectable(false);
        setPersistent(false);
        setIconSpaceReserved(false);
    }

    public void setNavigator(IntConsumer listener, boolean nameEditable) {
        mNavigate = listener;
        mNameEditable = nameEditable;
        render();
    }

    public void setActive(boolean active) {
        mActive = active;
        if (active && !mObserving) {
            getContext().getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.DEVICE_NAME), false, mName);
            mObserving = true;
        } else if (!active && mObserving) {
            getContext().getContentResolver().unregisterContentObserver(mName);
            mObserving = false;
        }
        render();
    }

    @Override public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        holder.setDividerAllowedAbove(false);
        holder.setDividerAllowedBelow(false);
        if (mCard != null && mCard != holder.itemView) glow().setActive(false);
        mCard = holder.itemView;
        mCard.setBackgroundColor(getContext().getColor(R.color.hecker_about_background));
        mCard.post(() -> {
            if (mCard != holder.itemView) return;
            mCard.setBackgroundColor(getContext().getColor(R.color.hecker_about_background));
            View parent = mCard.getParent() instanceof View ? (View)mCard.getParent() : null;
            if (parent != null) mCard.setMinimumHeight(Math.max(0,
                    parent.getHeight() - parent.getPaddingTop() - parent.getPaddingBottom()));
        });
        int[] ids = {R.id.hecker_about_name_action, R.id.hecker_about_android_action,
                R.id.hecker_about_processor_action, R.id.hecker_about_software_action,
                R.id.hecker_about_device_action, R.id.hecker_about_community};
        for (int action = 0; action < ids.length; action++) {
            final int destination = action;
            mCard.findViewById(ids[action]).setOnClickListener(view -> {
                if (mNavigate != null) mNavigate.accept(destination);
            });
        }
        mCard.findViewById(R.id.hecker_about_support_action).setOnClickListener(view -> {
            try {
                getContext().startActivity(new Intent().setClassName("com.android.settings",
                        "org.hecker.suite.SupportActivity"));
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                android.widget.Toast.makeText(getContext(),
                        R.string.hecker_about_support_unavailable,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        render();
    }

    @Override public void onDetached() {
        setActive(false);
        mNavigate = null;
        mCard = null;
        super.onDetached();
    }

    private HeckerAboutGlowLayout glow() { return mCard.findViewById(R.id.hecker_about_glow); }
    private String unavailable() { return getContext().getString(R.string.hecker_about_unavailable); }
    private void value(int id, CharSequence text) { ((TextView) mCard.findViewById(id)).setText(text); }

    private void render() {
        if (mCard == null) return;
        Context context = getContext();
        String name = Settings.Global.getString(context.getContentResolver(), Settings.Global.DEVICE_NAME);
        value(R.id.hecker_about_model, name == null || name.isBlank() ? Build.MODEL : name);
        value(R.id.hecker_about_version_line, context.getString(R.string.hecker_about_version_line,
                SystemProperties.get("ro.heckeros.version", unavailable()), Build.VERSION.RELEASE));
        String buildType = SystemProperties.get("ro.heckeros.build_type", "");
        String badge = "OFFICIAL".equalsIgnoreCase(buildType)
                ? context.getString(R.string.hecker_about_official_build)
                : "UNOFFICIAL".equalsIgnoreCase(buildType)
                ? context.getString(R.string.hecker_about_unofficial_build)
                : context.getString(R.string.hecker_about_unspecified);
        TextView status = (TextView) mCard.findViewById(R.id.hecker_about_build_status);
        status.setText(badge);
        if ("OFFICIAL".equalsIgnoreCase(buildType)) {
            // Only verified HeckerOS release-channel builds receive an accent
            // pill. Use the system's paired Material You container/on-container
            // colors so contrast stays readable in light and dark themes.
            boolean dark = (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(50f * context.getResources().getDisplayMetrics().density);
            background.setColor(context.getColor(dark
                    ? android.R.color.system_primary_container_dark
                    : android.R.color.system_primary_container_light));
            status.setBackground(background);
            status.setTextColor(context.getColor(dark
                    ? android.R.color.system_on_primary_container_dark
                    : android.R.color.system_on_primary_container_light));
        } else {
            status.setBackgroundResource(R.drawable.hecker_about_status_pill);
            status.setTextColor(context.getColor(R.color.hecker_about_text));
        }
        value(R.id.hecker_about_maintainer_name,
                SystemProperties.get("ro.heckeros.maintainer", "Hecker"));
        value(R.id.hecker_about_android, Build.VERSION.RELEASE);
        value(R.id.hecker_about_processor, HeckerAboutPhoneValues.processor(Build.SOC_MODEL, Build.HARDWARE));
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        context.getSystemService(android.app.ActivityManager.class).getMemoryInfo(memory);
        value(R.id.hecker_about_memory, android.text.format.Formatter.formatShortFileSize(context, memory.totalMem));
        android.os.StatFs disk = new android.os.StatFs(android.os.Environment.getDataDirectory().getAbsolutePath());
        value(R.id.hecker_about_storage, context.getString(R.string.hecker_about_storage_free,
                android.text.format.Formatter.formatShortFileSize(context, disk.getAvailableBytes()),
                android.text.format.Formatter.formatShortFileSize(context, disk.getTotalBytes())));
        value(R.id.hecker_about_patch, Build.VERSION.SECURITY_PATCH.isBlank() ? unavailable() : Build.VERSION.SECURITY_PATCH);
        value(R.id.hecker_about_build, Build.DISPLAY);
        SpannableString credits = new SpannableString("\uFFFC  " + context.getString(
                R.string.hecker_about_credits, SystemProperties.get("ro.heckeros.maintainer", "Hecker")) + "  \uFFFC");
        Drawable heart = context.getDrawable(R.drawable.hecker_about_heart).mutate();
        Drawable external = context.getDrawable(R.drawable.hecker_about_external).mutate();
        int icon = Math.round(16 * context.getResources().getDisplayMetrics().density);
        heart.setBounds(0, 0, icon, icon);
        external.setBounds(0, 0, icon, icon);
        credits.setSpan(new ImageSpan(heart, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        credits.setSpan(new ImageSpan(external, ImageSpan.ALIGN_CENTER), credits.length() - 1,
                credits.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        value(R.id.hecker_about_community, credits);
        View rename = mCard.findViewById(R.id.hecker_about_name_action);
        rename.setEnabled(mNameEditable);
        rename.setAlpha(mNameEditable ? 1f : .5f);
        glow().setActive(mActive);
    }
}
