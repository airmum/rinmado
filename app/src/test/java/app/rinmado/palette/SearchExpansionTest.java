package app.rinmado.palette;

import static org.junit.Assert.*;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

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
