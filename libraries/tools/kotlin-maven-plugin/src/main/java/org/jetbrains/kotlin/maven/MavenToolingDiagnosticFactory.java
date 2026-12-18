/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Creates the {@link MavenToolingDiagnostic}s of one kind, the Maven counterpart of the {@code ToolingDiagnosticFactory}
 * of the Kotlin Gradle plugin.
 * <p>
 * Each factory has a predefined severity, which a call site may override, e.g. to turn a deprecation warning into an
 * error in a later release. The ID is part of the user-visible output, so keep it stable.
 */
abstract class MavenToolingDiagnosticFactory {
    @NotNull
    private final String id;

    @NotNull
    private final MavenToolingDiagnostic.Severity predefinedSeverity;

    protected MavenToolingDiagnosticFactory(@NotNull String id, @NotNull MavenToolingDiagnostic.Severity predefinedSeverity) {
        this.id = id;
        this.predefinedSeverity = predefinedSeverity;
    }

    @NotNull
    final String getId() {
        return id;
    }

    /**
     * @param severity overrides the predefined severity of the factory when not {@code null}
     */
    @NotNull
    protected final MavenToolingDiagnostic build(
            @Nullable MavenToolingDiagnostic.Severity severity,
            @NotNull String title,
            @NotNull String description,
            @NotNull List<String> solutions
    ) {
        return new MavenToolingDiagnostic(
                getId(),
                severity != null ? severity : predefinedSeverity,
                title,
                description,
                solutions
        );
    }

    @NotNull
    protected final MavenToolingDiagnostic build(
            @Nullable MavenToolingDiagnostic.Severity severity,
            @NotNull String title,
            @NotNull String description,
            @NotNull String... solutions
    ) {
        return build(severity, title, description, Arrays.asList(solutions));
    }
}
