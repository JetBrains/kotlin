/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

/**
 * Creates the {@link ToolingDiagnostic}s of one kind, the counterpart of the {@code ToolingDiagnosticFactory}
 * of the Kotlin Gradle plugin.
 * <p>
 * Each factory has a predefined severity, which a call site may override, e.g. to turn a deprecation warning into an
 * error in a later release. The ID is part of the user-visible output, so keep it stable.
 */
abstract class ToolingDiagnosticFactory {
    @NotNull
    private final String id;

    @NotNull
    private final ToolingDiagnostic.Severity predefinedSeverity;

    protected ToolingDiagnosticFactory(@NotNull String id, @NotNull ToolingDiagnostic.Severity predefinedSeverity) {
        this.id = id;
        this.predefinedSeverity = predefinedSeverity;
    }

    @NotNull
    final String getId() {
        return id;
    }

    /**
     * Creates a diagnostic with the predefined severity of the factory.
     */
    @NotNull
    protected final ToolingDiagnostic build(
            @NotNull String title,
            @NotNull String description,
            @NotNull List<String> solutions
    ) {
        return build(predefinedSeverity, title, description, solutions);
    }

    /**
     * Creates a diagnostic with the predefined severity of the factory.
     */
    @NotNull
    protected final ToolingDiagnostic build(
            @NotNull String title,
            @NotNull String description,
            @NotNull String... solutions
    ) {
        return build(predefinedSeverity, title, description, Arrays.asList(solutions));
    }

    /**
     * @param severity overrides the predefined severity of the factory
     */
    @NotNull
    protected final ToolingDiagnostic build(
            @NotNull ToolingDiagnostic.Severity severity,
            @NotNull String title,
            @NotNull String description,
            @NotNull List<String> solutions
    ) {
        return new ToolingDiagnostic(getId(), severity, title, description, solutions);
    }

    /**
     * @param severity overrides the predefined severity of the factory
     */
    @NotNull
    protected final ToolingDiagnostic build(
            @NotNull ToolingDiagnostic.Severity severity,
            @NotNull String title,
            @NotNull String description,
            @NotNull String... solutions
    ) {
        return build(severity, title, description, Arrays.asList(solutions));
    }
}
