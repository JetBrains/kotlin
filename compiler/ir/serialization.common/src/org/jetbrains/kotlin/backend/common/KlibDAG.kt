/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.jetbrains.kotlin.backend.common.IdSignaturesExtractor.ExtractedSignatures
import org.jetbrains.kotlin.backend.common.serialization.checkIsFunctionInterface
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.library.KLIB_PROPERTY_PACKAGE
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isAnyPlatformStdlib
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.packageFqName
import org.jetbrains.kotlin.library.uniqueName
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.newHashSetWithExpectedSize
import org.jetbrains.kotlin.utils.softRefCached
import java.nio.file.Path
import java.util.PriorityQueue
import kotlin.io.path.pathString

/**
 * The representation of a DAG of [KotlinLibrary] dependencies computed without the involvement of IR linker.
 * Constructed by [KlibDAGBuilder], which reads [KotlinLibrary] raw data from the file system and deduces
 * the dependencies between libraries.
 *
 * Note: The primary purpose of this class is to be used in the Kotlin/Native static caches machinery,
 * where we need to have the correct information about library dependencies even before the first launch
 * of IR linker. This class may not be needed in the future if we decide to move the caches orchestration
 * from the compiler to the BTA.
 *
 * @property dag The (library -> node) mapping of all libraries in this DAG.
 *  Important: The order of elements in this map matters! It is taken into account when computing
 *  [librariesReverseTopoSorted] with Kahn's algorithm: among the libraries whose dependencies have all
 *  been emitted, the one that comes first in this order is emitted next.
 * @property duplicatedSignatures The top-level declarations which more than one library declares. Each one is represented
 *  by its rendered [IdSignature] and is mapped to the unique names of the libraries declaring it, in the load order:
 *  the declaration of the first one is used, the others are ignored.
 *  Whenever this changes, some references might get resolved to another library, though none of the libraries
 *  using them has changed. So whatever has been built from these libraries (like a static cache) might be obsolete.
 *  Note: The clashes with stdlib are not detected, and the libraries here are not necessarily a part of this DAG
 *  (the libraries are all passed to the compiler but might be unused).
 */
class KlibDAG internal constructor(
    private val dag: Map<KotlinLibrary, KlibDAGNode>,
    unresolvedSignatures: Lazy<Set<String>>,
    val duplicatedSignatures: Map<String, List<String>>,
    onError: (String) -> Nothing,
) {
    init {
        // Sanity check.
        for (node in dag.values) {
            for (directDependency in node.directDependencies) {
                check(directDependency in dag) {
                    "There is a direct dependency $directDependency of library ${node.library} that is not in DAG"
                }
            }
        }
    }

    /**
     * The top-level declarations which the libraries of this DAG use, but none of them declares, i.e., the ones
     * the IR linker is going to leave to the Partial Linkage engine. Each one is represented by its rendered [IdSignature].
     *
     * Note: Computed on demand, as this takes the signatures of stdlib, which the DAG itself doesn't need.
     */
    val unresolvedSignatures: Set<String> by unresolvedSignatures

    /**
     * All libraries of this DAG in the canonical RTO:
     * - dependencies before dependents
     * - everything the edges leave unconstrained decided by [dag]'s keys, i.e. by the order of
     *   [LoadedNativeKlibs.all]: at each step the first library in that order whose dependencies have all
     *   been emitted is the one emitted next.
     *
     * Example: with keys `[X, Y, Z]` and the single edge `X -> Z` the result is `[Y, Z, X]`.
     *
     * Why [LoadedNativeKlibs.all] is chosen as a tie-breaker:
     * We used to derive the order of siblings based on the `depends` property of the dependent's manifest, which
     * was a stable list of dependencies.
     * Since we're removing the `depends` property we are left with a few options:
     * - Sort by IR-driven edges. We discover the dependency graph by the actual IR edges, which is not stable.
     * - Sort libraries by something like `path` or `uniqueName`. This isn't stable for the one-stage mode, in which
     * an intermediate klib is being produced with a random name and path somewhere in a temporary directory.
     * - Sort by the `LoadedNativeKlibs.all` order. This gives us a stable order for a given compilation configuration.
     * So, `LoadedNativeKlibs.all` was chosen as the second-best alternative to `depends`.
     *
     * Note: Computed eagerly, because the sorting also serves as the check that there are no cycles in the DAG.
     */
    val librariesReverseTopoSorted: List<KotlinLibrary> = reverseTopoSortCheckingNoCycles(dag, onError)

    /**
     * A (library -> it's serial index in [librariesReverseTopoSorted]) mapping.
     */
    val libraryReverseTopoRank: Map<KotlinLibrary, Int> by lazy {
        librariesReverseTopoSorted.mapIndexed { index, library -> library to index }.toMap()
    }

    operator fun get(library: KotlinLibrary): KlibDAGNode =
        dag[library] ?: error("No such library in Klib DAG: $library")

    fun getDirectDependencies(library: KotlinLibrary): Set<KotlinLibrary> = this[library].directDependencies
    fun getAllDependencies(library: KotlinLibrary): Set<KotlinLibrary> = this[library].allDependencies

    companion object {
        /**
         * Compute [librariesReverseTopoSorted]. Throws an exception using [onError] if there is a cycle in the DAG.
         */
        private fun reverseTopoSortCheckingNoCycles(
            dag: Map<KotlinLibrary, KlibDAGNode>,
            onError: (String) -> Nothing,
        ): List<KotlinLibrary> {
            // Kahn's algorithm is used rather than a DFS because a DFS takes its *neighbour* order as part of
            // the output order, and `KlibDAGNode.directDependencies` is an unordered `HashSet`. Even if it was
            // a `LinkedHashSet` its order would be tied to the order we discover IR links between modules, which
            // itself isn't stable. So a DFS would place sibling libraries in the result in an unstable order.
            // Probably reproducible for a fixed command line, but perturbed by adding, removing or moving a library
            // that nothing depends on.
            //
            // NB! this relies on `dag` preserving insertion order.

            val librariesInLoadOrder = ArrayList<KotlinLibrary>(dag.size) // Resolves a [LibraryIndex] back to a library.
            // The number of dependencies each library is still waiting for, indexed by [LibraryIndex].
            val pendingDependencies = IntArray(dag.size)
            // Reverse edges. A dependent is appended in load order, and only the size of `directDependencies` feeds
            // the counter — so that HashSet's order cannot reach the output.
            val dependents = HashMap<KotlinLibrary, MutableList<LibraryIndex>>(2 * dag.size) // Reverse edges
            // Of the libraries that are ready to be emitted, always take the one that comes first in load order.
            val ready = PriorityQueue<LibraryIndex>()

            dag.entries.forEachIndexed { index, entry ->
                val dependencies = entry.value.directDependencies

                librariesInLoadOrder += entry.key // Appended at `index`, so that is the [LibraryIndex] used below.
                pendingDependencies[index] = dependencies.size
                // Nothing has been emitted yet, so a library is ready exactly when it has no dependencies at all.
                if (dependencies.isEmpty()) ready += index

                for (dependency in dependencies) {
                    dependents.getOrPut(dependency) { ArrayList() } += index
                }
            }

            val emitted = ArrayList<KotlinLibrary>(dag.size)
            while (ready.isNotEmpty()) {
                val next = librariesInLoadOrder[ready.poll()]
                emitted += next

                for (dependent in dependents[next].orEmpty()) {
                    pendingDependencies[dependent] -= 1
                    if (pendingDependencies[dependent] == 0) ready += dependent
                }
            }

            if (emitted.size != dag.size) {
                // Anything left is part of a cycle, or depends on one, and so never became ready.
                val notEmitted = librariesInLoadOrder.filterIndexedTo(linkedSetOf()) { index, _ -> pendingDependencies[index] != 0 }
                onError(computeCyclicDependencyErrorMessage(dag, notEmitted))
            }

            return emitted
        }

        /**
         * Find a cycle in the DAG and generate an error message with all libraries forming the cycle.
         *
         * [notEmitted] are the libraries left over by Kahn's algorithm in [reverseTopoSortCheckingNoCycles].
         * Each of them has at least one dependency that is also in [notEmitted] (otherwise it would have been emitted).
         * So, walking from any of them to any of such dependencies never gets stuck, and since the number of libraries
         * is finite, the walk eventually comes back to an already visited library. Everything on the walked path
         * starting from that library forms the cycle.
         *
         * The walk starts from the first library in [notEmitted] and always proceeds to the dependency that comes first
         * in [notEmitted], which preserves the load order. So the reported cycle depends only on the DAG and the load order,
         * not on the iteration order of [KlibDAGNode.directDependencies]: it is a [HashSet] of [KotlinLibrary]s, which
         * use identity hash codes. Picking the next dependency costs O(|notEmitted|), so the walk is quadratic
         * in the worst case. This is acceptable, as it runs only once, right before the compilation fails.
         */
        private fun computeCyclicDependencyErrorMessage(
            dag: Map<KotlinLibrary, KlibDAGNode>,
            notEmitted: Set<KotlinLibrary>,
        ): String {
            // Libraries on the walked path, in the order they were visited.
            val librariesOnPath = LinkedHashSet<KotlinLibrary>()

            var current = notEmitted.first()
            while (librariesOnPath.add(current)) {
                val directDependencies = dag.getValue(current).directDependencies
                current = notEmitted.first { it in directDependencies }
            }

            val cycle = librariesOnPath.dropWhile { it != current }
            return "Cyclic dependency detected while computing DAG of KLIB dependencies:\n" +
                    (cycle + cycle.first()).joinToString(" ->\n") { it.path.pathString }
        }
    }
}

/**
 * Restore a [KlibDAG] for [librariesUsedInCurrentCompilation] from the serialized (library path -> paths of its direct dependencies) mapping
 * along with the [unresolvedSignatures][KlibDAG.unresolvedSignatures] and the [duplicatedSignatures][KlibDAG.duplicatedSignatures]
 * of the original DAG.
 *
 * Important: This is an internal implementation detail. Do not call it directly, use the `deserialize` extension of `SerializedKlibDAG` instead.
 */
@InternalKlibDAGApi
fun deserializeFrom(
    dag: Map<Path, Set<Path>>,
    unresolvedSignatures: Set<String>,
    duplicatedSignatures: Map<String, List<String>>,
    librariesUsedInCurrentCompilation:
    List<KotlinLibrary>,
    onError: (String) -> Nothing,
): KlibDAG {
    val pathToLibrary: Map<Path, KotlinLibrary> = librariesUsedInCurrentCompilation.associateByCanonicalPathPreventingDuplicates()

    val librariesMissingInSerializedDag = pathToLibrary.keys - dag.keys
    check(librariesMissingInSerializedDag.isEmpty()) {
        "There are libraries that are used in the current compilation but are missing in the deserialized DAG: ${librariesMissingInSerializedDag.joinToString()}"
    }

    /** Note: This map contains entries in the same order as [librariesUsedInCurrentCompilation]. */
    val dagUnderConstruction: Map<KotlinLibrary, KlibDAGNodeImpl> = librariesUsedInCurrentCompilation.associateWithKlibDAGNode()

    for ([libraryPath: Path, directDependencyPaths: Set<Path>] in dag.entries) {
        val library = pathToLibrary[libraryPath] ?: run {
            // The library in serialized DAG is not present among libraries used in the current compilation.
            // So, we can skip it. It won't appear in the resulting DAG for the current compilation, and that's OK.
            continue
        }

        val node = dagUnderConstruction.getValue(library)

        for (directDependencyPath in directDependencyPaths) {
            val directDependencyLibrary = pathToLibrary[directDependencyPath] ?: error(
                "Library $libraryPath has a dependency $directDependencyPath in the deserialized DAG " +
                        "that is not in the list of the libraries used in the current compilation: " +
                        librariesUsedInCurrentCompilation.joinToString { it.canonicalPath.pathString }
            )
            node.nodes += dagUnderConstruction.getValue(directDependencyLibrary)
        }
    }

    return KlibDAG(dagUnderConstruction, lazyOf(unresolvedSignatures), duplicatedSignatures, onError)
}

/**
 * An individual node inside [KlibDAG].
 */
interface KlibDAGNode {
    val library: KotlinLibrary
    val directDependencies: Set<KotlinLibrary>
    val allDependencies: Set<KotlinLibrary>
}


@RequiresOptIn("Direct access to the internal Klib DAG API is discouraged.")
annotation class InternalKlibDAGApi

/**
 * The component constructs [KlibDAG] by reading [KotlinLibrary] raw data. It works without involvement of IR linker.
 *
 * Every library depends on stdlib. Apart from that, there are two reasons for a library to have a direct dependency on another library:
 * - The library uses declarations from the other library.
 * - Both libraries declare a top-level declaration with the same signature, and the other library goes earlier in
 *   [Parameters.libraries]. This guarantees that the library whose declarations take precedence is always sorted before
 *   the libraries with the duplicates. Note: If the earlier library itself depends on the later one, this makes a cycle,
 *   which is reported via [Parameters.onError].
 *
 * Note: The primary purpose of this class is to be used in the Kotlin/Native static caches machinery,
 * where we need to have the correct information about library dependencies even before the first launch
 * of IR linker. This class may not be needed in the future if we decide to move the caches orchestration
 * from the compiler to the BTA.
 */
class KlibDAGBuilder(parameters: Parameters) {
    /**
     * @property isSynthesizedByPlatformIrLinker Whether this is a signature of a declaration that no library declares, as
     *  the IR linker of the platform makes it up by itself (like a forward declaration in Kotlin/Native). Such a declaration
     *  is never unresolved, see [KlibDAG.unresolvedSignatures]. The declarations synthesized by the IR linker of any platform
     *  (function interfaces and built-in operators) are known to the builder and don't have to be covered here.
     */
    class Parameters(
        val libraries: List<KotlinLibrary>,
        val onWarning: (String) -> Unit,
        val onError: (String) -> Nothing,
        val createSignaturesExtractor: (KotlinLibrary) -> IdSignaturesExtractor,
        val isSynthesizedByPlatformIrLinker: (IdSignature) -> Boolean,
        val isRoot: (KotlinLibrary) -> Boolean,
    ) {
        @InternalKlibDAGApi
        var useSignatureIndices = true
    }

    private val worker = KlibDAGBuilderImpl(parameters)

    /** Cache the result of the DAG computation to now compute it on each [build] invocation. */
    private val result by lazy { worker.build() }

    fun build(): KlibDAG = result
}

private class KlibDAGBuilderImpl(private val parameters: KlibDAGBuilder.Parameters) {
    private var stdlib: KotlinLibrary? = null
    private val rootsButStdlib: MutableList<KotlinLibrary> = mutableListOf()
    private val others: MutableList<KotlinLibrary> = mutableListOf()

    init {
        // Make sure there are no duplicates.
        parameters.libraries.associateByCanonicalPathPreventingDuplicates()

        for (library in parameters.libraries) {
            // Put the library to the appropriate group.
            when {
                library.isAnyPlatformStdlib -> stdlib = library
                parameters.isRoot(library) -> rootsButStdlib += library
                else -> others += library
            }
        }
    }

    /** Note: This map contains entries in the same order as [KlibDAGBuilder.Parameters.libraries]. */
    private val dagUnderConstruction: Map<KotlinLibrary, KlibDAGNodeImpl> = parameters.libraries.associateWithKlibDAGNode()

    // Optimization: Stdlib is a dependency for each library. We don't need to extract signatures from it.
    private val stdlibNode: KlibDAGNodeImpl? = stdlib?.let(dagUnderConstruction::get)

    /**
     * Index: contributed package FQNs -> KLIB.
     *
     * This index is intended to speed up the process of DAG dependency building: Platform C-interop libraries
     * may potentially be excluded from the resulting DAG. We need to check if there are declarations from this
     * library that are used somewhere. First of all, before reading IR or metadata (which is expensive), we can
     * check which packages are contributed by this library.
     */
    private val contributedPackageToNode: MutableMap<FqName, MutableSet<KlibDAGNodeImpl>> = hashMapOf()

    // Index: declared signature -> KLIB.
    private val declaredSignatureToNode: MutableMap<IdSignature, KlibDAGNodeImpl> = hashMapOf()

    // Index: KLIB -> imported signatures.
    private val nodeToImportedSignatures: MutableMap<KlibDAGNodeImpl, Set<IdSignature>> = hashMapOf()

    /**
     * The imported signatures which none of the libraries from [declaredSignatureToNode] declares.
     *
     * Note: Stdlib is not in [declaredSignatureToNode], so this set has all the signatures imported from stdlib as well.
     * See [lazyUnresolvedSignatures].
     */
    private val importedSignaturesWithoutDeclaringNode: MutableSet<IdSignature> = hashSetOf()

    /**
     * Signatures that are declared in more than one library, mapped to the libraries that declare them.
     *
     * Note 1: Each list holds at least two libraries. The libraries appear in the order in which they were indexed.
     * It may differ from the order in [KlibDAGBuilder.Parameters.libraries]: The roots are indexed before all other
     * libraries, and C-interop libraries that are not roots are indexed on demand.
     *
     * Note 2: This map does not take stdlib into account, so clashes between stdlib and other libraries go
     * undetected. This is a side effect of an optimization: we don't extract signatures from stdlib, as it is
     * known to be a dependency of every library. In practice, such clashes are unlikely, because the `kotlin`
     * and `kotlinx.cinterop` packages are reserved for stdlib: the compiler rejects sources in the `kotlin`
     * package, and the cinterop tool rejects bindings in either of them.
     */
    private val duplicatedSignatures: MutableMap<IdSignature, MutableList<KotlinLibrary>> = hashMapOf()

    /** The position of each library in [KlibDAGBuilder.Parameters.libraries], i.e., in the load order. */
    private val libraryToLoadOrderIndex: Map<KotlinLibrary, Int> by lazy {
        parameters.libraries.withIndex().associate { [index, library] -> library to index }
    }

    fun build(): KlibDAG {
        // Optimization: Stdlib is a dependency for each library. We don't need to extract signatures from it.
        stampStdlibNodeAsDependencyForEveryone()

        // Collect all libraries that need eager signature indices population.
        // Preserve the original order from Parameters.libraries.
        val librariesToPopulateSignatureIndices: List<KotlinLibrary> = buildList {
            addAll(rootsButStdlib)

            for (library in others) {
                // Note: populateContributedPackageIndexForLibrary is inexpensive, so keep it sequential.
                if (!populateContributedPackageIndexForLibrary(library)) {
                    // Fallback to expensive population of signature indices.
                    add(library)
                }
            }
        }

        // Extract signature indices for all these libraries in parallel as the signature extraction is an expensive operation.
        // Preserve the original order from Parameters.libraries.
        val librariesAndTheirExtractedSignatures: List<Pair<KotlinLibrary, ExtractedSignatures>> = runBlocking {
            librariesToPopulateSignatureIndices
                .map { library -> async(Dispatchers.Default) { library to library.extractTopLevelSignatures() } }
                .awaitAll()
        }

        // Now, merge the extraction result. Do it in a single thread.
        // Follow the original order from Parameters.libraries.
        for ([library, extractedSignatures] in librariesAndTheirExtractedSignatures) {
            populateSignatureIndicesForLibrary(dagUnderConstruction.getValue(library), extractedSignatures)
        }

        // Maintain the set of really used DAG nodes and their statuses.
        val usedNodes: LinkedHashMap<KlibDAGNodeImpl, State> = linkedMapOf()

        // Memoize stdlib as already processed node.
        stdlibNode?.let { usedNodes[it] = State.ALREADY_PROCESSED }

        // Schedule all roots to be processed.
        for (library in rootsButStdlib) {
            usedNodes[dagUnderConstruction.getValue(library)] = State.SCHEDULED_FOR_PROCESSING
        }

        fun KlibDAGNodeImpl.recordDependency(dependencyNode: KlibDAGNodeImpl) {
            // Make sure that the found node is in the set of used nodes.
            // If the found node is new, schedule it for processing on next iterations of the loop.
            usedNodes.putIfAbsent(dependencyNode, State.SCHEDULED_FOR_PROCESSING)

            // Record it as a dependency.
            nodes += dependencyNode
        }

        outer@ while (true) {
            // Fetch the last "used" node that has not been processed yet.
            // The last node in LinkedHashMap should be the latest added node, so this would help us to prevent O(n^2).
            val node: KlibDAGNodeImpl = usedNodes.entries.lastOrNull { it.value == State.SCHEDULED_FOR_PROCESSING }?.key ?: break@outer

            for (importedSignature in nodeToImportedSignatures.getValue(node)) {
                when (val dependencyNode: KlibDAGNodeImpl? = declaredSignatureToNode[importedSignature]) {
                    null -> {
                        /**
                         * No dependency found. This may happen due to several reasons:
                         * 1. [importedSignature] is a signature from stdlib, which is intentionally not indexed.
                         * 2. [importedSignature] is a signature of some declaration that is not available.
                         *    This is a legal situation that should be covered by the Partial Linkage engine.
                         * 3. [importedSignature] is a signature from one of non-root libraries, for which [nodeToImportedSignatures]
                         *    and [declaredSignatureToNode] indices have not been populated yet. But there should be a record in
                         *    [contributedPackageToNode] index.
                         *
                         * In practice, it makes sense to check here only case #3.
                         */
                        var isDependencyFound = false
                        val maybeDependencyNodes = contributedPackageToNode[importedSignature.packageFqName()]
                        if (!maybeDependencyNodes.isNullOrEmpty()) {
                            inner@ for (maybeDependencyNode in maybeDependencyNodes) {
                                if (!nodeToImportedSignatures.containsKey(maybeDependencyNode)) {
                                    // The indices were not populated earlier. Populate them now.
                                    val extractedSignatures = maybeDependencyNode.library.extractTopLevelSignatures()
                                    populateSignatureIndicesForLibrary(maybeDependencyNode, extractedSignatures)

                                    // And check if the searched signature is among signatures declared in this node.
                                    if (importedSignature in extractedSignatures.declaredSignatures) {
                                        node.recordDependency(maybeDependencyNode)
                                        isDependencyFound = true
                                        break@inner
                                    }
                                }
                            }
                        }
                        // Cases #1 and #2 are told apart only if somebody asks for [KlibDAG.unresolvedSignatures].
                        if (!isDependencyFound)
                            importedSignaturesWithoutDeclaringNode += importedSignature
                    }

                    else -> {
                        /** A dependency is found. */
                        node.recordDependency(dependencyNode)
                    }
                }
            }

            // Mark the node as processed.
            usedNodes[node] = State.ALREADY_PROCESSED
        }

        recordDependenciesBetweenLibrariesWithDuplicatedSignatures(usedNodes.keys)
        warnAboutDuplicatedSignatures()

        /**
         * Select only the subset of actually used nodes.
         * Note that the entries in [KlibDAG.dag] in the returned object follow the order of [KlibDAGBuilder.Parameters.libraries].
         */
        return KlibDAG(
            dagUnderConstruction.filterValues { it in usedNodes },
            lazyUnresolvedSignatures(),
            renderDuplicatedSignatures(),
            parameters.onError,
        )
    }

    /** See [KlibDAG.duplicatedSignatures]. */
    private fun renderDuplicatedSignatures() = duplicatedSignatures.entries.associate { [signature, libraries] ->
        // The libraries have been collected in the order of indexing, which is not always the load order.
        signature.render() to libraries.sortedBy(libraryToLoadOrderIndex::getValue).map { it.uniqueName }
    }

    /**
     * Picks out of [importedSignaturesWithoutDeclaringNode] the signatures which are really unresolved, dropping:
     * - The ones declared by stdlib. Extracting its signatures is the reason for doing all this on demand.
     * - The ones of the declarations the IR linker makes up by itself, see [isSynthesizedByAnyPlatformIrLinker]
     *   and [KlibDAGBuilder.Parameters.isSynthesizedByPlatformIrLinker].
     */
    private fun lazyUnresolvedSignatures(): Lazy<Set<String>> =
        importedSignaturesWithoutDeclaringNode.filterNot {
            it.isSynthesizedByAnyPlatformIrLinker() || parameters.isSynthesizedByPlatformIrLinker(it)
        }.let { candidates ->
            // Note: The result must not keep this builder alive, as it lives as long as the DAG does.
            val stdlibSignaturesExtractor = runIf(candidates.isNotEmpty()) { stdlib?.getSignatureExtractor() }
            lazy {
                val signaturesDeclaredInStdlib =
                    stdlibSignaturesExtractor?.extractOnlyTopLevelPublicSignatures()?.declaredSignatures.orEmpty()
                candidates.filterNot { it in signaturesDeclaredInStdlib }.mapTo(hashSetOf()) { it.render() }
            }
        }

    private fun stampStdlibNodeAsDependencyForEveryone() {
        if (stdlibNode != null) {
            for (node in dagUnderConstruction.values) {
                if (node != stdlibNode) node.nodes += stdlibNode
            }
        }
    }

    /**
     * Populates [contributedPackageToNode] index.
     *
     * This index is intended to speed up the process of DAG dependency building: Platform C-interop libraries
     * may potentially be excluded from the resulting DAG. We need to check if there are declarations from this
     * library that are used somewhere. First of all, before reading IR or metadata (which is expensive), we can
     * check which packages are contributed by this library.
     *
     * @return `true` only if the index has been actually populated. `false` otherwise.
     */
    private fun populateContributedPackageIndexForLibrary(library: KotlinLibrary): Boolean {
        if (!library.isCInteropLibrary()) return false // Not populated.

        val node = dagUnderConstruction.getValue(library)

        // Interop Klibs may declare only one package, and its FQ name is declared in the manifest.
        val contributedPackageName = library.packageFqName?.let(::FqName)
            ?: error("Interop klib ${library.path} does not contain an expected manifest property: $KLIB_PROPERTY_PACKAGE")

        contributedPackageToNode.getOrPut(contributedPackageName) { hashSetOf() } += node

        return true // Populated.
    }

    /**
     * Note: We are intentionally extracting only signatures of top-level declarations. It's an optimization.
     * We can always deduce the signature of a top-level class from a signature of any member or an inner/nested class.
     * In case there are numerous members or inner/nested classes, this helps us to reduce the amount of the computational work.
     */
    private fun KotlinLibrary.extractTopLevelSignatures(): ExtractedSignatures =
        getSignatureExtractor().extractOnlyTopLevelPublicSignatures()

    private fun KotlinLibrary.getSignatureExtractor(): IdSignaturesExtractor {
        val extractor = parameters.createSignaturesExtractor(this)
        @OptIn(InternalKlibDAGApi::class)
        return if (parameters.useSignatureIndices) IdSignaturesExtractorFromKlibWithIndices(this, extractor) else extractor
    }

    /**
     * Populates [declaredSignatureToNode] and [nodeToImportedSignatures] indices.
     */
    private fun populateSignatureIndicesForLibrary(node: KlibDAGNodeImpl, extractedSignatures: ExtractedSignatures) {
        for (signature in extractedSignatures.declaredSignatures) {
            val storedNode = declaredSignatureToNode.getOrPut(signature) { node }
            if (storedNode !== node) {
                /**
                 * The `signature` is declared in more than one library.
                 * Keep the first node ([storedNode]) in the index, but collect the fact of the clash to [duplicatedSignatures]
                 * so it can be later reported via a compiler diagnostic.
                 */
                duplicatedSignatures.getOrPut(signature) { mutableListOf(storedNode.library) } += node.library
            }
        }

        nodeToImportedSignatures[node] = extractedSignatures.importedSignatures
    }

    /**
     * For each pair of libraries that declare the same signature, make the library that goes later in
     * [KlibDAGBuilder.Parameters.libraries] depend on the library that goes earlier.
     *
     * Note: Only [usedNodes] are taken into account. A library that is not used by anyone should not get to the resulting DAG
     * only because it has a duplicated declaration.
     */
    private fun recordDependenciesBetweenLibrariesWithDuplicatedSignatures(usedNodes: Set<KlibDAGNodeImpl>) {
        if (duplicatedSignatures.isEmpty()) return

        // Typically, the same libraries share a lot of signatures. So, process each distinct list of libraries only once.
        for (libraries in duplicatedSignatures.values.toSet()) {
            val nodesInLoadOrder = libraries
                .sortedBy(libraryToLoadOrderIndex::getValue)
                .map(dagUnderConstruction::getValue)
                .filter { it in usedNodes }

            nodesInLoadOrder.forEachIndexed { index, node ->
                node.nodes += nodesInLoadOrder.subList(0, index)
            }
        }
    }

    private fun warnAboutDuplicatedSignatures() {
        if (duplicatedSignatures.isEmpty()) return

        duplicatedSignatures.entries
            .groupBy(keySelector = { it.value.map(KotlinLibrary::path) }, valueTransform = { it.key })
            .entries
            .sortedWith(Comparator { [leftLibraryPaths, _], [rightLibraryPaths, _] ->
                for (i in 0 until minOf(leftLibraryPaths.size, rightLibraryPaths.size)) {
                    leftLibraryPaths[i].compareTo(rightLibraryPaths[i]).let { if (it != 0) return@Comparator it }
                }
                leftLibraryPaths.size.compareTo(rightLibraryPaths.size)
            }).forEach { [libraryPaths: List<Path>, signatures: List<IdSignature>] ->
                val declarations = signatures.map(IdSignature::render).sorted()
                val displayedDeclarations = declarations.take(MAX_DECLARATIONS_IN_WARNING)
                val omittedDeclarationsCount = declarations.size - displayedDeclarations.size

                parameters.onWarning(
                    buildString {
                        append("Libraries ")
                        append(libraryPaths.joinWithAnd())
                        append(" declare ").append(declarations.size).append(" top-level declaration")
                        if (declarations.size != 1) append('s')
                        append(" with the same signature")
                        if (declarations.size != 1) append('s')
                        append(": ").append(displayedDeclarations.joinToString { "'$it'" })
                        if (omittedDeclarationsCount > 0) append(", ... (and $omittedDeclarationsCount more)")
                        append(". Declarations from ").append(libraryPaths.first())
                        append(" are used because it comes first in the load order; the duplicates from ")
                        append(libraryPaths.drop(1).joinWithAnd())
                        append(" are ignored. To avoid ambiguity, remove the duplicate libraries from the dependencies or make sure that the library with the intended declarations is listed first.")
                    }
                )
            }
    }

    private enum class State {
        SCHEDULED_FOR_PROCESSING,
        ALREADY_PROCESSED,
    }
}

private const val MAX_DECLARATIONS_IN_WARNING = 10

/**
 * Whether this is a signature of a declaration that no library declares, as it is synthesized by any platform's IR linker:
 * a function interface or a built-in operator, see [org.jetbrains.kotlin.backend.common.serialization.IrModuleDeserializerWithBuiltIns].
 */
private fun IdSignature.isSynthesizedByAnyPlatformIrLinker(): Boolean =
    checkIsFunctionInterface(this) || packageFqName() == IrBuiltIns.KOTLIN_INTERNAL_IR_FQN

private fun <T> List<T>.joinWithAnd(): String = when (size) {
    0 -> ""
    1 -> first().toString()
    else -> dropLast(1).joinToString(", ") + " and " + last().toString()
}

private class KlibDAGNodeImpl(override val library: KotlinLibrary) : KlibDAGNode {
    val nodes = hashSetOf<KlibDAGNodeImpl>()

    override val directDependencies: Set<KotlinLibrary> by softRefCached {
        nodes.mapTo(newHashSetWithExpectedSize(nodes.size)) { it.library }
    }

    override val allDependencies: Set<KotlinLibrary> by softRefCached {
        buildSet { for (node in nodes) node.collectDependencies(collector = this@buildSet) }
    }

    private fun collectDependencies(collector: MutableSet<KotlinLibrary>) {
        if (collector.add(library)) {
            for (node in nodes) node.collectDependencies(collector)
        }
    }
}

/**
 * Aggregate the collection of [KotlinLibrary] by their canonical path throwing exception if there are duplicates.
 */
private fun Collection<KotlinLibrary>.associateByCanonicalPathPreventingDuplicates(): Map<Path, KotlinLibrary> {
    val librariesByCanonicalPath = hashMapOf<Path, KotlinLibrary>()

    for (library in this) {
        // Prevention of occasional duplicates.
        when (val duplicate = librariesByCanonicalPath[library.canonicalPath]) {
            null -> librariesByCanonicalPath[library.canonicalPath] = library
            else -> error(
                """
                    Duplicated libraries found:
                    - $library
                    - $duplicate
                """.trimIndent()
            )
        }
    }

    return librariesByCanonicalPath
}

/**
 * Associate each [KotlinLibrary] with a fresh instance of [KlibDAGNodeImpl].
 *
 * Important:
 * - The order of libraries in this list is preserved in the resulting map.
 * - The declared return type is [Map], which by itself does not imply any specific order of elements.
 *   [Map] is used only because it is read-only and thus guards the returned collection from unintentional modification.
 */
private fun List<KotlinLibrary>.associateWithKlibDAGNode(): Map<KotlinLibrary, KlibDAGNodeImpl> = associateWith(::KlibDAGNodeImpl)

/**
 * A library's position in the load order, i.e. its index in the load-ordered list of a [KlibDAG]'s libraries.
 * Only an alias. Used to keep the index-based bookkeeping of [KlibDAG.librariesReverseTopoSorted] readable.
 */
private typealias LibraryIndex = Int
