package com.eashell.util;

import java.util.Locale;

/**
 * Interface languages.
 *
 * Adding a language takes two steps and no other code:
 *   1. copy src/main/resources/i18n/messages.properties (English, the base bundle) to
 *      messages_<code>.properties and translate the values (keys stay as they are);
 *   2. add a constant here with that code and the language's own name for itself.
 * I18nTest fails if the new file is missing a key, has an extra one, or changes a {0}
 * placeholder - so an incomplete translation is caught by `mvn test`, not by a user.
 */
public enum Language {
    ENGLISH("en", "English"),
    UKRAINIAN("uk", "Українська");

    public static final Language DEFAULT = ENGLISH;

    private final String code;
    private final String nativeName;

    Language(String code, String nativeName) {
        this.code = code;
        this.nativeName = nativeName;
    }

    public String getCode() {
        return code;
    }

    public Locale getLocale() {
        return Locale.forLanguageTag(code);
    }

    /** Bundle file suffix: "" for the base (English) bundle, "_uk" for Ukrainian, ... */
    public String getBundleSuffix() {
        return this == DEFAULT ? "" : "_" + code;
    }

    /** Lenient lookup for settings.json - unknown / missing code falls back to the default. */
    public static Language fromCode(String code) {
        if (code != null) {
            for (Language language : values()) {
                if (language.code.equalsIgnoreCase(code.trim()) || language.name().equalsIgnoreCase(code.trim())) {
                    return language;
                }
            }
        }
        return DEFAULT;
    }

    // Always shown in the language itself, never translated - a user who can't read the
    // current UI language still has to be able to find their own.
    @Override
    public String toString() {
        return nativeName;
    }
}
