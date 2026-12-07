package com.zyproject.config;

import java.util.Map;

/** Reads one setting, from its system property first and from its environment variable second. */
public final class Settings {
    private Settings() {
    }

    public static String value(Map<?, ?> properties, Map<String, String> environment,
                               String property, String variable, String fallback) {
        Object propertyValue = properties.get(property);
        if (propertyValue != null && !propertyValue.toString().isBlank()) {
            return propertyValue.toString().trim();
        }
        String environmentValue = environment.get(variable);
        return environmentValue == null || environmentValue.isBlank() ? fallback : environmentValue.trim();
    }

    public static int intValue(Map<?, ?> properties, Map<String, String> environment,
                               String property, String variable, int fallback) {
        String value = value(properties, environment, property, variable, Integer.toString(fallback));
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException notANumber) {
            // Said here in full, because what is shown to the person is the report of the deepest failure.
            throw new IllegalArgumentException("Invalid integer configuration: " + property + " (or "
                    + variable + ") is not a whole number: " + value);
        }
    }

    /** true or false, in either case; anything else is a mistake that is named. */
    public static boolean booleanValue(Map<?, ?> properties, Map<String, String> environment,
                                       String property, String variable, boolean fallback) {
        String value = value(properties, environment, property, variable, Boolean.toString(fallback));
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        throw new IllegalArgumentException("Invalid boolean configuration: " + property + " (or " + variable
                + ") is not true or false: " + value);
    }
}
