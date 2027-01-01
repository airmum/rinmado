package app.rinmado.palette;

import static org.junit.Assert.*;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.os.UserManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowLauncherApps;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SearchExpansionTest {
    private final Context context = RuntimeEnvironment.getApplication();

    private ComponentName install(String pkg, boolean system, String action) {
        var app = new ApplicationInfo();
        app.packageName = pkg;
        app.enabled = true;
        app.flags = ApplicationInfo.FLAG_INSTALLED | (system ? ApplicationInfo.FLAG_SYSTEM : 0);
        var activity = new ActivityInfo();
        activity.packageName = pkg;
        activity.name = pkg + ".Screen";
        activity.enabled = true;
        activity.exported = true;
        activity.applicationInfo = app;
        var pkgInfo = new PackageInfo();
        pkgInfo.packageName = pkg;
        pkgInfo.applicationInfo = app;
        pkgInfo.activities = new ActivityInfo[]{activity};
        var shadow = Shadows.shadowOf(context.getPackageManager());
        shadow.installPackage(pkgInfo);
        if (action != null) {
            var resolve = new ResolveInfo();
            resolve.activityInfo = activity;
            resolve.isDefault = true;
            shadow.addResolveInfoForIntent(new Intent(action), resolve);
        }
        return new ComponentName(pkg, activity.name);
    }

    @Test public void optionalProvidersAreOffByDefaultAndSystemSettingIsRevalidated() {
        var prefs = context.getSharedPreferences("expansion", 0);
        var catalog = new Catalog(context, prefs);
        assertFalse(catalog.allowed(DeviceIndex.Kind.SETTING));
        assertFalse(catalog.allowed(DeviceIndex.Kind.DORMANT_APP));
        assertFalse(catalog.allowed(DeviceIndex.Kind.SHORTCUT));
        install("fixture.thirdparty", false, Settings.ACTION_DISPLAY_SETTINGS);
        var rows = new ArrayList<DeviceIndex.Entry>();
        SearchExpansion.settings(context, rows);
        assertFalse(rows.stream().anyMatch(e -> e.id().equals("setting:display")));
        var system = install("fixture.system", true, Settings.ACTION_SOUND_SETTINGS);
        rows.clear();
        SearchExpansion.settings(context, rows);
        var sound = rows.stream().filter(e -> e.id().equals("setting:sound")).findFirst().orElseThrow();
        assertEquals(system, sound.action().getComponent());
        assertFalse(SearchExpansion.open(context, prefs, sound));
        prefs.edit().putBoolean(SearchExpansion.SETTINGS, true).commit();
        assertTrue(catalog.allowed(DeviceIndex.Kind.SETTING));
        var forged = new DeviceIndex.Entry(sound.id(), sound.title(), sound.alias(), sound.kind(),
                new Intent(Settings.ACTION_DISPLAY_SETTINGS).setComponent(system), null);
        assertFalse(SearchExpansion.open(context, prefs, forged));
    }

    /** Robolectric 4.15.1 does not implement the public dynamic+manifest query combination. */
    @Implements(LauncherApps.class)
    public static class ShortcutQueryFixture extends ShadowLauncherApps {
        static List<ShortcutInfo> rows = List.of();

        @Override @Implementation protected List<ShortcutInfo> getShortcuts(LauncherApps.ShortcutQuery query,
                                                                                android.os.UserHandle user) {
            int flags = ReflectionHelpers.getField(query, "mQueryFlags");
            assertEquals(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST, flags);
            String pkg = ReflectionHelpers.getField(query, "mPackage");
            List<String> ids = ReflectionHelpers.getField(query, "mShortcutIds");
            var result = new ArrayList<ShortcutInfo>();
            for (var item : rows) if ((pkg == null || pkg.equals(item.getPackage()))
                    && (ids == null || ids.contains(item.getId())) && user.equals(item.getUserHandle())) result.add(item);
            return result;
        }
    }

    @Config(shadows = ShortcutQueryFixture.class)
    @Test public void dynamicShortcutRequiresCurrentHostPermissionAndMatchingTarget() {
        var prefs = context.getSharedPreferences("shortcut-expansion", 0);
        var launcher = context.getSystemService(LauncherApps.class);
        var shadow = Shadows.shadowOf(launcher);
        Shadows.shadowOf(context.getSystemService(UserManager.class)).setUserUnlocked(true);
        Shadows.shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceLocked(false);
        shadow.setHasShortcutHostPermission(true);
        var component = new ComponentName(context, PaletteActivity.class);
        var shortcut = new ShortcutInfo.Builder(context, "fixture-id")
                .setShortLabel("新規メモ").setActivity(component)
                .setIntent(new Intent(Intent.ACTION_MAIN).setComponent(component)).build();
        context.getSystemService(ShortcutManager.class).addDynamicShortcuts(List.of(shortcut));
        ShortcutQueryFixture.rows = List.of(shortcut);
        var app = new DeviceIndex.Entry("app:" + component.flattenToShortString(), "Rinmado", "",
                DeviceIndex.Kind.APP, null, component);
        var rows = new ArrayList<DeviceIndex.Entry>();
        SearchExpansion.shortcuts(context, List.of(app), rows);
        var shown = rows.stream().filter(e -> e.id().endsWith(":fixture-id")).findFirst().orElseThrow();
        assertEquals("新規メモ", shown.title());
        assertTrue(shown.detail().contains("Rinmado"));
        assertFalse(SearchExpansion.open(context, prefs, shown));
        prefs.edit().putBoolean(SearchExpansion.SHORTCUTS, true).commit();
        var changed = new DeviceIndex.Entry(shown.id(), "別の操作", shown.alias(), shown.kind(), null, shown.icon());
        assertFalse(SearchExpansion.open(context, prefs, changed));
        shadow.setHasShortcutHostPermission(false);
        assertFalse(SearchExpansion.open(context, prefs, shown));
        assertThrows(SecurityException.class, () -> SearchExpansion.shortcuts(context, List.of(app), new ArrayList<>()));
    }

    @Test public void manuallyDisabledAppIsNotTheDormantState() {
        var component = install("fixture.dormant", false, null);
        var pm = context.getPackageManager();
        assertFalse(SearchExpansion.dormant(pm, component.getPackageName()));
        pm.setApplicationEnabledSetting(component.getPackageName(), PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0);
        assertFalse(SearchExpansion.dormant(pm, component.getPackageName()));
        pm.setApplicationEnabledSetting(component.getPackageName(), PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED, 0);
        assertTrue(SearchExpansion.dormant(pm, component.getPackageName()));
    }
}
