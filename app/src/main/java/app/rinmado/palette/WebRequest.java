package app.rinmado.palette;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class WebRequest {
    enum Engine {
        GOOGLE("Google", "https://www.google.com/search?q="),
        DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
        BING("Bing", "https://www.bing.com/search?q=");

        final String label, endpoint;

        Engine(String label, String endpoint) {
            this.label = label;
            this.endpoint = endpoint;
        }

        static Engine fromPreference(String name) {
            for (Engine engine : values()) if (engine.name().equals(name)) return engine;
            return GOOGLE;
        }
    }

    static URI url(String input, Engine engine) {
        String query = input.strip();
        if (query.isEmpty()) return null;
        URI link = directLink(query);
        if (link != null) return link;
        return URI.create(engine.endpoint + URLEncoder.encode(query, StandardCharsets.UTF_8));
    }

    static URI directLink(String query) {
        try {
            URI uri = new URI(query);
            String scheme = uri.getScheme();
            String authority = uri.getRawAuthority();
            if (scheme == null || authority == null || authority.indexOf('@') >= 0) return null;
            String normalized = scheme.toLowerCase(Locale.ROOT);
            if (!normalized.equals("https") && !normalized.equals("http")) return null;
            if (uri.getHost() == null) {
                int colon = authority.indexOf(':');
                String host = colon < 0 ? authority : authority.substring(0, colon);
                authority = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)
                    + (colon < 0 ? "" : authority.substring(colon));
            }
            URI link = new URI(normalized + "://" + authority + uri.getRawPath()
                + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment())).parseServerAuthority();
            return link.getHost() == null ? null : link;
        } catch (URISyntaxException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
