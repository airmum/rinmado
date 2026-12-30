package app.rinmado.palette;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Habits {
    static final int CONTEXT = 0, RECENT = 1, FREQUENT = 2;
    static final long RETENTION = Duration.ofDays(42).toMillis();
    static final int LIMIT = 600;
    private static final long SESSION = Duration.ofMinutes(30).toMillis();
    private static final double DAY = Duration.ofDays(1).toMillis();

    record Use(String packageName, long time, String scene, String appId, String shortQuery, boolean prefixOnly) {
        Use(String packageName, long time, String scene, String appId, String shortQuery) {
            this(packageName, time, scene, appId, shortQuery, false);
        }
        Use(String packageName, long time, String scene) {
            this(packageName, time, scene, "", "");
        }
    }
    record SearchWord(String text, boolean prefixOnly) {}
    public record Scene(String id, String name, int days, int start, int end) {
        boolean matches(ZonedDateTime now) {
            if (days == 0 || start == end) return false;
            int minute = now.getHour() * 60 + now.getMinute();
            if (start < end) return minute >= start && minute < end && includes(now.getDayOfWeek());
            if (minute >= start) return includes(now.getDayOfWeek());
            return minute < end && includes(now.minusDays(1).getDayOfWeek());
        }

        private boolean includes(DayOfWeek day) {
            boolean weekend = weekend(day);
            return days == 1 || days == 2 && !weekend || days == 3 && weekend;
        }
    }

    static final Scene DEFAULT_SCENE = new Scene("default", "通常", 0, 0, 0);

    static Scene active(List<Scene> scenes, String chosen, ZonedDateTime now) {
        return active(scenes, chosen, now, java.util.Set.of());
    }

    static Scene active(List<Scene> scenes, String chosen, ZonedDateTime now, java.util.Set<String> connected) {
        if (DEFAULT_SCENE.id.equals(chosen)) return DEFAULT_SCENE;
        if ("auto".equals(chosen)) {
            for (Scene scene : scenes) if (connected.contains(scene.id())) return scene;
        }
        for (Scene scene : scenes) {
            if (scene.id.equals(chosen) || chosen.equals("auto") && scene.matches(now)) return scene;
        }
        return DEFAULT_SCENE;
    }

    static List<Use> history(List<Use> local, List<Use> system, long now) {
        var events = new ArrayList<Use>();
        events.addAll(local);
        events.addAll(system);
        events.removeIf(event -> event.time < now - RETENTION || event.time > now);
        events.sort(Comparator.comparingLong(Use::time));
        // Unclassified local launches also use an empty scene. With no system events
        // to merge, keep each local launch and its own short search word.
        if (system.isEmpty()) return List.copyOf(events.subList(Math.max(0, events.size() - LIMIT), events.size()));
        var distinct = new ArrayList<Use>();
        var latest = new HashMap<String, Integer>();
        for (Use event : events) {
            Integer index = latest.get(event.packageName);
            Use prior = index == null ? null : distinct.get(index);
            if (prior != null && event.time - prior.time <= 8_000 && prior.scene.isEmpty() != event.scene.isEmpty()) {
                if (!event.scene.isEmpty()) distinct.set(index, event);
            } else {
                latest.put(event.packageName, distinct.size());
                distinct.add(event);
            }
        }
        distinct.sort(Comparator.comparingLong(Use::time));
        return List.copyOf(distinct.subList(Math.max(0, distinct.size() - LIMIT), distinct.size()));
    }

    static String shortQuery(String input) {
        String key = Match.normalized(input);
        int length = key.codePointCount(0, key.length());
        return length >= 1 && length <= 4 && key.codePoints().allMatch(Character::isLetterOrDigit) ? key : "";
    }

    /** Store only a bounded prefix from a search that actually launched an app. */
    static SearchWord recordedQuery(String input) {
        String key = Match.normalized(input);
        if (key.isEmpty() || !key.codePoints().allMatch(Character::isLetterOrDigit)) return new SearchWord("", false);
        int length = key.codePointCount(0, key.length());
        return new SearchWord(key.substring(0, key.offsetByCodePoints(0, Math.min(4, length))), length > 4);
    }

    static Map<String, Integer> searchChoices(List<Use> local, String input, long now) {
        String key = shortQuery(input);
        if (key.isEmpty()) return Map.of();
        var direct = new HashMap<String, Integer>();
        var prefix = new HashMap<String, Integer>();
        int directMatches = 0, prefixMatches = 0;
        for (int i = local.size() - 1; i >= 0 && (directMatches < 8 || prefixMatches < 8); i--) {
            Use event = local.get(i);
            if (event.time < now - RETENTION || event.time > now || event.appId.isEmpty()) continue;
            if (key.equals(event.shortQuery) && !event.prefixOnly) {
                if (directMatches < 8) {
                    direct.merge(event.appId, 1, Integer::sum);
                    directMatches++;
                }
            } else if (prefixMatches < 8 && event.shortQuery.startsWith(key)) {
                prefix.merge(event.appId, 1, Integer::sum);
                prefixMatches++;
            }
        }
        // Direct selections have precedence over inferred shorter prefixes.
        var learned = new HashMap<>(direct);
        learned.values().removeIf(count -> count < 2);
        if (!learned.isEmpty()) return learned;

        // Infer a shortcut only from repeated, unambiguous choices. A recent
        // conflicting direct choice prevents inference from overriding it.
        for (var candidate : prefix.entrySet()) {
            int count = candidate.getValue();
            String app = candidate.getKey();
            if (count >= 3 && count > prefixMatches / 2 &&
                    (direct.isEmpty() || direct.size() == 1 && direct.containsKey(app))) {
                return Map.of(app, count);
            }
        }
        return Map.of();
    }

    static Map<String, Double> scores(List<Use> events, long now, ZoneId zone, Scene scene, int mode,
                                      boolean useTime, boolean useSequence) {
        var weights = new HashMap<String, Double>();
        var recent = new HashMap<String, Long>();
        ZonedDateTime current = Instant.ofEpochMilli(now).atZone(zone);
        boolean weekend = weekend(current.getDayOfWeek());
        Use last = events.isEmpty() ? null : events.get(events.size() - 1);
        String previousApp = useSequence && last != null && now - last.time < SESSION ? last.packageName : "";
        Use previous = null;
        for (Use event : events) {
            double age = (now - event.time) / DAY;
            double decay = Math.pow(.5, age / 14);
            recent.put(event.packageName, event.time);
            if (mode == CONTEXT) {
                double value = .35;
                if (!scene.id.equals(DEFAULT_SCENE.id) && scene.id.equals(event.scene)) value += 1.8;
                if (useTime) {
                    ZonedDateTime then = Instant.ofEpochMilli(event.time).atZone(zone);
                    int gap = Math.abs(minutes(current) - minutes(then));
                    gap = Math.min(gap, 1440 - gap);
                    double timeFit = Math.max(0, 1 - gap / 180d);
                    value += timeFit * (weekend == weekend(then.getDayOfWeek()) ? 2.5 : .65);
                }
                if (previous != null && previousApp.equals(previous.packageName) &&
                    !previousApp.equals(event.packageName) && event.time - previous.time < SESSION) {
                    value += 5;
                }
                weights.merge(event.packageName, value * decay, Double::sum);
            } else if (mode == FREQUENT) {
                weights.merge(event.packageName, 1d, Double::sum);
            }
            previous = event;
        }
        for (var item : recent.entrySet()) {
            double age = (now - item.getValue()) / DAY;
            if (mode == RECENT) weights.put(item.getKey(), Math.pow(.5, age));
            if (mode == CONTEXT) weights.merge(item.getKey(), .6 * Math.pow(.5, age / 2), Double::sum);
        }
        return weights;
    }

    private static int minutes(ZonedDateTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    private static boolean weekend(DayOfWeek day) {
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }
}
