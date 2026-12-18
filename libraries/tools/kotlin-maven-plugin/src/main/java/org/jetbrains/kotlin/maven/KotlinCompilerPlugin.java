/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.apache.maven.model.Dependency;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.jetbrains.kotlin.maven.Util.getBooleanProperty;

enum KotlinCompilerPlugin {
    ALL_OPEN("all-open", "allOpen", "org.jetbrains.kotlin.allopen", mojo -> mojo.allOpen, "kotlin-allopen-compiler-plugin-embeddable"),
    SPRING("spring", "spring", "org.jetbrains.kotlin.allopen", mojo -> mojo.spring, "kotlin-allopen-compiler-plugin-embeddable"),
    NO_ARG("no-arg", "noArg", "org.jetbrains.kotlin.noarg", mojo -> mojo.noArg, "kotlin-noarg-compiler-plugin-embeddable"),
    JPA("jpa", "jpa", "org.jetbrains.kotlin.noarg", mojo -> mojo.jpa, "kotlin-noarg-compiler-plugin-embeddable", "kotlin-allopen-compiler-plugin-embeddable"),
    DATAFRAME("kotlin-dataframe", "dataframe", "org.jetbrains.kotlin.dataframe", mojo -> mojo.dataframe, "kotlin-dataframe-compiler-plugin-embeddable"),
    LOMBOK("lombok", "lombok", "org.jetbrains.kotlin.lombok", mojo -> mojo.lombok, "kotlin-lombok-compiler-plugin-embeddable"),
    POWER_ASSERT("power-assert", "powerAssert", "org.jetbrains.kotlin.powerassert", mojo -> mojo.powerAssert, "kotlin-power-assert-compiler-plugin-embeddable"),
    SAM_WITH_RECEIVER("sam-with-receiver", "samWithReceiver", "org.jetbrains.kotlin.samWithReceiver", mojo -> mojo.samWithReceiver, "kotlin-sam-with-receiver-compiler-plugin-embeddable"),
    SERIALIZATION("kotlinx-serialization", "serialization", "org.jetbrains.kotlinx.serialization", mojo -> mojo.serialization, "kotlin-serialization-compiler-plugin-embeddable");

    private static final String KOTLIN_GROUP_ID = "org.jetbrains.kotlin";

    /**
     * Before this enum, these Kotlin compiler plugins were applied through the KotlinMavenPluginExtension mechanism. If we see such a class
     * in the PlexusContainer, that means we have loaded a plugin with an unaligned version that used the KotlinMavenPluginExtension.
     */
    private static final Set<String> LEGACY_EXTENSIONS = new HashSet<>(Arrays.asList(
            "org.jetbrains.kotlin.test.KotlinAllOpenMavenPluginExtension",
            "org.jetbrains.kotlin.test.KotlinSpringMavenPluginExtension",
            "org.jetbrains.kotlin.test.KotlinNoArgMavenPluginExtension",
            "org.jetbrains.kotlin.test.KotlinJpaMavenPluginExtension",
            "org.jetbrains.kotlin.test.KotlinDataFrameMavenPluginExtension",
            "org.jetbrains.kotlin.lombok.KotlinLombokMavenPluginExtension",
            "org.jetbrains.kotlin.powerassert.KotlinPowerAssertMavenPluginExtension",
            "org.jetbrains.kotlin.test.KotlinSamWithReceiverMavenPluginExtension",
            "org.jetbrains.kotlin.test.KotlinSerializationMavenPlugin"
    ));

    /**
     * Enable automatic provisioning of compiler plugin dependencies.
     */
    private static final String ENABLE_COMPILER_PLUGIN_DEPENDENCY_INJECTION = "kotlin.enable.compiler.plugin.dependency.injection";
    private static boolean isCompilerPluginDependencyInjectionEnabled(MavenProject project) {
        return getBooleanProperty(project, ENABLE_COMPILER_PLUGIN_DEPENDENCY_INJECTION, true);
    }

    /**
     * The Maven coordinates of the Spring Boot plugin, whose presence in the build infers the bundled
     * spring and jpa compiler plugins.
     */
    private static final String SPRING_BOOT_MAVEN_PLUGIN_GROUP_ID = "org.springframework.boot";
    private static final String SPRING_BOOT_MAVEN_PLUGIN_ARTIFACT_ID = "spring-boot-maven-plugin";

    final String pluginName;
    private final Set<String> artifactIds;
    final String compilerPluginId;

    /**
     * The name of the plugin configuration tag that enables this plugin and configures it through a settings
     * bean, e.g. {@code <allOpen>}.
     */
    final String dslTagName;

    final Function<KotlinCompileMojoBase, CompilerPluginSettings> settingsGetter;

    KotlinCompilerPlugin(
            String pluginName,
            String dslTagName,
            String compilerPluginId,
            Function<KotlinCompileMojoBase, CompilerPluginSettings> settingsGetter,
            String... artifactIds
    ) {
        this.pluginName = pluginName;
        this.dslTagName = dslTagName;
        this.compilerPluginId = compilerPluginId;
        this.settingsGetter = settingsGetter;
        this.artifactIds = new LinkedHashSet<>(Arrays.asList(artifactIds));
    }

    static final Map<String, KotlinCompilerPlugin>
            kotlinCompilerPluginByName = Arrays.stream(values()).collect(Collectors.toMap((plugin) -> plugin.pluginName, (plugin) -> plugin));

    private static final Map<String, KotlinCompilerPlugin>
            kotlinCompilerPluginByDslTagName = Arrays.stream(values()).collect(Collectors.toMap((plugin) -> plugin.dslTagName, (plugin) -> plugin));

    /**
     * Names of the compiler plugins enabled through the settings DSL: a tag named after the plugin
     * (e.g. {@code <allOpen/>}) present in the given plugin or mojo configuration enables the plugin, and the
     * tag's children populate its settings bean. An empty tag enables the plugin with its default options.
     */
    static Stream<String> dslConfiguredPluginNames(@Nullable Object configuration) {
        if (!(configuration instanceof Xpp3Dom)) return Stream.empty();

        return Arrays.stream(((Xpp3Dom) configuration).getChildren())
                .map(Xpp3Dom::getName)
                .map(kotlinCompilerPluginByDslTagName::get)
                .filter(Objects::nonNull)
                .map(plugin -> plugin.pluginName);
    }

    static boolean isLegacyExtensionWithUnalignedVersion(String className) {
        return LEGACY_EXTENSIONS.contains(className);
    }

    /**
     * Names of the compiler plugins inferred from the other plugins in the build (KT-92496): when the Spring
     * Boot plugin is present, the bundled spring and jpa plugins are applied as if they were enabled through
     * the settings DSL tags ({@code <spring/>} and {@code <jpa/>}), simplifying the Spring Boot onboarding
     * case.
     * <p>
     * Inferred names are merged into the explicitly configured ones; an explicitly configured plugin takes
     * precedence over an inferred name.
     */
    static List<String> inferredPluginNames(MavenProject project) {
        if (!hasSpringBootPlugin(project)) {
            return Collections.emptyList();
        }
        return Arrays.asList(SPRING.pluginName, JPA.pluginName);
    }

    private static boolean hasSpringBootPlugin(MavenProject project) {
        return project.getBuildPlugins().stream().anyMatch(plugin ->
                SPRING_BOOT_MAVEN_PLUGIN_GROUP_ID.equals(plugin.getGroupId())
                        && SPRING_BOOT_MAVEN_PLUGIN_ARTIFACT_ID.equals(plugin.getArtifactId()));
    }

    List<PluginOption> presetOptions() {
        switch (this) {
            case SPRING:
                return Collections.singletonList(preset("spring"));
            case JPA:
                return Arrays.asList(preset("jpa"), ALL_OPEN.preset("jpa"));
            default:
                return Collections.emptyList();
        }
    }

    private PluginOption preset(String value) {
        return new PluginOption(pluginName, compilerPluginId, "preset", value);
    }

    static void injectBuiltinCompilerPluginDependencies(MavenProject project, List<Dependency> dependencies, Stream<String> compilerPlugins, String version) {
        if (!isCompilerPluginDependencyInjectionEnabled(project)) return;

        List<String> builtinArtifactIds = compilerPlugins
                .map(kotlinCompilerPluginByName::get)
                .filter(Objects::nonNull)
                .flatMap(plugin -> plugin.artifactIds.stream())
                .distinct()
                .collect(Collectors.toList());
        for (String artifactId : builtinArtifactIds) {
            Dependency dependency = new Dependency();
            dependency.setGroupId(KOTLIN_GROUP_ID);
            dependency.setArtifactId(artifactId);
            dependency.setVersion(version);

            // Don't inject our dependency if an explicit dependency is specified in the <dependencies> block
            if (dependencies.stream().noneMatch(existing -> dependency.getManagementKey().equals(existing.getManagementKey()))) {
                dependencies.add(dependency);
            }
        }
    }
}
