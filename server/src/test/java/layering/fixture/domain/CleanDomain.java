package layering.fixture.domain;

import java.math.BigDecimal;
import java.util.List;

/** Allowed domain code: a record over java.lang, java.util, java.math, primitives, arrays and a pattern switch. */
public record CleanDomain(int points, long[] history, List<String> cards, BigDecimal ratio) {

    public String describe(Object value) {
        return switch (value) {
            case CleanDomain other -> "domain " + other.points();
            case Integer i when i > 0 -> "positive";
            default -> String.valueOf(value);
        };
    }
}
