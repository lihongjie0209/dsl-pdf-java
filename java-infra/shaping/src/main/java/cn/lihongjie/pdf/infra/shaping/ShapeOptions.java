package cn.lihongjie.pdf.infra.shaping;

import java.util.List;
import java.util.Objects;

/**
 * One script/direction run. Null script/language ask HarfBuzz to infer properties.
 * Features use official hb_feature_from_string syntax, e.g. "liga=0" or "kern=0".
 * This API does not perform Unicode bidi resolution or mixed-script itemization.
 */
public record ShapeOptions(Direction direction, String script, String language, List<String> features) {
    public static final ShapeOptions DEFAULT = new ShapeOptions(Direction.AUTO, null, null, List.of());
    public ShapeOptions {
        Objects.requireNonNull(direction);
        features = List.copyOf(features);
        if (script != null && !script.matches("[A-Za-z]{4}"))
            throw new IllegalArgumentException("Script must be a four-letter ISO 15924 tag");
        if (language != null && !language.matches("[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*"))
            throw new IllegalArgumentException("Language must be a nonempty language tag");
        for (String feature : features)
            if (feature.isBlank() || feature.indexOf('\0') >= 0)
                throw new IllegalArgumentException("Feature must be nonempty and contain no NUL");
    }
    public ShapeOptions withFeatures(String... values) {
        return new ShapeOptions(direction, script, language, List.of(values));
    }
}
