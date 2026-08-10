package io.github.rajatpuri.cache;

public final class CacheOperationException extends CacheException {
    public CacheOperationException(String message) {
        super(message);
    }

    public CacheOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}

