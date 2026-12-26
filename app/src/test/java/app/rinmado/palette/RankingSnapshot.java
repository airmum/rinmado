package app.rinmado.palette;

import android.icu.text.Transliterator;
import java.util.ArrayList;

/** Synthetic data only. Compare top-five order with the checked-in 0.6.2 baseline. */
final class RankingSnapshot {
    public static void main(String[] args) throws Exception {
        boolean withReadings = args.length == 1 && args[0].equals("readings");
        ReadingDictionary dictionary = null;
        if (withReadings) try (var file = java.nio.channels.FileChannel.open(java.nio.file.Path.of("src/main/assets/readings.rmd"))) {
            dictionary = new ReadingDictionary(file.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, file.size()));
        }
        var engine = new Match(Transliterator.getInstance("Hiragana-Latin")::transliterate);
        String[] names = {"カレンダー", "カレンダー 共有", "Googleカレンダー", "カメラ", "カレンダーPlus",
            "カレンダーの予定", "カレンダー 仕事", "カレンダー Lite", "地図", "新聞", "シャッター",
            "シンプル電卓", "ゲーム", "ガラス", "Obtainium", "Obsidian", "GitHub", "Google Drive",
            "Photo", "Photos", "Photo Edit", "Google Photos", "Phone", "Photo Map", "Photo Lite", "Clock",
            "おべんとう", "おb", "Android 設定", "Google Docs", "Drive", "Chrome"};
        String[] queries = {"かr", "かれn", "KAREN", "karendaa", "ｶﾚﾝ", "カレンダー", "か", "ka",
            "おb", "おbt", "おbた", "ぎＴ", "お", "しんp", "tizu", "sinnbun", "syattaa", "geemu",
            "ｶﾞﾗ", "から", "gd", "pho", "phot", "Photo", "p", "clo", "せってい", "si", "g", "google"};
        for (int mode = 0; mode < 3; mode++) {
            var index = new ArrayList<Match.Indexed<Integer>>();
            for (int i = 0; i < names.length; i++) {
                String alias = switch (names[i]) {
                    case "地図" -> "ちず";
                    case "新聞" -> "しんぶん";
                    case "Android 設定" -> "せってい 端末";
                    default -> "";
                };
                int count = (i * 13) % 17;
                index.add(!withReadings || i == 28 ? engine.index(i, names[i], alias, i == 28 ? 1 : 0, count)
                    : engine.indexApp(i, names[i], alias, "test.app" + i, count, dictionary));
            }
            boolean learned = mode == 2;
            for (String q : queries) {
                var ids = engine.find(index, q, 40, id -> learned && id == 20 && q.equals("pho") ? 3 : 0,
                    id -> learned ? id % 7 : 0, mode > 0);
                System.out.println(mode + " " + q + " " + ids.subList(0, Math.min(5, ids.size())));
            }
        }
    }
}
