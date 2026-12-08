package com.jg.tvbridge.agent;

import java.util.Locale;

public final class CustomAppNames {
    private CustomAppNames() { }

    public static String packageForName(String name) {
        String value = normalize(name);
        if ("xuper 4k".equals(value) || "xuper4k".equals(value))
            return "com.fczx.xuper";
        if ("xupertv".equals(value) || "xuper tv".equals(value))
            return "com.android.mgstv";
        return null;
    }

    public static String displayName(String packageName, String originalName) {
        if ("com.fczx.xuper".equals(packageName)) return "Xuper 4K";
        if ("com.android.mgstv".equals(packageName)) return "Xupertv";
        return originalName == null ? packageName : originalName;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }
}
