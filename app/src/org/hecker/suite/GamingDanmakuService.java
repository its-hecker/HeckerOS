// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Feeds Game Space's non-touchable danmaku line; it never posts, cancels or opens notifications. */
public final class GamingDanmakuService extends NotificationListenerService {
    private static final int MAX_LENGTH = 120;
    private final Map<String, String> lastText = new HashMap<>();
    private final Map<String, Long> lastTime = new HashMap<>();

    static boolean hasAccess(Context c) {
        return c.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(c, GamingDanmakuService.class));
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn, RankingMap rankingMap) {
        if (sbn == null || !GamingService.danmakuWanted(this)) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null || getPackageName().equals(sbn.getPackageName())) return;
        int skipped = Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE | Notification.FLAG_GROUP_SUMMARY;
        if ((n.flags & skipped) != 0 || skippedCategory(n.category)) return;
        Ranking ranking = new Ranking();
        if (rankingMap != null && rankingMap.getRanking(sbn.getKey(), ranking)
                && (ranking.getImportance() < NotificationManager.IMPORTANCE_DEFAULT || !ranking.matchesInterruptionFilter())) return;
        Bundle extras = n.extras;
        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = extras.getCharSequence(Notification.EXTRA_TEXT);
        Parcelable[] messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable.class);
        if (messages != null && messages.length > 0) {
            List<Notification.MessagingStyle.Message> parsed = Notification.MessagingStyle.Message.getMessagesFromBundleArray(messages);
            if (!parsed.isEmpty()) {
                Notification.MessagingStyle.Message latest = parsed.get(parsed.size() - 1);
                if (latest.getText() != null && latest.getText().length() > 0) text = latest.getText();
                if (latest.getSenderPerson() != null && latest.getSenderPerson().getName() != null) title = latest.getSenderPerson().getName();
            }
        }
        String body = clean(text), label = clean(title);
        if (body.isEmpty()) { body = label; label = ""; }
        if (body.isEmpty()) return;
        if (label.isEmpty()) label = appLabel(sbn.getPackageName());
        String key = sbn.getKey(), signature = label + "\n" + body;
        long now = System.currentTimeMillis();
        Long before = lastTime.get(key);
        if (before != null && now - before < 3000 && signature.equals(lastText.get(key))) return;
        if (lastTime.size() > 64) { lastTime.clear(); lastText.clear(); }
        lastTime.put(key, now); lastText.put(key, signature);
        GamingService.danmaku(label, body, sbn.getPackageName());
    }

    private static boolean skippedCategory(String category) {
        return Notification.CATEGORY_CALL.equals(category) || Notification.CATEGORY_ALARM.equals(category)
                || Notification.CATEGORY_NAVIGATION.equals(category) || Notification.CATEGORY_TRANSPORT.equals(category)
                || Notification.CATEGORY_PROGRESS.equals(category) || Notification.CATEGORY_SERVICE.equals(category)
                || Notification.CATEGORY_STATUS.equals(category) || Notification.CATEGORY_SYSTEM.equals(category);
    }

    private static String clean(CharSequence value) {
        if (value == null) return "";
        String text = value.toString().replaceAll("\\s+", " ").trim();
        return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH - 1) + "\u2026" : text;
    }

    private String appLabel(String packageName) {
        try {
            PackageManager pm = getPackageManager();
            return clean(pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }
}
