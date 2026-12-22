package app.rinmado.palette;
final class HabitSettings {
 static Habits.Scene activeScene(Personalization habits,android.content.SharedPreferences prefs,java.time.ZonedDateTime now){
  return Habits.active(habits.scenes(),prefs.getString("activeScene","auto"),now);
 }
}
