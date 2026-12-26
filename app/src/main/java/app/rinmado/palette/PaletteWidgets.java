package app.rinmado.palette;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public final class PaletteWidgets {
    static final String SEARCH = "app.rinmado.palette.widget.SEARCH";
    static final String PIN_SETUP = "app.rinmado.palette.widget.PIN_SETUP";

    public static final class Search extends AppWidgetProvider {
        @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
            var views = new RemoteViews(context.getPackageName(), R.layout.search_widget);
            views.setOnClickPendingIntent(R.id.widget_search, paletteLink(context, SEARCH));
            if (ids.length > 0) manager.updateAppWidget(ids, views);
        }
    }

    static PendingIntent paletteLink(Context context, String action) {
        var intent = new Intent(context, SEARCH.equals(action) ? PaletteActivity.SearchShortcut.class : PaletteActivity.class).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }
}
