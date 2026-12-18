/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.intellij.psi.stubs.StubElement;
import com.intellij.psi.tree.IElementType;
import kotlin.SubclassOptInRequired;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.psi.stubs.KotlinPlaceHolderWithTextStub;

import java.util.List;

/**
 * Represents a single entry of a {@link KtStringTemplateExpression}, that is, one segment of a string literal.
 *
 * <p>A string is split into consecutive entries: plain literal text ({@link KtLiteralStringTemplateEntry}), escape sequences
 * ({@link KtEscapeStringTemplateEntry}), and interpolated expressions ({@link KtStringTemplateEntryWithExpression}).
 *
 * <h3>Example:</h3>
 * <pre>{@code
 *   "Hello, $name!"
 * // ^^^^^^^       literal entry "Hello, "
 * //        ^^^^^  simple-name entry "$name"
 * //             ^ literal entry "!"
 * }</pre>
 */
@SubclassOptInRequired(markerClass = KtImplementationDetail.class)
public abstract class KtStringTemplateEntry extends KtElementImplStub<StubElement<? extends KtStringTemplateEntry>> {
    /** A shared empty array, which can be reused to avoid unnecessary allocations. */
    public static final KtStringTemplateEntry[] EMPTY_ARRAY = new KtStringTemplateEntry[0];

    @KtImplementationDetail
    public KtStringTemplateEntry(@NotNull ASTNode node) {
        super(node);
    }

    @KtImplementationDetail
    public KtStringTemplateEntry(
            @NotNull KotlinPlaceHolderWithTextStub<? extends KtStringTemplateEntry> stub,
            @NotNull IElementType elementType
    ) {
        super(stub, elementType);
    }

    @Override
    @KtImplementationDetail
    @Nullable
    protected KotlinPlaceHolderWithTextStub<?> getKotlinGreenStub() {
        return (KotlinPlaceHolderWithTextStub<?>) getGreenStub();
    }

    /**
     * Retrieves the child expression if available.
     *
     * @return the child {@link KtExpression} or null if no expression is found
     */
    @Nullable
    public KtExpression getExpression() {
        // not green stub is used on purpose as it should be more performant
        // to search directly via ast if possible
        StubElement<? extends KtStringTemplateEntry> stub = getStub();
        if (stub != null) {
            List<StubElement<?>> childrenStubs = stub.getChildrenStubs();
            for (StubElement<?> element : childrenStubs) {
                PsiElement psiElement = element.getPsi();
                if (psiElement instanceof KtExpression) {
                    return (KtExpression) psiElement;
                }
            }
        }

        return findChildByClass(KtExpression.class);
    }

    @Override
    public String getText() {
        KotlinPlaceHolderWithTextStub<?> stub = getKotlinGreenStub();
        if (stub != null) {
            return stub.getText();
        }

        return super.getText();
    }
}
