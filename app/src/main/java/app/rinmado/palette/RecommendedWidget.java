package app.rinmado.palette;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.TextAppearanceSpan;
import android.util.Log;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public final class RecommendedWidget extends AppWidgetProvider {
    static final String SETTINGS = "app.rinmado.palette.widget.RECOMMENDED_SETTINGS";
    static final String MODE = "recommendedWidgetMode", SHAPE = "recommendedWidgetShape", COMPACT = "recommendedWidgetCompact",
        LABELS = "recommendedWidgetLabels", BACKGROUND = "recommendedWidgetBackground";
    private static final int MAX_HOST_SIZES = 16;
    private static final String APP_LINK = "rinmado-widget";
    private static final java.util.concurrent.Executor WORKER = Executors.newSingleThreadExecutor();
    private static final Object UPDATES = new Object();
    private static final RecommendationOrder ORDER = new RecommendationOrder();
    private static boolean screenReceiverRegistered;
    private static final android.content.BroadcastReceiver SCREEN_OFF = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) return;
            ORDER.nextScreen();
            updateAsync(context, AppWidgetManager.getInstance(context), null, goAsync());
        }
    };

    private static synchronized void listenForScreenOff(Context app, AppWidgetManager manager) {
        if (screenReceiverRegistered || manager.getAppWidgetIds(new ComponentName(app, RecommendedWidget.class)).length == 0) return;
        app.registerReceiver(SCREEN_OFF, new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED);
        screenReceiverRegistered = true;
    }

    @Override public void onDisabled(Context context) {
        synchronized (RecommendedWidget.class) {
            if (screenReceiverRegistered) {
                context.getApplicationContext().unregisterReceiver(SCREEN_OFF);
                screenReceiverRegistered = false;
            }
            ORDER.nextScreen();
        }
    }
    private static UpdateBatch queued = new UpdateBatch();
    private static boolean draining;

    // Coalesce requests received during an update. Every goAsync result still gets finished.
    private static final class UpdateBatch {
        final Set<Integer> ids = new java.util.LinkedHashSet<>();
        final List<PendingResult> pending = new ArrayList<>();
        boolean all;
        void add(int[] targets, PendingResult result) {
            if (targets == null) all = true;
            else for (int id : targets) ids.add(id);
            if (result != null) pending.add(result);
        }
        boolean empty() { return !all && ids.isEmpty() && pending.isEmpty(); }
        int[] targets(Context app, AppWidgetManager manager) {
            if (all) for (int id : manager.getAppWidgetIds(new ComponentName(app, RecommendedWidget.class))) ids.add(id);
            return ids.stream().mapToInt(Integer::intValue).toArray();
        }
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAsync(context, manager, ids, goAsync());
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAsync(context, manager, new int[]{id}, goAsync());
    }

    static void refresh(Context context) {
        var app = context.getApplicationContext();
        var manager = AppWidgetManager.getInstance(app);
        updateAsync(app, manager, null, null);
    }

    private static void updateAsync(Context context, AppWidgetManager manager, int[] ids, PendingResult pending) {
        var app = context.getApplicationContext();
        synchronized (UPDATES) {
            queued.add(ids, pending);
            if (draining) return;
            draining = true;
        }
        WORKER.execute(() -> {
            while (true) {
                UpdateBatch batch;
                synchronized (UPDATES) {
                    if (queued.empty()) {
                        draining = false;
                        return;
                    }
                    batch = queued;
                    queued = new UpdateBatch();
                }
                try {
                    int[] targets = batch.targets(app, manager);
                    if (targets.length > 0) {
                        listenForScreenOff(app, manager);
                        update(app, manager, targets);
                    }
                } catch (RuntimeException failure) {
                    Log.w("Rinmado", "Could not update recommended apps widget");
                } finally {
                    for (var result : batch.pending) {
                        try { result.finish(); }
                        catch (RuntimeException alreadyFinished) { Log.w("Rinmado", "Widget update result was closed"); }
                    }
                }
            }
        });
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        var prefs = context.getSharedPreferences("rinmado", Context.MODE_PRIVATE);
        var apps = recommendedApps(context, prefs);
        boolean compact = prefs.getBoolean(COMPACT, false);
        boolean labels = prefs.getBoolean(LABELS, false);
        boolean background = prefs.getBoolean(BACKGROUND, false);
        var shape = WidgetLayout.Shape.fromPreference(prefs.getInt(SHAPE, 0));
        var sizesById = new LinkedHashMap<Integer, List<SizeF>>();
        var fits = new LinkedHashMap<SizeF, WidgetLayout>();
        for (int id : ids) {
            var sizes = supportedSizes(manager.getAppWidgetOptions(id));
            sizesById.put(id, sizes);
            for (var size : sizes) {
                fits.computeIfAbsent(size, key -> WidgetLayout.fit(key.getWidth(), key.getHeight(), compact, labels, shape));
            }
        }
        int maxCards = fits.values().stream().mapToInt(WidgetLayout::capacity).max().orElse(0);
        int iconDp = compact ? 32 : 40;
        var cards = new ArrayList<AppCard>();
        var pm = context.getPackageManager();
        int size = Math.min(512, Math.max(1, Math.round(iconDp * context.getResources().getDisplayMetrics().density)));
        var iconStyle = IconStyle.forWidget(context, prefs);
        for (var app : apps) {
            if (cards.size() == maxCards) break;
            try {
                var spec = iconStyle.spec(app.icon());
                var drawable = spec == null ? pm.getActivityIcon(app.icon()) : spec.source(context, app.icon(), size);
                var bitmap = spec == null ? Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888) : spec.render(drawable, size);
                if (spec == null) {
                    drawable.setBounds(0, 0, size, size);
                    drawable.draw(new Canvas(bitmap));
                }
                cards.add(new AppCard(app, bitmap));
            } catch (PackageManager.NameNotFoundException | RuntimeException removed) {
                // This app was removed while the widget was being updated.
            }
        }
        for (var entry : sizesById.entrySet()) {
            var layouts = new LinkedHashMap<SizeF, RemoteViews>();
            for (var hostSize : entry.getValue()) {
                // Android attaches the size to the RemoteViews instance.
                layouts.put(hostSize, render(context, cards, fits.get(hostSize), background));
            }
            manager.updateAppWidget(entry.getKey(), new RemoteViews(layouts));
        }
    }

    private static List<SizeF> supportedSizes(Bundle options) {
        var sizes = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF.class);
        if (sizes != null) {
            var valid = sizes.stream().filter(size -> size != null && size.getWidth() > 0 && size.getHeight() > 0)
                .distinct().limit(MAX_HOST_SIZES).collect(Collectors.toList());
            if (!valid.isEmpty()) return valid;
        }
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        int maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (minWidth <= 0) minWidth = maxWidth > 0 ? maxWidth : 256;
        if (minHeight <= 0) minHeight = maxHeight > 0 ? maxHeight : 52;
        maxWidth = Math.max(minWidth, maxWidth);
        maxHeight = Math.max(minHeight, maxHeight);
        // Older launchers report a range. The host can choose the best fitting corner.
        return List.of(new SizeF(minWidth, minHeight), new SizeF(maxWidth, minHeight),
            new SizeF(minWidth, maxHeight), new SizeF(maxWidth, maxHeight)).stream().distinct().collect(Collectors.toList());
    }

    private static List<DeviceIndex.Entry> recommendedApps(Context context, SharedPreferences prefs) {
        var habits = new Personalization(context, prefs);
        long now = System.currentTimeMillis();
        var time = ZonedDateTime.now();
        var connections = SceneConnections.forWidget(context, prefs);
        var selection = HabitSettings.resolve(habits.scenes(), prefs, time, connections);
        var apps = new DeviceIndex(context, prefs).apps();
        boolean remember = prefs.getBoolean("rememberLaunches", true);
        long screenCycle = ORDER.screenCycle();
        try { Personalization.awaitQueuedWrites(); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return List.of(); }
        long learningRevision = Personalization.learningRevision();
        var local = remember ? habits.historySnapshot(now) : List.<Habits.Use>of();
        int mode = prefs.getInt(MODE, -1);
        if (mode < 0) mode = prefs.getInt("habitMode", Habits.CONTEXT);
        return ORDER.arrange(apps, habits, prefs, selection, time, local, learningRevision, screenCycle, mode);
    }

    record AppCard(DeviceIndex.Entry app, Bitmap icon) {}

    // RemoteViews transports framework spans to the launcher. Keep opaque labels unstyled.
    private static CharSequence label(Context context, String text, boolean background) {
        if (background || text.isEmpty()) return text;
        var result = new SpannableString(text);
        result.setSpan(new TextAppearanceSpan(context, R.style.WidgetWallpaperLabel),
                0, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    static RemoteViews render(Context context, List<AppCard> cards, WidgetLayout fit, boolean background) {
        String pkg = context.getPackageName();
        var views = new RemoteViews(pkg, background ? R.layout.recommended_widget : R.layout.recommended_clear_widget);
        views.removeAllViews(R.id.recommended_grid);
        views.setViewVisibility(R.id.recommended_empty, cards.isEmpty() ? View.VISIBLE : View.GONE);
        if (cards.isEmpty()) {
            views.setTextViewText(R.id.recommended_empty,
                    label(context, context.getString(R.string.widget_recommended_empty), background));
            views.setOnClickPendingIntent(R.id.recommended_empty, PaletteWidgets.paletteLink(context, SETTINGS));
            return views;
        }
        int count = Math.min(fit.capacity(), cards.size());
        for (int r = 0; r < fit.rows() && r * fit.columns() < count; r++) {
            var row = new RemoteViews(pkg, R.layout.recommended_row);
            for (int c = 0; c < fit.columns(); c++) {
                var item = new RemoteViews(pkg, R.layout.recommended_cell);
                item.setViewLayoutHeight(R.id.recommended_cell, fit.rowHeight(), TypedValue.COMPLEX_UNIT_DIP);
                int i = r * fit.columns() + c;
                if (i >= count) {
                    item.setViewVisibility(R.id.recommended_cell, View.INVISIBLE);
                } else {
                    var card = cards.get(i);
                    item.setViewLayoutWidth(R.id.recommended_icon, fit.iconSize(), TypedValue.COMPLEX_UNIT_DIP);
                    item.setViewLayoutHeight(R.id.recommended_icon, fit.iconSize(), TypedValue.COMPLEX_UNIT_DIP);
                    item.setImageViewBitmap(R.id.recommended_icon, card.icon());
                    item.setViewVisibility(R.id.recommended_app_label, fit.labels() ? View.VISIBLE : View.GONE);
                    item.setTextViewText(R.id.recommended_app_label, label(context, card.app().title(), background));
                    item.setContentDescription(R.id.recommended_cell, card.app().title() + " を開く");
                    item.setOnClickPendingIntent(R.id.recommended_cell, appLink(context, card.app().icon()));
                }
                row.addView(R.id.recommended_row, item);
            }
            views.addView(R.id.recommended_grid, row);
        }
        return views;
    }

    static PendingIntent appLink(Context context, ComponentName component) {
        var launch = new Intent(context, Launch.class)
            .setData(Uri.fromParts(APP_LINK, component.flattenToShortString(), null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean launchable(Context context, ComponentName component) {
        return component != null && (!component.getPackageName().equals(context.getPackageName())
            || component.equals(new ComponentName(context, PaletteActivity.class)));
    }

    public static final class Launch extends Activity {
        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            boolean opened = false;
            try {
                var data = getIntent().getData();
                var component = data == null || !APP_LINK.equals(data.getScheme())
                    ? null : ComponentName.unflattenFromString(data.getSchemeSpecificPart());
                if (!launchable(this, component)) return;
                if(!DeviceIndex.launchApp(this,component)){
                    Toast.makeText(this,R.string.widget_app_unavailable,Toast.LENGTH_SHORT).show();
                    return;
                }
                opened = true;
                var prefs = getSharedPreferences("rinmado", MODE_PRIVATE);
                if (prefs.getBoolean("rememberLaunches", true)) {
                    var app = getApplicationContext();
                    var habits = new Personalization(app, prefs);
                    var time = ZonedDateTime.now();
                    // Do not wait for radios before launching. With no foreground snapshot,
                    // a connection-dependent launch is recorded without scene attribution.
                    var scene = HabitSettings.resolve(habits, prefs, time);
                    habits.recordLater("app:" + component.flattenToShortString(), component.getPackageName(),
                        time.toInstant().toEpochMilli(), scene.learningScene(), "", () -> {});
                }
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                Toast.makeText(this, R.string.widget_app_unavailable, Toast.LENGTH_SHORT).show();
            } finally {
                if (!opened) refresh(this);
                finish();
            }
        }
    }
}
