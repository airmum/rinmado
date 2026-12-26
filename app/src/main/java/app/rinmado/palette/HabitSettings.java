package app.rinmado.palette;

import android.content.SharedPreferences;
import java.time.ZonedDateTime;
import java.util.HashSet;

final class HabitSettings {
    static Habits.Scene activeScene(Personalization habits, SharedPreferences prefs, ZonedDateTime now) {
        var scenes = habits.scenes();
        String selected = prefs.getString("activeScene", "auto");
        if (!"auto".equals(selected)) return Habits.active(scenes, selected, now);
        var matches = new HashSet<String>();
        for (var scene : scenes) {
            if (SceneConnections.matches(habits.context, prefs, scene.id())) matches.add(scene.id());
        }
        return Habits.active(scenes, selected, now, matches);
    }
}
