package io.github.rajatpuri.cache;

/** Indicates a provider backend operation that could not be completed. */
public final class CacheOperationException extends CacheException {
    public CacheOperationException(String message) {
        super(message);
    }

    public CacheOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}

