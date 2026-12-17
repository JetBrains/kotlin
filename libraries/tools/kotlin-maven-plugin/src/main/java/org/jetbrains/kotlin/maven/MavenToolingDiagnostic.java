/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.apache.maven.MavenExecutionException;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.SessionData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A diagnostic about the build configuration reported by kotlin-maven-plugin, the Maven counterpart of the
 * {@code ToolingDiagnostic} of the Kotlin Gradle plugin. Create diagnostics with a {@link MavenToolingDiagnosticFactory}
 * from {@link MavenToolingDiagnostics}.
 */
final class MavenToolingDiagnostic {
    enum Severity {
        /** Logged as a warning; the build continues. */
        WARNING,

        /** Fails the build with a {@code MojoExecutionException} in a Mojo or a {@code MavenExecutionException} in a lifecycle participant. */
        ERROR,
    }

    /**
     * How often the same diagnostic is reported. Diagnostics are the same when their rendered messages are equal,
     * so a diagnostic that mentions project-specific details is reported again for each distinct message.
     * Errors fail the build on the first report regardless of the frequency.
     */
    enum ReportingFrequency {
        /** Reported on every call. */
        ALWAYS,

        /** Reported once per project, e.g. when several executions or Mojos of a project report the same diagnostic. */
        ONCE_PER_PROJECT,

        /** Reported once per build, e.g. for a configuration inherited from a parent POM by all modules. */
        ONCE_PER_BUILD,
    }

    private static final String REPORTED_DIAGNOSTICS_KEY = MavenToolingDiagnostic.class.getName() + ".reported";
    private static final Object REPORTED_DIAGNOSTICS_LOCK = new Object();

    @NotNull final String id;
    @NotNull final Severity severity;
    @NotNull final String title;
    @NotNull final String description;
    @NotNull final List<String> solutions;

    MavenToolingDiagnostic(
            @NotNull String id,
            @NotNull Severity severity,
            @NotNull String title,
            @NotNull String description,
            @NotNull List<String> solutions
    ) {
        if (title.trim().isEmpty()) throw new IllegalArgumentException("Title cannot be blank in diagnostic " + id);
        if (description.trim().isEmpty()) throw new IllegalArgumentException("Description cannot be blank in diagnostic " + id);
        for (String solution : solutions) {
            if (solution.trim().isEmpty() || solution.contains("\n")) {
                throw new IllegalArgumentException("Solution should be a non-blank single line in diagnostic " + id + ": " + solution);
            }
        }
        this.id = id;
        this.severity = severity;
        this.title = title;
        this.description = description;
        this.solutions = Collections.unmodifiableList(new ArrayList<>(solutions));
    }

    /**
     * Renders the diagnostic in the layout of the Kotlin Gradle plugin diagnostics:
     * the ID with the title, the description, and the solutions.
     */
    @NotNull
    String render() {
        StringBuilder builder = new StringBuilder();
        builder.append('[').append(id).append("] ").append(title).append('\n');
        builder.append(description.trim()).append('\n');
        if (solutions.size() == 1) {
            builder.append("Solution: ").append(solutions.get(0)).append('\n');
        } else if (!solutions.isEmpty()) {
            builder.append("Solutions:\n");
            for (String solution : solutions) {
                builder.append(" * ").append(solution).append('\n');
            }
        }
        return builder.toString().trim();
    }

    /**
     * Reports the diagnostic from a Mojo: a {@link Severity#WARNING} is logged to {@code log} as often as {@code frequency} allows,
     * a {@link Severity#ERROR} fails the build with a {@link MojoExecutionException}.
     *
     * @param frequency how often the same diagnostic is reported
     * @param session the current build; when {@code null}, a {@link ReportingFrequency#ONCE_PER_BUILD} warning is reported on every call
     * @param project the project the diagnostic is about;
     *                when {@code null}, a {@link ReportingFrequency#ONCE_PER_PROJECT} warning is reported on every call
     */
    void report(
            @NotNull ReportingFrequency frequency,
            @Nullable MavenSession session,
            @Nullable MavenProject project,
            @NotNull Log log
    ) throws MojoExecutionException {
        report(frequency, session, project, log::warn, MojoExecutionException::new);
    }

    /**
     * Reports the diagnostic according to its severity:
     * a {@link Severity#WARNING} is passed to {@code warn} as often as {@code frequency} allows,
     * a {@link Severity#ERROR} fails the build with the exception created by {@code error},
     * e.g. a {@code MojoExecutionException} in a Mojo or a {@code MavenExecutionException} in a lifecycle participant.
     *
     * @param frequency how often the same diagnostic is reported
     * @param session the current build; when {@code null}, a {@link ReportingFrequency#ONCE_PER_BUILD} warning is reported on every call
     * @param project the project the diagnostic is about;
     *                when {@code null}, a {@link ReportingFrequency#ONCE_PER_PROJECT} warning is reported on every call
     * @param warn logs a warning message
     * @param error creates the exception that fails the build from the rendered message
     */
    <E extends Exception> void report(
            @NotNull ReportingFrequency frequency,
            @Nullable MavenSession session,
            @Nullable MavenProject project,
            @NotNull Consumer<String> warn,
            @NotNull Function<String, E> error
    ) throws E {
        report(frequency, session != null ? session.getRepositorySession() : null, project, warn, error, this);
    }

    void reportFromMojo(
            @NotNull ReportingFrequency frequency,
            @Nullable MavenSession session,
            @Nullable MavenProject project,
            @NotNull Consumer<String> warn
    ) throws MojoExecutionException {
        report(frequency, session != null ? session.getRepositorySession() : null, project, warn, MojoExecutionException::new, this);
    }

    void reportFromLifecycleParticipant(
            @NotNull ReportingFrequency frequency,
            @Nullable MavenSession session,
            @NotNull MavenProject project,
            @NotNull Consumer<String> warn
    ) throws MavenExecutionException {
        report(frequency, session != null ? session.getRepositorySession() : null, project, warn, message -> new MavenExecutionException(message, project.getFile()), this);
    }


    /**
     * Reports the diagnostic like {@link #report(ReportingFrequency, RepositorySystemSession, MavenProject, Consumer, Function, MavenToolingDiagnostic)}
     * and fails the build with a {@link MojoExecutionException}.
     */
    static void report(
            @NotNull ReportingFrequency frequency,
            @Nullable RepositorySystemSession buildSession,
            @Nullable MavenProject project,
            @NotNull Consumer<String> warn,
            @NotNull MavenToolingDiagnostic diagnostic
    ) throws MojoExecutionException {
        report(frequency, buildSession, project, warn, MojoExecutionException::new, diagnostic);
    }

    /**
     * Reports the diagnostic according to its severity:
     * a {@link Severity#WARNING} is passed to {@code warn} as often as {@code frequency} allows,
     * a {@link Severity#ERROR} fails the build with the exception created by {@code error}.
     *
     * @param frequency how often the same diagnostic is reported
     * @param buildSession the repository session of the current build, e.g. {@code MavenSession.getRepositorySession()};
     *                     when {@code null}, a {@link ReportingFrequency#ONCE_PER_BUILD} warning is reported on every call
     * @param project the project the diagnostic is about;
     *                when {@code null}, a {@link ReportingFrequency#ONCE_PER_PROJECT} warning is reported on every call
     * @param warn logs a warning message, e.g. {@code getLog()::warn} in a Mojo
     * @param error creates the exception that fails the build from the rendered message
     */
    static <E extends Exception> void report(
            @NotNull ReportingFrequency frequency,
            @Nullable RepositorySystemSession buildSession,
            @Nullable MavenProject project,
            @NotNull Consumer<String> warn,
            @NotNull Function<String, E> error,
            @NotNull MavenToolingDiagnostic diagnostic
    ) throws E {
        String message = diagnostic.render();
        switch (diagnostic.severity) {
            case ERROR:
                throw error.apply(message);
            case WARNING:
                if (markReported(frequency, buildSession, project, message)) {
                    warn.accept(message);
                }
                break;
            default:
                throw new IllegalStateException("Unknown severity " + diagnostic.severity + " of diagnostic " + diagnostic.id);
        }
    }

    /** Returns {@code false} if the same diagnostic has already been reported in the scope of {@code frequency}. */
    private static boolean markReported(
            @NotNull ReportingFrequency frequency,
            @Nullable RepositorySystemSession buildSession,
            @Nullable MavenProject project,
            @NotNull String message
    ) {
        Set<String> reportedMessages;
        switch (frequency) {
            case ALWAYS:
                return true;
            case ONCE_PER_PROJECT:
                if (project == null) return true;
                reportedMessages = reportedInProject(project);
                break;
            case ONCE_PER_BUILD:
                if (buildSession == null) return true;
                reportedMessages = reportedInBuild(buildSession.getData());
                break;
            default:
                throw new IllegalStateException("Unknown reporting frequency " + frequency);
        }
        // Set.add is atomic for a concurrent set and returns false if the message is already there.
        return reportedMessages.add(message);
    }

    @NotNull
    private static Set<String> reportedInProject(@NotNull MavenProject project) {
        Object reported = project.getContextValue(REPORTED_DIAGNOSTICS_KEY);
        if (reported == null) {
            // MavenProject's context is a plain map without an atomic put-if-absent:
            synchronized (REPORTED_DIAGNOSTICS_LOCK) {
                reported = project.getContextValue(REPORTED_DIAGNOSTICS_KEY);
                if (reported == null) {
                    reported = ConcurrentHashMap.newKeySet();
                    project.setContextValue(REPORTED_DIAGNOSTICS_KEY, reported);
                }
            }
        }
        return asReportedMessages(reported);
    }

    /**
     * The session data is shared by all projects of the build, including the per-project copies of the session in a
     * parallel build, and is discarded with the build.
     */
    @NotNull
    private static Set<String> reportedInBuild(@NotNull SessionData data) {
        Object reported = data.get(REPORTED_DIAGNOSTICS_KEY);
        if (reported == null) {
            // Compare-and-set instead of computeIfAbsent, which older Maven resolver versions lack:
            data.set(REPORTED_DIAGNOSTICS_KEY, null, ConcurrentHashMap.newKeySet());
            reported = data.get(REPORTED_DIAGNOSTICS_KEY);
        }
        return asReportedMessages(reported);
    }

    @NotNull
    private static Set<String> asReportedMessages(@NotNull Object reported) {
        if (!(reported instanceof Set)) {
            throw new IllegalStateException("Unexpected value of the key " + REPORTED_DIAGNOSTICS_KEY + ": " + reported);
        }
        @SuppressWarnings("unchecked")
        Set<String> reportedMessages = (Set<String>) reported;
        return reportedMessages;
    }

    @Override
    public String toString() {
        return severity + " " + render();
    }
}
