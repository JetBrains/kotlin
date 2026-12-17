/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * Builds an indented XML fragment, one element per line, nested elements indented by four spaces.
 * <p>
 * Wraps a {@link StringBuilder} (which is final and cannot be extended) and keeps track of the nesting depth,
 * so callers never deal with indentation or escaping themselves.
 */
final class XmlBuilder {
    private static final String INDENT = "    ";

    private final StringBuilder builder = new StringBuilder();
    private int depth = 0;

    /**
     * Appends {@code <tag>value</tag>} with the value escaped.
     */
    void element(@NotNull String tag, @NotNull String value) {
        line("<" + tag + ">" + escape(value) + "</" + tag + ">");
    }

    /**
     * Appends {@code <tag/>}.
     */
    void emptyElement(@NotNull String tag) {
        line("<" + tag + "/>");
    }

    /**
     * Appends {@code <tag>}, the children added by {@code children} indented one level deeper, and {@code </tag>}.
     */
    void element(@NotNull String tag, @NotNull Consumer<XmlBuilder> children) {
        line("<" + tag + ">");
        depth++;
        try {
            children.accept(this);
        } finally {
            depth--;
        }
        line("</" + tag + ">");
    }

    private void line(@NotNull String content) {
        for (int i = 0; i < depth; i++) {
            builder.append(INDENT);
        }
        builder.append(content).append("\n");
    }

    @NotNull
    private static String escape(@NotNull String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public String toString() {
        return builder.toString();
    }
}
