package com.eashell.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Build information for the About tab.
 *
 * The version comes from /eashell.properties, which Maven resource filtering fills in from
 * pom.xml's &lt;version&gt; - so this is derived, not a fourth hand-maintained copy of the
 * version number (docs/IMPROVEMENTS.md item 17). Running from an IDE without the Maven
 * resource phase leaves the placeholder unexpanded; that case reports "dev".
 */
public final class AppInfo {
    private static final String RESOURCE = "/eashell.properties";
    private static final String VERSION = loadVersion();

    public static String version() {
        return VERSION;
    }

    private static String loadVersion() {
        try (InputStream in = AppInfo.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String v = props.getProperty("version", "").trim();
                if (!v.isEmpty() && !v.startsWith("${")) {
                    return v;
                }
            }
        } catch (IOException ignored) {
            // fall through to "dev"
        }
        return "dev";
    }

    private AppInfo() {}
}
