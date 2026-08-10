package io.github.rajatpuri.cache.provider.redis;

import java.util.Collections;
import java.util.List;

final class RedisScanPage {
    private final String cursor;
    private final boolean finished;
    private final List<String> keys;

    RedisScanPage(String cursor, boolean finished, List<String> keys) {
        this.cursor = cursor;
        this.finished = finished;
        this.keys = Collections.unmodifiableList(keys);
    }

    String cursor() {
        return cursor;
    }

    boolean finished() {
        return finished;
    }

    List<String> keys() {
        return keys;
    }
}
