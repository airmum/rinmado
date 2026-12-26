package app.rinmado.palette;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

final class Calculation {
    private record Unit(String dimension, double factor) {}
    private static final Map<String, Unit> UNITS = Map.of(
        "mm", new Unit("length", .001), "cm", new Unit("length", .01),
        "m", new Unit("length", 1), "km", new Unit("length", 1000),
        "in", new Unit("length", .0254), "ft", new Unit("length", .3048),
        "g", new Unit("mass", .001), "kg", new Unit("mass", 1),
        "lb", new Unit("mass", .45359237));
    private static final Pattern CONVERSION = Pattern.compile("([+-]?\\d+(?:\\.\\d+)?)\\s*([a-z]+)\\s*(?:to|→)\\s*([a-z]+)");
    private static final Pattern EXPRESSION = Pattern.compile("[0-9+*/().\\s-]+");

    static String answer(String query) {
        if (query.length() > 120) return null;
        String text = Normalizer.normalize(query, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replace('×', '*').replace('÷', '/').replace('−', '-').strip();
        var convert = CONVERSION.matcher(text);
        if (convert.matches()) {
            Unit from = UNITS.get(convert.group(2));
            String target = convert.group(3);
            Unit to = UNITS.get(target);
            if (from == null || to == null || !from.dimension.equals(to.dimension)) return null;
            String result = format(Double.parseDouble(convert.group(1)) * from.factor / to.factor);
            return result == null ? null : result + " " + target;
        }
        boolean explicit = text.startsWith("=");
        if (explicit) text = text.substring(1);
        if (!EXPRESSION.matcher(text).matches() || !explicit && text.chars().noneMatch(c -> "+-*/".indexOf(c) >= 0)) return null;
        var parser = new Parser(text);
        try {
            double result = parser.expression();
            parser.space();
            return parser.at == text.length() ? format(result) : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static String format(double number) {
        if (!Double.isFinite(number)) return null;
        return BigDecimal.valueOf(number).round(new java.math.MathContext(12)).stripTrailingZeros().toPlainString();
    }

    private static final class Parser {
        final String text;
        int at;
        Parser(String text) { this.text = text; }

        void space() {
            while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        }

        boolean take(char expected) {
            space();
            if (at == text.length() || text.charAt(at) != expected) return false;
            at++;
            return true;
        }

        double expression() {
            double result = product();
            for (;;) {
                if (take('+')) result += product();
                else if (take('-')) result -= product();
                else return result;
            }
        }

        double product() {
            double result = atom();
            for (;;) {
                if (take('*')) result *= atom();
                else if (take('/')) result /= atom();
                else return result;
            }
        }

        double atom() {
            if (take('-')) return -atom();
            if (take('+')) return atom();
            if (take('(')) {
                double value = expression();
                if (!take(')')) throw new IllegalArgumentException();
                return value;
            }
            int start = at;
            while (at < text.length() && "0123456789.".indexOf(text.charAt(at)) >= 0) at++;
            return Double.parseDouble(text.substring(start, at));
        }
    }
}
