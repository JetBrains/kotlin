plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
    id("test-inputs-check")
}

dependencies {
    api(project(":core:util.runtime"))
    api(project(":core:names"))
    api(project(":core:language.model"))
    api(project(":core:language.targets"))
    api(kotlinStdlib())
    api(project(":kotlin-annotations-jvm"))
    testImplementation(kotlin("test-junit5"))
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

projectTests {
    testTask()
}
