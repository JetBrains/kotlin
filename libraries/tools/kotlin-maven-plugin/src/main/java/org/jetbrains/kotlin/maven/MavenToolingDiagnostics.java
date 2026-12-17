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
     * @param dependencies the redundant dependencies rendered as Maven coordinates
     * @see RedundantKotlinMavenPluginDependencies
     */
    @NotNull
    static MavenToolingDiagnostic redundantKotlinMavenPluginDependencies(@NotNull List<String> dependencies) {
        return RedundantKotlinMavenPluginDependencies.INSTANCE.create(dependencies);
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

    @NotNull
    private static String indent(@NotNull String text) {
        StringBuilder builder = new StringBuilder();
        for (String line : text.split("\n")) {
            builder.append("    ").append(line).append('\n');
        }
        return builder.toString();
    }
}
