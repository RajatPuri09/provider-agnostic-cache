package io.github.rajatpuri.cache;

public final class CacheSerializationException extends CacheException {
    public CacheSerializationException(String message) {
        super(message);
    }

    public CacheSerializationException(String message, Throwable cause) {
        super(message, cause);
    }
}

