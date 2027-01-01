package app.rinmado.palette;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import app.rinmado.palette.DeviceIndex.Entry;
import app.rinmado.palette.DeviceIndex.Kind;
import java.util.HashMap;
import java.util.List;

/** Optional, current-user search providers. No history, shortcut intents or package state changes. */
final class SearchExpansion {
    static final String SETTINGS = "search.deviceSettings";
    static final String DORMANT = "search.dormantApps";
    static final String SHORTCUTS = "search.appShortcuts";
    private static final int SHORTCUT_FLAGS = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
            | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST;

    private record Setting(String id, String title, String reading, String action) {}
    private static final List<Setting> SETTING_TARGETS = List.of(
            new Setting("display", "画面設定", "がめん ディスプレイ 明るさ", Settings.ACTION_DISPLAY_SETTINGS),
            new Setting("sound", "音と振動の設定", "おと おんりょう サウンド しんどう", Settings.ACTION_SOUND_SETTINGS),
            new Setting("notifications", "通知設定", "つうち アプリ 通知管理", Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS),
            new Setting("apps", "アプリ管理", "あぷり かんり アプリ設定", Settings.ACTION_APPLICATION_SETTINGS),
            new Setting("storage", "ストレージ設定", "すとれーじ 容量 保存", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            new Setting("accessibility", "ユーザー補助設定", "ゆーざーほじょ とーくばっく アクセシビリティ", Settings.ACTION_ACCESSIBILITY_SETTINGS),
            new Setting("date", "日付と時刻の設定", "ひづけ じこく 時計", Settings.ACTION_DATE_SETTINGS),
            new Setting("location", "位置情報設定", "いちじょうほう GPS", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
            new Setting("input", "キーボードの設定", "きーぼーど 入力 IME", Settings.ACTION_INPUT_METHOD_SETTINGS),
            new Setting("security", "セキュリティ設定", "せきゅりてぃ ロック", Settings.ACTION_SECURITY_SETTINGS));

    private SearchExpansion() {}

    static boolean unlocked(Context context) {
        try {
            var users = context.getSystemService(UserManager.class);
            var keyguard = context.getSystemService(KeyguardManager.class);
            return users != null && users.isUserUnlocked() && keyguard != null && !keyguard.isDeviceLocked();
        } catch (RuntimeException unavailable) { return false; }
    }

    static boolean shortcutAccess(Context context) {
        try {
            var launcher = context.getSystemService(LauncherApps.class);
            return unlocked(context) && launcher != null && launcher.hasShortcutHostPermission();
        } catch (RuntimeException unavailable) { return false; }
    }

    private static Intent systemIntent(Context context, Intent intent) {
        var resolved = context.getPackageManager().resolveActivity(intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_SYSTEM_ONLY | PackageManager.MATCH_DEFAULT_ONLY));
        if (resolved == null || resolved.activityInfo == null || !resolved.activityInfo.exported
                || resolved.activityInfo.applicationInfo == null) return null;
        int flags = resolved.activityInfo.applicationInfo.flags;
        if ((flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0) return null;
        return new Intent(intent).setComponent(new ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name));
    }

    static void settings(Context context, List<Entry> result) {
        for (var item : SETTING_TARGETS) {
            if (Thread.currentThread().isInterrupted()) return;
            var action = systemIntent(context, new Intent(item.action()));
            if (action != null) result.add(new Entry("setting:" + item.id(), item.title(), item.reading(),
                    Kind.SETTING, action, null, "端末設定"));
        }
    }

    static boolean dormant(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationEnabledSetting(pkg) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED;
        } catch (IllegalArgumentException unavailable) { return false; }
    }

    static void dormantApps(Context context, SharedPreferences prefs, List<Entry> apps, List<Entry> result) {
        if (!unlocked(context)) throw new IllegalStateException("User locked");
        var pm = context.getPackageManager();
        var normal = new java.util.HashSet<ComponentName>();
        for (var app : apps) if (app.kind() == Kind.APP && app.icon() != null) normal.add(app.icon());
        var launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (var row : pm.queryIntentActivities(launch, PackageManager.ResolveInfoFlags.of(
                PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS))) {
            if (Thread.currentThread().isInterrupted()) return;
            var info = row.activityInfo;
            if (info == null || !info.exported || !info.enabled) continue;
            var component = new ComponentName(info.packageName, info.name);
            if (normal.contains(component) || !dormant(pm, info.packageName)) continue;
            String appId = "app:" + component.flattenToShortString();
            result.add(new Entry("dormant:" + component.flattenToShortString(), row.loadLabel(pm).toString(),
                    prefs.getString("alias:" + appId, ""), Kind.DORMANT_APP, null, component, "休止中・アプリ情報"));
        }
    }

    private static LauncherApps.ShortcutQuery shortcutQuery() {
        return new LauncherApps.ShortcutQuery().setQueryFlags(SHORTCUT_FLAGS);
    }

    private static boolean validShortcut(ShortcutInfo shortcut) {
        return shortcut.isEnabled() && (shortcut.isDynamic() || shortcut.isDeclaredInManifest())
                && android.os.Process.myUserHandle().equals(shortcut.getUserHandle())
                && shortcut.getShortLabel() != null && !shortcut.getShortLabel().toString().isBlank();
    }

    private static String shortcutId(ShortcutInfo shortcut) {
        return "shortcut:" + shortcut.getPackage() + ":" + shortcut.getId();
    }

    static void shortcuts(Context context, List<Entry> apps, List<Entry> result) {
        if (!shortcutAccess(context)) throw new SecurityException("Shortcut host unavailable");
        var launcher = context.getSystemService(LauncherApps.class);
        var byPackage = new HashMap<String, Entry>();
        for (var app : apps) if (app.kind() == Kind.APP && app.icon() != null)
            byPackage.putIfAbsent(app.icon().getPackageName(), app);
        var shortcuts = launcher.getShortcuts(shortcutQuery(), android.os.Process.myUserHandle());
        if (shortcuts == null) throw new IllegalStateException("Shortcut query unavailable");
        for (var shortcut : shortcuts) {
            if (Thread.currentThread().isInterrupted()) return;
            var app = byPackage.get(shortcut.getPackage());
            if (app == null || !validShortcut(shortcut)) continue;
            String longer = shortcut.getLongLabel() == null ? "" : shortcut.getLongLabel().toString();
            result.add(new Entry(shortcutId(shortcut), shortcut.getShortLabel().toString(),
                    (app.title() + " " + longer).strip(), Kind.SHORTCUT, null, app.icon(),
                    app.title() + " · ショートカット"));
        }
    }

    static boolean open(Context context, SharedPreferences prefs, Entry shown) {
        try {
            if (shown.kind() == Kind.SETTING && prefs.getBoolean(SETTINGS, false)) {
                for (var item : SETTING_TARGETS) if (shown.id().equals("setting:" + item.id())) {
                    var current = systemIntent(context, new Intent(item.action()));
                    if (current == null || shown.action() == null || !current.filterEquals(shown.action())) return false;
                    context.startActivity(current);
                    return true;
                }
            } else if (shown.kind() == Kind.DORMANT_APP && prefs.getBoolean(DORMANT, false)
                    && unlocked(context) && shown.icon() != null) {
                String pkg = shown.icon().getPackageName();
                if (!dormant(context.getPackageManager(), pkg)
                        || !shown.id().equals("dormant:" + shown.icon().flattenToShortString())) return false;
                var current = systemIntent(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", pkg, null)));
                if (current == null) return false;
                context.startActivity(current);
                return true;
            } else if (shown.kind() == Kind.SHORTCUT && prefs.getBoolean(SHORTCUTS, false)
                    && shortcutAccess(context) && shown.icon() != null) {
                String pkg = shown.icon().getPackageName();
                String prefix = "shortcut:" + pkg + ":";
                if (!shown.id().startsWith(prefix) || shown.id().length() == prefix.length()) return false;
                String id = shown.id().substring(prefix.length());
                var launcher = context.getSystemService(LauncherApps.class);
                var current = launcher.getShortcuts(shortcutQuery().setPackage(pkg).setShortcutIds(List.of(id)),
                        android.os.Process.myUserHandle());
                if (current == null || current.stream().noneMatch(s -> validShortcut(s)
                        && shortcutId(s).equals(shown.id()) && s.getShortLabel().toString().equals(shown.title()))) return false;
                launcher.startShortcut(pkg, id, null, null, android.os.Process.myUserHandle());
                return true;
            }
        } catch (RuntimeException unavailable) { return false; }
        return false;
    }

    /** Observe dynamic changes only while the owning Activity is active. */
    static Runnable observeShortcuts(Context context, Runnable changed) {
        if (!shortcutAccess(context)) return null;
        var launcher = context.getSystemService(LauncherApps.class);
        var callback = new LauncherApps.Callback() {
            @Override public void onPackageRemoved(String pkg, UserHandle user) {}
            @Override public void onPackageAdded(String pkg, UserHandle user) {}
            @Override public void onPackageChanged(String pkg, UserHandle user) {}
            @Override public void onPackagesAvailable(String[] packages, UserHandle user, boolean replacing) {}
            @Override public void onPackagesUnavailable(String[] packages, UserHandle user, boolean replacing) {}
            @Override public void onShortcutsChanged(String pkg, List<ShortcutInfo> shortcuts, UserHandle user) {
                if (android.os.Process.myUserHandle().equals(user)) changed.run();
            }
        };
        try {
            launcher.registerCallback(callback, new Handler(Looper.getMainLooper()));
            return () -> launcher.unregisterCallback(callback);
        } catch (RuntimeException unavailable) { return null; }
    }
}
