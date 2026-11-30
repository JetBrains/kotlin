/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Base class for the settings of a compiler plugin extension. Each concrete subclass is populated from the
 * configuration tag named after the extension and converts itself to plugin options understood by the
 * corresponding compiler plugin.
 */
public abstract class CompilerPluginSettings {
    /**
     * The name of the configuration tag (and the Plexus component hint) that enables the extension,
     * e.g. "all-open".
     */
    @NotNull
    public abstract String getTagName();

    @NotNull
    public abstract List<PluginOption> toPluginOptions(@NotNull KotlinMavenPluginExtension extension);
}
