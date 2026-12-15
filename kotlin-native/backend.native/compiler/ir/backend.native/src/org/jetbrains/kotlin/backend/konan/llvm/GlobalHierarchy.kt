/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm

import llvm.LLVMSetVisibility
import llvm.LLVMLinkage
import llvm.LLVMTypeRef
import llvm.LLVMVisibility
import org.jetbrains.kotlin.backend.konan.CachedLibraries
import org.jetbrains.kotlin.backend.konan.NativeBackendContext
import org.jetbrains.kotlin.backend.konan.ir.getSuperClassNotAny
import org.jetbrains.kotlin.backend.konan.ir.isAbstract
import org.jetbrains.kotlin.backend.konan.llvm.KonanBinaryInterface.classHierarchyIdsSymbolName
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.objcinterop.isObjCClass
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.ir.util.fqNameForIrSerialization
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.backend.konan.serialization.SerializedClassHierarchyRecord
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.objcinterop.isExternalObjCClass
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.isCache
import org.jetbrains.kotlin.library.KotlinLibrary

/** Where a class of the hierarchy was declared. */
sealed interface ClassOrigin {
    /** In the module being compiled. */
    object CurrentModule : ClassOrigin

    /** In a library whose monolithic cache recorded it: such a cache is linked into a binary as a whole. */
    class MonolithicCache(val library: KotlinLibrary) : ClassOrigin

    /** In a library whose per-file cache recorded it: such a cache is linked into a binary file by file. */
    class PerFileCache(val library: KotlinLibrary) : ClassOrigin
}

/** The piece of the class hierarchy one compilation contributed, along with where its classes were declared. */
class ClassHierarchyPiece(val origin: ClassOrigin, val records: List<SerializedClassHierarchyRecord>)

/**
 * The class hierarchy of the whole program, assembled from the pieces the separate compilations contributed:
 * every cache loaded into this compilation brings its own piece, and the module being compiled brings the rest.
 */
class ClassHierarchy(pieces: List<ClassHierarchyPiece>, anyName: String) {

    val any: ClassEntry

    val entries: List<ClassEntry>

    class ClassEntry(
            val name: String,
            val isInterface: Boolean,
            /** The number of methods in the vtable of this interface; zero for a class. */
            val interfaceVTableSize: Int = 0,
            /** Whether this class owns an interface lookup table. */
            val hasInterfaceLookupTable: Boolean = false,
            /** Where this class was declared; see [createGlobalHierarchyStructures] for what it decides. */
            val origin: ClassOrigin,
    ) {
        var superClass: ClassEntry? = null
            internal set
        var interfaces: List<ClassEntry> = emptyList()
            internal set

        override fun equals(other: Any?): Boolean =
                this === other || (other is ClassEntry && other.name == name)
        override fun hashCode(): Int = name.hashCode()
        override fun toString(): String = name

        val directSupertypes: List<ClassEntry>
            get() = listOfNotNull(superClass) + interfaces
    }

    init {
        val entriesByName = mutableMapOf<String, ClassEntry>()
        for (piece in pieces) for (record in piece.records) {
            // Two classes of the program can still carry the same name: one declared in two libraries has the same
            // qualified name in both, and the pieces are stitched together by name alone, so the two inevitably
            // become one entry here and share the ids. Telling them apart needs the name to carry the identity of the
            // library as well, which is what KT-81760 is about; until then the first record of a name wins.
            if (record.className in entriesByName) continue
            entriesByName[record.className] =
                    ClassEntry(record.className, record.isInterface, record.interfaceVTableSize, record.hasInterfaceLookupTable, piece.origin)
        }

        // Any is never recorded as a superclass, so it is materialized here instead, and every class
        // that has no superclass of its own ends up inheriting from it. Interfaces stay parentless.
        any = entriesByName.getOrPut(anyName) { ClassEntry(anyName, isInterface = false, origin = ClassOrigin.CurrentModule) }

        fun entryOf(name: String) = entriesByName[name]
                ?: error("No class hierarchy record for $name, referenced as a supertype. " +
                        "A cache contributes its records only when it is built with the optimizations on, so a " +
                        "cache built without them and linked into an optimized binary leaves gaps like this one")

        // One pass suffices: every name a record refers to is itself recorded, and so already in the map.
        for (piece in pieces) for (record in piece.records) {
            val entry = entriesByName.getValue(record.className)
            entry.superClass = when {
                record.superClassName != null -> entryOf(record.superClassName)
                entry === any || entry.isInterface -> null
                else -> any
            }
            entry.interfaces = record.interfaceNames.map { entryOf(it) }
        }

        entries = entriesByName.values.toList()
    }

    private val directSubs: Map<ClassEntry, List<ClassEntry>> = entries
            .flatMap { sub -> sub.directSupertypes.map { it to sub } }
            .groupBy({ it.first }, { it.second })

    private val allSupers: Map<ClassEntry, Set<ClassEntry>> = closure { it.directSupertypes }

    private fun closure(next: (ClassEntry) -> List<ClassEntry>): Map<ClassEntry, Set<ClassEntry>> {
        val memo = HashMap<ClassEntry, Set<ClassEntry>>()
        fun visit(e: ClassEntry): Set<ClassEntry> = memo.getOrPut(e) {
            val acc = LinkedHashSet<ClassEntry>()
            for (n in next(e)) {
                acc.add(n)
                acc.addAll(visit(n))
            }
            acc
        }
        entries.forEach(::visit)
        return memo
    }

    fun directSubtypes(cls: ClassEntry): List<ClassEntry> = directSubs[cls] ?: emptyList()

    /** Transitive supertypes, excluding [cls] itself. */
    fun allSupertypes(cls: ClassEntry): Set<ClassEntry> = allSupers[cls] ?: emptySet()
}


internal data class ClassIdInterval(val classIdLo: Int, val classIdHi: Int)

/** What an interface takes in the lookup table of every class implementing it. */
internal class InterfaceInfo(val id: Int, val vtableSize: Int)

internal class GlobalHierarchyAnalysisResult(
        val classIds: Map<String, ClassIdInterval>,
        val interfaces: Map<String, InterfaceInfo>,
        val implementedInterfaces: Map<String, List<String>>,
        /** Where each class owning an interface lookup table was declared. */
        val tableOrigins: Map<String, ClassOrigin>,
        val bitsPerColor: Int,
)


/**
 * Numbers the classes and the interfaces of the whole program, so that a type check becomes a range test and
 * an interface lookup a single indexed load.
 *
 * The algorithm for class type check:
 * Given a tree we can traverse it with the DFS and save for each vertex two times:
 * the enter time (the first time we saw this vertex) and the exit time (the last time we saw it).
 * It turns out that if we assign then for each vertex the interval (enterTime, exitTime),
 * then the following claim holds for any two vertices v and w:
 *     "v is ancestor of w" iff "interval(v) contains interval(w)"
 * Now apply this idea to the classes hierarchy tree, and we'll get a fast type check.
 *
 * The algorithm for fast interface call and check:
 * Consider the following graph: the vertices are interfaces and two interfaces are
 * connected with an edge if there exists a class which inherits both of them.
 * Now find a proper vertex-coloring of that graph (such that no edge connects vertices of same color).
 * Assign to each interface a unique id in such a way that its color is stored in the lower bits of its id.
 * Assuming the number of colors used is reasonably small build then a perfect hash table for each class:
 *     for each interfaceId inherited: itable[interfaceId % size] == interfaceId
 * Since we store the color in the lower bits the division can be replaced with (interfaceId & (size - 1)).
 * This is indeed a perfect hash table by construction of the coloring of the interface graph.
 * Now to perform an interface call store in all itables pointers to vtables of that particular interface.
 * Interface call: `*(itable[interfaceId & (size - 1)].vtable[methodIndex])(...)`
 * Interface check: `itable[interfaceId & (size - 1)].id == interfaceId`
 *
 * Note that we have a fallback to a more conservative version if the size of an itable is too large:
 * just save all interface ids and vtables in sorted order and find the needed one with the binary search.
 * We can signal that using the sign bit of the size field of the interface table:
 * ```
 *     if (size >= 0) { .. fast path .. }
 *     else binary_search(0, -size)
 * ```
 */
internal class GlobalHierarchyAnalysis(val context: NativeBackendContext, val irModule: IrModuleFragment) {

    fun run() {
        val hierarchy = context.buildWholeProgramClassHierarchy(irModule)
        val [interfaces, bitsPerColor] = numberInterfaces(hierarchy)

        val tableOwners = hierarchy.entries.filter { it.hasInterfaceLookupTable }
        context.globalHierarchyAnalysisResult = GlobalHierarchyAnalysisResult(
                classIds = numberClasses(hierarchy),
                interfaces = interfaces,
                // The layout of an interface table is keyed by the ids above, so it can only be decided here, once.
                implementedInterfaces = tableOwners.associate { entry ->
                    entry.name to hierarchy.allSupertypes(entry).filter { it.isInterface }.map { it.name }
                },
                tableOrigins = tableOwners.associate { it.name to it.origin },
                bitsPerColor = bitsPerColor,
        )
    }

    /** Only classes: an interval numbering needs single inheritance, so the interfaces get colored ids instead. */
    private fun numberClasses(hierarchy: ClassHierarchy): Map<String, ClassIdInterval> {
        val classIds = mutableMapOf<String, ClassIdInterval>()
        var time = 0

        fun dfs(classEntry: ClassHierarchy.ClassEntry) {
            ++time
            // Make the Any's interval's left border -1 in order to correctly generate classes for ObjC blocks.
            val enterTime = if (classEntry == hierarchy.any) -1 else time
            hierarchy.directSubtypes(classEntry).forEach { if (!it.isInterface) dfs(it) }
            classIds[classEntry.name] = ClassIdInterval(enterTime, time)
        }

        dfs(hierarchy.any)
        return classIds
    }

    /** Assigns every interface an id holding its color in the lower bits, and returns how many bits that took. */
    private fun numberInterfaces(hierarchy: ClassHierarchy): Pair<Map<String, InterfaceInfo>, Int> {
        val colors = colorInterfaces(hierarchy)
        val maxColor = colors.values.maxOrNull() ?: 0
        var bitsPerColor = 0
        var x = maxColor
        while (x > 0) {
            ++bitsPerColor
            x /= 2
        }

        val maxInterfaceId = Int.MAX_VALUE shr bitsPerColor
        val colorCounts = IntArray(maxColor + 1)
        val interfaces = mutableMapOf<String, InterfaceInfo>()
        for ([iface, color] in colors) {
            // Number from 1 (reserve 0 for invalid value).
            val interfaceId = ++colorCounts[color]
            require(interfaceId <= maxInterfaceId) { "Unable to assign interface id to ${iface.name}" }
            interfaces[iface.name] = InterfaceInfo(color or (interfaceId shl bitsPerColor), iface.interfaceVTableSize)
        }

        return Pair(interfaces, bitsPerColor)
    }


    /**
     * A proper coloring of the graph whose vertices are the interfaces and whose edges connect the ones some class implements together.
     */
    private fun colorInterfaces(hierarchy: ClassHierarchy): Map<ClassHierarchy.ClassEntry, Int> {
        val interfaces = hierarchy.entries.filter { it.isInterface }
        val indices = interfaces.withIndex().associate { (index, value) -> value to index }

        val conflicts = Array(interfaces.size) { mutableSetOf<Int>() }
        for (cls in hierarchy.entries) {
            if (cls.isInterface) continue
            val implemented = hierarchy.allSupertypes(cls).filter { it.isInterface }.map { indices.getValue(it) }
            for (i in implemented.indices)
                for (j in i + 1 until implemented.size) {
                    conflicts[implemented[i]] += implemented[j]
                    conflicts[implemented[j]] += implemented[i]
                }
        }

        // Greedy coloring: take the first color no already colored conflicting interface has taken.
        val colors = IntArray(interfaces.size) { -1 }
        var numberOfColors = 0
        val used = BooleanArray(interfaces.size)
        for (v in interfaces.indices) {
            for (c in 0 until numberOfColors)
                used[c] = false
            for (u in conflicts[v])
                if (colors[u] >= 0)
                    used[colors[u]] = true
            colors[v] = (0 until numberOfColors).firstOrNull { !used[it] } ?: numberOfColors++
        }

        return interfaces.indices.associate { interfaces[it] to colors[it] }
    }
}


// 32-items table seems like a good threshold.
internal const val MAX_BITS_PER_COLOR = 5

/** An interface a class implements, along with what placing it into that class's lookup table takes. */
internal class InterfaceTableEntry(
        val interfaceName: String,
        val interfaceId: Int,
        val vtableSize: Int,
)

/**
 * Keeps the hierarchy symbol [symbolName] out of the dynamic symbol table.
 *
 * The hierarchy globals are exported, so that the caches and the compilation laying the hierarchy out can refer
 * to each other's, and `llvm.used` keeps them from being stripped - which also exempts them from
 * [makeVisibilityHiddenLikeLlvmInternalizePass].
 * Were they left visible, they would leak out of every framework, and two frameworks loaded into one process
 * would clash over them.
 * Dynamic caches, which resolve them across a dynamic library boundary, are the one case that needs them visible.
 */
internal fun ContextUtils.hideGlobalHierarchySymbol(symbolName: String) {
    if (context.config.produce == CompilerOutputKind.DYNAMIC_CACHE || context.config.cachedLibraries.hasDynamicCaches) return
    val global = staticData.getGlobal(symbolName) ?: return
    LLVMSetVisibility(global.llvmGlobal, LLVMVisibility.LLVMHiddenVisibility)
}

/** Defines a hierarchy global the compilations refer to each other by: exported, constant and hidden (see [hideGlobalHierarchySymbol]). */
internal fun ContextUtils.placeGlobalHierarchyConstant(type: LLVMTypeRef, symbolName: String, initializer: ConstValue): StaticData.Global {
    val global = staticData.getOrCreateGlobal(type, symbolName, isExported = true)
    global.setInitializer(initializer)
    global.setConstant(true)
    llvm.usedGlobals += global.llvmGlobal
    hideGlobalHierarchySymbol(symbolName)
    return global
}

/**
 * An unnamed constant `ClassHierarchyIds` global holding [id] in both fields: the id of an interface
 * (with `high_` a don't-care), or the flat interval of a class outside the recorded hierarchy.
 */
internal fun ContextUtils.placeClassHierarchyIdsConst(id: ConstInt32): ConstPointer =
        staticData.placeGlobal("", Struct(runtime.classHierarchyIdsType, id, id))
                .also { it.setConstant(true) }.pointer

internal val NativeBackendContext.hierarchyWillBeLaidOutByFinalLink: Boolean
    get() = shouldOptimize() && with(config.cachedLibraries) {
        config.produce.isCache || hasStaticCaches || hasDynamicCaches
    }

internal fun NativeBackendContext.globalHierarchyInterfaceId(irClass: IrClass): Int =
        globalHierarchyAnalysisResult.interfaces.getValue(irClass.crossModuleName()).id

internal fun NativeBackendContext.globalHierarchyClassIdInterval(irClass: IrClass): ClassIdInterval =
        globalHierarchyAnalysisResult.classIds.getValue(irClass.crossModuleName())

internal fun NativeBackendContext.requireOwnsInterfaceNumbering(what: () -> String) {
    require(hasGlobalHierarchyAnalysis() || !hierarchyWillBeLaidOutByFinalLink) {
        "${what()} is laid out by the interface ids, which the compilation producing the final binary assigns, " +
                "so this compilation cannot emit it"
    }
}

/** The id of an interface where there is no numbering to take one from (e.g. in debug builds); the runtime compares these hashes. */
internal val IrClass.backupInterfaceId: Int
    get() = localHash(fqNameForIrSerialization.asString().toByteArray()).toInt()

internal val IrClass.needsInterfaceLookupTable: Boolean
    get() = !isInterface && !isAbstract() && !isObjCClass()


internal fun IrClass.buildClassHierarchyRecord(context: NativeBackendContext) = SerializedClassHierarchyRecord(
        className = crossModuleName(),
        isInterface = isInterface,
        superClassName = getSuperClassNotAny()
                ?.takeUnless { it.isExternalObjCClass() }
                ?.crossModuleName(),
        interfaceNames = superTypes.mapNotNull { it.classOrNull?.owner }
                .filter { it.isInterface && !it.isExternalObjCClass() }
                .map { it.crossModuleName() },
        interfaceVTableSize = if (isInterface) context.getLayoutBuilder(this).interfaceVTableEntries.size else 0,
        hasInterfaceLookupTable = needsInterfaceLookupTable,
)

/** The hierarchy piece contributed by [this] element, including the classes declared inside function bodies. */
internal fun IrModuleFragment.buildClassHierarchyRecords(context: NativeBackendContext): List<SerializedClassHierarchyRecord> {
    val records = mutableListOf<SerializedClassHierarchyRecord>()

    acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitClass(declaration: IrClass) {
            if (declaration.isExternalObjCClass()) return

            records += declaration.buildClassHierarchyRecord(context)
            super.visitClass(declaration)
        }
    })
    return records
}

/** The hierarchy of the whole program: this module, plus the piece every loaded cache contributed. */
internal fun NativeBackendContext.buildWholeProgramClassHierarchy(irModule: IrModuleFragment): ClassHierarchy {
    val pieces = mutableListOf(ClassHierarchyPiece(ClassOrigin.CurrentModule, irModule.buildClassHierarchyRecords(this)))
    for ([library, cache] in config.loadedCaches) {
        val origin = if (cache is CachedLibraries.Cache.PerFile) ClassOrigin.PerFileCache(library) else ClassOrigin.MonolithicCache(library)
        pieces += ClassHierarchyPiece(origin, cache.serializedClassHierarchy)
    }
    return ClassHierarchy(pieces, anyName = irBuiltIns.anyClass.owner.crossModuleName())
}

/** The entries of the interface lookup table of [className], as the numbering of this compilation laid it out. */
internal fun NativeBackendContext.interfaceTableEntries(className: String): List<InterfaceTableEntry> {
    val result = globalHierarchyAnalysisResult
    return result.implementedInterfaces.getValue(className).map { name ->
        val info = result.interfaces.getValue(name)
        InterfaceTableEntry(name, info.id, info.vtableSize)
    }
}

/**
 * Emits everything the caches only refer to: the ids of every class and interface of the program, and the
 * interface lookup table of every class that owns one.
 */
internal fun ContextUtils.createGlobalHierarchyStructures() {
    if (!context.hasGlobalHierarchyAnalysis() || !context.hierarchyWillBeLaidOutByFinalLink) return
    val result = context.globalHierarchyAnalysisResult

    fun emitNumbering(name: String, low: Int, high: Int) = placeGlobalHierarchyConstant(
            runtime.classHierarchyIdsType,
            classHierarchyIdsSymbolName(name),
            Struct(runtime.classHierarchyIdsType, llvm.constInt32(low), llvm.constInt32(high))
    )

    for ([className, interval] in result.classIds) {
        emitNumbering(className, interval.classIdLo, interval.classIdHi)
    }
    for ([interfaceName, info] in result.interfaces) {
        // An interface has a single id rather than an interval
        emitNumbering(interfaceName, info.id, info.id)
    }
    // The caches whose binaries the linker really gets: the hierarchy above brings the records of every
    // loaded cache, and a table pointing at the vtables of a cache that is not linked in cannot resolve.
    val linkedLibraries = generationState.dependenciesTracker.allCachedBitcodeDependencies.mapTo(mutableSetOf()) { it.library }
    for ([className, origin] in result.tableOrigins) {
        when (origin) {
            // A class of the current module has its table emitted together with its type info (see
            // RTTIGenerator.interfaceLookupTable); the classes pruned as dead code own no code to point
            // the table at - and no type info that could refer to one.
            ClassOrigin.CurrentModule -> continue
            // The vtables a table points at are emitted by the class's own cache, so it must be linked in.
            is ClassOrigin.MonolithicCache -> if (origin.library !in linkedLibraries) continue
            // A per-file cache is linked in file by file, and no record tells which file a class came
            // from, so a linked class is indistinguishable from an absent one: the table is emitted for
            // every recorded class, and interfaceVTable stands a placeholder in for the vtables of the
            // classes whose files did not make it into the binary.
            is ClassOrigin.PerFileCache -> {}
        }
        createInterfaceLookupTable(className, context.interfaceTableEntries(className))
    }
}

/**
 * Calls, from the constructor of this binary, the functions that lay out the deferred interface tables of
 * the synthetic interface impls the linked caches contain (see [RTTIGenerator.deferredInterfaceLookupTable]):
 * the initializers of a cache are not carried into the final binary on their own, so this constructor is
 * where they run - before any Kotlin code, so that the first probe of such a table finds it laid out.
 */
internal fun CodeGenerator.layOutDeferredItablesFromCaches() {
    if (!context.hierarchyWillBeLaidOutByFinalLink || context.config.produce.isCache) return
    // A cache that is not linked in contributes no code, so calling its layout functions would leave the
    // symbols undefined; a header cache contributes none at all (see resolveCacheBinaries).
    val linkedLibraries = generationState.dependenciesTracker.allCachedBitcodeDependencies.mapTo(mutableSetOf()) { it.library }
    val lays = context.config.loadedCaches
            .filter { it.first in linkedLibraries && it.second.kind != CachedLibraries.Kind.HEADER }
            .flatMap { it.second.serializedDeferredItableLays }
            .distinct()
    if (lays.isEmpty()) return

    val layProto = LlvmFunctionSignature(LlvmRetType(llvm.voidType, isObjectType = false))
            .toProto(name = "", origin = null, linkage = LLVMLinkage.LLVMPrivateLinkage)
    llvm.otherStaticInitializers += generateFunctionNoRuntime(this, layProto) {
        for (lay in lays) {
            call(
                    llvm.externalNativeRuntimeFunction(lay, LlvmRetType(llvm.voidType, isObjectType = false)),
                    emptyList(),
                    exceptionHandler = ExceptionHandler.Caller,
                    verbatim = true,
            )
        }
        ret(null)
    }
}
