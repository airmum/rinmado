package app.rinmado.palette;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import java.net.URI;

final class WebBrowser {
    private static final String SERVICE = "android.support.customtabs.action.CustomTabsService";
    private static final PackageManager.ResolveInfoFlags DEFAULT_ONLY =
        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY);

    static boolean open(Activity activity, URI url, boolean customTabs, boolean dark) {
        var view = new Intent(Intent.ACTION_VIEW, Uri.parse(url.toASCIIString()))
            .addCategory(Intent.CATEGORY_BROWSABLE);
        var pm = activity.getPackageManager();
        var browser = pm.resolveActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://rinmado.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE), DEFAULT_ONLY);
        if (browser != null && !browser.activityInfo.packageName.equals("android")) {
            String packageName = browser.activityInfo.packageName;
            var chosen = new Intent(view).setPackage(packageName);
            if (customTabs && pm.resolveService(new Intent(SERVICE).setPackage(packageName),
                PackageManager.ResolveInfoFlags.of(0)) != null) {
                // The Custom Tabs protocol uses ACTION_VIEW with a nullable session binder.
                var extras = new Bundle();
                extras.putBinder("android.support.customtabs.extra.SESSION", null);
                extras.putInt("androidx.browser.customtabs.extra.COLOR_SCHEME", dark ? 2 : 1);
                if (start(activity, new Intent(chosen).putExtras(extras)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION))) return true;
            }
            if (start(activity, external(chosen))) return true;
        }
        return start(activity, external(view));
    }

    private static Intent external(Intent intent) {
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("android.support.customtabs.extra.user_opt_out", true);
    }

    private static boolean start(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }
}
