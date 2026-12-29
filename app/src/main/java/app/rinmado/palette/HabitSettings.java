package app.rinmado.palette;

import android.content.SharedPreferences;
import java.time.ZonedDateTime;
import java.util.List;

final class HabitSettings {
    record Selection(Habits.Scene scene, String reason, boolean confirmed) {
        String learningScene() { return confirmed ? scene.id() : ""; }
    }

    static Selection resolve(Personalization habits, SharedPreferences prefs, ZonedDateTime now) {
        return resolve(habits.scenes(), prefs, now, SceneConnections.current(habits.context));
    }

    static Selection resolve(List<Habits.Scene> scenes, SharedPreferences prefs, ZonedDateTime now,
                             ConnectionSnapshot connections) {
        String chosen = prefs.getString("activeScene", "auto");
        if (!"auto".equals(chosen)) return new Selection(Habits.active(scenes, chosen, now), "手動", true);

        // The existing priority is a connected scene, in configured order, followed by time.
        // An unknown earlier condition could still win, so use the ordinary view and avoid
        // classifying launches into any scene until the winning condition is known.
        for (var scene : scenes) {
            var bt = connections.getBluetooth().match(prefs.getString("scene.bt:" + scene.id(), null));
            var wifi = connections.getWifi().match(prefs.getString("scene.wifi:" + scene.id(), null));
            if (bt == ConnectionMatch.Yes) return new Selection(scene, "Bluetooth", true);
            if (wifi == ConnectionMatch.Yes) return new Selection(scene, "Wi-Fi", true);
            if (bt == ConnectionMatch.Unknown || wifi == ConnectionMatch.Unknown)
                return new Selection(Habits.DEFAULT_SCENE, "接続未確認", false);
        }
        var scene = Habits.active(scenes, chosen, now);
        return new Selection(scene, scene.equals(Habits.DEFAULT_SCENE) ? "通常" : "時間帯", true);
    }
}
