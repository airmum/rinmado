package app.rinmado.palette;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Read-only mapped file. Used on the catalog worker only, never during typing. */
final class ReadingDictionary {
    private static final int HEADER = 8, RECORD = 12;
    private final ByteBuffer data;
    private final int pages;
    private final LinkedHashMap<Integer, String> recent = new LinkedHashMap<>(32, .75f, true);
    private boolean broken;

    ReadingDictionary(ByteBuffer buffer) {
        data = buffer.asReadOnlyBuffer();
        pages = data.getInt(4);
        if (data.getInt(0) != 0x524d4431 || pages <= 0 || pages > (data.limit()-HEADER)/RECORD)
            throw new IllegalArgumentException("Bad reading dictionary");
    }

    private String page(int i) throws DataFormatException {
        String found = recent.get(i);
        if (found != null) return found;
        int p = HEADER + i * RECORD;
        int start = data.getInt(p + 4);
        int end = i + 1 == pages ? data.limit() : data.getInt(p + RECORD + 4);
        int rawSize = data.getInt(p + 8);
        if (start < HEADER + pages * RECORD || end <= start || end > data.limit()
            || end - start > 66000 || rawSize <= 0 || rawSize > 65536)
            throw new DataFormatException();
        byte[] packed = new byte[end-start], raw = new byte[rawSize];
        data.position(start);
        data.get(packed);
        Inflater decoder = new Inflater();
        try {
            decoder.setInput(packed);
            if (decoder.inflate(raw) != rawSize || !decoder.finished()) throw new DataFormatException();
        } finally {
            decoder.end();
        }
        String block = new String(raw, StandardCharsets.UTF_8);
        if (recent.size() >= 24) recent.remove(recent.keySet().iterator().next());
        recent.put(i, block);
        return block;
    }

    // The first two UTF-16 units identify exactly one compressed page.
    private String block(String name, int pos) throws DataFormatException {
        int prefix = (name.charAt(pos) << 16) | name.charAt(pos + 1);
        int lo = 0, hi = pages;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (Integer.compareUnsigned(data.getInt(HEADER + mid * RECORD), prefix) <= 0) lo = mid + 1;
            else hi = mid;
        }
        return lo == 0 ? "" : page(lo - 1);
    }

    String append(String name, Set<String> result) {
        if (broken || name.length() < 2 || name.length() > 256) return name;
        try {
            int n = name.length();
            if (name.chars().noneMatch(c -> c >= '一' && c <= '龯')) return name;
            // Prefer complete coverage, then fewer words, then the longest first word.
            // For 札幌市営地下鉄 this allows 札幌 + 市営地下鉄 instead of leaving 営 unread.
            int[] score = new int[n+1], next = new int[n];
            String[] values = new String[n];
            for (int pos = n-1; pos >= 0; pos--) {
                score[pos] = score[pos+1];
                next[pos] = pos+1;
                char first = name.charAt(pos);
                if (first < '一' || first > '龯' || pos + 1 == n) continue;
                String page = block(name, pos);
                for (int j = Math.min(n, pos + 10); j >= pos + 2; j--) {
                    int value = (j - pos) * (n + 1) - 1 + score[j];
                    if (value < score[pos] || value == score[pos] && values[pos] != null) continue;
                    String pattern = "\n" + name.substring(pos, j) + "\t";
                    int at = page.indexOf(pattern);
                    if (at < 0) continue;
                    int y = at + pattern.length();
                    values[pos] = page.substring(y, page.indexOf('\n', y));
                    score[pos] = value;
                    next[pos] = j;
                }
            }
            if (score[0] == 0) return name;
            StringBuilder full = new StringBuilder();
            for (int pos = 0; pos < n; pos = next[pos]) {
                String value = values[pos];
                if (value == null) {
                    full.append(name.charAt(pos));
                    continue;
                }
                int space = value.indexOf(' ');
                String firstReading = space < 0 ? value : value.substring(0, space);
                result.add(firstReading);
                if (space > 0) result.add(value.substring(space + 1));
                full.append(firstReading);
            }
            result.add(full.toString());
            return full.toString();
        } catch (DataFormatException | IndexOutOfBoundsException e) {
            broken = true;
            recent.clear();
            return name;
        }
    }

    boolean available() { return !broken; }
}
