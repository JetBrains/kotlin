/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.intellij.psi.stubs.StubElement;
import kotlin.DeprecationLevel;
import kotlin.ReplaceWith;
import kotlin.SubclassOptInRequired;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.KtNodeTypes;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.psi.psiUtil.KtPsiUtilKt;
import org.jetbrains.kotlin.psi.stubs.KotlinPlaceHolderStub;

import java.util.Arrays;
import java.util.List;

/**
 * Represents a parenthesized list of value arguments in a call.
 *
 * <h3>Example:</h3>
 * <pre>{@code
 * println("Hello", "World")
 * //     ^________________^
 * }</pre>
 */
@SubclassOptInRequired(markerClass = KtImplementationDetail.class)
public class KtValueArgumentList extends KtElementImplStub<StubElement<KtValueArgumentList>> {
    @KtImplementationDetail
    public KtValueArgumentList(@NotNull ASTNode node) {
        super(node);
    }

    @KtImplementationDetail
    public KtValueArgumentList(@NotNull KotlinPlaceHolderStub<KtValueArgumentList> stub) {
        super(stub, KtNodeTypes.VALUE_ARGUMENT_LIST);
    }

    @Override
    public <R, D> R accept(@NotNull KtVisitor<R, D> visitor, D data) {
        return visitor.visitValueArgumentList(this, data);
    }

    /**
     * Returns the arguments in this list, in source order; empty if there are none. This does not include a trailing lambda written outside
     * the parentheses.
     */
    @NotNull
    public List<KtValueArgument> getArguments() {
        return Arrays.asList(getStubOrPsiChildren(KtNodeTypes.VALUE_ARGUMENT, KtValueArgument.EMPTY_ARRAY));
    }

    /** Returns the closing parenthesis, or {@code null} if it is absent in incomplete code. */
    @Nullable
    public PsiElement getRightParenthesis() {
        return findChildByType(KtTokens.RPAR);
    }

    /** Returns the opening parenthesis, or {@code null} if it is absent in incomplete code. */
    @SuppressWarnings("unused") // Used in IntelliJ IDEA
    @Nullable
    public PsiElement getLeftParenthesis() {
        return findChildByType(KtTokens.LPAR);
    }

    /**
     * @deprecated Use {@code org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.appendValueArgument(this, argument)}
     * instead.
     */
    @NotNull
    @kotlin.Deprecated(
            message = "Use 'org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.appendValueArgument(this, argument)' instead.",
            replaceWith = @ReplaceWith(
                    expression = "this.appendValueArgument(argument)",
                    imports = "org.jetbrains.kotlin.idea.base.psi.appendValueArgument"
            ),
            level = DeprecationLevel.HIDDEN
    )
    @Deprecated
    public KtValueArgument addArgument(@NotNull KtValueArgument argument) {
        return KtPsiMutationService.getInstance().appendValueArgument(this, argument);
    }

    /**
     * @deprecated Use {@code org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.insertValueArgumentAfter(this, argument, anchor)}
     * instead.
     */
    @NotNull
    @kotlin.Deprecated(
            message = "Use 'org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.insertValueArgumentAfter(this, argument, anchor)' instead.",
            replaceWith = @ReplaceWith(
                    expression = "this.insertValueArgumentAfter(argument, anchor)",
                    imports = "org.jetbrains.kotlin.idea.base.psi.insertValueArgumentAfter"
            ),
            level = DeprecationLevel.HIDDEN
    )
    @Deprecated
    public KtValueArgument addArgumentAfter(@NotNull KtValueArgument argument, @Nullable KtValueArgument anchor) {
        return KtPsiMutationService.getInstance().insertValueArgumentAfter(this, argument, anchor);
    }

    /**
     * @deprecated Use {@code org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.insertValueArgumentBefore(this, argument, anchor)}
     * instead.
     */
    @NotNull
    @kotlin.Deprecated(
            message = "Use 'org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.insertValueArgumentBefore(this, argument, anchor)' instead.",
            replaceWith = @ReplaceWith(
                    expression = "this.insertValueArgumentBefore(argument, anchor)",
                    imports = "org.jetbrains.kotlin.idea.base.psi.insertValueArgumentBefore"
            ),
            level = DeprecationLevel.HIDDEN
    )
    @Deprecated
    public KtValueArgument addArgumentBefore(@NotNull KtValueArgument argument, @Nullable KtValueArgument anchor) {
        return KtPsiMutationService.getInstance().insertValueArgumentBefore(this, argument, anchor);
    }

    /**
     * @deprecated Use {@code org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.deleteValueArgument(this, argument)}
     * instead.
     */
    @kotlin.Deprecated(
            message = "Use 'org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.deleteValueArgument(this, argument)' instead.",
            replaceWith = @ReplaceWith(
                    expression = "this.deleteValueArgument(argument)",
                    imports = "org.jetbrains.kotlin.idea.base.psi.deleteValueArgument"
            ),
            level = DeprecationLevel.HIDDEN
    )
    @Deprecated
    public void removeArgument(@NotNull KtValueArgument argument) {
        KtPsiMutationService.getInstance().deleteValueArgument(this, argument);
    }

    /**
     * @deprecated Use {@code org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.deleteValueArgument(this, index)}
     * instead.
     */
    @kotlin.Deprecated(
            message = "Use 'org.jetbrains.kotlin.idea.base.psi.KotlinPsiModificationUtils.deleteValueArgument(this, index)' instead.",
            replaceWith = @ReplaceWith(
                    expression = "this.deleteValueArgument(index)",
                    imports = "org.jetbrains.kotlin.idea.base.psi.deleteValueArgument"
            ),
            level = DeprecationLevel.HIDDEN
    )
    @Deprecated
    public void removeArgument(int index) {
        KtPsiMutationService.getInstance().deleteValueArgument(this, index);
    }

    /** Returns the trailing comma after the last argument, or {@code null} if there is none. */
    public PsiElement getTrailingComma() {
        return KtPsiUtilKt.getTrailingCommaByClosingElement(getRightParenthesis());
    }
}
