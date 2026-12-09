plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("generated-sources")
    id("require-explicit-types")
}

dependencies {
    api(project(":compiler:frontend.common"))
    api(project(":core:compiler.common"))
    api(project(":compiler:fir:cones"))

    // TODO: Remove the usages of `FirElement.psi` and `FirElement.realPsi` in the scope of KT-57097
    implementation(project(":compiler:frontend.common-psi"))

    if (kotlinBuildProperties.isInIdeaSync.get()) {
        compileOnly(project("tree-generator")) // Provided, so that IDEA can recognize references to this module in KDoc.
    }

    // Necessary only to store bound PsiElement inside FirElement
    compileOnly(intellijCore())
}

sourceSets {
    "main" { projectDefault() }
}

kotlin {
    compilerOptions.optIn.addAll(
        listOf(
            "org.jetbrains.kotlin.fir.symbols.SymbolInternals",
            "org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess",
            "org.jetbrains.kotlin.types.model.K2Only",
        )
    )
}

generatedSourcesTask(
    taskName = "generateTree",
    generatorProject = ":compiler:fir:tree:tree-generator",
    generatorMainClass = "org.jetbrains.kotlin.fir.tree.generator.MainKt",
)
