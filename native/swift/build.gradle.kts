plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

tasks.register("sirAllTests") {
    dependsOn(
        taskByPath(":native:swift:swift-export-standalone:test"),
        taskByPath(":native:swift:swift-export-standalone-integration-tests:simple:test"),
        taskByPath(":native:swift:swift-export-standalone-integration-tests:external:test"),
        taskByPath(":native:swift:swift-export-standalone-integration-tests:coroutines:test"),
        taskByPath(":native:swift:swift-export-ide:test"),
        taskByPath(":native:swift:sir-printer:test"),
        taskByPath(":native:swift:sir-light-classes:check"),
    )
}
