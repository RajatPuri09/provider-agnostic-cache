package io.github.rajatpuri.cache;

/** Indicates invalid configuration, plugin discovery, or provider startup. */
public final class CacheConfigurationException extends CacheException {
    public CacheConfigurationException(String message) {
        super(message);
    }

    public CacheConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}

