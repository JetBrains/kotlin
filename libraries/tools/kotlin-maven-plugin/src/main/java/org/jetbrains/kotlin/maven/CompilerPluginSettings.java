/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static java.util.Map.entry;

/**
 * Base class for the settings beans of the compiler plugins bundled with kotlin-maven-plugin.
 * Each bean is populated from the configuration tag named after the plugin, e.g.
 *
 * <pre>{@code
 * <allOpen>
 *     <annotations>
 *         <annotation>test.AllOpen</annotation>
 *     </annotations>
 * </allOpen>
 * }</pre>
 *
 * The presence of the tag enables the corresponding compiler plugin and puts it on the compiler classpath,
 * while the populated settings render the plugin options.
 * <p>
 * The fields mirror the plugin options declared by the {@code CommandLineProcessor} of the compiler plugin.
 */
public abstract class CompilerPluginSettings {
    /** The bundled compiler plugin these settings belong to. */
    @NotNull
    public abstract KotlinCompilerPlugin getPlugin();

    /** The plugin options rendered from the populated settings; empty when the tag carried no options. */
    @NotNull
    public abstract List<PluginOption> toPluginOptions();

    @NotNull
    protected final PluginOption option(@NotNull String key, @NotNull String value) {
        return option(getPlugin(), key, value);
    }

    @NotNull
    protected static PluginOption option(@NotNull KotlinCompilerPlugin plugin, @NotNull String key, @NotNull String value) {
        return new PluginOption(plugin.pluginName, plugin.compilerPluginId, key, value);
    }

    @NotNull
    protected static List<String> orEmpty(@Nullable List<String> values) {
        return values == null ? Collections.emptyList() : values;
    }

    /**
     * Settings of the {@code <allOpen>} tag; enables the all-open compiler plugin.
     */
    public static final class AllOpenSettings extends CompilerPluginSettings {
        /** Annotation qualified names that make the annotated class open. */
        public List<String> annotations;

        /** Preset names; one of "spring", "quarkus", "micronaut", "jpa". */
        public List<String> presets;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.ALL_OPEN;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            List<PluginOption> options = new ArrayList<>();
            for (String annotation : orEmpty(annotations)) {
                options.add(option("annotation", annotation));
            }
            for (String preset : orEmpty(presets)) {
                options.add(option("preset", preset));
            }
            return options;
        }
    }

    /**
     * Settings of the {@code <spring>} tag; enables the all-open compiler plugin with the Spring preset.
     */
    public static final class SpringSettings extends CompilerPluginSettings {
        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.SPRING;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            return Collections.emptyList();
        }
    }

    /**
     * Settings of the {@code <noArg>} tag; enables the no-arg compiler plugin.
     */
    public static final class NoArgSettings extends CompilerPluginSettings {
        /** Annotation qualified names for which the compiler generates a no-arg constructor. */
        public List<String> annotations;

        /** Preset names; "jpa". */
        public List<String> presets;

        /** Whether to invoke instance initializers in the generated no-arg constructor. */
        public Boolean invokeInitializers;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.NO_ARG;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            List<PluginOption> options = new ArrayList<>();
            for (String annotation : orEmpty(annotations)) {
                options.add(option("annotation", annotation));
            }
            for (String preset : orEmpty(presets)) {
                options.add(option("preset", preset));
            }
            if (invokeInitializers != null) {
                options.add(option("invokeInitializers", invokeInitializers.toString()));
            }
            return options;
        }
    }

    /**
     * Settings of the {@code <jpa>} tag; enables the no-arg and all-open compiler plugins with the JPA preset.
     */
    public static final class JpaSettings extends CompilerPluginSettings {
        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.JPA;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            return Collections.emptyList();
        }
    }

    /**
     * Settings of the {@code <samWithReceiver>} tag; enables the sam-with-receiver compiler plugin.
     */
    public static final class SamWithReceiverSettings extends CompilerPluginSettings {
        /** Annotation qualified names that enable the SAM-with-receiver conversion. */
        public List<String> annotations;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.SAM_WITH_RECEIVER;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            List<PluginOption> options = new ArrayList<>();
            for (String annotation : orEmpty(annotations)) {
                options.add(option("annotation", annotation));
            }
            return options;
        }
    }

    /**
     * Settings of the {@code <lombok>} tag; enables the Lombok compiler plugin.
     */
    public static final class LombokSettings extends CompilerPluginSettings {
        /** Lombok configuration file location. */
        public String config;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.LOMBOK;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            List<PluginOption> options = new ArrayList<>();
            if (config != null) {
                options.add(option("config", config));
            }
            return options;
        }
    }

    /**
     * Settings of the {@code <powerAssert>} tag; enables the power-assert compiler plugin.
     */
    public static final class PowerAssertSettings extends CompilerPluginSettings {
        /** Fully qualified names of the functions to intercept, e.g. "kotlin.assert". */
        public List<String> functions;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.POWER_ASSERT;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            List<PluginOption> options = new ArrayList<>();
            for (String function : orEmpty(functions)) {
                options.add(option("function", function));
            }
            return options;
        }
    }

    /**
     * Settings of the {@code <serialization>} tag; enables the kotlinx.serialization compiler plugin.
     */
    public static final class SerializationSettings extends CompilerPluginSettings {
        public static final String PLUGIN_BOM_ARTIFACT_ID = "kotlinx-serialization-bom";

        /** Serialization formats to use with the serialization plugin. */
        public List<Format> formats;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.SERIALIZATION;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            return Collections.emptyList();
        }

        /** Describes a serialization format to use with the compiler plugin. */
        public static final class Format {
            public static Map<String, String> SUPPORTED_FORMATS = Map.ofEntries(
                    entry("cbor", "kotlinx-serialization-cbor"),
                    entry("hocon", "kotlinx-serialization-hocon"),
                    entry("json", "kotlinx-serialization-json"),
                    entry("json-okio", "kotlinx-serialization-json-okio"),
                    entry("properties", "kotlinx-serialization-properties"),
                    entry("protobuf", "kotlinx-serialization-protobuf")
            );

            /** The name of the format. Must be one of: "cbor", "hocon", "json", "json-okio", "properties", "protobuf". */
            public String name;

            /**
             * Custom version of the artifact that implements this format. Optional if the artifact is already added as a dependency, has to
             * be specified otherwise.
             */
            public String artifactVersion;
        }
    }

    /**
     * Settings of the {@code <dataframe>} tag; enables the Kotlin DataFrame compiler plugin.
     */
    public static final class DataFrameSettings extends CompilerPluginSettings {
        /** Disable generation of extension properties for @DataSchema annotated classes or interfaces. */
        public Boolean disableTopLevelExtensionProperties;

        /** Path to a directory with dataframe schema JSON files. Should match output directory of the schema generator. */
        public String schemasPath;

        @NotNull
        @Override
        public KotlinCompilerPlugin getPlugin() {
            return KotlinCompilerPlugin.DATAFRAME;
        }

        @NotNull
        @Override
        public List<PluginOption> toPluginOptions() {
            List<PluginOption> options = new ArrayList<>();
            if (disableTopLevelExtensionProperties != null) {
                options.add(option("disableTopLevelExtensionProperties", disableTopLevelExtensionProperties.toString()));
            }
            if (schemasPath != null) {
                options.add(option("schemasPath", schemasPath));
            }
            return options;
        }
    }
}
