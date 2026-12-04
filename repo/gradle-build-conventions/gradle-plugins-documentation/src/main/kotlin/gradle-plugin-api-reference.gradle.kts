import gradle.publishGradlePluginsJavadoc
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.dokka.gradle.engine.plugins.DokkaHtmlPluginParameters

plugins {
    `java-base`
}

if (kotlinBuildProperties.publishGradlePluginsJavadoc) plugins.apply("org.jetbrains.dokka")

// Dokka v2 renders module pages in the aggregated projects' own 'dokkaGenerateModuleHtml' tasks using their
// own Dokka configuration, so the kotlinlang template must be configured in these projects as well,
// not only in the aggregator (see the 'gradle-plugins-documentation' convention).
// The template is applied only when it is present on disk: TeamCity downloads it to
// 'build/api-reference/templates' in the kotlinlang.org "pages" builds before the Gradle step.
// Otherwise (publish builds and javadoc jars) the default Dokka template is used.
plugins.withId("org.jetbrains.dokka") {
    val kotlinlangTemplates = rootProject.file("build/api-reference/templates")
    if (kotlinlangTemplates.isDirectory) {
        extensions.configure<DokkaExtension>("dokka") {
            pluginsConfiguration.withType<DokkaHtmlPluginParameters>().configureEach {
                templatesDir.set(kotlinlangTemplates)
            }
        }
    }
}

extensions.create<PluginApiReferenceExtension>("pluginApiReference", project)
