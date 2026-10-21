package com.eashell.util;

import java.util.Locale;

/**
 * Built-in color themes.
 *
 * A theme is nothing but a stylesheet that redefines the palette custom properties on
 * {@code .root} - every rule in {@code /styles/app.css} references those properties, so
 * swapping the palette restyles the whole app. app.css itself carries the AMETHYST palette,
 * which is why AMETHYST has no stylesheet of its own and is the default: with no theme file
 * loaded the app looks exactly as it always has.
 *
 * Theme files are layered AFTER app.css (see StyleManager.setTheme), and a later stylesheet
 * wins on equal specificity, so a theme only needs to list the properties it changes.
 */
public enum Theme {
    AMETHYST(null),
    MIDNIGHT("/styles/themes/midnight.css"),
    GRAPHITE("/styles/themes/graphite.css"),
    EMERALD("/styles/themes/emerald.css"),
    DAYLIGHT("/styles/themes/daylight.css");

    public static final Theme DEFAULT = AMETHYST;

    private final String stylesheet; // classpath resource, or null for "app.css palette only"

    Theme(String stylesheet) {
        this.stylesheet = stylesheet;
    }

    /** Translated name, from the "theme.&lt;name&gt;" bundle key. */
    public String getDisplayName() {
        return I18n.t("theme." + name().toLowerCase(Locale.ROOT));
    }

    public String getStylesheet() {
        return stylesheet;
    }

    /**
     * Lenient lookup for values read from settings.json - an unknown or missing id (a theme
     * removed in a later version, a hand-edited file) falls back to the default instead of
     * failing the whole settings load.
     */
    public static Theme fromId(String id) {
        if (id != null) {
            for (Theme theme : values()) {
                if (theme.name().equalsIgnoreCase(id.trim())) {
                    return theme;
                }
            }
        }
        return DEFAULT;
    }

    @Override
    public String toString() {
        return getDisplayName(); // what ComboBox<Theme> renders
    }
}
