/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.stubs.StubElement;
import kotlin.SubclassOptInRequired;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.KtNodeTypes;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.psi.stubs.KotlinPlaceHolderStub;
import org.jetbrains.kotlin.psi.stubs.elements.KtTokenSets;
import org.jetbrains.kotlin.resolution.KtResolvable;

import java.util.Collections;
import java.util.List;

/**
 * Represents a nullable type marked with a question mark.
 *
 * <h3>Example:</h3>
 * <pre>{@code
 * val name: String? = null
 * //        ^_____^
 * }</pre>
 *
 * <p>A nullable type owns a modifier list when the type it wraps is parenthesized, as the parentheses are not a PSI
 * element of their own. {@code (@A Int)?} and {@code @A Int?} denote the same type, but in the former the modifier
 * list belongs to this element rather than to the enclosing {@link KtTypeReference}.
 */
@SubclassOptInRequired(markerClass = KtImplementationDetail.class)
public class KtNullableType extends KtModifierListOwnerStub<StubElement<KtNullableType>>
        implements KtTypeElement, KtResolvable {
    @KtImplementationDetail
    public KtNullableType(@NotNull ASTNode node) {
        super(node);
    }

    @KtImplementationDetail
    public KtNullableType(@NotNull KotlinPlaceHolderStub<KtNullableType> stub) {
        super(stub, KtNodeTypes.NULLABLE_TYPE);
    }

    /** Returns the AST node of the {@code ?} token that marks the type as nullable. */
    @NotNull
    public ASTNode getQuestionMarkNode() {
        return getNode().findChildByType(KtTokens.QUEST);
    }

    @NotNull
    @Override
    public List<KtTypeReference> getTypeArgumentsAsTypes() {
        KtTypeElement innerType = getInnerType();
        return innerType == null ? Collections.emptyList() : innerType.getTypeArgumentsAsTypes();
    }

    @Override
    public <R, D> R accept(@NotNull KtVisitor<R, D> visitor, D data) {
        return visitor.visitNullableType(this, data);
    }

    /** Returns the underlying non-nullable type (the part before {@code ?}), or {@code null} if it is absent in incomplete code. */
    @Nullable
    @IfNotParsed
    public KtTypeElement getInnerType() {
        return KtStubbedPsiUtil.getStubOrPsiChild(this, KtTokenSets.TYPE_ELEMENT_TYPES, KtTypeElement.ARRAY_FACTORY);
    }

    /**
     * Returns the context parameter list of an incomplete function type in parentheses, or {@code null} if there is none.
     *
     * <p>In valid code, the context parameter list belongs to the {@link KtFunctionType}. When no function type follows the list,
     * the parser leaves the list directly under the nullable type, and the {@link #getInnerType() inner type} (if any) is the type
     * after the list. See {@link KtTypeReference#getDanglingContextParameterList()} for the same case without parentheses.
     *
     * <h3>Example:</h3>
     * <pre>{@code
     * val x: (context(Int) String)?
     * //      ^__________^
     * }</pre>
     */
    @Nullable
    public KtContextParameterList getDanglingContextParameterList() {
        return getStubOrPsiChild(KtNodeTypes.CONTEXT_PARAMETER_LIST, KtContextParameterList.class);
    }

    /**
     * Returns the receiver of an incomplete function type in parentheses, or {@code null} if there is none.
     *
     * <p>In valid code, the receiver belongs to the {@link KtFunctionType}. When no parameter list follows the dot after the
     * receiver type, the parser leaves the receiver directly under the nullable type.
     * See {@link KtTypeReference#getDanglingFunctionTypeReceiver()} for the same case without parentheses.
     *
     * <h3>Example:</h3>
     * <pre>{@code
     * val x: (context(Int) (String).)?
     * //                   ^______^
     * }</pre>
     */
    @Nullable
    public KtFunctionTypeReceiver getDanglingFunctionTypeReceiver() {
        return getStubOrPsiChild(KtNodeTypes.FUNCTION_TYPE_RECEIVER, KtFunctionTypeReceiver.class);
    }
}
