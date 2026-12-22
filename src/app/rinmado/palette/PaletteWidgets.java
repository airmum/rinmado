package app.rinmado.palette;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.text.Collator;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class PaletteWidgets {
    static final String SEARCH = "app.rinmado.palette.widget.SEARCH";
    static final String PIN_SETUP = "app.rinmado.palette.widget.PIN_SETUP";
    private static final int[] SLOTS = {R.id.widget_pin_1, R.id.widget_pin_2, R.id.widget_pin_3, R.id.widget_pin_4};

    public static final class Search extends AppWidgetProvider {
        @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
            var views = new RemoteViews(context.getPackageName(), R.layout.search_widget);
            views.setOnClickPendingIntent(R.id.widget_search, paletteLink(context, SEARCH));
            if (ids.length > 0) manager.updateAppWidget(ids, views);
        }
    }

    private static final java.util.concurrent.Executor worker = java.util.concurrent.Executors.newSingleThreadExecutor();

    public static final class Favorites extends AppWidgetProvider {
        @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
            enqueue(context, manager, ids, goAsync());
        }

        @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
            enqueue(context, manager, new int[]{id}, goAsync());
        }
    }

    static void refreshFavorites(Context context) {
        var manager = AppWidgetManager.getInstance(context);
        enqueue(context, manager, null, null);
    }

    private static void enqueue(Context context, AppWidgetManager manager, int[] ids,
                                android.content.BroadcastReceiver.PendingResult result) {
        var app = context.getApplicationContext();
        worker.execute(() -> {
            try {
                updateFavorites(app, manager, ids != null ? ids :
                    manager.getAppWidgetIds(new ComponentName(app, Favorites.class)));
            } catch (RuntimeException failure) {
                android.util.Log.w("Rinmado", "Could not update favorites widget", failure);
            } finally {
                if (result != null) result.finish();
            }
        });
    }

    private static void updateFavorites(Context context, AppWidgetManager manager, int[] ids) {
        if (ids.length == 0) return;
        List<Favorite> pins = favorites(context);
        for (int id : ids) {
            int width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200);
            int capacity = Math.min(SLOTS.length, Math.max(1, (width - 8) / 48));
            var views = new RemoteViews(context.getPackageName(), R.layout.favorites_widget);
            views.setViewVisibility(R.id.widget_pin_setup, pins.isEmpty() ? View.VISIBLE : View.GONE);
            if (pins.isEmpty()) {
                views.setContentDescription(R.id.widget_pin_setup, context.getString(R.string.widget_pin_setup));
                views.setOnClickPendingIntent(R.id.widget_pin_setup, paletteLink(context, PIN_SETUP));
            }
            for (int i = 0; i < SLOTS.length; i++) {
                boolean shown = i < Math.min(pins.size(), capacity);
                views.setViewVisibility(SLOTS[i], shown ? View.VISIBLE : View.GONE);
                if (!shown) continue;
                Favorite pin = pins.get(i);
                var launch = RecommendedWidget.appLink(context,pin.app().icon());
                views.setOnClickPendingIntent(SLOTS[i], launch);
                views.setImageViewBitmap(SLOTS[i], pin.icon());
                views.setContentDescription(SLOTS[i], pin.app().title());
            }
            manager.updateAppWidget(id, views);
        }
    }

    private record Favorite(DeviceIndex.Entry app, Bitmap icon) {}

    private static List<Favorite> favorites(Context context) {
        var prefs = context.getSharedPreferences("rinmado", Context.MODE_PRIVATE);
        var habits = new Personalization(context, prefs);
        var scene = HabitSettings.activeScene(habits, prefs, ZonedDateTime.now());
        var pins = habits.pinned(scene.id());
        if (pins.isEmpty()) return List.of();
        var apps = new DeviceIndex(context, prefs).apps().stream()
            .filter(app -> app.kind() == DeviceIndex.Kind.APP && pins.contains(app.id()))
            .sorted(Comparator.comparing(DeviceIndex.Entry::title, Collator.getInstance())
                .thenComparing(DeviceIndex.Entry::id))
            .collect(java.util.stream.Collectors.toList());
        int size = Math.round(36 * context.getResources().getDisplayMetrics().density);
        var pm = context.getPackageManager();
        var result = new ArrayList<Favorite>();
        for (var app : apps) {
            if (result.size() == SLOTS.length) break;
            try {
                var drawable = pm.getActivityIcon(app.icon());
                var bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                drawable.setBounds(0, 0, size, size);
                drawable.draw(new Canvas(bitmap));
                result.add(new Favorite(app, bitmap));
            } catch (PackageManager.NameNotFoundException removed) {
                // An app can be removed after the index is loaded.
            }
        }
        return result;
    }

    static PendingIntent paletteLink(Context context, String action) {
        var intent = new Intent(context, PaletteActivity.class).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }
}
