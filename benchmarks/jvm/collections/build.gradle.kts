import kotlinx.benchmark.gradle.benchmark

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    alias(libs.plugins.kotlinx.benchmark)
}

dependencies {
    testImplementation(kotlinStdlib())
    testImplementation(libs.kotlinx.benchmark.runtime)
}

sourceSets {
    "main" { none() }
    "test" { projectDefault() }
}

benchmark {
    configurations {
        named("main") {
            providers.gradleProperty("include").orNull?.let { include(it) }

            iterationTime = 1
            iterationTimeUnit = "sec"
            providers.gradleProperty("warmups").orNull?.toInt()?.let {
                warmups = it
            }
            providers.gradleProperty("iterations").orNull?.toInt()?.let {
                iterations = it
            }
            advanced("jvmForks", 3)
        }
    }
    targets {
        register("test")
    }
}
