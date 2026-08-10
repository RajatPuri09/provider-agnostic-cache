package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PluginIds;

import java.util.HashSet;
import java.util.Objects;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;

final class ServiceLoaderSelector {
    private ServiceLoaderSelector() {
    }

    static <T> T select(Class<T> serviceType, String configuredId, ClassLoader classLoader) {
        Objects.requireNonNull(serviceType, "serviceType");
        String selectedId = PluginIds.canonicalConfiguredId(configuredId);
        Set<Class<?>> seenClasses = new HashSet<Class<?>>();
        T selected = null;
        try {
            for (T service : ServiceLoader.load(serviceType, classLoader)) {
                if (!seenClasses.add(service.getClass())) {
                    continue;
                }
                String id = PluginIds.requireAdvertisedId(id(service));
                if (selectedId.equals(id)) {
                    if (selected != null) {
                        throw new CacheConfigurationException("duplicate " + serviceType.getSimpleName() + " id '" + selectedId + "'");
                    }
                    selected = service;
                }
            }
        } catch (ServiceConfigurationError | IllegalArgumentException ex) {
            throw new CacheConfigurationException("failed to discover " + serviceType.getSimpleName(), ex);
        }
        if (selected == null) {
            throw new CacheConfigurationException("no " + serviceType.getSimpleName() + " found for id '" + selectedId + "'");
        }
        return selected;
    }

    private static String id(Object service) {
        if (service instanceof CacheProvider) {
            return ((CacheProvider) service).id();
        }
        if (service instanceof CacheSerializer) {
            return ((CacheSerializer) service).id();
        }
        throw new CacheConfigurationException("unsupported service type " + service.getClass().getName());
    }
}

