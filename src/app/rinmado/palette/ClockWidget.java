package app.rinmado.palette;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

public final class ClockWidget extends AppWidgetProvider {
    static void pin(Context c) {
        var manager = AppWidgetManager.getInstance(c);
        if (!manager.isRequestPinAppWidgetSupported() ||
            !manager.requestPinAppWidget(new ComponentName(c, ClockWidget.class), null, null))
            Toast.makeText(c, "他のホームのウィジェット一覧から「Rinmado 時計」を追加できます。", Toast.LENGTH_LONG).show();
    }

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        for (int id : ids) render(c, manager, id, manager.getAppWidgetOptions(id));
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle options) {
        render(c, manager, id, options);
    }
    private static void render(Context c, AppWidgetManager manager, int id, Bundle options) {
        var v = new RemoteViews(c.getPackageName(), R.layout.clock_widget);
        int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 96);
        float scale = Math.max(1f, c.getResources().getConfiguration().fontScale);
        v.setViewVisibility(R.id.clock_date, width >= 246 * scale ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.clock_battery, width >= 168 * scale ? View.VISIBLE : View.GONE);
        int height=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,48);
        boolean date=width>=246*scale;
        boolean batteryVisible=width>=168*scale;
        float timeWidth=(width-(batteryVisible?72:0))/(date?2f:1f);
        v.setTextViewTextSize(R.id.clock_time,android.util.TypedValue.COMPLEX_UNIT_DIP,
            Math.max(18f,Math.min(52*scale,Math.min(timeWidth/2.85f,height*.78f))));
        int value = c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        String battery = value < 0 || value > 100 ? "電池" : value + "%";
        v.setTextViewText(R.id.clock_battery, battery);
        v.setContentDescription(R.id.clock_battery, "更新時の電池残量 " + battery + "、使用状況を開く");
        for (int target : new int[]{R.id.clock_time, R.id.clock_date, R.id.clock_battery}) {
            Intent i = new Intent(c, Open.class).putExtra("target", target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            v.setOnClickPendingIntent(target, PendingIntent.getActivity(c, target, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        manager.updateAppWidget(id, v);
    }

    public static final class Open extends Activity {
        @Override public void onCreate(Bundle saved) {
            super.onCreate(saved);
            try {
                int id = getIntent().getIntExtra("target", 0);
                Intent action;
                if (id == R.id.clock_time) {
                    String savedId = getSharedPreferences("rinmado", MODE_PRIVATE).getString("clockApp", "");
                    ComponentName preferred = savedId.startsWith("app:")
                        ? ComponentName.unflattenFromString(savedId.substring(4)) : null;
                    var provider = new Intent(AlarmClock.ACTION_SHOW_ALARMS).resolveActivity(getPackageManager());
                    action = preferred != null ? DeviceIndex.appIntent(preferred)
                        : provider == null ? null : getPackageManager().getLaunchIntentForPackage(provider.getPackageName());
                    if (action == null) action = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                } else if (id == R.id.clock_date) {
                    action = new Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(CalendarContract.CONTENT_URI,
                        "time/" + System.currentTimeMillis()));
                } else if (id == R.id.clock_battery) action = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
                else return;
                try { startActivity(action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (android.content.ActivityNotFoundException | SecurityException e) {
                    if (id != R.id.clock_battery) throw e;
                    Toast.makeText(this, "端末設定からバッテリーを開いてください", Toast.LENGTH_LONG).show();
                    startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            } catch (android.content.ActivityNotFoundException | SecurityException e) {
                Toast.makeText(this, "開けませんでした。時計はRinmadoで時刻を長押しして指定できます。", Toast.LENGTH_LONG).show();
            } finally { finish(); }
        }
    }
}
