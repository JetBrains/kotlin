/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

import static org.jetbrains.kotlin.maven.MavenToolingDiagnostic.Severity.WARNING;

/**
 * The diagnostics kotlin-maven-plugin reports about the build configuration.
 */
final class MavenToolingDiagnostics {
    private MavenToolingDiagnostics() {
    }

    /**
     * @param pluginNames the names of the bundled compiler plugins configured with the legacy parameters
     * @see LegacyCompilerPluginsConfiguration
     */
    @NotNull
    static MavenToolingDiagnostic legacyCompilerPluginsConfiguration(@NotNull List<String> pluginNames) {
        return LegacyCompilerPluginsConfiguration.INSTANCE.create(pluginNames);
    }

    /**
     * @see CompilerPluginsSettingsDslMigration
     */
    @NotNull
    static MavenToolingDiagnostic compilerPluginsSettingsDslMigration(@NotNull LegacyCompilerPluginsMigration migration) {
        return CompilerPluginsSettingsDslMigration.INSTANCE.create(migration);
    }

    /**
     * @param dependencies the redundant dependencies rendered as Maven coordinates
     * @see RedundantKotlinMavenPluginDependencies
     */
    @NotNull
    static MavenToolingDiagnostic redundantKotlinMavenPluginDependencies(@NotNull List<String> dependencies) {
        return RedundantKotlinMavenPluginDependencies.INSTANCE.create(dependencies);
    }

    /**
     * The bundled compiler plugins are configured with {@code <compilerPlugins>} and {@code <pluginOptions>}
     * instead of the settings DSL, see {@link CompilerPluginSettings}.
     * {@link CompilerPluginsSettingsDslMigration} accompanies it with the replacement configuration.
     */
    private static final class LegacyCompilerPluginsConfiguration extends MavenToolingDiagnosticFactory {
        private static final LegacyCompilerPluginsConfiguration INSTANCE = new LegacyCompilerPluginsConfiguration();

        private LegacyCompilerPluginsConfiguration() {
            super("LegacyCompilerPluginsConfiguration", WARNING);
        }

        @NotNull
        MavenToolingDiagnostic create(@NotNull List<String> pluginNames) {
            String description = "The Kotlin compiler plugins " + quoted(pluginNames) +
                                 " are configured with the <compilerPlugins> and <pluginOptions> parameters of kotlin-maven-plugin.\n" +
                                 "IDEs cannot validate or complete these parameters, " +
                                 "unlike the dedicated tags for these plugins in the <configuration> of kotlin-maven-plugin.";
            return build(
                    null,
                    "Legacy Kotlin Compiler Plugins Configuration",
                    description,
                    "Configure these plugins with the dedicated tags, as the " + CompilerPluginsSettingsDslMigration.ID + " diagnostic suggests."
            );
        }
    }

    /**
     * Suggests the settings DSL tags (see {@link CompilerPluginSettings}) that replace the {@code <compilerPlugins>}
     * and {@code <pluginOptions>} entries of the bundled compiler plugins, see {@link LegacyCompilerPluginsMigration}.
     */
    private static final class CompilerPluginsSettingsDslMigration extends MavenToolingDiagnosticFactory {
        private static final String ID = "CompilerPluginsSettingsDslMigration";
        private static final CompilerPluginsSettingsDslMigration INSTANCE = new CompilerPluginsSettingsDslMigration();

        private CompilerPluginsSettingsDslMigration() {
            super(ID, WARNING);
        }

        @NotNull
        MavenToolingDiagnostic create(@NotNull LegacyCompilerPluginsMigration migration) {
            StringBuilder description = new StringBuilder();
            description.append("To configure the Kotlin compiler plugins ")
                    .append(quoted(migration.migratedPluginNames()))
                    .append(" with the dedicated tags, add the following to the <configuration> of kotlin-maven-plugin:\n\n")
                    .append(migration.renderDsl());

            boolean hasRemainingEntries = migration.hasRemainingEntries();
            if (hasRemainingEntries) {
                description.append("\nThe following entries have no dedicated tags, keep them as they are:\n\n")
                        .append(migration.renderRemainingEntries());
            }

            String solution = hasRemainingEntries
                              ? "Replace the listed <compilerPlugins> and <pluginOptions> entries with the tags above."
                              : "Replace the <compilerPlugins> and <pluginOptions> parameters with the tags above.";
            return build(null, "Migration to the Kotlin Compiler Plugins Settings DSL", description.toString(), solution);
        }
    }

    /**
     * kotlin-maven-plugin depends on legacy kotlin-maven-* artifacts, which are no-ops since the plugin resolves the
     * bundled compiler plugins itself. They only split the compiler classpath in the classloader cache.
     */
    private static final class RedundantKotlinMavenPluginDependencies extends MavenToolingDiagnosticFactory {
        private static final RedundantKotlinMavenPluginDependencies INSTANCE = new RedundantKotlinMavenPluginDependencies();

        private RedundantKotlinMavenPluginDependencies() {
            super("RedundantKotlinMavenPluginDependencies", WARNING);
        }

        @NotNull
        MavenToolingDiagnostic create(@NotNull List<String> dependencies) {
            StringBuilder description = new StringBuilder();
            description.append("kotlin-maven-plugin resolves the Kotlin compiler plugins itself, ")
                    .append("so the following dependencies of kotlin-maven-plugin are not needed:\n");
            for (String dependency : dependencies) {
                description.append("    ").append(dependency).append('\n');
            }
            description.append("They make kotlin-maven-plugin load the Kotlin compiler with a different classpath, ")
                    .append("which slows down the compilation.");

            return build(
                    null,
                    "Redundant kotlin-maven-* Dependencies",
                    description.toString(),
                    "Remove these dependencies from the <dependencies> of kotlin-maven-plugin."
            );
        }
    }

    @NotNull
    private static String quoted(@NotNull List<String> values) {
        List<String> quoted = new ArrayList<>(values.size());
        for (String value : values) {
            quoted.add("'" + value + "'");
        }
        return String.join(", ", quoted);
    }
}
