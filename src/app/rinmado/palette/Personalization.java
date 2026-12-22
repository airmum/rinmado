package app.rinmado.palette;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;

final class Personalization {
    static final int AUTOMATIC = 0, PIN = 1, HIDE = 2;
    // Local to the UI owner. Never share history through the process-wide app catalog.
    private String historySource;
    private List<Habits.Use> recent = List.of();
    private final Context context;
    private final SharedPreferences prefs;

    Personalization(Context context, SharedPreferences prefs) {
        this.context = context;
        this.prefs = prefs;
    }

    List<Habits.Use> localHistory(long now) {
        var source = prefs.getString("habitHistory", "[]");
        if (source.equals(historySource) && (recent.isEmpty() ||
                recent.get(0).time() >= now - Habits.RETENTION && recent.get(recent.size() - 1).time() <= now))
            return recent;
        recent = List.copyOf(readHistory(now, true));
        historySource = source;
        return recent;
    }

    List<Habits.Use> historySnapshot(long now) {
        return readHistory(now, false);
    }

    private List<Habits.Use> readHistory(long now, boolean prune) {
        var events = new ArrayList<Habits.Use>();
        JSONArray saved = array("habitHistory");
        for (int i = 0; i < saved.length(); i++) {
            JSONArray item = saved.optJSONArray(i);
            if (item == null) continue;
            var event = new Habits.Use(item.optString(0), item.optLong(1), item.optString(2),
                item.optString(3), item.optString(4));
            if (!event.packageName().isEmpty()) events.add(event);
        }
        var retained = Habits.history(events, List.of(), now);
        if (prune && retained.size() != saved.length()) prefs.edit().putString("habitHistory", encode(retained)).apply();
        return retained;
    }

    List<Habits.Use> record(String appId, String packageName, long now, String scene, String shortQuery) {
        var events = new ArrayList<>(localHistory(now));
        events.add(new Habits.Use(packageName, now, scene, shortQuery.isEmpty() ? "" : appId, shortQuery));
        var retained = Habits.history(events, List.of(), now);
        String key = "usage:" + appId;
        recent = List.copyOf(retained);
        historySource = encode(retained);
        prefs.edit().putString("habitHistory", historySource)
            .putInt(key, Math.min(10000, prefs.getInt(key, 0) + 1)).apply();
        return retained;
    }

    private static String encode(List<Habits.Use> events) {
        var history = new JSONArray();
        for (Habits.Use item : events) {
            var event = new JSONArray().put(item.packageName()).put(item.time()).put(item.scene());
            if (!item.shortQuery().isEmpty()) event.put(item.appId()).put(item.shortQuery());
            history.put(event);
        }
        return history.toString();
    }

    void reset() {
        historySource = null;
        recent = List.of();
        var edit = prefs.edit().remove("habitHistory").remove("deviceHabits");
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("usage:")) edit.remove(key);
        }
        edit.apply();
    }

    List<Habits.Scene> scenes() {
        var scenes = new ArrayList<Habits.Scene>();
        JSONArray saved = array("scenes");
        for (int i = 0; i < saved.length(); i++) {
            var item = saved.optJSONArray(i);
            if (item == null || item.optString(0).isEmpty() || item.optString(1).isBlank()) continue;
            scenes.add(new Habits.Scene(item.optString(0), item.optString(1), item.optInt(2), item.optInt(3), item.optInt(4)));
        }
        return scenes;
    }

    void saveScene(Habits.Scene change) {
        var scenes = scenes();
        for (int i = 0; i < scenes.size(); i++) {
            if (!scenes.get(i).id().equals(change.id())) continue;
            scenes.set(i, change);
            writeScenes(scenes);
            return;
        }
        scenes.add(change);
        writeScenes(scenes);
    }

    void deleteScene(String id) {
        var scenes = scenes();
        scenes.removeIf(scene -> scene.id().equals(id));
        if (prefs.getString("activeScene", "auto").equals(id)) prefs.edit().remove("activeScene").apply();
        prefs.edit().remove("pin:" + id).remove("hide:" + id).apply();
        writeScenes(scenes);
    }

    private void writeScenes(List<Habits.Scene> scenes) {
        var saved = new JSONArray();
        for (Habits.Scene s : scenes) {
            saved.put(new JSONArray().put(s.id()).put(s.name()).put(s.days()).put(s.start()).put(s.end()));
        }
        prefs.edit().putString("scenes", saved.toString()).apply();
    }

    Set<String> pinned(String scene) {
        return prefs.getStringSet("pin:" + scene, Set.of());
    }

    Set<String> hidden(String scene) {
        return prefs.getStringSet("hide:" + scene, Set.of());
    }

    void rule(String scene, String entry, int mode) {
        var pins = new java.util.HashSet<>(pinned(scene));
        var hidden = new java.util.HashSet<>(hidden(scene));
        pins.remove(entry);
        hidden.remove(entry);
        if (mode == PIN) pins.add(entry);
        if (mode == HIDE) hidden.add(entry);
        prefs.edit().putStringSet("pin:" + scene, pins).putStringSet("hide:" + scene, hidden).apply();
    }

    boolean deviceAccess() {
        var ops = context.getSystemService(AppOpsManager.class);
        return ops != null && ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(), context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    java.util.Map<String, Double> foregroundTimes(ZonedDateTime now) {
        var usage = context.getSystemService(UsageStatsManager.class);
        if (usage == null) return java.util.Map.of();
        long start = now.toLocalDate().minusDays(6).atStartOfDay(now.getZone()).toInstant().toEpochMilli();
        try {
            var stats = usage.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now.toInstant().toEpochMilli());
            if (stats == null) return java.util.Map.of();
            var times = new java.util.HashMap<String, Double>();
            for (var stat : stats) {
                long elapsed = stat.getTotalTimeInForeground();
                if (elapsed > 0) times.merge(stat.getPackageName(), (double) elapsed, Double::sum);
            }
            return times;
        } catch (SecurityException revoked) {
            return java.util.Map.of();
        }
    }

    private record Window(Set<String> allowed,long until,List<Habits.Use> events){}
    private volatile Window previous;
    void forgetDevice(){previous=null;}
    List<Habits.Use> deviceHistory(List<DeviceIndex.Entry> entries, long now) {
        if (!prefs.getBoolean("deviceHabits", false) || !deviceAccess()) {forgetDevice();return List.of();}
        var allowed = new java.util.HashSet<String>();
        for (var entry : entries) {
            if (entry.icon() != null) allowed.add(entry.icon().getPackageName());
        }
        var pm = context.getPackageManager();
        for (var home : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.ResolveInfoFlags.of(0))) {
            allowed.remove(home.activityInfo.packageName);
        }
        var events = new ArrayDeque<Habits.Use>();
        try {
            var usage = context.getSystemService(UsageStatsManager.class);
            if (usage == null) return List.of();
            long cutoff=now-Duration.ofDays(7).toMillis();
            long from=cutoff;
            var old=previous;
            if(old!=null && now>=old.until && now-old.until<300000 && old.allowed.equals(allowed)){
                // Re-read the last minute to include events delivered out of order.
                from=old.until-60000;
                for(var use:old.events)if(use.time()>=cutoff && use.time()<from)events.add(use);
            }
            var stream = usage.queryEvents(from,now);
            if(stream==null){forgetDevice();return List.of();}
            var event = new UsageEvents.Event();
            while (stream != null && stream.hasNextEvent()) {
                if (Thread.currentThread().isInterrupted()) return List.of();
                stream.getNextEvent(event);
                if (event.getEventType() != UsageEvents.Event.ACTIVITY_RESUMED || !allowed.contains(event.getPackageName())) continue;
                var last = events.peekLast();
                if (last != null && last.packageName().equals(event.getPackageName()) &&
                    event.getTimeStamp() - last.time() < 60_000) continue;
                if (events.size() == Habits.LIMIT) events.removeFirst();
                events.add(new Habits.Use(event.getPackageName(), event.getTimeStamp(), ""));
            }
        } catch (RuntimeException revoked) {
            forgetDevice();return List.of();
        }
        if(Thread.currentThread().isInterrupted() || !prefs.getBoolean("deviceHabits",false) || !deviceAccess()){
            forgetDevice();return List.of();
        }
        var result=List.copyOf(events);
        previous=new Window(Set.copyOf(allowed),now,result);
        return result;
    }

    private JSONArray array(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (JSONException invalid) {
            return new JSONArray();
        }
    }
}
