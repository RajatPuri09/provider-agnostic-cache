package io.github.rajatpuri.cache;

/** Indicates an unsupported value or an incompatible, corrupt, or malformed payload. */
public final class CacheSerializationException extends CacheException {
    public CacheSerializationException(String message) {
        super(message);
    }

    public CacheSerializationException(String message, Throwable cause) {
        super(message, cause);
    }
}

