import org.jetbrains.kotlin.build.androidlint.BaseAndroidLintTask
import org.jetbrains.kotlin.build.androidlint.AndroidLintExtension
import org.jetbrains.kotlin.build.androidlint.AndroidLintTask
import org.jetbrains.kotlin.build.androidlint.UpdateAndroidLintBaselineTask

plugins {
    `java-base`
}

val versionCatalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun Configuration.javaRuntimeJars() {
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

val lintDependencies = configurations.dependencyScope("androidLint")
val lintClasspathConfiguration = configurations.resolvable("androidLintClasspath") {
    extendsFrom(lintDependencies)
    javaRuntimeJars()
}

val lintChecksDependencies = configurations.dependencyScope("androidLintChecks")
val lintChecksClasspathConfiguration = configurations.resolvable("androidLintChecksClasspath") {
    extendsFrom(lintChecksDependencies)
    javaRuntimeJars()
}

dependencies {
    add(lintDependencies.name, versionCatalog.findLibrary("android-lint-gradle").get())
    add(lintChecksDependencies.name, versionCatalog.findLibrary("androidx-lint-gradle").get())
}

val androidLintExtension = extensions.create<AndroidLintExtension>("gradleAndroidLint").apply {
    sourceSetNames.convention(listOf("common", "main"))
    baselineFile.convention(layout.projectDirectory.file("lint-baseline.xml"))
    javaSourceLevel.convention(DEFAULT_JVM_TARGET.majorVersion.toString()) // could we infer it?
}

val lintSourceSets: Provider<List<SourceSet>> = androidLintExtension.sourceSetNames.map { names ->
    val allSourceSets = the<SourceSetContainer>()
    names.map { allSourceSets.getByName(it) }
}

fun BaseAndroidLintTask.configureCommon(workDirectoryName: String) {
    group = LifecycleBasePlugin.VERIFICATION_GROUP

    lintClasspath.from(lintClasspathConfiguration)
    lintChecks.from(lintChecksClasspathConfiguration)

    sources.from(lintSourceSets.map { sets ->
        sets.map { it.allSource.sourceDirectories - it.resources.sourceDirectories }
    })
    val classDirectories = lintSourceSets.map { sets -> files(sets.map { it.output.classesDirs }) }
    classOutputs.from(classDirectories)
    compileClasspath.from(lintSourceSets.zip(classDirectories) { sets, ownClasses ->
        // Own classes are passed to lint as sources' outputs, not as libraries
        sets.last().compileClasspath - ownClasses
    })
    dependsOn(lintSourceSets.map { sets -> sets.map { it.classesTaskName } })
    dependsOn(lintSourceSets.map { it.last().compileClasspath })

    projectDirectory.set(layout.projectDirectory)
    javaSourceLevel.set(androidLintExtension.javaSourceLevel)
    javaLauncher.set(getToolchainLauncherFor(JdkMajorVersion.JDK_17_0))
    configFile.set(androidLintExtension.configFile)
    modelDirectory.set(layout.buildDirectory.dir("android-lint/$workDirectoryName/model"))
    reportsDirectory.set(layout.buildDirectory.dir("reports/android-lint/$workDirectoryName"))
}

val androidLint = tasks.register<AndroidLintTask>("androidLint") {
    description = "Runs Android Lint on the module sources."
    configureCommon("check")
    baselineFile.set(androidLintExtension.baselineFile.filter { it.asFile.exists() })
}

tasks.register<UpdateAndroidLintBaselineTask>("updateAndroidLintBaseline") {
    description = "Re-generates the Android Lint baseline from the current state of the module sources."
    configureCommon("update-baseline")
    baselineFile.set(androidLintExtension.baselineFile)
}

tasks.named("check") {
    dependsOn(androidLint)
}
