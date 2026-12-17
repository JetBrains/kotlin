import org.gradle.kotlin.dsl.support.serviceOf

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("multiplatform")
    id("binaryen-configuration")
    id("nodejs-configuration")
    id("d8-configuration")
}

kotlin {
    jvm()

    val buildFeatures = serviceOf<BuildFeatures>()
    wasmJs {
        if (!buildFeatures.isolatedProjects.active.get()) {
            browser()
            nodejs()
            d8()
        }
    }

    sourceSets {
        getByName("commonMain") {
            dependencies {
                api(kotlinStdlib())
                api(project(":core:language.syntax"))
            }
            kotlin {
                srcDir("common/src")
            }
        }
    }
}
