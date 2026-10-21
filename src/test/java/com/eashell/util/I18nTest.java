package com.eashell.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards translations: a new or edited messages_*.properties must have exactly the base
 * bundle's keys and the same placeholders, so an incomplete translation fails the build
 * instead of showing English (or !key!) fragments to a user.
 */
class I18nTest {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)}");

    @AfterEach
    void resetLanguage() {
        I18n.setLanguage(Language.DEFAULT);
    }

    private static Properties read(Language language) throws IOException {
        String path = "/" + I18n.BUNDLE_BASE_NAME + language.getBundleSuffix() + ".properties";
        try (InputStream in = I18nTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing bundle file " + path);
            Properties props = new Properties();
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return props;
        }
    }

    private static Set<String> placeholders(String value) {
        Set<String> found = new TreeSet<>();
        Matcher m = PLACEHOLDER.matcher(value);
        while (m.find()) {
            found.add(m.group(1));
        }
        return found;
    }

    @Test
    void everyLanguageHasExactlyTheBaseKeysAndPlaceholders() throws IOException {
        Properties base = read(Language.DEFAULT);
        for (Language language : Language.values()) {
            Properties translated = read(language);
            List<String> problems = new ArrayList<>();
            for (String key : base.stringPropertyNames()) {
                if (!translated.containsKey(key)) {
                    problems.add("missing key " + key);
                } else if (!placeholders(base.getProperty(key)).equals(placeholders(translated.getProperty(key)))) {
                    problems.add("placeholders differ in " + key);
                }
            }
            for (String key : translated.stringPropertyNames()) {
                if (!base.containsKey(key)) {
                    problems.add("extra key " + key + " (not in messages.properties)");
                }
            }
            assertTrue(problems.isEmpty(), language + ": " + problems);
        }
    }

    // MessageFormat treats a single ' as the start of a quoted section and drops it (and maybe
    // the placeholders after it). Formatting with dummy args must keep every literal character.
    @Test
    void valuesWithPlaceholdersSurviveMessageFormat() throws IOException {
        for (Language language : Language.values()) {
            Properties props = read(language);
            for (String key : props.stringPropertyNames()) {
                String value = props.getProperty(key);
                if (placeholders(value).isEmpty()) {
                    assertFalse(value.contains("''"),
                            language + " " + key + ": '' only belongs in values with a {0} placeholder");
                    continue;
                }
                Object[] args = new Object[10];
                for (int i = 0; i < args.length; i++) {
                    args[i] = "<" + i + ">";
                }
                String formatted = new MessageFormat(value, language.getLocale()).format(args);
                String expected = PLACEHOLDER.matcher(value.replace("''", "'")).replaceAll("<$1>");
                assertEquals(expected, formatted, language + " " + key + ": an unescaped ' ate text");
            }
        }
    }

    @Test
    void englishIsUsedEvenWhenTheJvmLocaleIsUkrainian() {
        java.util.Locale saved = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(Language.UKRAINIAN.getLocale());
            I18n.setLanguage(Language.ENGLISH);
            assertEquals("Settings", I18n.t("settings.title"));
        } finally {
            java.util.Locale.setDefault(saved);
        }
    }

    @Test
    void lookupAndFormatting() {
        I18n.setLanguage(Language.UKRAINIAN);
        assertEquals("Налаштування", I18n.t("settings.title"));
        assertEquals("Запущено: 3", I18n.t("topbar.running", 3));

        I18n.setLanguage(Language.ENGLISH);
        assertEquals("Running: 3", I18n.t("topbar.running", 3));
        assertEquals("!no.such.key!", I18n.t("no.such.key"));
    }

    @Test
    void everyThemeHasATranslatedName() {
        for (Language language : Language.values()) {
            I18n.setLanguage(language);
            for (Theme theme : Theme.values()) {
                assertFalse(theme.getDisplayName().startsWith("!"), language + " lacks a name for " + theme);
            }
        }
    }

    @Test
    void languageFromCodeIsLenient() {
        assertEquals(Language.UKRAINIAN, Language.fromCode("uk"));
        assertEquals(Language.UKRAINIAN, Language.fromCode(" UK "));
        assertEquals(Language.UKRAINIAN, Language.fromCode("UKRAINIAN"));
        assertEquals(Language.DEFAULT, Language.fromCode(null));
        assertEquals(Language.DEFAULT, Language.fromCode("xx"));
    }
}
