/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiPackage;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.LocalSearchScope;
import com.intellij.psi.search.PackageScope;
import com.intellij.psi.search.SearchScope;
import com.intellij.psi.stubs.NamedStub;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import kotlin.SubclassOptInRequired;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.idea.KotlinFileType;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.name.FqName;
import org.jetbrains.kotlin.name.Name;
import org.jetbrains.kotlin.psi.psiUtil.KtPsiUtilKt;
import org.jetbrains.kotlin.psi.stubs.KotlinStubWithFqName;

/**
 * Base implementation of {@link KtNamedDeclaration} that may be backed either by the AST tree or by a stub.
 *
 * <p>The stub carries the declaration's fully qualified name, so the name can be queried without parsing the source. This is an internal
 * implementation base class of the Kotlin PSI, not intended for direct use or subclassing outside of the PSI implementation.
 *
 * @param <T> the type of stub backing this declaration, carrying its name
 */
@SubclassOptInRequired(markerClass = KtImplementationDetail.class)
public abstract class KtNamedDeclarationStub<T extends NamedStub<?>> extends KtDeclarationStub<T> implements KtNamedDeclaration {
    @KtImplementationDetail
    public KtNamedDeclarationStub(@NotNull T stub, @NotNull IElementType nodeType) {
        super(stub, nodeType);
    }

    @KtImplementationDetail
    public KtNamedDeclarationStub(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    @KtImplementationDetail
    @Nullable
    protected KotlinStubWithFqName<?> getKotlinGreenStub() {
        return (KotlinStubWithFqName<?>) getGreenStub();
    }

    @Override
    public String getName() {
        T stub = getGreenStub();
        if (stub != null) {
            return stub.getName();
        }

        PsiElement identifier = getNameIdentifier();
        if (identifier != null) {
            String text = identifier.getText();
            return text != null ? KtPsiUtil.unquoteIdentifier(text) : null;
        }
        else {
            return null;
        }
    }

    @Override
    public Name getNameAsName() {
        String name = getName();
        return name != null ? Name.identifier(name) : null;
    }

    @Override
    @NotNull
    public Name getNameAsSafeName() {
        return KtPsiUtil.safeName(getName());
    }

    @Override
    public PsiElement getNameIdentifier() {
        return findChildByType(KtTokens.IDENTIFIER);
    }

    /**
     * Renames this declaration, quoting the new name in backticks if needed.
     * <p>
     * When {@link KtPsiMutationService} is registered, as in the IntelliJ Kotlin plugin, the renaming may also adjust the declaration,
     * e.g., drop the {@code operator} modifier if the new name is not an operator convention. Without the service, it only replaces the
     * name identifier.
     */
    @Override
    public PsiElement setName(@NonNls @NotNull String name) throws IncorrectOperationException {
        KtPsiMutationService mutationService = KtPsiMutationService.getInstanceOrNull();
        if (mutationService != null) return mutationService.setNamedDeclarationStubName(this, name);

        PsiElement identifier = getNameIdentifier();
        if (identifier == null) return null;

        identifier.replace(new KtPsiFactory(getProject()).createNameIdentifier(KtPsiUtilKt.quoteIfNeeded(name)));
        return this;
    }

    @Override
    public int getTextOffset() {
        PsiElement identifier = getNameIdentifier();
        return identifier != null ? identifier.getTextRange().getStartOffset() : getTextRange().getStartOffset();
    }

    @NotNull
    @Override
    public SearchScope getUseScope() {
        KtElement enclosingBlock = KtPsiUtil.getEnclosingElementForLocalDeclaration(this, false);
        if (enclosingBlock != null) {
            PsiElement enclosingParent = enclosingBlock.getParent();

            KtObjectDeclaration containingObject = PsiTreeUtil.getParentOfType(this, KtObjectDeclaration.class);
            if (containingObject != null && containingObject.isObjectLiteral()) {
                KtDeclarationWithInitializer declaration =
                        PsiTreeUtil.getParentOfType(containingObject, KtDeclarationWithInitializer.class);
                if (declaration != null && declaration.hasModifier(KtTokens.PRIVATE_KEYWORD)) {
                    if (enclosingParent instanceof KtFile) {
                        return new LocalSearchScope(enclosingParent);
                    }
                    if (enclosingParent instanceof KtObjectDeclaration && ((KtObjectDeclaration) enclosingParent).isCompanion()) {
                        return new LocalSearchScope(enclosingParent.getParent());
                    }
                }
            }

            if (enclosingParent instanceof KtContainerNode) {
                enclosingParent = enclosingParent.getParent();
            }
            if (enclosingBlock instanceof KtBlockExpression && enclosingParent instanceof KtDoWhileExpression) {
                KtExpression condition = ((KtDoWhileExpression) enclosingParent).getCondition();
                if (condition != null) return new LocalSearchScope(new PsiElement[] {enclosingBlock, condition});
            }

            return new LocalSearchScope(enclosingBlock);
        }

        PsiElement parent = getParent();
        PsiElement grandParent = parent != null ? parent.getParent() : null;
        if (parent instanceof KtBlockExpression && grandParent instanceof KtScript) {
            return new LocalSearchScope(getContainingFile());
        }

        if (hasModifier(KtTokens.PRIVATE_KEYWORD)) {
            KtElement containingClass = PsiTreeUtil.getParentOfType(this, KtClassOrObject.class);
            if (containingClass instanceof KtObjectDeclaration && ((KtObjectDeclaration) containingClass).isCompanion()) {
                KtElement companionObjectClass = PsiTreeUtil.getParentOfType(containingClass, KtClassOrObject.class);
                if (companionObjectClass != null) {
                    containingClass = companionObjectClass;
                }
            }
            if (containingClass != null) {
                return new LocalSearchScope(containingClass);
            }
            KtFile ktFile = getContainingKtFile();
            if (this instanceof KtClassOrObject) {
                // Private top-level class may be used in non-Kotlin JVM code
                Project project = getProject();
                GlobalSearchScope kotlinFilesScope = GlobalSearchScope.getScopeRestrictedByFileTypes(
                        GlobalSearchScope.allScope(project),
                        KotlinFileType.INSTANCE
                );

                SearchScope fileScope = GlobalSearchScope.fileScope(ktFile);
                PsiPackage psiPackage = JavaPsiFacade.getInstance(project).findPackage(ktFile.getPackageFqName().asString());
                SearchScope superScope = super.getUseScope(); // TODO: should be replaced with module scope if possible
                if (psiPackage == null) return superScope;

                SearchScope jvmScope = PackageScope.packageScope(psiPackage, false).intersectWith(superScope);
                SearchScope nonKotlinJvmScope = GlobalSearchScope.notScope(kotlinFilesScope).intersectWith(jvmScope);
                return fileScope.union(nonKotlinJvmScope);
            }
            else {
                return new LocalSearchScope(ktFile);
            }
        }

        SearchScope scope = super.getUseScope();

        KtClassOrObject classOrObject = KtPsiUtilKt.getContainingClassOrObject(this);
        boolean isInterface = classOrObject instanceof KtClass && ((KtClass) classOrObject).isInterface();

        // Interfaces can be extended by non-private classes in the same file, even if the interface is private.
        // This means declarations within such an interface might be accessible from other files.
        if (classOrObject != null && !isInterface) {
            scope = scope.intersectWith(classOrObject.getUseScope());
        }

        return scope;
    }

    /**
     * Without a stub, computes the FqName the way stubs store it, see {@link KtPsiUtilKt#safeFqNameForLazyResolve}.
     */
    @Nullable
    @Override
    public FqName getFqName() {
        KotlinStubWithFqName<?> stub = getKotlinGreenStub();
        if (stub != null) {
            return stub.getFqName();
        }
        return KtPsiUtilKt.safeFqNameForLazyResolve(this);
    }
}
