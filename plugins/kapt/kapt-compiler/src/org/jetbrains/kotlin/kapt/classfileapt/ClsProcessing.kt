/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.kapt.base.KaptOptions
import org.jetbrains.kotlin.kapt.base.util.KaptLogger
import org.jetbrains.kotlin.kapt.base.util.info
import java.io.*
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.zip.ZipFile
import javax.annotation.processing.*
import javax.lang.model.SourceVersion
import javax.lang.model.element.*
import javax.lang.model.util.Elements
import javax.lang.model.util.Types
import javax.tools.Diagnostic
import javax.tools.FileObject
import javax.tools.JavaFileManager
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.StandardLocation

/**
 * Runs annotation processors over a model of the stub task's classfiles and of the classfiles of the dependencies, without stubs and
 * without javac. Copied from FIR KAPT2's `AptRunner`. Java sources of the module are not modeled. The sources generated in a round are
 * entered into the model as javac enters them for the next round ([ClsGeneratedSources]): their classes are its root elements.
 */
internal class ClsRunner(
    private val options: KaptOptions,
    private val logger: KaptLogger,
    private val env: ClsEnv,
    analysis: ClsIncremental?,
) {
    private val types = ClsTypes(env)
    private val elements = ClsElementUtils(env, types)
    private val aptMessager = ClsMessager(logger)
    private val aptFiler = ClsFiler(options)
    private val generatedSources = ClsGeneratedSources(env, elements, analysis)

    private val processingEnv =
        ClsProcessingEnvironment(options.processingOptions, aptMessager, aptFiler, elements, types, sourceVersion(options))

    /**
     * Runs [processors] with [rootElements] and the classes of the generated [sources], which an incremental run reprocesses, as the first
     * round's root elements. Returns `false` if a processor reported an error.
     */
    fun run(processors: List<Processor>, rootElements: List<Element>, sources: List<File>): Boolean {
        for (processor in processors) processor.init(processingEnv)
        val supported = processors.associateWith { processor -> processor.supportedAnnotationTypes.map { pattern(it) } }
        val called = LinkedHashSet<Processor>()

        val reprocessed = generatedSources.enter(sources, emptyList(), aptMessager)
        // Processors may not create javac's initial inputs again: the generated sources an incremental run reprocesses and the classes in
        // them, the generated classes it loads by name (`JavacFiler.checkNameAndExistence`, `checkFileReopening`).
        val binaryRoots = rootElements.filterIsInstance<ClsTypeElement>().filter { !it.isSource }
        val classfiles = binaryRoots.map { File(options.classesOutputDir, it.node.name + ".class") }.filter { it.isFile }
        fun typesIn(element: Element): List<String> = when (element) {
            is PackageElement -> listOf("${element.qualifiedName}.package-info")
            else -> listOf((element as TypeElement).qualifiedName.toString()) +
                    element.enclosedElements.filterIsInstance<TypeElement>().flatMap(::typesIn)
        }
        aptFiler.addInitialInputs(sources + classfiles, reprocessed.flatMap(::typesIn) + binaryRoots.map { it.qualifiedName.toString() })
        var roots: Set<Element> = (rootElements + reprocessed).toSet()
        var round = 1
        while (true) {
            // javac's rounds before the last raise no error: an error ends them (`doProcessing`).
            val roundEnv = ClsRoundEnvironment(elements, roots, processingOver = false, errorRaised = false)
            // `discoverAndRunProcs`: the annotations present by qualified name, the last of the error classes of one name; without any,
            // `*` processors still match. Once all are claimed, only the processors called in earlier rounds run (`runContributingProcs`).
            // A processor gets them in the order of javac's hash map of `module/name` keys, which some write their files in.
            val present = roundEnv.index.keys
            val unmatched = HashMap<String, TypeElement?>(present.size)
            for (annotation in present) unmatched[key(annotation)] = annotation
            if (unmatched.isEmpty()) unmatched[""] = null
            for (processor in processors) {
                val patterns = supported.getValue(processor)
                val matched = unmatched.keys.filterTo(LinkedHashSet()) { name -> patterns.any { it(name) } }
                if (matched.isEmpty() && processor !in called) continue
                called += processor
                if (processor.process(matched.mapNotNullTo(LinkedHashSet()) { unmatched[it] }, roundEnv)) unmatched.keys -= matched
            }
            val sources = aptFiler.takeGeneratedSources()
            val classes = aptFiler.takeGeneratedClasses()
            logger.info { "Classfile annotation processing: round $round generated ${sources.size} sources, ${classes.size} classes" }
            if (sources.isEmpty() && classes.isEmpty()) break
            // javac enters them for the next round also after an error, which then is the last one.
            roots = generatedSources.enter(sources, classes, aptMessager).toSet()
            if (aptMessager.errorRaised || ++round > MAX_ROUNDS) break
        }

        val lastRound = ClsRoundEnvironment(elements, emptySet(), processingOver = true, errorRaised = aptMessager.errorRaised)
        for (processor in called) processor.process(emptySet(), lastRound)
        aptFiler.takeGeneratedSources()
        aptFiler.takeGeneratedClasses()
        // The errors javac reports for what it could not resolve in the stubs it parsed and in the generated sources, which fail KAPT3.
        val parsed = rootElements.filterIsInstance<ClsTypeElement>().filter { it.isSource } + generatedSources.topLevelClasses
        for (error in env.correctedTypes.javacErrors(parsed.distinct())) aptMessager.printMessage(Diagnostic.Kind.ERROR, error)
        return !aptMessager.errorRaised
    }

    /** javac's key of an annotation (`discoverAndRunProcs`): from source 9 on, its module and `/` before its name. */
    private fun key(annotation: TypeElement): String {
        val name = annotation.qualifiedName.toString()
        return if (processingEnv.sourceVersion.ordinal < 9) name else moduleOf(annotation) + "/" + name
    }

    private val modulesByPackage = HashMap<String, String>()

    /**
     * The module name of [element] (`Elements.getModuleOf`): for a class of the JDK, its module in the running JDK's image, which KAPT3's
     * javac compiles against, `--release` or not; else the unnamed module's, empty.
     */
    private fun moduleOf(element: TypeElement): String {
        val type = element as? ClsTypeElement ?: return ""
        if (type.isSource || type.bytes == null || type.packageName.isEmpty()) return ""
        return modulesByPackage.getOrPut(type.packageName) {
            try {
                val modules = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/packages", type.packageName)
                if (!Files.isDirectory(modules)) ""
                else Files.newDirectoryStream(modules).use { it.firstOrNull()?.fileName?.toString() ?: "" }
            } catch (_: Exception) {
                ""
            }
        }
    }

    /** javac's `importStringToPattern` over a [key]: `*`, `pkg.*` or a name, in any module, or in the one before a `/`. */
    private fun pattern(supported: String): (String) -> Boolean {
        if (supported == "*") return { _ -> true }
        val module = supported.substringBefore('/', "").takeIf { '/' in supported }?.let { "$it/" }
        val name = supported.substringAfter('/')
        val matches: (String) -> Boolean = if (name.endsWith(".*")) {
            val prefix = name.removeSuffix("*")
            ({ it.startsWith(prefix) && it.length > prefix.length })
        } else {
            { it == name }
        }
        return { key -> (module == null || key.substringBefore('/', "") + "/" == module) && matches(key.substringAfter('/')) }
    }

    private companion object {
        const val MAX_ROUNDS = 100
    }
}

/**
 * javac's source option if the javac options give it, else the latest version. KAPT3 puts the options into javac's as they are, and javac's
 * `Source` reads only the option's primary name (`Options.get(SOURCE)`): `--source` from javac 12 on, `-source` before; the other spelling
 * and `--release` are left unread.
 */
private fun sourceVersion(options: KaptOptions): SourceVersion {
    val key = if (ClsEnv.JAVAC_VERSION >= 12) "--source" else "-source"
    val value = options.javacOptions[key] ?: return SourceVersion.latestSupported()
    val number = value.removePrefix("1.").toIntOrNull() ?: return SourceVersion.latestSupported()
    return SourceVersion.values().firstOrNull { it.name == "RELEASE_$number" } ?: SourceVersion.latestSupported()
}

/** A named class: processors print the class of their environment, MapStruct as the compiler that generated the code. */
internal class ClsProcessingEnvironment(
    private val options: Map<String, String>,
    private val messager: Messager,
    private val filer: Filer,
    private val elements: Elements,
    private val types: Types,
    private val sourceVersion: SourceVersion,
) : ProcessingEnvironment {
    override fun getOptions(): Map<String, String> = options
    override fun getMessager(): Messager = messager
    override fun getFiler(): Filer = filer
    override fun getElementUtils(): Elements = elements
    override fun getTypeUtils(): Types = types
    override fun getSourceVersion(): SourceVersion = sourceVersion
    override fun getLocale(): Locale = Locale.getDefault()
}

internal class ClsRoundEnvironment(
    private val elements: ClsElementUtils,
    private val roots: Set<Element>,
    private val processingOver: Boolean,
    private val errorRaised: Boolean,
) : RoundEnvironment {
    /** Annotation type to the root elements, and the elements inside them, that it annotates. */
    val index: Map<TypeElement, Set<Element>> by lazy {
        val result = LinkedHashMap<TypeElement, MutableSet<Element>>()
        fun add(element: Element) {
            for (mirror in element.annotationMirrors) {
                val type = mirror.annotationType.asElement() as TypeElement
                result.getOrPut(type) { LinkedHashSet() } += element
            }
        }
        fun scan(element: Element) {
            add(element)
            when (element) {
                is TypeElement -> {
                    element.typeParameters.forEach(::add)
                    element.enclosedElements.forEach(::scan)
                }
                is ExecutableElement -> {
                    element.typeParameters.forEach(::add)
                    element.parameters.forEach(::add)
                }
            }
        }
        roots.forEach(::scan)
        addInherited(result)
        result
    }

    private fun addInherited(result: MutableMap<TypeElement, MutableSet<Element>>) {
        val inherited = result.keys.filter { annotation ->
            annotation.annotationMirrors.any {
                (it.annotationType.asElement() as TypeElement).qualifiedName.contentEquals("java.lang.annotation.Inherited")
            }
        }
        if (inherited.isEmpty()) return
        for (root in roots.filterIsInstance<TypeElement>()) {
            for (mirror in elements.getAllAnnotationMirrors(root)) {
                val type = mirror.annotationType.asElement() as TypeElement
                if (type in inherited) result.getOrPut(type) { LinkedHashSet() } += root
            }
        }
    }

    override fun processingOver(): Boolean = processingOver
    override fun errorRaised(): Boolean = errorRaised
    override fun getRootElements(): Set<Element> = roots
    override fun getElementsAnnotatedWith(a: TypeElement): Set<Element> = index[a].orEmpty()

    override fun getElementsAnnotatedWith(a: Class<out Annotation>): Set<Element> {
        val type = elements.getTypeElement(a.canonicalName) ?: return emptySet()
        return getElementsAnnotatedWith(type)
    }
}

internal class ClsMessager(private val logger: KaptLogger) : Messager {
    var errorRaised = false
        private set

    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence): Unit = printMessage(kind, msg, null, null, null)
    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence, e: Element?): Unit = printMessage(kind, msg, e, null, null)
    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence, e: Element?, a: AnnotationMirror?): Unit =
        printMessage(kind, msg, e, a, null)

    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence, e: Element?, a: AnnotationMirror?, v: AnnotationValue?) {
        val text = if (e != null) "$e: $msg" else msg.toString()
        when (kind) {
            Diagnostic.Kind.ERROR -> {
                errorRaised = true
                logger.error(text)
            }
            Diagnostic.Kind.WARNING, Diagnostic.Kind.MANDATORY_WARNING -> logger.warn(text)
            else -> logger.info(text)
        }
    }
}

internal class ClsFiler(private val options: KaptOptions) : Filer {
    private val created = HashSet<String>()
    private val createdTypes = HashSet<String>()
    private val initialInputs = HashSet<String>()
    private val initialTypes = HashSet<String>()
    private val generatedSources = mutableListOf<File>()
    private val generatedClasses = mutableListOf<File>()

    fun takeGeneratedSources(): List<File> = generatedSources.toList().also { generatedSources.clear() }

    fun takeGeneratedClasses(): List<File> = generatedClasses.toList().also { generatedClasses.clear() }

    /** javac's initial inputs ([files], `initialInputs`) and the types in them or loaded by name ([types], `initialClassNames`). */
    fun addInitialInputs(files: Collection<File>, types: Collection<String>) {
        files.mapTo(initialInputs) { it.canonicalPath }
        initialTypes += types
    }

    override fun createSourceFile(name: CharSequence, vararg originatingElements: Element?): JavaFileObject =
        typeFile(options.sourcesOutputDir, name, ".java", isSource = true)
            .let { ClsFileObject(it, JavaFileObject.Kind.SOURCE) { generatedSources += it } }

    override fun createClassFile(name: CharSequence, vararg originatingElements: Element?): JavaFileObject =
        typeFile(options.classesOutputDir, name, ".class", isSource = false)
            .let { ClsFileObject(it, JavaFileObject.Kind.CLASS) { generatedClasses += it } }

    private fun typeFile(root: File, name: CharSequence, extension: String, isSource: Boolean): File {
        val typeName = name.toString().substringAfter('/')
        checkNameAndExistence(typeName, isSource)
        val file = File(root, typeName.replace('.', '/') + extension)
        register(file)
        createdTypes += typeName
        return file
    }

    /** `JavacFiler.checkNameAndExistence`: a valid name of a type that this run neither created nor has as an initial input. */
    private fun checkNameAndExistence(typeName: String, allowUnnamedPackageInfo: Boolean) {
        val isPackageInfo = if ('.' !in typeName) allowUnnamedPackageInfo && typeName == "package-info"
        else SourceVersion.isName(typeName.substringBeforeLast('.')) && typeName.substringAfterLast('.') == "package-info"
        if (!SourceVersion.isName(typeName) && !isPackageInfo) throw FilerException("Illegal name $typeName")
        if (typeName in createdTypes || typeName in initialTypes) throw FilerException("Attempt to recreate a file for type $typeName")
    }

    override fun createResource(
        location: JavaFileManager.Location, moduleAndPkg: CharSequence, relativeName: CharSequence, vararg originatingElements: Element?,
    ): FileObject {
        val file = resourceFile(location, moduleAndPkg, relativeName)
        register(file)
        return ClsFileObject(file, JavaFileObject.Kind.OTHER) {}
    }

    /** As `JavacFiler.getResource`: an output location's file whether it exists or not, else the first one on the location's path. */
    override fun getResource(location: JavaFileManager.Location, moduleAndPkg: CharSequence, relativeName: CharSequence): FileObject {
        if (location.isOutputLocation || location.name == "KOTLIN_GENERATED") {
            val file = resourceFile(location, moduleAndPkg, relativeName)
            if (file.canonicalPath in created) throw FilerException("Attempt to reopen a file for path ${file.path}")
            return pathResource(file.toPath())
        }
        val pkg = moduleAndPkg.toString().substringAfter('/')
        val path = if (pkg.isEmpty()) relativeName.toString() else pkg.replace('.', '/') + "/" + relativeName
        return inputResource(location, path) ?: throw FileNotFoundException(if (pkg.isEmpty()) path else "$pkg/$relativeName")
    }

    /** The resource [path] on the path of [location], as KAPT3's javac has it (`KaptContext`); a location it does not set has none. */
    private fun inputResource(location: JavaFileManager.Location, path: String): FileObject? {
        val roots = when (location) {
            StandardLocation.CLASS_PATH -> options.compileClasspath
            StandardLocation.ANNOTATION_PROCESSOR_PATH -> options.processingClasspath
            StandardLocation.SOURCE_PATH -> (options.javacOptions["-sourcepath"] ?: options.javacOptions["--source-path"])
                ?.split(File.pathSeparatorChar)?.map(::File).orEmpty()
            StandardLocation.PLATFORM_CLASS_PATH -> return platformResource(path)
            else -> return null
        }
        for (root in roots) {
            if (root.isDirectory) {
                val file = File(root, path)
                if (file.isFile) return pathResource(file.toPath())
            } else if (root.isFile) {
                val [bytes, time] = ZipFile(root).use { zip ->
                    val entry = zip.getEntry(path)?.takeIf { !it.isDirectory } ?: return@use null
                    zip.getInputStream(entry).use { it.readBytes() } to entry.time
                } ?: continue
                return ClsInputFileObject("$root($path)", URI.create("jar:${root.toPath().toUri()}!/$path"), { bytes }, { time })
            }
        }
        return null
    }

    /** A resource of the running JDK's image, where javac finds the platform classes. */
    private fun platformResource(path: String): FileObject? {
        val pkg = path.substringBeforeLast('/', "").replace('/', '.').takeIf { it.isNotEmpty() } ?: return null
        val jrt = try {
            FileSystems.getFileSystem(URI.create("jrt:/"))
        } catch (_: Exception) {
            return null
        }
        val modules = jrt.getPath("/packages", pkg)
        if (!Files.isDirectory(modules)) return null
        val file = Files.newDirectoryStream(modules).use { stream ->
            stream.map { jrt.getPath("/modules", it.fileName.toString(), path) }.firstOrNull { Files.isRegularFile(it) }
        }
        return file?.let(::pathResource)
    }

    private fun pathResource(path: Path): FileObject = ClsInputFileObject(
        path.toString(), path.toUri(), { Files.readAllBytes(path) },
        { if (Files.exists(path)) Files.getLastModifiedTime(path).toMillis() else 0 },
    )

    private fun resourceFile(location: JavaFileManager.Location, moduleAndPkg: CharSequence, relativeName: CharSequence): File {
        val root = when (location) {
            StandardLocation.SOURCE_OUTPUT -> options.sourcesOutputDir
            StandardLocation.CLASS_OUTPUT -> options.classesOutputDir
            else -> options.getKotlinGeneratedSourcesDirectory()?.takeIf { location.name == "KOTLIN_GENERATED" }
                ?: throw IllegalArgumentException("Unsupported location: $location")
        }
        val pkg = moduleAndPkg.toString().substringAfter('/').replace('.', '/')
        return if (pkg.isEmpty()) File(root, relativeName.toString()) else File(File(root, pkg), relativeName.toString())
    }

    private fun register(file: File) {
        val path = file.canonicalPath
        if (path in initialInputs || !created.add(path)) throw FilerException("Attempt to reopen a file for path ${file.path}")
    }
}

/** A file a processor writes; [onClose] runs once it is written, when javac's Filer takes it for the next round (`closeFileObject`). */
private class ClsFileObject(
    private val file: File,
    kind: JavaFileObject.Kind,
    private val onClose: () -> Unit,
) : SimpleJavaFileObject(file.toPath().toUri(), kind) {
    override fun getName(): String = file.path

    override fun openOutputStream(): OutputStream {
        file.parentFile.mkdirs()
        return object : FilterOutputStream(BufferedOutputStream(FileOutputStream(file))) {
            private var closed = false

            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)

            override fun close() {
                if (closed) return
                closed = true
                super.close()
                onClose()
            }
        }
    }

    override fun openWriter(): Writer = OutputStreamWriter(openOutputStream(), Charsets.UTF_8)
    override fun openInputStream(): InputStream = BufferedInputStream(FileInputStream(file))
    override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = file.readText()
    override fun getLastModified(): Long = file.lastModified()
    override fun delete(): Boolean = file.delete()
}

/**
 * A file a processor reads through [ClsFiler.getResource]; not for writing, as javac's `FilerInputFileObject`. A [FileObject], not a
 * `SimpleJavaFileObject`, which rejects the `jar:` URI of a jar entry.
 */
private class ClsInputFileObject(
    private val name: String,
    private val uri: URI,
    private val content: () -> ByteArray,
    private val lastModified: () -> Long,
) : FileObject {
    override fun toUri(): URI = uri
    override fun getName(): String = name
    override fun openInputStream(): InputStream = ByteArrayInputStream(content())
    override fun openReader(ignoreEncodingErrors: Boolean): Reader = InputStreamReader(openInputStream(), Charsets.UTF_8)
    override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = String(content(), Charsets.UTF_8)
    override fun getLastModified(): Long = lastModified()
    override fun openOutputStream(): OutputStream = throw IllegalStateException("FileObject was not opened for writing.")
    override fun openWriter(): Writer = throw IllegalStateException("FileObject was not opened for writing.")
    override fun delete(): Boolean = false
    override fun toString(): String = name
}
