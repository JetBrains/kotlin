plugins {
    kotlin("multiplatform")
}

repositories {
    mavenCentral()
    mavenLocal()
}

// Read at configuration time, so that a different value forces a configuration cache miss
providers.gradleProperty("ccKey").orNull

abstract class ProduceStaticLibTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourceFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun produce() {
        outputFile.get().asFile.writeText(sourceFile.get().asFile.readText())
    }
}

abstract class CreateDefFileTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val originalDef: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val archiveFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val archive = archiveFile.get().asFile
        outputFile.get().asFile.writeText(
            originalDef.get().asFile.readText() +
                    "\nlibraryPaths=\"${archive.parentFile.invariantSeparatorsPath}\"\nstaticLibraries=${archive.name}\n"
        )
    }
}

val produceStaticLib = tasks.register<ProduceStaticLibTask>("produceStaticLib") {
    sourceFile.set(layout.projectDirectory.file("libSource.txt"))
    outputFile.set(layout.buildDirectory.file("native/libsample.a"))
}

val createDefFile = tasks.register<CreateDefFileTask>("createDefFile") {
    originalDef.set(layout.projectDirectory.file("src/nativeInterop/cinterop/sample.def"))
    archiveFile.set(produceStaticLib.flatMap { it.outputFile })
    outputFile.set(layout.buildDirectory.file("cinterop/sample.def"))
}

kotlin {
    <SingleNativeTarget>("native") {
        compilations.getByName("main") {
            cinterops.register("sample") {
                definitionFile.set(createDefFile.flatMap { it.outputFile })
                includeDirs(layout.projectDirectory.dir("src/nativeInterop/cinterop"))
            }
        }
    }
}
