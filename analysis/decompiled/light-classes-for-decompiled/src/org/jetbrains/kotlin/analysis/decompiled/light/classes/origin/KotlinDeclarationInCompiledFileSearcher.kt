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
import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.constant.StringValue
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.propertyNameByGetMethodName
import org.jetbrains.kotlin.load.java.propertyNamesBySetMethodName
import org.jetbrains.kotlin.name.FqNameUnsafe
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject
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
            return classOrObject?.allConstructors?.firstOrNull { doParametersMatch(member, it) }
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
                val matchingDeclarations = declarations.filter { declaration ->
                    doMatchDeclaration(
                        declaration,
                        names,
                        member,
                        setter,
                        { declaration -> doParametersMatch(member, declaration) },
                        { declaration, setter -> doPropertyMatch(member, declaration, setter) })
                }
                // Overloads whose bounds and parameters have the same erasure differ in the return type,
                // like `fun <T : Any> f(t: T): Int` and `fun <T> f(t: T): String`
                matchingDeclarations.singleOrNull()
                    ?: selectByReturnType(matchingDeclarations, member)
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
            contextParameterList.contextReceivers().forEach { to.add(it.typeReference()!!) }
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

    private fun doPropertyMatch(member: PsiMethod, property: KtProperty, setter: Boolean): Boolean {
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
            if (!areTypesTheSame(ktType, psiType, false, isInsideAnnotation)) return false
        }
        return true
    }

    private fun KtCallableDeclaration.extractContextParameterNames(to: MutableList<String>) {
        modifierList?.contextParameterList?.let { contextParameterList ->
            contextParameterList.contextParameters.forEach { to.add(it.name!!) }
        }

        @OptIn(KtExperimentalApi::class)
        if (!isCompanion) {
            receiverTypeReference?.let { to.add($$"$this$" + this@extractContextParameterNames.name) }
        }
    }

    private fun doPropertyMatchByName(member: PsiMethod, property: KtProperty, setter: Boolean): Boolean {
        if (!doTypeParametersMatchByName(member, property)) return false
        val names = mutableListOf<String>()
        property.extractContextParameterNames(names)
        if (setter) {
            names.addIfNotNull(property.setter?.parameter?.name)
        }

        val psiNames = mutableListOf<String>()
        member.parameterList.parameters.forEach { psiNames.add(it.name) }

        if (names.size != psiNames.size) return false
        names.zip(psiNames).forEach { [ktName, psiName] ->
            if (ktName != psiName) return false
        }
        return true
    }

    private fun doParametersMatch(member: PsiMethod, ktNamedFunction: KtFunction): Boolean {
        if (!doTypeParameters(member, ktNamedFunction)) return false

        val ktTypes = mutableListOf<KtTypeReference>()
        ktNamedFunction.extractContextParameters(ktTypes)

        return compareParameters(
            member = member,
            ktNamedFunction = ktNamedFunction,
            initial = ktTypes,
            fromKtParamMapper = { it.typeReference },
            fromPsiMapper = { it.type },
            matcher = { ktTypeRef, psiType ->
                areTypesTheSame(ktTypeRef, psiType, (ktTypeRef.parent as? KtParameter)?.isVarArg == true)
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
            fromPsiMapper = { it.name },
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

    /**
     * The declaration among [declarations] whose return type erases to the one of [member]: the only one that surely does,
     * or else the first one that may, or else the first one.
     */
    private fun selectByReturnType(declarations: List<KtDeclaration>, member: PsiMethod): KtDeclaration? {
        val memberReturnType = member.returnType?.let { jvmErasure(it, member) }
        val matches = declarations.map { declaration ->
            val returnType = (declaration as? KtNamedFunction)?.jvmReturnTypeErasure()
            when {
                memberReturnType == null || returnType == null -> null
                returnType.name == memberReturnType -> true
                returnType.isExact -> false
                else -> null
            }
        }
        return declarations.withIndex().singleOrNull { matches[it.index] == true }?.value
            ?: declarations.withIndex().firstOrNull { matches[it.index] != false }?.value
            ?: declarations.firstOrNull()
    }

    private fun doTypeParameters(member: PsiMethod, ktNamedFunction: KtFunction): Boolean {
        if (member.typeParameters.size != ktNamedFunction.typeParameters.size) return false
        val boundsByName = ktNamedFunction.typeConstraints.groupBy { it.subjectTypeParameterName?.getReferencedName() }
        member.typeParameters.forEachZipped(ktNamedFunction.typeParameters) { psiTypeParam, ktTypeParameter ->
            if (psiTypeParam.name.toString() != ktTypeParameter.name) return false
            val bounds = mutableListOf<KtTypeReference>()
            bounds.addIfNotNull(ktTypeParameter.extendsBound)
            boundsByName[ktTypeParameter.name]?.forEach {
                bounds.addIfNotNull(it.boundTypeReference)
            }
            if (!boundsMatchJvmSignature(bounds, psiTypeParam.extendsListTypes.asList())) return false
        }
        return true
    }

    /**
     * Whether the JVM signature has [jvmBounds] for a type parameter with [bounds]. The signature has one class bound, the first bound
     * that is neither an interface nor a type parameter, or `Object`, followed by the interface and type parameter bounds; the PSI
     * omits `Object` if it is the only bound (see `AbstractTypeMapper.writeFormalTypeParameter`). A bound erased to `Object` (`Any`,
     * a union) is a class bound. Whether another bound is an interface shows only in the signature, so each bound before the first
     * one erased to `Object` is tried as the class bound, and a later bound missing from the signature is a class bound it drops.
     */
    private fun boundsMatchJvmSignature(bounds: List<KtTypeReference>, jvmBounds: List<PsiType>): Boolean {
        val firstErasedIndex = bounds.indexOfFirst { it.isErasedToObject() }
        if (firstErasedIndex < 0) {
            return bounds.size == jvmBounds.size &&
                    bounds.zip(jvmBounds).all { [bound, jvmBound] -> areTypesTheSame(bound, jvmBound, false) }
        }

        // The bounds before `firstDroppableIndex` are interface bounds, and a later one is an interface bound or a dropped class bound
        fun otherBoundsMatch(classBoundIndex: Int, otherJvmBounds: List<PsiType>, firstDroppableIndex: Int): Boolean {
            var jvmIndex = 0
            for ([index, bound] in bounds.withIndex()) {
                if (index == classBoundIndex || bound.isErasedToObject()) continue
                if (jvmIndex < otherJvmBounds.size && areTypesTheSame(bound, otherJvmBounds[jvmIndex], false)) {
                    jvmIndex++
                } else if (index < firstDroppableIndex) {
                    return false
                }
            }
            return jvmIndex == otherJvmBounds.size
        }

        // `Object` is the class bound
        val jvmClassBound = jvmBounds.firstOrNull()
        if (jvmClassBound == null) {
            if (otherBoundsMatch(classBoundIndex = -1, otherJvmBounds = emptyList(), firstDroppableIndex = firstErasedIndex)) return true
        } else if (jvmClassBound.canonicalText == CommonClassNames.JAVA_LANG_OBJECT) {
            val otherJvmBounds = jvmBounds.drop(1)
            if (otherJvmBounds.isNotEmpty() && otherBoundsMatch(-1, otherJvmBounds, firstErasedIndex)) return true
        }

        // A bound before the first one erased to `Object` is the class bound
        if (jvmClassBound == null) return false
        return (0 until firstErasedIndex).any { classBoundIndex ->
            areTypesTheSame(bounds[classBoundIndex], jvmClassBound, false) &&
                    otherBoundsMatch(classBoundIndex, jvmBounds.drop(1), firstDroppableIndex = classBoundIndex)
        }
    }

    /**
     * Compare erased types
     */
    private fun areTypesTheSame(
        ktTypeRef: KtTypeReference,
        psiType: PsiType,
        varArgs: Boolean,
        insideAnnotation: Boolean = false,
    ): Boolean {
        val qualifiedName =
            getQualifiedName(ktTypeRef.typeElement, ktTypeRef.allModifierLists.any { it.hasSuspendModifier() }) ?: return false
        return if (psiType is PsiArrayType && psiType.componentType !is PsiPrimitiveType) {
            qualifiedName == StandardNames.FqNames.array.asString() ||
                    varArgs && areTypesTheSame(ktTypeRef, psiType.componentType, varArgs = false, insideAnnotation = insideAnnotation)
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

private fun KtTypeReference.isErasedToObject(): Boolean =
    getQualifiedName(typeElement, isSuspend = false) == StandardNames.FqNames.any.asString()

@OptIn(KtExperimentalApi::class)
private fun getQualifiedName(typeElement: KtTypeElement?, isSuspend: Boolean): String? {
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
        is KtNullableType -> getQualifiedName(typeElement.unwrapNullability(), isSuspend)
        is KtUnionType -> StandardNames.FqNames.any.asString()
        else -> null
    }
    return referencedName
}

private fun getQualifiedName(userType: KtUserType): String? {
    val qualifier = userType.qualifier ?: return userType.referencedName
    return getQualifiedName(qualifier) + "." + userType.referencedName
}

/**
 * The JVM erasure of a Kotlin type: [name] as a Java type name, as in `int`, `java.lang.String[]` or `java.util.List`.
 * It is [isExact] unless the type is a class that isn't mapped to a Java type, which may be a value class, so the JVM signature
 * may have its underlying type instead.
 */
private class JvmErasure(val name: String, val isExact: Boolean)

private val VALUE_CLASSES_OF_THE_STANDARD_LIBRARY = setOf("kotlin.UByte", "kotlin.UShort", "kotlin.UInt", "kotlin.ULong", "kotlin.Result")

/**
 * The erasure of the JVM return type of this function, as `MethodSignatureMapper.mapReturnType` writes it, if it can be told from
 * the declaration.
 */
private fun KtNamedFunction.jvmReturnTypeErasure(): JvmErasure? {
    // A suspend function returns `Object` (`AddContinuationLowering`)
    if (hasModifier(KtTokens.SUSPEND_KEYWORD)) return JvmErasure(CommonClassNames.JAVA_LANG_OBJECT, isExact = true)
    val containingClassOrObject = containingClassOrObject
    // The methods of an annotation class map `KClass` to `Class`
    if ((containingClassOrObject as? KtClass)?.isAnnotation() == true) return null

    val returnTypeReference = typeReference ?: return if (hasBlockBody()) JvmErasure(PsiTypes.voidType().name, isExact = true) else null
    val erasure = jvmErasure(returnTypeReference, context = this, isGenericArgument = false) ?: return null
    // An override returns the wrapper of a primitive type if a function it overrides returns a non-primitive type,
    // and a decompiled member doesn't tell whether it overrides anything
    if (containingClassOrObject != null && erasure.name in PRIMITIVE_TYPE_NAMES) return null
    return erasure
}

private val PRIMITIVE_TYPE_NAMES: Set<String> = listOf(
    PsiTypes.booleanType(), PsiTypes.byteType(), PsiTypes.charType(), PsiTypes.shortType(),
    PsiTypes.intType(), PsiTypes.longType(), PsiTypes.floatType(), PsiTypes.doubleType(),
).mapTo(hashSetOf()) { it.name }

/**
 * The JVM erasure of [typeReference], if it can be told from the reference alone. Type parameters are looked up from [context] outwards,
 * and [visited] has the ones whose bounds are being erased: a type parameter bounded by itself has no known erasure.
 */
@OptIn(KtExperimentalApi::class)
private fun jvmErasure(
    typeReference: KtTypeReference,
    context: KtElement,
    isGenericArgument: Boolean,
    visited: MutableSet<KtTypeParameter> = hashSetOf(),
): JvmErasure? {
    val typeElement = typeReference.typeElement ?: return null
    val isNullable = typeElement is KtNullableType
    return when (val type = typeElement.unwrapNullability()) {
        is KtUnionType -> JvmErasure(CommonClassNames.JAVA_LANG_OBJECT, isExact = true)
        is KtFunctionType -> {
            val qualifiedName = getQualifiedName(type, typeReference.allModifierLists.any { it.hasSuspendModifier() }) ?: return null
            JvmErasure(psiType(qualifiedName, typeReference).canonicalText, isExact = true)
        }
        is KtUserType -> {
            if (type.qualifier == null) {
                val name = type.referencedName ?: return null
                findTypeParameter(name, context)?.let { [typeParameter, owner] ->
                    return typeParameterErasure(typeParameter, owner, visited)
                }
            }
            val qualifiedName = getQualifiedName(type) ?: return null
            when (qualifiedName) {
                StandardNames.FqNames.unit.asString() ->
                    if (!isNullable && !isGenericArgument) JvmErasure(PsiTypes.voidType().name, isExact = true)
                    else JvmErasure(qualifiedName, isExact = true)
                StandardNames.FqNames.array.asString() -> {
                    val argument = type.typeArguments.singleOrNull() ?: return null
                    val componentType = argument.typeReference
                    // The component of `Array<in T>` and `Array<*>` is `Object` (see `AbstractTypeMapper.mapArrayType`)
                    val component = if (componentType == null || argument.projectionKind == KtProjectionKind.IN) {
                        JvmErasure(CommonClassNames.JAVA_LANG_OBJECT, isExact = true)
                    } else {
                        jvmErasure(componentType, context, isGenericArgument = true, visited) ?: return null
                    }
                    JvmErasure(component.name + "[]", component.isExact)
                }
                in VALUE_CLASSES_OF_THE_STANDARD_LIBRARY -> null
                else -> when (val psiType = psiType(qualifiedName, typeReference)) {
                    is PsiPrimitiveType ->
                        if (isNullable || isGenericArgument) JvmErasure(psiType.boxedTypeName ?: return null, isExact = true)
                        else JvmErasure(psiType.name, isExact = true)
                    is PsiArrayType -> JvmErasure(psiType.canonicalText, isExact = true)
                    else -> {
                        val isMapped = JavaToKotlinClassMap.mapKotlinToJava(FqNameUnsafe(qualifiedName)) != null
                        JvmErasure(psiType.canonicalText.substringBefore('<'), isExact = isMapped)
                    }
                }
            }
        }
        else -> null
    }
}

/**
 * The type parameter [name] that [context] or a declaration around it declares, with its declaration, or `null` if there is none.
 */
private fun findTypeParameter(name: String, context: KtElement): Pair<KtTypeParameter, KtTypeParameterListOwner>? {
    var owner: PsiElement? = context
    while (owner != null && owner !is KtFile) {
        if (owner is KtTypeParameterListOwner) {
            owner.typeParameters.firstOrNull { it.name == name }?.let { return it to owner }
        }
        owner = owner.parent
    }
    return null
}

/**
 * A type parameter erases to its first bound if that is a class or there is only one bound, and to `Object` if it has none.
 * Which of several bounds is the first class one isn't known from the references, unless the first bound is erased to `Object`.
 * The bounds refer to the type parameters visible from [owner], the declaration of [typeParameter].
 */
private fun typeParameterErasure(
    typeParameter: KtTypeParameter,
    owner: KtTypeParameterListOwner,
    visited: MutableSet<KtTypeParameter>,
): JvmErasure? {
    val bounds = buildList {
        addIfNotNull(typeParameter.extendsBound)
        owner.typeConstraints.filter { it.subjectTypeParameterName?.getReferencedName() == typeParameter.name }
            .mapNotNullTo(this) { it.boundTypeReference }
    }
    val firstBound = bounds.firstOrNull() ?: return JvmErasure(CommonClassNames.JAVA_LANG_OBJECT, isExact = true)
    if (firstBound.isErasedToObject()) return JvmErasure(CommonClassNames.JAVA_LANG_OBJECT, isExact = true)
    if (bounds.size > 1 || !visited.add(typeParameter)) return null
    val erasure = jvmErasure(firstBound, owner, isGenericArgument = false, visited)
    visited.remove(typeParameter)
    return when (erasure?.name) {
        // A type parameter with a primitive bound erases to the primitive type where it isn't nullable, and to the wrapper where it is
        in PRIMITIVE_TYPE_NAMES -> null
        PsiTypes.voidType().name -> JvmErasure(StandardNames.FqNames.unit.asString(), isExact = true)
        else -> erasure
    }
}

/**
 * The JVM erasure of [type] in the signature of [scope], as in `int`, `java.lang.String[]` or `java.util.List`. Type parameters are
 * looked up from [scope] outwards, and [visited] has the ones whose bounds are being erased: a cycle of bounds has no known erasure.
 */
private fun jvmErasure(
    type: PsiType,
    scope: PsiTypeParameterListOwner,
    visited: MutableSet<PsiTypeParameter> = hashSetOf(),
): String? = when (type) {
    is PsiPrimitiveType -> type.name
    is PsiArrayType -> jvmErasure(type.componentType, scope, visited)?.let { "$it[]" }
    is PsiClassType -> {
        val name = type.canonicalText.substringBefore('<')
        val typeParameter = if ('.' in name) null else findTypeParameter(name, scope)
        when {
            typeParameter == null -> name
            !visited.add(typeParameter) -> null
            else -> {
                // The bounds refer to the type parameters visible from the declaration of the type parameter
                val bound = typeParameter.extendsListTypes.firstOrNull()
                val boundScope = typeParameter.owner ?: scope
                (if (bound == null) CommonClassNames.JAVA_LANG_OBJECT else jvmErasure(bound, boundScope, visited))
                    .also { visited.remove(typeParameter) }
            }
        }
    }
    else -> null
}

private fun findTypeParameter(name: String, scope: PsiTypeParameterListOwner): PsiTypeParameter? {
    scope.typeParameters.firstOrNull { it.name == name }?.let { return it }
    var containingClass = if (scope is PsiClass && scope.hasModifierProperty(PsiModifier.STATIC)) null else scope.containingClass
    while (containingClass != null) {
        containingClass.typeParameters.firstOrNull { it.name == name }?.let { return it }
        containingClass = if (containingClass.hasModifierProperty(PsiModifier.STATIC)) null else containingClass.containingClass
    }
    return null
}
