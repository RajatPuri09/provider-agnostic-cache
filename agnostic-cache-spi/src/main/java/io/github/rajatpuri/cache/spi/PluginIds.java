package io.github.rajatpuri.cache.spi;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** Validation and canonicalization rules shared by discovered plugins and bootstrap. */
public final class PluginIds {
    private static final Pattern VALID = Pattern.compile("[a-z][a-z0-9-]{0,31}");

    private PluginIds() {
    }

    /** Normalizes a configured ID for deterministic matching. */
    public static String canonicalConfiguredId(String configuredId) {
        Objects.requireNonNull(configuredId, "configuredId");
        String id = configuredId.trim().toLowerCase(Locale.ROOT);
        validate(id);
        return id;
    }

    /** Validates that a plugin advertises an already canonical lowercase ID. */
    public static String requireAdvertisedId(String advertisedId) {
        Objects.requireNonNull(advertisedId, "advertisedId");
        validate(advertisedId);
        if (!advertisedId.equals(advertisedId.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("plugin id must be canonical lowercase");
        }
        return advertisedId;
    }

    private static void validate(String id) {
        if (!VALID.matcher(id).matches()) {
            throw new IllegalArgumentException("plugin id must match [a-z][a-z0-9-]{0,31}");
        }
    }
}

