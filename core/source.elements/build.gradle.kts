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

    wasmJs {
        browser()
        nodejs()
        d8()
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
