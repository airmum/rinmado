package app.rinmado.palette;

import android.icu.text.Transliterator;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class SearchTest {
    private static int checks;
    private static void equals(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + " but got " + actual);
    }

    public static void main(String[] args) throws InterruptedException {
        checkHabitRanking();
        checkWidgetLayout();
        equals(null, WebRequest.url("  ", WebRequest.Engine.GOOGLE));
        equals("https://www.google.com/search?q=%E3%81%8Ab+C%2B%2B+%26+%23%2F",
            WebRequest.url(" おb C++ & #/ ", WebRequest.Engine.GOOGLE).toString());
        equals("https://duckduckgo.com/?q=a%3Fb",
            WebRequest.url("a?b", WebRequest.Engine.DUCKDUCKGO).toString());
        equals("https://www.bing.com/search?q=android",
            WebRequest.url("android", WebRequest.Engine.BING).toString());
        equals(WebRequest.Engine.GOOGLE, WebRequest.Engine.fromPreference("removed-engine"));
        equals("http://127.0.0.1:8080/", WebRequest.url(" http://127.0.0.1:8080/ ", WebRequest.Engine.GOOGLE).toString());
        equals("https://example.org/%E6%97%A5%E6%9C%AC?a=%2B#mark",
            WebRequest.url("HTTPS://example.org/日本?a=%2B#mark", WebRequest.Engine.GOOGLE).toASCIIString());
        equals("https://xn--r8jz45g.xn--zckzah:8443/a",
            WebRequest.directLink("https://例え.テスト:8443/a").toString());
        for (String text : List.of("https:///x", "https://example.org two", "https://ill@safe.org/",
                "javascript:alert(1)", "intent://example.org/", "file:///sdcard/x", "example.org")) {
            equals(null, WebRequest.directLink(text));
        }
        equals(true, AppLayout.compact(true, 360));
        equals(false, AppLayout.compact(true, 440));
        equals(false, AppLayout.compact(false, 360));
        equals(4, AppLayout.columns(AppLayout.AUTO, true, 336, 1f));
        equals(7, AppLayout.columns(AppLayout.AUTO, true, 696, 1f));
        equals(3, AppLayout.columns(AppLayout.AUTO, true, 336, 1.5f));
        equals(1, AppLayout.columns(AppLayout.AUTO, false, 336, 1f));
        equals(4, AppLayout.columns(AppLayout.GRID, false, 336, 1f));
        equals(1, AppLayout.columns(AppLayout.LIST, true, 336, 1f));
        equals(1, AppLayout.columns(AppLayout.GRID, true, 138, 1f));
        equals(List.of(new AppLayout.Row(0, 4, true), new AppLayout.Row(4, 1, false),
                new AppLayout.Row(5, 2, true)), AppLayout.rows(0, 7, 4, i -> i != 4));
        equals(List.of(new AppLayout.Row(4, 2, true), new AppLayout.Row(6, 1, true)),
            AppLayout.rows(4, 7, 2, i -> true));
        equals(List.of(), AppLayout.rows(0, 0, 4, i -> true));
        var engine = new Match(Transliterator.getInstance("Hiragana-Latin")::transliterate);
        var mixed = List.of(engine.index("obtainium", "Obtainium", "", 0, 0),
            engine.index("obsidian", "Obsidian", "", 0, 0),
            engine.index("direct", "おbメモ", "", 0, 0),
            engine.index("word", "Shortcut to Obtainium", "", 0, 100),
            engine.index("interior", "Blob", "", 0, 0),
            engine.index("github", "GitHub", "", 0, 0));
        equals(List.of("direct", "obsidian", "obtainium", "word"), engine.find(mixed, "おb", 8));
        equals(List.of("obtainium", "word"), engine.find(mixed, "おbt", 8));
        equals(List.of("obtainium", "word"), engine.find(mixed, "おbた", 8));
        equals(List.of("obtainium", "word"), engine.find(mixed, "おbたいにうm", 8));
        equals(List.of("github"), engine.find(mixed, "ぎＴ", 8));
        equals(List.of("direct"), engine.find(mixed, "お", 8));
        equals(List.of(), engine.find(mixed, "お b", 8));
        var japanese = List.of(engine.index("google-calendar", "Googleカレンダー", "", 0, 0),
            engine.index("calendar", "カレンダー", "", 0, 0),
            engine.index("camera", "カメラ", "", 0, 0),
            engine.index("calc", "シンプル電卓", "", 0, 0),
            engine.index("maps", "地図", "ちず", 0, 0),
            engine.index("news", "新聞", "しんぶん", 0, 0),
            engine.index("game", "ゲーム", "", 0, 0),
            engine.index("photo", "シャッター", "", 0, 0),
            engine.index("glass", "ガラス", "", 0, 0));
        equals(List.of("calendar", "google-calendar"), engine.find(japanese, "かr", 8));
        equals(List.of("calendar", "google-calendar"), engine.find(japanese, "かれn", 8));
        equals(List.of("calendar", "google-calendar"), engine.find(japanese, "karen", 8));
        equals(List.of("calendar", "google-calendar"), engine.find(japanese, "karendaa", 8));
        equals(true, engine.find(japanese, "ka", 8).contains("camera"));
        equals(List.of("calc", "news"), engine.find(japanese, "si", 8));
        equals(List.of("calc"), engine.find(japanese, "しんp", 8));
        equals(List.of("maps"), engine.find(japanese, "tizu", 8));
        equals(List.of("news"), engine.find(japanese, "sinnbun", 8));
        equals(List.of("game"), engine.find(japanese, "geemu", 8));
        equals(List.of("game"), engine.find(japanese, "ge-mu", 8));
        equals(List.of("photo"), engine.find(japanese, "syattaa", 8));
        equals(List.of(), engine.find(japanese, "から", 8));
        var apps = List.of(
            engine.index("calendar", "カレンダー", "", 0, 2),
            engine.index("photos", "Photos", "", 0, 0),
            engine.index("phone", "Phone", "", 0, 3),
            engine.index("maps", "地図", "まっぷ", 0, 0),
            engine.index("drive", "Google Drive", "", 0, 0),
            engine.index("settings", "Wi-Fi 設定", "わいふぁい 無線 wifi", 1, 0),
            engine.index("ガラス", "ガラス", "", 0, 0),
            engine.index("からす", "からす", "", 0, 0),
            engine.index("meeting", "チーム会議", "", 2, 0));
        equals(List.of("calendar", "からす"), engine.find(apps, "かr", 5));
        equals(List.of("calendar"), engine.find(apps, "かれn", 5));
        equals(List.of("calendar"), engine.find(apps, "ｶﾚﾝ", 5));
        equals(List.of("calendar"), engine.find(apps, "KAREN", 5));
        equals(List.of("phone", "photos"), engine.find(apps, "Ｐ", 5));
        equals(List.of("maps"), engine.find(apps, "mapp", 5));
        equals(List.of("drive"), engine.find(apps, "gd", 5));
        equals(List.of("drive"), engine.find(apps, "gog", 5));
        equals(List.of("settings"), engine.find(apps, "無線", 5));
        equals(List.of("meeting"), engine.find(apps, "会議", 5));
        equals(List.of("ガラス"), engine.find(apps, "ｶﾞﾗ", 5));
        equals(List.of("からす"), engine.find(apps, "から", 5));
        equals(List.of("phone"), engine.find(apps, "", 1));
        equals(List.of(), engine.find(apps, "zzzzz", 5));
        var priority = List.of(engine.index("exact", "Camera", "", 0, 0),
            engine.index("popular", "Camera Gallery", "", 0, 100),
            engine.index("alias", "別名", "Camera", 0, 99));
        equals(List.of("exact", "alias", "popular"), engine.find(priority, "camera", 3));
        equals(List.of("exact", "alias", "popular"), engine.find(priority, "camera", 3,
            app -> app.equals("popular") ? 100_000 : 0, false));
        var tie = List.of(engine.index("plain", "Camera A", "", 0, 5), engine.index("habit", "Camera Z", "", 0, 0));
        equals(List.of("habit", "plain"), engine.find(tie, "camera", 2, app -> app.equals("habit") ? 2 : 0, true));
        equals(List.of("plain", "habit"), engine.find(tie, "camera", 2, app -> 0, false));
        var photos = List.of(engine.index("memo", "Photo Memo", "", 0, 0),
            engine.index("photos", "Photos", "", 0, 500), engine.index("editor", "Photo Editor", "", 0, 0));
        long now = time("2026-11-27T09:00:00Z");
        var choices = List.of(
            new Habits.Use("app.editor", now - Habits.RETENTION - 1, "default", "editor", "pho"),
            new Habits.Use("app.memo", now - 60_000, "default", "memo", "pho"),
            new Habits.Use("app.memo", now - 50_000, "default", "memo", "pho"),
            new Habits.Use("app.photos", now - 40_000, "default", "photos", "phot"),
            new Habits.Use("app.photos", now - 30_000, "default", "photos", "phot"),
            new Habits.Use("app.editor", now - 20_000, "default", "editor", "pho"));
        var forPho = Habits.searchChoices(choices, "ＰＨＯ", now);
        var forPhot = Habits.searchChoices(choices, "phot", now);
        equals(java.util.Map.of("memo", 2), forPho);
        equals(java.util.Map.of("photos", 2), forPhot);
        equals(java.util.Map.of(), Habits.searchChoices(choices, "ph", now));
        equals(java.util.Map.of(), Habits.searchChoices(choices, "", now));
        equals(java.util.Map.of(), Habits.searchChoices(List.of(
            new Habits.Use("app.memo", now - 1000, "default")), "pho", now));
        equals("おb", Habits.shortQuery(" おＢ "));
        equals("かれn", Habits.shortQuery("カレn"));
        equals("", Habits.shortQuery("a b"));
        equals("", Habits.shortQuery("かれんだー"));
        equals("", Habits.shortQuery("http:"));
        equals(List.of("memo", "photos", "editor"), engine.find(photos, "pho", 3,
            id -> forPho.getOrDefault(id, 0), id -> id.equals("photos") ? 99 : 0, true));
        equals(List.of("photos", "editor", "memo"), engine.find(photos, "phot", 3,
            id -> forPhot.getOrDefault(id, 0), id -> 0, true));
        equals("photos", engine.find(photos, "photos", 3, id -> id.equals("memo") ? 8 : 0, id -> 0, true).get(0));
        equals(List.of("photos", "editor", "memo"),
            engine.find(photos, "", 3, id -> forPho.getOrDefault(id, 0), id -> 0, true));

        // Production flags: exact names/aliases first, then learned partial matches and usage.
        equals("memo", engine.find(photos, "pho", 3,
            id -> forPho.getOrDefault(id, 0), id -> 0, true, true).get(0));
        equals("memo", engine.find(photos, "photo memo", 3,
            id -> 0, id -> 0, true, true).get(0));

        // Only retain a short, normalized prefix; do not save URLs or multiword queries.
        equals("phot", Habits.recordedQuery("ＰＨＯＴＯ").text());
        equals("かれんだ", Habits.recordedQuery("カレンダー").text());
        equals("𠮷abc", Habits.recordedQuery("𠮷abcde").text());
        equals("", Habits.recordedQuery("https://example.com").text());
        equals("", Habits.recordedQuery("photo memo").text());
        var prefixHistory = List.of(
            new Habits.Use("app.memo", now - 60_000, "default", "memo", "phot"),
            new Habits.Use("app.memo", now - 50_000, "default", "memo", "phot"),
            new Habits.Use("app.memo", now - 40_000, "default", "memo", "pho"),
            new Habits.Use("app.editor", now - 30_000, "default", "editor", "phot"));
        var shorter = Habits.searchChoices(prefixHistory, "p", now);
        equals(java.util.Map.of("memo", 3), shorter);
        equals("memo", engine.find(photos, "p", 3,
            id -> shorter.getOrDefault(id, 0), id -> 0, true, true).get(0));
        equals("editor", engine.find(photos, "p", 3,
            id -> 0, id -> 0, false, true).get(0));
        equals(java.util.Map.of(), Habits.searchChoices(prefixHistory, "photo", now));
        var conflict = new java.util.ArrayList<>(prefixHistory);
        conflict.add(new Habits.Use("app.editor", now - 10_000, "default", "editor", "p"));
        equals(java.util.Map.of(), Habits.searchChoices(conflict, "p", now));
        conflict.add(new Habits.Use("app.editor", now - 5_000, "default", "editor", "p"));
        equals(java.util.Map.of("editor", 2), Habits.searchChoices(conflict, "p", now));
        var ambiguous = new java.util.ArrayList<>(prefixHistory);
        ambiguous.add(new Habits.Use("app.editor", now - 10_000, "default", "editor", "phot"));
        ambiguous.add(new Habits.Use("app.editor", now - 5_000, "default", "editor", "phot"));
        equals(java.util.Map.of(), Habits.searchChoices(ambiguous, "p", now));
        equals(true, Habits.recordedQuery("photomemo").prefixOnly());
        equals(false, Habits.recordedQuery("phot").prefixOnly());
        var truncated = List.of(
            new Habits.Use("app.photos", now - 30_000, "default", "photos", "phot"),
            new Habits.Use("app.memo", now - 20_000, "default", "memo", "phot", true),
            new Habits.Use("app.memo", now - 10_000, "default", "memo", "phot", true));
        equals(java.util.Map.of(), Habits.searchChoices(truncated, "phot", now));
        var inferredOnly = new java.util.ArrayList<>(truncated.subList(1, 3));
        inferredOnly.add(new Habits.Use("app.memo", now - 5_000, "default", "memo", "phot", true));
        equals(java.util.Map.of("memo", 3), Habits.searchChoices(inferredOnly, "phot", now));
        inferredOnly.add(truncated.get(0));
        equals(java.util.Map.of(), Habits.searchChoices(inferredOnly, "phot", now));
        equals(List.of("exact", "alias", "popular"), engine.find(priority, "camera", 3,
            id -> id.equals("popular") ? 8 : 0, id -> 0, true, true));
        equals(List.of(), engine.find(photos, "z", 3, id -> 8, id -> 0, true, true));

        equals("56", Calculation.answer("７ × ８"));
        equals("9", Calculation.answer("(1+2) * 3"));
        equals("1", Calculation.answer("=1"));
        equals("-4", Calculation.answer("2*-2"));
        equals("0.5", Calculation.answer("1 ÷ 2"));
        equals("5000 m", Calculation.answer("5 km to m"));
        equals("2.54 cm", Calculation.answer("1in → cm"));
        equals(null, Calculation.answer("1 kg to km"));
        equals(null, Calculation.answer("9 / 0"));
        equals(null, Calculation.answer("1 + "));
        equals(null, Calculation.answer("1.0.0*3"));
        equals(null, Calculation.answer("123"));
        equals(null, Calculation.answer("(".repeat(150)));
        Thread.currentThread().interrupt();
        try {
            engine.find(apps, "p", 1);
            throw new AssertionError("Cancelled search did not interrupt");
        } catch (InterruptedException expected) {
            Thread.interrupted();
            checks++;
        }
        var data = new ArrayList<Match.Indexed<Integer>>();
        for (int i = 0; i < 4000; i++) data.add(engine.index(i, "カレンダー項目 " + i, "", i % 3, 0));
        for (int i = 0; i < 10; i++) engine.find(data, "かれn", 40);
        long start = System.nanoTime();
        for (int i = 0; i < 30; i++) equals(40, engine.find(data, "かれn", 40).size());
        double ms = (System.nanoTime() - start) / 30_000_000d;
        System.out.printf(java.util.Locale.ROOT, "%d checks passed. 4,000 entries, 40 results: %.2f ms mean.%n", checks, ms);
    }

    private static void checkWidgetLayout() {
        var auto = WidgetLayout.Shape.AUTO;
        var horizontal = WidgetLayout.Shape.HORIZONTAL;
        var vertical = WidgetLayout.Shape.VERTICAL;
        equals(new WidgetLayout(4, 1, 52, 40, false), WidgetLayout.fit(264, 72, false, false, auto));
        equals(new WidgetLayout(5, 2, 62, 32, true), WidgetLayout.fit(264, 132, true, true, auto));
        equals(new WidgetLayout(2, 1, 42, 40, false), WidgetLayout.fit(146, 42, false, true, auto));
        equals(new WidgetLayout(1, 1, 40, 28, false), WidgetLayout.fit(40, 40, false, true, auto));
        equals(new WidgetLayout(1, 6, 62, 40, true), WidgetLayout.fit(64, 372, false, true, auto));
        equals(new WidgetLayout(10, 1, 52, 40, false), WidgetLayout.fit(610, 56, false, false, auto));
        equals(new WidgetLayout(12, 1, 48, 32, false), WidgetLayout.fit(610, 56, true, true, auto));
        equals(new WidgetLayout(10, 4, 52, 40, false), WidgetLayout.fit(610, 265, false, false, auto));
        equals(36, WidgetLayout.fit(610, 265, false, false, auto).capacity());
        equals(new WidgetLayout(10, 1, 62, 40, true), WidgetLayout.fit(610, 420, false, true, horizontal));
        equals(new WidgetLayout(1, 6, 62, 40, true), WidgetLayout.fit(610, 420, false, true, vertical));
        equals(12, WidgetLayout.fit(640, 1000, true, false, vertical).capacity());
        equals(auto, WidgetLayout.Shape.fromPreference(-1));
    }

    private static long time(String value) { return Instant.parse(value).toEpochMilli(); }

    private static void checkHabitRanking() {
        var work = new Habits.Scene("work", "職場", 2, 540, 1080);
        var night = new Habits.Scene("night", "夜", 2, 1320, 360);
        var both = List.of(work, night);
        equals(work, Habits.active(both, "auto", ZonedDateTime.parse("2026-11-27T10:00Z")));
        equals(night, Habits.active(both, "auto", ZonedDateTime.parse("2026-11-28T02:00Z")));
        equals(Habits.DEFAULT_SCENE, Habits.active(both, "auto", ZonedDateTime.parse("2026-11-28T06:00Z")));
        equals(work, Habits.active(both, "work", ZonedDateTime.parse("2026-11-28T10:00Z")));
        equals(Habits.DEFAULT_SCENE, Habits.active(both, "default", ZonedDateTime.parse("2026-11-27T10:00Z")));
        equals(Habits.DEFAULT_SCENE, Habits.active(both, "missing", ZonedDateTime.parse("2026-11-27T10:00Z")));
        long morning = time("2026-11-27T09:00:00Z");
        long evening = time("2026-11-27T21:00:00Z");
        var events = List.of(
            new Habits.Use("train", time("2026-11-25T09:00:00Z"), "work"),
            new Habits.Use("video", time("2026-11-25T21:00:00Z"), "home"),
            new Habits.Use("train", time("2026-11-26T09:00:00Z"), "work"),
            new Habits.Use("video", time("2026-11-26T21:00:00Z"), "home"));
        var am = Habits.scores(events, morning, ZoneOffset.UTC, Habits.DEFAULT_SCENE, Habits.CONTEXT, true, false);
        var pm = Habits.scores(events, evening, ZoneOffset.UTC, Habits.DEFAULT_SCENE, Habits.CONTEXT, true, false);
        equals(true, am.get("train") > am.get("video"));
        equals(true, pm.get("video") > pm.get("train"));
        var atWork = Habits.scores(events, evening, ZoneOffset.UTC, work, Habits.CONTEXT, false, false);
        equals(true, atWork.get("train") > atWork.get("video"));
        var weekdayWeekend = List.of(new Habits.Use("workday", time("2026-11-27T09:00:00Z"), "default"),
            new Habits.Use("weekend", time("2026-11-22T09:00:00Z"), "default"));
        var weekend = Habits.scores(weekdayWeekend, time("2026-11-28T09:00:00Z"), ZoneOffset.UTC,
            Habits.DEFAULT_SCENE, Habits.CONTEXT, true, false);
        equals(true, weekend.get("weekend") > weekend.get("workday"));
        var sequence = List.of(new Habits.Use("a", morning - 4_000_000, "default"),
            new Habits.Use("b", morning - 3_950_000, "default"), new Habits.Use("a", morning - 60_000, "default"));
        var ordered = Habits.scores(sequence, morning, ZoneOffset.UTC, Habits.DEFAULT_SCENE, Habits.CONTEXT, false, true);
        var unordered = Habits.scores(sequence, morning, ZoneOffset.UTC, Habits.DEFAULT_SCENE, Habits.CONTEXT, false, false);
        equals(true, ordered.get("b") > unordered.get("b") && ordered.get("b") > ordered.get("a"));
        var recent = Habits.scores(sequence, morning, ZoneOffset.UTC, work, Habits.RECENT, true, true);
        equals(true, recent.get("a") > recent.get("b"));
        var frequency = Habits.scores(sequence, morning, ZoneOffset.UTC, work, Habits.FREQUENT, true, true);
        equals(Double.valueOf(2), frequency.get("a"));
        var local = new Habits.Use("one", morning - 50_000, "work");
        var system = new Habits.Use("one", morning - 49_000, "");
        equals(List.of(local), Habits.history(List.of(local), List.of(system), morning));
        var sameLocal = new Habits.Use("one", morning - 48_000, "work");
        equals(List.of(local, sameLocal), Habits.history(List.of(local, sameLocal), List.of(), morning));
        equals(List.of(), Habits.history(List.of(new Habits.Use("expired", morning - Habits.RETENTION - 1, "work"),
            new Habits.Use("future", morning + 1, "work")), List.of(), morning));
        var many = new ArrayList<Habits.Use>();
        for (int i = 0; i <= Habits.LIMIT; i++) many.add(new Habits.Use("app", morning - 2_000 - i, "default"));
        equals(Habits.LIMIT, Habits.history(many, List.of(), morning).size());
    }
}
