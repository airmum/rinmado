package app.rinmado.palette;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class Match {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern KANA = Pattern.compile("[\\u3041-\\u309fー]+");
    private static final Pattern DOUBLE_N = Pattern.compile("n{2,}");
    private static final Pattern LABIAL_N = Pattern.compile("m(?=[bmp])");
    private static final Pattern WORDS = Pattern.compile("[\\p{Z}\\s_./-]+");
    private static final Pattern LATIN = Pattern.compile("[a-z0-9]{2,32}");
    private static final Pattern ROMAN_PREFIX = Pattern.compile("[a-z0-9]{2,}");
    private final UnaryOperator<String> romanize;

    Match(UnaryOperator<String> romanize) {
        this.romanize = romanize;
    }

    private record Key(String text, String[] words, List<String> reading, List<String> readingBoundaries) {}
    static final class Indexed<T> {
        private final T item;
        private final Key name;
        private final Key alias;
        private final List<Key> inferred;
        private final int priority;
        private final int usage;
        Indexed(T item, Key name, Key alias, List<Key> inferred, int priority, int usage) {
            this.item = item;
            this.name = name;
            this.alias = alias;
            this.inferred = inferred;
            this.priority = priority;
            this.usage = usage;
        }

        T item() { return item; }
        Indexed<T> rebind(T current, int count) {
            return new Indexed<>(current, name, alias, inferred, priority, count);
        }
        Indexed<T> withUsage(int count) {
            return count == usage ? this : new Indexed<>(item, name, alias, inferred, priority, count);
        }
    }

    private record Hit<T>(Indexed<T> entry, int score, int searchChoices, double habit) {}

    static String normalized(String text) {
        StringBuilder canonical = new StringBuilder();
        Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .codePoints().forEach(c -> canonical.appendCodePoint(c >= 0x30a1 && c <= 0x30f6 ? c - 0x60 : c));
        return canonical.toString().strip();
    }

    private Key key(String text) {
        String name = normalized(text);
        var kana = KANA.matcher(name);
        if (!kana.find()) return new Key(name, WORDS.split(name), List.of(), List.of());
        List<String> reading = readingForms(romanize.apply(name));
        var boundaries = new LinkedHashSet<String>();
        do {
            if (kana.start() > 0) boundaries.addAll(readingForms(romanize.apply(kana.group())));
        } while (kana.find());
        return new Key(name, WORDS.split(name), reading, List.copyOf(boundaries));
    }

    private static List<String> readingForms(String text) {
        String separated = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replace("'", "").replace("’", "").replace("-", "").replace("ー", "");
        String base = MARKS.matcher(separated).replaceAll("");
        StringBuilder longVowels = new StringBuilder();
        for (int i = 0; i < separated.length(); i++) {
            char c = separated.charAt(i);
            if (c == '\u0304' && i > 0 && "aiueo".indexOf(separated.charAt(i - 1)) >= 0) {
                longVowels.append(separated.charAt(i - 1));
            } else if (Character.getType(c) != Character.NON_SPACING_MARK) {
                longVowels.append(c);
            }
        }
        String extended = longVowels.toString();
        var forms = new LinkedHashSet<>(List.of(base, extended, unifyRomaji(base), unifyRomaji(extended)));
        forms.removeIf(String::isBlank);
        return List.copyOf(forms);
    }

    private static String unifyRomaji(String text) {
        String kanaInput = text.replace("shi", "si").replace("sha", "sya").replace("shu", "syu").replace("sho", "syo")
            .replace("chi", "ti").replace("cha", "tya").replace("chu", "tyu").replace("cho", "tyo")
            .replace("tsu", "tu").replace("fu", "hu").replace("ji", "zi")
            .replace("ja", "zya").replace("ju", "zyu").replace("jo", "zyo");
        return DOUBLE_N.matcher(LABIAL_N.matcher(kanaInput).replaceAll("n")).replaceAll("n");
    }

    <T> Indexed<T> index(T item, String label, String alias, int priority, int usage) {
        return new Indexed<>(item, key(label), key(alias), List.of(), priority, usage);
    }

    <T> Indexed<T> indexApp(T item, String label, String alias, String packageName, int usage) {
        return indexApp(item, label, alias, packageName, usage, null);
    }

    <T> Indexed<T> indexApp(T item, String label, String alias, String packageName, int usage,
                            ReadingDictionary dictionary) {
        List<Key> extra = AppReadings.forms(label, packageName, dictionary).stream()
            .map(this::key).collect(Collectors.toList());
        return new Indexed<>(item, key(label), key(alias), extra, 0, usage);
    }

    <T> List<T> find(List<Indexed<T>> index, String input, int cap) throws InterruptedException {
        return find(index, input, cap, item -> 0, true);
    }

    <T> List<T> find(List<Indexed<T>> index, String input, int cap, ToDoubleFunction<T> rank,
                     boolean useCounts) throws InterruptedException {
        return find(index, input, cap, item -> 0, rank, useCounts);
    }

    <T> List<T> find(List<Indexed<T>> index, String input, int cap, ToIntFunction<T> searchChoices,
                     ToDoubleFunction<T> rank, boolean useCounts) throws InterruptedException {
        return find(index, input, cap, searchChoices, rank, useCounts, false);
    }

    <T> List<T> find(List<Indexed<T>> index, String input, int cap, ToIntFunction<T> searchChoices,
                     ToDoubleFunction<T> rank, boolean useCounts, boolean frequentApps) throws InterruptedException {
        Key query = key(input);
        List<String> readings = query.reading.isEmpty() ? readingForms(query.text) : query.reading;
        // A Japanese IME can leave Latin keystrokes in the composing text, such as おb.
        List<String> mixedPrefixes = !query.reading.isEmpty() && query.text.chars().anyMatch(c -> c >= 'a' && c <= 'z')
            ? readings.stream().filter(reading -> ROMAN_PREFIX.matcher(reading).matches()).collect(Collectors.toList()) : List.of();
        var order = Comparator.<Hit<T>>comparingInt(Hit::score).reversed()
            .thenComparingInt(h -> h.entry.priority)
            .thenComparing(Comparator.comparingInt((Hit<T> h) -> h.searchChoices).reversed())
            .thenComparing(Comparator.comparingDouble((Hit<T> h) -> h.habit).reversed())
            .thenComparing(Comparator.comparingInt((Hit<T> h) -> useCounts ? h.entry.usage : 0).reversed())
            .thenComparing(h -> h.entry.name.text);
        // Compare before truncating. Keep literal names and exact aliases unambiguous.
        if (frequentApps && useCounts) {
            order = Comparator.<Hit<T>>comparingInt(h -> h.score >= 96 ? -h.score : 0)
                .thenComparing(Comparator.comparingInt((Hit<T> h) ->
                    h.entry.priority == 0 && h.score < 96 ? h.searchChoices : 0).reversed())
                .thenComparing(Comparator.comparingInt((Hit<T> h) ->
                    h.entry.priority == 0 ? h.entry.usage : 0).reversed())
                .thenComparing(order);
        }
        var top = new PriorityQueue<>(cap, order.reversed());
        boolean empty = query.text.isEmpty();
        boolean latin = LATIN.matcher(query.text).matches();
        for (Indexed<T> entry : index) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (empty && entry.priority != 0) continue;
            int alias = empty ? 0 : score(entry.alias, query, latin, readings, mixedPrefixes);
            int score = empty ? 1 : Math.max(score(entry.name, query, latin, readings, mixedPrefixes), Math.max(0, alias - 4));
            // Do not boost an existing match. Require two Latin letters for inferred prefixes.
            if (score == 0 && !entry.inferred.isEmpty() && (query.text.length() >= 2 || !query.reading.isEmpty())) {
                for (Key extra : entry.inferred) {
                    // Interior readings such as kiroku in dokushokiroku rank below literal matches.
                    int inferred = extra.text.equals(query.text) ? 75 :
                        extra.text.startsWith(query.text) || readingPrefix(extra.reading, readings, 2) ? 71 :
                        readingPrefix(extra.readingBoundaries, readings, 2) ? 69 :
                        readingContains(extra.reading, readings) ? 52 : 0;
                    score = Math.max(score, inferred);
                }
            }
            if (score == 0) continue;
            var hit = new Hit<>(entry, score, empty ? 0 : searchChoices.applyAsInt(entry.item),
                rank.applyAsDouble(entry.item));
            if (top.size() < cap) top.add(hit);
            else if (order.compare(hit, top.element()) < 0) {
                top.remove();
                top.add(hit);
            }
        }
        return top.stream().sorted(order).map(h -> h.entry.item).collect(Collectors.toList());
    }

    private static int score(Key value, Key query, boolean latin, List<String> readings, List<String> mixedPrefixes) {
        String n = value.text;
        String q = query.text;
        if (n.isEmpty()) return 0;
        if (n.equals(q)) return 100;
        if (n.startsWith(q)) return 86;
        if (readingPrefix(value.reading, readings, 1)) return 80;
        for (String word : value.words) {
            if (word.startsWith(q)) return 74;
        }
        if (readingPrefix(value.readingBoundaries, readings, 2)) return 72;
        if (n.contains(q)) return 62;
        if (readingContains(value.reading, readings)) return 56;
        for (String prefix : mixedPrefixes) if (n.startsWith(prefix)) return 54;
        for (String prefix : mixedPrefixes) {
            for (String word : value.words) if (word.startsWith(prefix)) return 52;
        }
        if (latin && value.words.length >= 2) {
            StringBuilder initials = new StringBuilder();
            for (String word : value.words) if (!word.isEmpty()) initials.appendCodePoint(word.codePointAt(0));
            if (initials.toString().startsWith(q)) return 48;
        }
        if (latin && q.length() >= 3 && n.charAt(0) == q.charAt(0)) {
            int matched = 1;
            for (int i = 1; i < Math.min(n.length(), q.length() * 2); i++) {
                if (n.charAt(i) == q.charAt(matched) && ++matched == q.length()) return 34;
            }
        }
        return 0;
    }

    private static boolean readingContains(List<String> names, List<String> terms) {
        for (String reading : names) for (String term : terms)
            if (term.length() >= 3 && reading.contains(term)) return true;
        return false;
    }

    private static boolean readingPrefix(List<String> names, List<String> terms, int minLength) {
        for (String reading : names) {
            for (String term : terms) {
                if (term.length() >= minLength && reading.startsWith(term)) return true;
            }
        }
        return false;
    }
}
