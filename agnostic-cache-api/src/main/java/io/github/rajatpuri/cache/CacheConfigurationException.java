package io.github.rajatpuri.cache;

public final class CacheConfigurationException extends CacheException {
    public CacheConfigurationException(String message) {
        super(message);
    }

    public CacheConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}

