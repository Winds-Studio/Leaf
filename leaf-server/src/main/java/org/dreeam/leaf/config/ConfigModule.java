package org.dreeam.leaf.config;

/**
 * Config module for global config
 */
public interface ConfigModule {

    default void onLoaded() {
    }

    default void onRegistriesLoaded() {
    }
}
