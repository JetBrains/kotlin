/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm.runtime

import kotlinx.cinterop.*
import llvm.*
import org.jetbrains.kotlin.backend.konan.llvm.*

/**
 * Prepares the runtime-for-inlining module a static cache of stdlib stores next to its binary
 * (see CacheStorage.saveRuntimeInlineModule): the runtime's bodies, ready to be linked into any module
 * compiled against the cache - solely as fodder for the LLVM inliner.
 *
 * A module compiled against the static cache of stdlib never links the runtime bitcode: the runtime lives
 * in the cache. Without this, every call of a runtime helper (`EnterFrame`, the safepoint polls,
 * `UpdateReturnRef`, `IsSubtype`, the array accessors...) is a real call into the cache, while a
 * whole-world build inlines them all.
 *
 * [module] starts as a clone of the very module the cache linked the runtime from: the runtime bitcode
 * modules and the runtime constants, linked together and optimized (see linkRuntimeModules and
 * CompilerOutput.linkAllDependencies), so the bodies are bit-identical to what the cache compiled. This
 * transform then makes it safe to link into a consumer, providing bodies for optimization and never a
 * second copy of the runtime's state or of its global constructors. A global is *kept* only if everything
 * it references - transitively - is either kept as well or provided by the cache (see
 * [RuntimeImportTransform.computeEligible]):
 *
 * - A kept function with external linkage becomes `available_externally` if the cache exports it (the body
 *   is visible to the inliner and discarded after optimization, leaving a declaration resolved against the
 *   cache at link time), and `linkonce_odr` otherwise (the cache's LTO may have inlined the function away,
 *   so the consumer emits its own copy if the inliner leaves a call behind).
 * - A kept global with local (an `internal` function, a `private` string...) or weak/linkonce (a C++
 *   template instantiation, an `inline` function...) linkage stays as a copy of its own, which is sound
 *   as long as it holds no state: a mutable variable is never kept in this form, whatever its linkage.
 * - A mutable variable with external linkage is the runtime's state: it is kept only as a declaration, and
 *   only if the cache exports it. A constant one is kept with its initializer (so it can be folded).
 * - Everything not kept is replaced by a declaration (if the cache exports it) or deleted, and the
 *   appending globals (`llvm.global_ctors` etc.) are dropped up front.
 *
 * [cacheExports] are the symbols the cache's binary defines, computed from its final module after the LTO:
 * the cache's LTO inlines runtime functions away (e.g. kotlin::gc::WeakRefRead) and the symbols vanish
 * from its binary, so the linkage the runtime sources declare is not enough to know what resolves.
 * Running the transform at cache build time turns a mistake here into a cache build error (see the check
 * at the end of [RuntimeImportTransform.run]), not a consumer link error.
 *
 * The consumer needs no transformation of its own: it parses the stored module and links it in
 * (see CompilerOutput.collectLlvmModules). Two linking gotchas, both handled there:
 * - It must not re-run a standalone optimization pipeline on the module: `default<O...>` ends by
 *   discarding the `available_externally` bodies, which only the final LTO pipeline is supposed to do,
 *   after inlining them.
 * - The module must be a link *destination*, never a source (except into the main module itself):
 *   its bodies all have lazily-linked linkages, which a source module contributes only when something
 *   eagerly linked references them. The main module's own calls into the runtime do pull them, so the
 *   final link imports exactly the bodies the program references.
 */
internal fun prepareRuntimeInlineModule(module: LLVMModuleRef, cacheExports: Set<String>) {
    RuntimeImportTransform(module, cacheExports).run()
    verifyModule(module, "runtime inline module")
}

/**
 * The names of the symbols [module] defines for the linker: the definitions with non-local linkage,
 * excluding what never reaches the object file (`available_externally` bodies are dropped after
 * optimization, the `appending` llvm.* arrays are compiler metadata).
 */
internal fun collectExportedSymbols(module: LLVMModuleRef): List<String> =
        (getFunctions(module) + getGlobals(module) + getGlobalAliases(module))
                .filter { LLVMIsDeclaration(it) == 0 }
                .filter {
                    LLVMGetLinkage(it).let { linkage ->
                        linkage != LLVMLinkage.LLVMInternalLinkage && linkage != LLVMLinkage.LLVMPrivateLinkage
                                && linkage != LLVMLinkage.LLVMAvailableExternallyLinkage
                                && linkage != LLVMLinkage.LLVMAppendingLinkage
                    }
                }
                .mapNotNull { it.valueName }
                .toList()

private class RuntimeImportTransform(private val module: LLVMModuleRef, private val cacheExports: Set<String>) {
    private val appendingGlobals = listOf("llvm.global_ctors", "llvm.global_dtors", "llvm.used", "llvm.compiler.used")

    private val LLVMValueRef.isDefinition get() = LLVMIsDeclaration(this) == 0
    private val LLVMValueRef.linkage get() = LLVMGetLinkage(this)
    private val LLVMValueRef.isExternal
        get() = linkage == LLVMLinkage.LLVMExternalLinkage || linkage == LLVMLinkage.LLVMCommonLinkage
                || linkage == LLVMLinkage.LLVMExternalWeakLinkage
    private val LLVMValueRef.name get() = valueName ?: ""
    private val LLVMValueRef.isConstantVariable get() = LLVMIsAGlobalVariable(this) != null && LLVMIsGlobalConstant(this) != 0

    // A reference to this symbol from a kept body resolves at link time: either the symbol is external to
    // the runtime (a declaration: libc, the ObjC runtime...), or the cache's binary defines it.
    private fun providedByCache(value: LLVMValueRef) = !value.isDefinition || value.name in cacheExports

    // The LTO pipeline discards the `available_externally` bodies at its end, but the RemoveRedundantSafepoints
    // pass that runs after it force-inlines the function prologue safepoint (it is `noinline` for the regular
    // inliner, see libllvmext/.../RemoveRedundantSafepoints.cpp). Keep its body as `linkonce_odr` instead.
    private val inlinedAfterLto = setOf("Kotlin_mm_safePointFunctionPrologue")

    fun run() {
        appendingGlobals.forEach { name -> LLVMGetNamedGlobal(module, name)?.let { LLVMDeleteGlobal(it) } }

        val functions = getFunctions(module).filter { it.isDefinition }.toList()
        val variables = getGlobals(module).filter { it.isDefinition }.toList()
        val aliases = getGlobalAliases(module).toList()

        val eligible = computeEligible(functions, variables, aliases)

        // A declaration of these can't be resolved by the linker, see the check at the end.
        val notProvided = mutableSetOf<String>()
        for (function in functions) {
            when {
                function !in eligible -> {
                    if (!providedByCache(function)) notProvided += function.name
                    replaceWithDeclaration(function)
                }
                !function.isExternal -> {} // A private copy, or a linkonce/weak definition as it was.
                function.name in inlinedAfterLto -> LLVMSetLinkage(function, LLVMLinkage.LLVMLinkOnceODRLinkage)
                providedByCache(function) -> LLVMSetLinkage(function, LLVMLinkage.LLVMAvailableExternallyLinkage)
                else -> LLVMSetLinkage(function, LLVMLinkage.LLVMLinkOnceODRLinkage)
            }
        }
        for (variable in variables) {
            when {
                variable !in eligible -> {
                    if (!providedByCache(variable)) notProvided += variable.name
                    replaceWithDeclaration(variable)
                }
                !variable.isExternal -> {}
                !variable.isConstantVariable -> LLVMSetInitializer(variable, null) // The cache's state (eligible => exported).
                providedByCache(variable) -> LLVMSetLinkage(variable, LLVMLinkage.LLVMAvailableExternallyLinkage)
                else -> LLVMSetLinkage(variable, LLVMLinkage.LLVMLinkOnceODRLinkage)
            }
        }
        for (alias in aliases) {
            if (!providedByCache(alias)) notProvided += alias.name
            replaceWithDeclaration(alias)
        }

        deleteUnusedDeclarations()

        // The eligibility analysis must have kept out every user of a symbol the cache doesn't provide.
        // Fail here - at cache build time - rather than in every consumer. Note: a constant expression over
        // such a symbol outlives its last user (the constants are uniqued in the LLVM context), so only the
        // uses reaching an instruction or a global count.
        val unresolvable = (getFunctions(module) + getGlobals(module))
                .filter { !it.isDefinition && it.name in notProvided && hasLiveUses(it) }.toList()
        check(unresolvable.isEmpty()) {
            "Runtime inline module: references to symbols the cache doesn't provide remain:\n" +
                    unresolvable.joinToString("\n") { "  ${it.name} used by ${describeUsers(it).take(5)}" }
        }
    }

    /**
     * The globals that can be kept: those whose references all lead to symbols the cache provides or to
     * other kept globals. Computed as a greatest fixed point: every candidate is kept except what is found
     * to reference something not kept.
     */
    private fun computeEligible(functions: List<LLVMValueRef>, variables: List<LLVMValueRef>, aliases: List<LLVMValueRef>): Set<LLVMValueRef> {
        val references = HashMap<LLVMValueRef, Set<LLVMValueRef>>()
        functions.forEach { references[it] = referencesOfFunction(it) }
        variables.forEach { references[it] = referencesOfConstant(LLVMGetInitializer(it), it) }
        aliases.forEach { references[it] = referencesOfConstant(LLVMAliasGetAliasee(it), it) }

        val eligible = HashSet<LLVMValueRef>()
        functions.forEach { eligible += it }
        variables.filterTo(eligible) {
            when {
                it.isConstantVariable -> true
                // A mutable variable with external linkage is the cache's state, referenced through
                // a declaration. Any other mutable variable - local, linkonce, weak - is state that
                // must not be duplicated: a kept definition survives as the consumer's own copy (the
                // consumer's LTO internalizes it), splitting the state between the consumer and the
                // cache. E.g. the mark queues' `intrusive_forward_list::tail_` sentinel (a C++
                // `static inline` member, linkonce_odr) is compared by address, and with a split
                // sentinel the GC walks past the end of a mark queue built by the mutators.
                it.isExternal -> providedByCache(it)
                else -> false
            }
        }
        // An alias is never kept (it's replaced by a declaration), so it must be provided to be referenced.
        aliases.filterTo(eligible) { providedByCache(it) }

        var changed = true
        while (changed) {
            changed = false
            val iterator = eligible.iterator()
            while (iterator.hasNext()) {
                val value = iterator.next()
                val ok = references[value]!!.all { it in eligible || providedByCache(it) }
                if (!ok) {
                    iterator.remove()
                    changed = true
                }
            }
        }
        return eligible
    }

    private fun referencesOfFunction(function: LLVMValueRef): Set<LLVMValueRef> {
        val collector = ReferencesCollector(self = function)
        for (block in getBasicBlocks(function)) {
            for (instruction in getInstructions(block)) {
                for (operand in getOperands(instruction)) collector.visit(operand)
            }
        }
        if (LLVMHasPersonalityFn(function) != 0) collector.visit(LLVMGetPersonalityFn(function)!!)
        return collector.result
    }

    private fun referencesOfConstant(constant: LLVMValueRef?, self: LLVMValueRef): Set<LLVMValueRef> =
            ReferencesCollector(self).also { collector -> constant?.let { collector.visit(it) } }.result

    // The global values a value refers to, looking through the constant expressions and aggregates.
    private class ReferencesCollector(private val self: LLVMValueRef) {
        val result = HashSet<LLVMValueRef>()

        fun visit(value: LLVMValueRef) {
            if (LLVMIsAGlobalValue(value) != null) {
                if (value != self) result += value
                return
            }
            if (LLVMIsAConstant(value) != null) {
                for (operand in getOperands(value)) visit(operand)
            }
        }
    }

    /**
     * Replaces a definition (or an alias) with a declaration of the same name and type: the uses that
     * remain after the transformation - if any - resolve to the cache's definition.
     */
    private fun replaceWithDeclaration(value: LLVMValueRef) {
        val name = value.name
        val declaration = when {
            LLVMIsAFunction(value) != null -> LLVMAddFunction(module, "", LLVMGlobalGetValueType(value))!!.also {
                LLVMSetFunctionCallConv(it, LLVMGetFunctionCallConv(value))
                copyAttributes(value, it)
            }
            else -> LLVMAddGlobalInAddressSpace(module, LLVMGlobalGetValueType(value), "", LLVMGetPointerAddressSpace(LLVMTypeOf(value)))!!.also {
                if (LLVMIsAGlobalVariable(value) != null) {
                    LLVMSetThreadLocalMode(it, LLVMGetThreadLocalMode(value))
                    LLVMSetGlobalConstant(it, LLVMIsGlobalConstant(value))
                    LLVMSetAlignment(it, LLVMGetAlignment(value))
                }
            }
        }
        LLVMSetVisibility(declaration, LLVMGetVisibility(value))
        LLVMSetUnnamedAddress(declaration, LLVMGetUnnamedAddress(value))
        LLVMReplaceAllUsesWith(value, declaration)
        if (LLVMIsAFunction(value) != null) LLVMDeleteFunction(value) else LLVMDeleteGlobal(value)
        LLVMSetValueName2(declaration, name, name.length.toLong())
    }

    private fun copyAttributes(from: LLVMValueRef, to: LLVMValueRef) {
        val parametersCount = LLVMCountParams(from)
        // The function attributes index, the return value index and the parameter indices.
        val indices = listOf(LLVMAttributeFunctionIndex, LLVMAttributeReturnIndex) + (1..parametersCount)
        for (index in indices) {
            val count = LLVMGetAttributeCountAtIndex(from, index)
            if (count == 0) continue
            memScoped {
                val attributes = allocArray<LLVMAttributeRefVar>(count)
                LLVMGetAttributesAtIndex(from, index, attributes)
                for (i in 0 until count) LLVMAddAttributeAtIndex(to, index, attributes[i])
            }
        }
    }

    private fun hasLiveUses(value: LLVMValueRef, depth: Int = 0): Boolean =
            generateSequence(LLVMGetFirstUse(value)) { LLVMGetNextUse(it) }.map { LLVMGetUser(it)!! }.any { user ->
                when {
                    LLVMIsAInstruction(user) != null || LLVMIsAGlobalValue(user) != null -> true
                    depth < 8 -> hasLiveUses(user, depth + 1)
                    else -> true
                }
            }

    private fun describeUsers(value: LLVMValueRef, depth: Int = 0): List<String> =
            generateSequence(LLVMGetFirstUse(value)) { LLVMGetNextUse(it) }.map { LLVMGetUser(it)!! }.flatMap { user ->
                when {
                    LLVMIsAInstruction(user) != null ->
                        listOf("function ${LLVMGetBasicBlockParent(LLVMGetInstructionParent(user))?.valueName}")
                    LLVMIsAGlobalValue(user) != null -> listOf("global ${user.valueName}")
                    depth < 4 -> describeUsers(user, depth + 1).map { "constant -> $it" }
                    else -> listOf("constant")
                }
            }.toList()

    private fun deleteUnusedDeclarations() {
        var changed = true
        while (changed) {
            changed = false
            getFunctions(module).filter { !it.isDefinition && LLVMGetFirstUse(it) == null }.toList().forEach {
                LLVMDeleteFunction(it); changed = true
            }
            getGlobals(module).filter { !it.isDefinition && LLVMGetFirstUse(it) == null }.toList().forEach {
                LLVMDeleteGlobal(it); changed = true
            }
        }
    }
}
