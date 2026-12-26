package app.rinmado.palette;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

final class MeetingLinks {
    private static final Pattern WEB_LINK = Pattern.compile("https://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_PUNCTUATION = Pattern.compile("[.,;!?\\)\\]、。）」]+$");

    static String find(String... fields) {
        for (String field : fields) {
            if (field == null) continue;
            var urls = WEB_LINK.matcher(field);
            while (urls.find()) {
                String url = TRAILING_PUNCTUATION.matcher(urls.group()).replaceFirst("");
                try {
                    URI parsed = URI.create(url);
                    if (parsed.getHost() == null || parsed.getUserInfo() != null) continue;
                    String host = parsed.getHost().toLowerCase(Locale.ROOT);
                    if (host.equals("meet.google.com") || host.equals("zoom.us") || host.endsWith(".zoom.us")
                        || host.equals("teams.microsoft.com") || host.equals("teams.live.com")) return url;
                } catch (IllegalArgumentException ignored) {
                    // Calendar descriptions can contain text resembling a URL.
                }
            }
        }
        return null;
    }
}
