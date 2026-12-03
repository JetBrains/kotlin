/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import kotlin.SubclassOptInRequired;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.KtNodeTypes;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.resolution.KtResolvableCall;

/**
 * Represents a {@code for} loop.
 *
 * <h3>Example:</h3>
 * <pre>{@code
 *    for (item in list) {
 *        println(item)
 *    }
 * // ^__________________^
 * // The entire block from 'for' to the closing curly brace
 * }</pre>
 */
@SubclassOptInRequired(markerClass = KtImplementationDetail.class)
public class KtForExpression extends KtLoopExpression implements KtResolvableCall {
    @KtImplementationDetail
    public KtForExpression(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    public <R, D> R accept(@NotNull KtVisitor<R, D> visitor, D data) {
        return visitor.visitForExpression(this, data);
    }

    /** Returns the loop variable declaration (the part before {@code in}), or {@code null} if it is absent in incomplete code. */
    @Nullable @IfNotParsed
    public KtParameter getLoopParameter() {
        return (KtParameter) findChildByType(KtNodeTypes.VALUE_PARAMETER);
    }

    /**
     * Returns the destructuring declaration if the loop variable destructures each element (as in {@code for ((key, value) in map)}), or
     * {@code null} otherwise.
     */
    @Nullable
    public KtDestructuringDeclaration getDestructuringDeclaration() {
        KtParameter loopParameter = getLoopParameter();
        if (loopParameter == null) return null;
        return loopParameter.getDestructuringDeclaration();
    }

    /** Returns the expression being iterated over (the part after {@code in}), or {@code null} if it is absent in incomplete code. */
    @Nullable @IfNotParsed
    public KtExpression getLoopRange() {
        return findExpressionUnder(KtNodeTypes.LOOP_RANGE);
    }

    /** Returns the {@code in} keyword, or {@code null} if it is absent in incomplete code. */
    @Nullable @IfNotParsed
    public PsiElement getInKeyword() {
        return findChildByType(KtTokens.IN_KEYWORD);
    }

    /** Returns the {@code for} keyword. */
    @SuppressWarnings("unused") // Used in IntelliJ IDEA
    @NotNull
    public PsiElement getForKeyword() {
        return findChildByType(KtTokens.FOR_KEYWORD);
    }
}
