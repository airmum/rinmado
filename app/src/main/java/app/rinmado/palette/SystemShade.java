package app.rinmado.palette;

import android.content.Context;

/** Opens the system shade only in response to a user's launcher gesture. */
final class SystemShade {
    private SystemShade() {}

    static boolean open(Context context) {
        try {
            var statusBar = context.getSystemService(android.app.StatusBarManager.class);
            if (statusBar == null) return false;
            // Android grants EXPAND_STATUS_BAR, but this entry point is outside the public SDK.
            statusBar.getClass().getMethod("expandNotificationsPanel").invoke(statusBar);
            return true;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }
}
