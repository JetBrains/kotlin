/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.analysis.decompiled.light.classes.origin

import com.intellij.lang.jvm.JvmModifier
import com.intellij.openapi.application.ApplicationManager
import com.intellij.psi.*
import org.jetbrains.kotlin.analysis.decompiler.psi.file.KtClsFile
import org.jetbrains.kotlin.asJava.elements.psiType
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.constant.StringValue
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.ValueClassParameterNames
import org.jetbrains.kotlin.load.java.propertyNameByGetMethodName
import org.jetbrains.kotlin.load.java.propertyNamesBySetMethodName
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.hasSuspendModifier
import org.jetbrains.kotlin.psi.psiUtil.isCompanion
import org.jetbrains.kotlin.psi.psiUtil.unwrapNullability
import org.jetbrains.kotlin.psi.stubs.impl.KotlinAnnotationEntryStubImpl
import org.jetbrains.kotlin.utils.SmartList
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.addToStdlib.forEachZipped
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty
import org.jetbrains.kotlin.utils.addToStdlib.safeAs

class KotlinDeclarationInCompiledFileSearcher {
    fun findDeclarationInCompiledFile(file: KtClsFile, member: PsiMember): KtDeclaration? {
        if (member is PsiClass) return null
        val memberName = member.name ?: return null

        val relativeClassName = generateSequence(member.containingClass) { it.containingClass }
            .toList()
            .ifNotEmpty {
                subList(0, size - 1).asReversed().map { Name.identifier(it.name!!) }
            }
            .orEmpty()

        return findByStubs(file, relativeClassName, member, memberName)
    }

    private fun findByStubs(
        file: KtClsFile,
        relativeClassName: List<Name>,
        member: PsiMember,
        memberName: String,
    ): KtDeclaration? {
        val classOrFile: KtDeclarationContainer = file.declarations.singleOrNull() as? KtClassOrObject ?: file
        val container: KtDeclarationContainer = if (relativeClassName.isEmpty())
            classOrFile
        else {
            relativeClassName.fold(classOrFile) { declaration: KtDeclarationContainer?, name: Name ->
                declaration?.declarations?.singleOrNull { it is KtClassOrObject && it.name == name.asString() } as? KtClassOrObject
            }
        } ?: return null

        if (member is PsiMethod && member.isConstructor) {
            val classOrObject = container.safeAs<KtClassOrObject>()?.takeIf { it.name == memberName }
            val allConstructors = classOrObject?.allConstructors
            return allConstructors?.firstOrNull { doParametersMatch(member, it, matchErasedToObject = false) }
                ?: allConstructors?.singleOrNull { doParametersMatch(member, it, matchErasedToObject = true) }
                ?: classOrObject?.primaryConstructor
                ?: classOrObject
        }

        // A compiled annotation class declares its properties as parameters of its primary constructor
        val foldedProperties = (container as? KtClassOrObject)?.primaryConstructorParameters?.filter(KtParameter::hasValOrVar).orEmpty()
        val regularDeclarations = foldedProperties + container.declarations

        @OptIn(KtExperimentalApi::class)
        val staticDeclarations: List<KtDeclaration> = if (container is KtClass && member.hasModifierProperty(PsiModifier.STATIC)) {
            // Compiled code cannot have more than one companion object, so we can pick the first one
            val companionDeclarations = container.companionObjects.firstOrNull()?.declarations.orEmpty()

            // Companion-object members and members of `companion { ... }` blocks (KEEP-0449) both
            // materialize as static members of the enclosing class.
            val companionBlocks = container.companionBlocks
            when {
                companionBlocks.isEmpty() -> companionDeclarations
                companionDeclarations.isEmpty() && companionBlocks.size == 1 -> companionBlocks[0].declarations
                else -> buildList {
                    addAll(companionDeclarations)
                    companionBlocks.forEach { addAll(it.declarations) }
                }
            }
        } else {
            emptyList()
        }

        val declarations = if (staticDeclarations.isEmpty()) {
            regularDeclarations
        } else {
            regularDeclarations + staticDeclarations
        }

        return when (member) {
            is PsiMethod -> {
                val names = SmartList(memberName)
                val setter = if (JvmAbi.isGetterName(memberName) && PsiTypes.voidType() != member.returnType) {
                    propertyNameByGetMethodName(Name.identifier(memberName))?.let { names.add(it.identifier) }
                    memberName.removePrefix("get").takeIf { it != memberName }?.let { names.add(it) }
                    false
                } else if (JvmAbi.isSetterName(memberName) && PsiTypes.voidType() == member.returnType) {
                    propertyNamesBySetMethodName(Name.identifier(memberName)).forEach { names.add(it.identifier) }
                    memberName.removePrefix("set").takeIf { it != memberName }?.let { names.add(it) }
                    true
                } else null

                fun matchesSignature(declaration: KtDeclaration, matchErasedToObject: Boolean): Boolean =
                    doMatchDeclaration(
                        declaration,
                        names,
                        member,
                        setter,
                        { declaration -> doParametersMatch(member, declaration, matchErasedToObject) },
                        { declaration, setter -> doPropertyMatch(member, declaration, setter, matchErasedToObject) })

                // A union is erased to `Object`, and the JVM signature lacks a bound erased to `Object` (`Any`, a union) if it is
                // the only bound or follows a class bound. So the declarations are matched again with unions as `Any` and
                // without such bounds. Overloads that this makes the same are left to the match by name
                declarations.firstOrNull { matchesSignature(it, matchErasedToObject = false) }
                    ?: declarations.singleOrNull { matchesSignature(it, matchErasedToObject = true) }
                    ?: declarations.firstOrNull { declaration ->
                        doMatchDeclaration(
                            declaration,
                            names,
                            member,
                            setter,
                            { declaration -> doParametersMatchByName(member, declaration) },
                            { declaration, setter -> doPropertyMatchByName(member, declaration, setter) })
                    }
            }

            is PsiField -> {
                if (container is KtObjectDeclaration && memberName == "INSTANCE") {
                    return container
                }

                val declarations = when {
                    container is KtFile || container is KtObjectDeclaration -> declarations
                    member.hasModifier(JvmModifier.STATIC) -> buildList {
                        // Enum entries and companion objects are materialized in the containing class as fields
                        regularDeclarations.filterTo(this) { it is KtEnumEntry || it is KtObjectDeclaration && it.isCompanion() }

                        // Properties from companion objects and `companion { ... }` blocks become
                        // static fields of the enclosing class
                        staticDeclarations.filterIsInstanceTo<KtProperty, _>(this)
                    }

                    else -> declarations
                }

                declarations.singleOrNull(fun(declaration: KtDeclaration): Boolean {
                    if (declaration is KtNamedFunction) return false
                    val name = declaration.name ?: return false

                    // In the case of name conflict between class and companion object property names,
                    // one of them may be mangled.

                    // There are 3 cases:
                    // 1. Both properties have JvmField annotation – both fields will have the same not mangled name.
                    // 2. The class property doesn't have JvmField annotation – a field from the class
                    // will have manged name (with $1 suffix).
                    // 3. The class property has JvmField annotation – a field from the companion object
                    // will have a mangled name (with $1 suffix).

                    // To simplify the logic around the mangling name creation (especially for JvmField case),
                    // it is enough to just check the mangling fact
                    return memberName == name || isMangled(memberName, name)
                })
            }
            else -> declarations.singleOrNull { it.name == memberName }
        }
    }

    private fun doMatchDeclaration(
        declaration: KtDeclaration,
        names: SmartList<String>,
        member: PsiMethod,
        setter: Boolean?,
        functionMatcher: (declaration: KtNamedFunction) -> Boolean,
        propertyMatcher: (declaration: KtProperty, setter: Boolean) -> Boolean,
    ): Boolean {
        val declarationName = getJvmName(declaration)
        return when (declaration) {
            is KtNamedFunction -> {
                matchesAny(declarationName, names, declaration) && functionMatcher(declaration)
            }
            is KtProperty -> {
                val getterName = getJvmName(declaration.getter)
                val setterName = getJvmName(declaration.setter)
                if (setter != null) {
                    val accessorName = (if (setter) setterName else getterName) ?: declarationName
                    matchesAny(accessorName, names, declaration) && propertyMatcher(declaration, setter)
                } else {
                    val containingClass = member.containingClass
                    matchesAny(getterName, names, declaration) && propertyMatcher(declaration, false) ||
                            matchesAny(setterName, names, declaration) && propertyMatcher(declaration, true) ||
                            getterName == null && setterName == null && (containingClass?.isRecord == true) &&
                            matchesAny(declarationName, names, declaration) &&
                            propertyMatcher(declaration, false)
                }
            }

            // The accessor of an annotation property takes no arguments and its name is unique within the annotation,
            // so there is nothing to match beyond the name itself
            is KtParameter -> setter != true &&
                    member.containingClass?.isAnnotationType == true &&
                    matchesAny(declarationName, names, declaration)

            else -> false
        }
    }

    /**
     * Like `name in names`, but additionally accepts mangled forms (`<name>$<suffix>`) when
     * [declaration] is the kind whose JVM name is mangled by visibility — `internal` members and
     * `private` top-level members in multifile facades. This intentionally excludes synthetic
     * methods that share the `<base>$<suffix>` shape but encode something else (e.g.
     * `<enclosingFun>$<localFun>` synthetics for local functions), which must not be matched
     * against an unrelated source declaration with the same prefix.
     */
    private fun matchesAny(name: String?, names: SmartList<String>, declaration: KtDeclaration): Boolean {
        if (name == null) return false
        if (name in names) return true
        if (!declaration.hasVisibilityMangledJvmName()) return false
        return names.any { isMangled(it, name) }
    }

    private fun KtDeclaration.hasVisibilityMangledJvmName(): Boolean {
        val modifierList = modifierList ?: return false
        return modifierList.hasModifier(KtTokens.INTERNAL_KEYWORD) ||
                // `private` top-level members in a multifile facade are mangled with the
                // per-file part class name; nested `private` declarations are not mangled.
                modifierList.hasModifier(KtTokens.PRIVATE_KEYWORD) && parent is KtFile
    }

    private fun getJvmName(declaration: KtDeclaration?): String? {
        if (declaration == null) return null
        val annotationEntry = declaration.annotationEntries.firstOrNull {
            it.calleeExpression?.constructorReferenceExpression?.getReferencedName() == JvmStandardClassIds.JVM_NAME_SHORT
        }
        if (annotationEntry != null) {
            // Decompiled stubs have value arguments,
            // but stubs calculation has to be forced in case AST was loaded based on decompiled text and stubs were gc-collected
            val annotationEntryStub =
                annotationEntry.greenStub ?: annotationEntry.containingKtFile.calcStubTree().let { annotationEntry.greenStub }
            val constantValue = (annotationEntryStub as? KotlinAnnotationEntryStubImpl)?.valueArguments?.get(Name.identifier("name"))
            if (constantValue is StringValue) {
                return constantValue.value
            }
        }
        return declaration.name
    }

    private fun KtCallableDeclaration.extractContextParameters(to: MutableList<KtTypeReference>) {
        modifierList?.contextParameterList?.let { contextParameterList ->
            contextParameterList.contextParameters.forEach { to.add(it.typeReference!!) }
        }

        // KEEP-0449 companion extensions hide their receiver from the JVM signature, mirroring
        // `SymbolLightParameterForReceiver.create`. Companion-block members never have a receiver,
        // so the guard is a no-op for that bucket.
        @OptIn(KtExperimentalApi::class)
        if (!isCompanion) {
            receiverTypeReference?.let { to.add(it) }
        }
    }

    private fun doPropertyMatch(member: PsiMethod, property: KtProperty, setter: Boolean, matchErasedToObject: Boolean): Boolean {
        if (member.typeParameters.size != property.typeParameters.size) return false

        val ktTypes = mutableListOf<KtTypeReference>()
        property.extractContextParameters(ktTypes)
        property.typeReference?.let { ktTypes.add(it) }

        val psiTypes = mutableListOf<PsiType>()
        member.parameterList.parameters.forEach { psiTypes.add(it.type) }
        if (!setter) {
            val returnType = member.returnType ?: return false
            psiTypes.add(returnType)
        }

        if (ktTypes.size != psiTypes.size) return false
        val isInsideAnnotation = member.containingClass?.isAnnotationType == true
        ktTypes.zip(psiTypes).forEach { [ktType, psiType] ->
            if (!areTypesTheSame(ktType, psiType, false, isInsideAnnotation, unionAsAny = matchErasedToObject)) return false
        }
        return true
    }

    private fun KtCallableDeclaration.extractContextParameterNames(to: MutableList<String>) {
        modifierList?.contextParameterList?.let { contextParameterList ->
            // A context parameter without a name, such as a context receiver from old metadata, has no name to compare
            contextParameterList.contextParameters.forEach { parameter -> parameter.name?.let(to::add) }
        }

        @OptIn(KtExperimentalApi::class)
        if (!isCompanion) {
            receiverTypeReference?.let { to.add($$"$this$" + this@extractContextParameterNames.name) }
        }
    }

    /**
     * A parameter holding the underlying value of an inline class is named `$v$c$<class>$$<name>` in the bytecode,
     * see [ValueClassParameterNames]. Matching against source declarations has to use the original name.
     */
    private val PsiParameter.sourceParameterName: String
        get() = ValueClassParameterNames.originalParameterName(name)

    private fun doPropertyMatchByName(member: PsiMethod, property: KtProperty, setter: Boolean): Boolean {
        if (!doTypeParametersMatchByName(member, property)) return false
        val names = mutableListOf<String>()
        property.extractContextParameterNames(names)
        if (setter) {
            names.addIfNotNull(property.setter?.parameter?.name)
        }

        val psiNames = mutableListOf<String>()
        member.parameterList.parameters.forEach { psiNames.add(it.sourceParameterName) }

        if (names.size != psiNames.size) return false
        names.zip(psiNames).forEach { [ktName, psiName] ->
            if (ktName != psiName) return false
        }
        return true
    }

    private fun doParametersMatch(member: PsiMethod, ktNamedFunction: KtFunction, matchErasedToObject: Boolean): Boolean {
        if (!doTypeParameters(member, ktNamedFunction, matchErasedToObject)) return false

        val ktTypes = mutableListOf<KtTypeReference>()
        ktNamedFunction.extractContextParameters(ktTypes)

        return compareParameters(
            member = member,
            ktNamedFunction = ktNamedFunction,
            initial = ktTypes,
            fromKtParamMapper = { it.typeReference },
            fromPsiMapper = { it.type },
            matcher = { ktTypeRef, psiType ->
                areTypesTheSame(
                    ktTypeRef,
                    psiType,
                    varArgs = (ktTypeRef.parent as? KtParameter)?.isVarArg == true,
                    unionAsAny = matchErasedToObject,
                )
            })
    }

    private fun doTypeParametersMatchByName(member: PsiMethod, callableDeclaration: KtCallableDeclaration): Boolean {
        if (member.typeParameters.size != callableDeclaration.typeParameters.size) return false
        member.typeParameters.forEachZipped(callableDeclaration.typeParameters) { psiTypeParam, ktTypeParameter ->
            if (psiTypeParam.name.toString() != ktTypeParameter.name) {
                return false
            }
        }
        return true
    }

    private fun doParametersMatchByName(member: PsiMethod, ktNamedFunction: KtFunction): Boolean {
        if (!doTypeParametersMatchByName(member, ktNamedFunction)) return false

        val names = mutableListOf<String>()
        ktNamedFunction.extractContextParameterNames(names)

        return compareParameters(
            member = member,
            ktNamedFunction = ktNamedFunction,
            initial = names,
            fromKtParamMapper = { it.name },
            fromPsiMapper = { it.sourceParameterName },
            matcher = { lcName, ktName -> lcName == ktName })
    }

    private inline fun <K, P> compareParameters(
        member: PsiMethod,
        ktNamedFunction: KtFunction,
        initial: MutableList<K>,
        crossinline fromKtParamMapper: (KtParameter) -> K?,
        crossinline fromPsiMapper: (PsiParameter) -> P,
        crossinline matcher: (K, P) -> Boolean,
    ): Boolean {
        val memberParameterList = member.parameterList
        val memberParametersCount = memberParameterList.parametersCount
        val parametersCount = memberParametersCount - (if (ktNamedFunction.isSuspendFunction(memberParameterList)) 1 else 0)

        val valueParameters = ktNamedFunction.valueParameters
        val isJvmOverloads = ktNamedFunction.annotationEntries.any {
            it.calleeExpression?.constructorReferenceExpression?.getReferencedName() == JvmStandardClassIds.JVM_OVERLOADS_FQ_NAME.shortName()
                .asString()
        }
        val firstDefaultParametersToPass = if (isJvmOverloads) {
            val totalNumberOfParametersWithDefaultValues = valueParameters.filter { it.hasDefaultValue() }.size
            val numberOfSkippedParameters = valueParameters.size + initial.size - parametersCount
            totalNumberOfParametersWithDefaultValues - numberOfSkippedParameters
        } else 0
        var defaultParamIdx = 0
        for (valueParameter in valueParameters) {
            if (isJvmOverloads && valueParameter.hasDefaultValue()) {
                if (defaultParamIdx >= firstDefaultParametersToPass) {
                    continue
                }
                defaultParamIdx++
            }

            fromKtParamMapper(valueParameter)?.let(initial::add)
        }

        if (parametersCount != initial.size) return false

        val memberValues = memberParameterList.parameters.map(fromPsiMapper)
        initial.zip(memberValues).forEach { [fromKt, fromPsi] ->
            if (!matcher(fromKt, fromPsi)) return false
        }
        return true
    }

    private fun KtFunction.isSuspendFunction(memberParameterList: PsiParameterList): Boolean {
        if (modifierList?.hasSuspendModifier() != true || memberParameterList.isEmpty) return false

        val memberParametersCount = memberParameterList.parametersCount
        val continuationPsiType = psiType(StandardNames.CONTINUATION_INTERFACE_FQ_NAME.asString(), this)
        val memberType = memberParameterList.getParameter(memberParametersCount - 1)?.type ?: return false
        // check fqName ignoring generic parameter
        return memberType.isTheSame(continuationPsiType)
    }

    private fun doTypeParameters(member: PsiMethod, ktNamedFunction: KtFunction, matchErasedToObject: Boolean): Boolean {
        if (member.typeParameters.size != ktNamedFunction.typeParameters.size) return false
        val boundsByName = ktNamedFunction.typeConstraints.groupBy { it.subjectTypeParameterName?.getReferencedName() }
        member.typeParameters.forEachZipped(ktNamedFunction.typeParameters) { psiTypeParam, ktTypeParameter ->
            if (psiTypeParam.name.toString() != ktTypeParameter.name) return false
            val psiBounds = mutableListOf<KtTypeReference>()
            psiBounds.addIfNotNull(ktTypeParameter.extendsBound)
            boundsByName[ktTypeParameter.name]?.forEach {
                psiBounds.addIfNotNull(it.boundTypeReference)
            }
            var expectedBounds = psiTypeParam.extendsListTypes.asList()
            if (matchErasedToObject) {
                psiBounds.removeAll { it.isErasedToObject() }
                expectedBounds = expectedBounds.filterNot { it.canonicalText == CommonClassNames.JAVA_LANG_OBJECT }
            }

            if (psiBounds.size != expectedBounds.size) return false
            expectedBounds.forEachZipped(psiBounds) { expectedBound, candidateBound ->
                if (!areTypesTheSame(candidateBound, expectedBound, false)) {
                    return false
                }
            }
        }
        return true
    }

    /**
     * Compare erased types
     */
    private fun areTypesTheSame(
        ktTypeRef: KtTypeReference,
        psiType: PsiType,
        varArgs: Boolean,
        insideAnnotation: Boolean = false,
        unionAsAny: Boolean = false,
    ): Boolean {
        val isSuspend = ktTypeRef.allModifierLists.any { it.hasSuspendModifier() }
        val qualifiedName = getQualifiedName(ktTypeRef.typeElement, isSuspend, unionAsAny) ?: return false
        return if (psiType is PsiArrayType && psiType.componentType !is PsiPrimitiveType) {
            qualifiedName == StandardNames.FqNames.array.asString() ||
                    varArgs && areTypesTheSame(ktTypeRef, psiType.componentType, varArgs = false, insideAnnotation, unionAsAny)
        } else {
            psiType.isTheSame(psiType(qualifiedName, ktTypeRef, isInsideAnnotation = insideAnnotation))
        }
    }

    private fun PsiType.isTheSame(psiType: PsiType): Boolean {
        //currently functional types are unresolved and thus type comparison doesn't work
        if (canonicalText.takeWhile { it != '<' } == psiType.canonicalText) {
            return true
        }
        val thisIsPrimitive = this is PsiPrimitiveType
        val otherIsPrimitive = psiType is PsiPrimitiveType
        // E.g., kotlin.Int -> int v.s. java.lang.Integer from stub
        if (thisIsPrimitive != otherIsPrimitive) {
            val t1 = PsiPrimitiveType.getOptionallyUnboxedType(this)
            val t2 = PsiPrimitiveType.getOptionallyUnboxedType(psiType)
            return t1 == t2
        }
        return false
    }

    private fun isMangled(wrapperName: String, prefix: String): Boolean {
        //see KT-54803 for other mangling strategies
        // A memory optimization for `wrapperName.startsWith("$prefix$")`, see KT-63486
        return wrapperName.length > prefix.length
                && wrapperName[prefix.length] == '$'
                && wrapperName.startsWith(prefix)
    }

    companion object {
        fun getInstance(): KotlinDeclarationInCompiledFileSearcher =
            ApplicationManager.getApplication().getService(KotlinDeclarationInCompiledFileSearcher::class.java)
    }
}

private val NAMES_ERASED_TO_OBJECT = setOf(StandardNames.FqNames.any.asString(), CommonClassNames.JAVA_LANG_OBJECT)

@OptIn(KtExperimentalApi::class)
private fun KtTypeReference.isErasedToObject(): Boolean = when (val type = typeElement?.unwrapNullability()) {
    is KtUnionType -> true
    is KtUserType -> getQualifiedName(type) in NAMES_ERASED_TO_OBJECT
    else -> false
}

@OptIn(KtExperimentalApi::class)
private fun getQualifiedName(typeElement: KtTypeElement?, isSuspend: Boolean, unionAsAny: Boolean): String? {
    val referencedName = when (typeElement) {
        is KtUserType -> getQualifiedName(typeElement)
        is KtFunctionType -> {
            var parametersCount = typeElement.parameters.size
            typeElement.receiverTypeReference?.let { parametersCount++ }
            if (isSuspend) {
                StandardNames.getSuspendFunctionClassId(parametersCount).asFqNameString()
            } else {
                StandardNames.getFunctionClassId(parametersCount).asFqNameString()
            }
        }
        is KtNullableType -> getQualifiedName(typeElement.unwrapNullability(), isSuspend, unionAsAny)
        is KtUnionType -> if (unionAsAny) StandardNames.FqNames.any.asString() else null
        else -> null
    }
    return referencedName
}

private fun getQualifiedName(userType: KtUserType): String? {
    val qualifier = userType.qualifier ?: return userType.referencedName
    return getQualifiedName(qualifier) + "." + userType.referencedName
}
