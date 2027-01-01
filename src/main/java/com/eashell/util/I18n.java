package com.eashell.util;

import java.text.MessageFormat;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Translated UI text: {@code I18n.t("script.run")}, {@code I18n.t("list.running", count)}.
 *
 * Bundles are src/main/resources/i18n/messages[_code].properties, read as UTF-8 (the Java 9+
 * default for .properties bundles). A key missing from a translation falls back to the English
 * base bundle, a key missing everywhere shows as !key! instead of throwing.
 *
 * The language is chosen once at startup (App.start, from settings.json) - changing it in
 * Settings takes effect on the next launch. Rebuilding every widget live, with consoles of
 * running scripts in it, isn't worth the complexity for a setting changed once.
 *
 * Formatting rule for translators: a value is passed through MessageFormat only when the call
 * supplies arguments. In those values a literal ASCII apostrophe must be doubled ('') or it
 * silently eats text - use the typographic ’ instead. I18nTest checks this.
 */
public final class I18n {
    public static final String BUNDLE_BASE_NAME = "i18n/messages";

    // NoFallbackControl: without it, asking for English (= the base bundle, no messages_en
    // file) on a Ukrainian-locale Windows would fall back to the JVM default locale and
    // silently load messages_uk instead.
    private static final ResourceBundle.Control CONTROL =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private static volatile Language language = Language.DEFAULT;
    private static volatile ResourceBundle bundle = load(Language.DEFAULT);

    public static void setLanguage(Language newLanguage) {
        language = newLanguage == null ? Language.DEFAULT : newLanguage;
        bundle = load(language);
    }

    public static Language getLanguage() {
        return language;
    }

    public static String t(String key) {
        try {
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            return "!" + key + "!";
        }
    }

    public static String t(String key, Object... args) {
        String pattern = t(key);
        if (args.length == 0 || pattern.startsWith("!")) {
            return pattern;
        }
        return new MessageFormat(pattern, language.getLocale()).format(args);
    }

    // Package-private for I18nTest.
    static ResourceBundle load(Language lang) {
        return ResourceBundle.getBundle(BUNDLE_BASE_NAME, lang.getLocale(), I18n.class.getClassLoader(), CONTROL);
    }

    private I18n() {}
}
