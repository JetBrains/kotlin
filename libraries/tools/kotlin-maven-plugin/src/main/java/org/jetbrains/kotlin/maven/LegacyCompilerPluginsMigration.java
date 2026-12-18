/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;

/**
 * Translates the legacy {@code <compilerPlugins>} and {@code <pluginOptions>} configuration of the compiler plugins
 * bundled with kotlin-maven-plugin to the tags of the settings DSL (see {@link CompilerPluginSettings}).
 * <p>
 * Third-party compiler plugins, and options that have no counterpart in the settings DSL, stay in the legacy configuration.
 * <p>
 * Maven interpolates the configuration before the Mojo sees it, so option values that start with the project base
 * directory are rendered with the {@code ${project.basedir}} expression again to keep the suggested configuration portable.
 */
final class LegacyCompilerPluginsMigration {
    private static final String BASEDIR_EXPRESSION = "${project.basedir}";

    /**
     * A plugin option that has a counterpart in the settings DSL.
     */
    static final class DslOption {
        /** The option key, e.g. "annotation". */
        final String key;

        /** The tag wrapping the values of a repeatable option, e.g. "annotations"; {@code null} for a single-value option. */
        @Nullable final String listTag;

        DslOption(String key, @Nullable String listTag) {
            this.key = key;
            this.listTag = listTag;
        }
    }

    /**
     * The options of the plugin that are available in the settings DSL.
     * Keep in sync with the fields of the corresponding {@link CompilerPluginSettings} bean.
     */
    @NotNull
    static List<DslOption> dslOptions(@NotNull KotlinCompilerPlugin plugin) {
        switch (plugin) {
            case ALL_OPEN:
                return Arrays.asList(new DslOption("annotation", "annotations"), new DslOption("preset", "presets"));
            case NO_ARG:
                return Arrays.asList(
                        new DslOption("annotation", "annotations"),
                        new DslOption("preset", "presets"),
                        new DslOption("invokeInitializers", null)
                );
            case SAM_WITH_RECEIVER:
                return Collections.singletonList(new DslOption("annotation", "annotations"));
            case LOMBOK:
                return Collections.singletonList(new DslOption("config", null));
            case POWER_ASSERT:
                return Collections.singletonList(new DslOption("function", "functions"));
            case DATAFRAME:
                return Arrays.asList(new DslOption("disableTopLevelExtensionProperties", null), new DslOption("schemasPath", null));
            case SPRING:
            case JPA:
            case SERIALIZATION:
                return Collections.emptyList();
            default:
                throw new IllegalStateException("Unknown compiler plugin " + plugin);
        }
    }

    /** The DSL values of the migrated plugins by option key, in the order the plugins were first mentioned. */
    private final Map<KotlinCompilerPlugin, Map<String, List<String>>> migratedPlugins = new LinkedHashMap<>();

    /** The {@code <compilerPlugins>} entries that have no tag in the settings DSL. */
    private final List<String> remainingCompilerPlugins = new ArrayList<>();

    /** The {@code <pluginOptions>} entries that have no counterpart in the settings DSL. */
    private final List<String> remainingPluginOptions = new ArrayList<>();

    /**
     * The absolute and canonical paths of the project base directory; they differ when the path contains symlinks,
     * e.g. {@code /var} and {@code /private/var} on macOS. Empty if the base directory is unknown.
     */
    @NotNull
    private final Set<String> basedirPaths = new LinkedHashSet<>();

    private LegacyCompilerPluginsMigration(@Nullable File basedir) {
        if (basedir == null) return;
        basedirPaths.add(basedir.getAbsolutePath());
        try {
            basedirPaths.add(basedir.getCanonicalPath());
        } catch (IOException ignored) {
            // The absolute path is enough to restore the expression in most cases
        }
        basedirPaths.removeIf(String::isEmpty);
    }

    /**
     * @param basedir the project base directory, see {@code MavenProject.getBasedir()}
     */
    @NotNull
    static LegacyCompilerPluginsMigration create(
            @Nullable List<String> compilerPlugins,
            @Nullable List<String> pluginOptions,
            @Nullable File basedir
    ) {
        LegacyCompilerPluginsMigration migration = new LegacyCompilerPluginsMigration(basedir);

        if (compilerPlugins != null) {
            for (String pluginName : compilerPlugins) {
                KotlinCompilerPlugin plugin = KotlinCompilerPlugin.kotlinCompilerPluginByName.get(pluginName);
                if (plugin != null) {
                    migration.migratedPlugins.computeIfAbsent(plugin, key -> new LinkedHashMap<>());
                } else {
                    migration.remainingCompilerPlugins.add(pluginName);
                }
            }
        }

        if (pluginOptions != null) {
            for (String rawOption : pluginOptions) {
                if (!migration.migrateOption(rawOption)) {
                    migration.remainingPluginOptions.add(migration.restoreBasedirInOption(rawOption));
                }
            }
        }

        return migration;
    }

    private boolean migrateOption(@NotNull String rawOption) {
        Matcher matcher = PluginOption.RAW_OPTION_PATTERN.matcher(rawOption);
        if (!matcher.matches()) return false;

        KotlinCompilerPlugin plugin = KotlinCompilerPlugin.kotlinCompilerPluginByName.get(matcher.group(1));
        if (plugin == null) return false;

        String key = matcher.group(2);
        if (dslOptions(plugin).stream().noneMatch(option -> option.key.equals(key))) return false;

        migratedPlugins.computeIfAbsent(plugin, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(key, ignored -> new ArrayList<>())
                .add(restoreBasedir(matcher.group(3)));
        return true;
    }

    @NotNull
    private String restoreBasedirInOption(@NotNull String rawOption) {
        Matcher matcher = PluginOption.RAW_OPTION_PATTERN.matcher(rawOption);
        if (!matcher.matches()) return rawOption;
        return matcher.group(1) + ":" + matcher.group(2) + "=" + restoreBasedir(matcher.group(3));
    }

    /**
     * Replaces the project base directory at the start of an option value with {@code ${project.basedir}}.
     */
    @NotNull
    private String restoreBasedir(@NotNull String value) {
        for (String basedir : basedirPaths) {
            if (!value.startsWith(basedir)) continue;

            String rest = value.substring(basedir.length());
            if (rest.isEmpty() || rest.charAt(0) == '/' || rest.charAt(0) == File.separatorChar) {
                return BASEDIR_EXPRESSION + rest;
            }
        }
        return value;
    }

    /** Whether the legacy configuration contains bundled compiler plugins or their options, which can use the settings DSL. */
    boolean hasMigratablePlugins() {
        return !migratedPlugins.isEmpty();
    }

    @NotNull
    List<String> migratedPluginNames() {
        List<String> names = new ArrayList<>(migratedPlugins.size());
        for (KotlinCompilerPlugin plugin : migratedPlugins.keySet()) {
            names.add(plugin.pluginName);
        }
        return names;
    }

    /**
     * Renders the settings DSL tags replacing the migrated configuration, indented to be placed into the
     * {@code <configuration>} of kotlin-maven-plugin.
     */
    @NotNull
    String renderDsl() {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<KotlinCompilerPlugin, Map<String, List<String>>> entry : migratedPlugins.entrySet()) {
            KotlinCompilerPlugin plugin = entry.getKey();
            Map<String, List<String>> valuesByKey = entry.getValue();
            if (valuesByKey.isEmpty()) {
                builder.append('<').append(plugin.dslTagName).append("/>\n");
                continue;
            }

            builder.append('<').append(plugin.dslTagName).append(">\n");
            for (DslOption option : dslOptions(plugin)) {
                List<String> values = valuesByKey.get(option.key);
                if (values == null) continue;

                if (option.listTag != null) {
                    builder.append("    <").append(option.listTag).append(">\n");
                    for (String value : values) {
                        builder.append("        ").append(element(option.key, value)).append('\n');
                    }
                    builder.append("    </").append(option.listTag).append(">\n");
                } else {
                    // The compiler plugin takes the last value of a single-value option
                    builder.append("    ").append(element(option.key, values.get(values.size() - 1))).append('\n');
                }
            }
            builder.append("</").append(plugin.dslTagName).append(">\n");
        }
        return builder.toString();
    }

    /** Whether the legacy configuration contains entries without a counterpart in the settings DSL. */
    boolean hasRemainingEntries() {
        return !remainingCompilerPlugins.isEmpty() || !remainingPluginOptions.isEmpty();
    }

    /**
     * Renders the legacy configuration entries that have no counterpart in the settings DSL.
     */
    @NotNull
    String renderRemainingEntries() {
        StringBuilder builder = new StringBuilder();
        if (!remainingCompilerPlugins.isEmpty()) {
            builder.append("<compilerPlugins>\n");
            for (String pluginName : remainingCompilerPlugins) {
                builder.append("    ").append(element("plugin", pluginName)).append('\n');
            }
            builder.append("</compilerPlugins>\n");
        }
        if (!remainingPluginOptions.isEmpty()) {
            builder.append("<pluginOptions>\n");
            for (String option : remainingPluginOptions) {
                builder.append("    ").append(element("option", option)).append('\n');
            }
            builder.append("</pluginOptions>\n");
        }
        return builder.toString();
    }

    @NotNull
    private static String element(@NotNull String tag, @NotNull String value) {
        return "<" + tag + ">" + escapeXml(value) + "</" + tag + ">";
    }

    @NotNull
    private static String escapeXml(@NotNull String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
