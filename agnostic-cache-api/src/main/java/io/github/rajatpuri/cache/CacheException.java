package io.github.rajatpuri.cache;

/** Base unchecked exception for cache framework failures. */
public class CacheException extends RuntimeException {
    public CacheException(String message) {
        super(message);
    }

    public CacheException(String message, Throwable cause) {
        super(message, cause);
    }
}

