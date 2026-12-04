/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.apache.maven.model.Dependency;
import org.apache.maven.project.MavenProject;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.jetbrains.kotlin.maven.Util.getBooleanProperty;

enum KotlinCompilerPlugin {
    ALL_OPEN("all-open", "org.jetbrains.kotlin.allopen", "kotlin-allopen-compiler-plugin-embeddable"),
    SPRING("spring", "org.jetbrains.kotlin.allopen", "kotlin-allopen-compiler-plugin-embeddable"),
    NO_ARG("no-arg", "org.jetbrains.kotlin.noarg", "kotlin-noarg-compiler-plugin-embeddable"),
    JPA("jpa", "org.jetbrains.kotlin.noarg", "kotlin-noarg-compiler-plugin-embeddable", "kotlin-allopen-compiler-plugin-embeddable"),
    DATAFRAME("kotlin-dataframe", "org.jetbrains.kotlin.dataframe", "kotlin-dataframe-compiler-plugin-embeddable"),
    LOMBOK("lombok", "org.jetbrains.kotlin.lombok", "kotlin-lombok-compiler-plugin-embeddable"),
    POWER_ASSERT("power-assert", "org.jetbrains.kotlin.powerassert", "kotlin-power-assert-compiler-plugin-embeddable"),
    SAM_WITH_RECEIVER("sam-with-receiver", "org.jetbrains.kotlin.samWithReceiver", "kotlin-sam-with-receiver-compiler-plugin-embeddable"),
    SERIALIZATION("kotlinx-serialization", "org.jetbrains.kotlinx.serialization", "kotlin-serialization-compiler-plugin-embeddable");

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

    final String pluginName;
    private final Set<String> artifactIds;
    final String compilerPluginId;

    KotlinCompilerPlugin(String pluginName, String compilerPluginId, String... artifactIds) {
        this.pluginName = pluginName;
        this.compilerPluginId = compilerPluginId;
        this.artifactIds = new LinkedHashSet<>(Arrays.asList(artifactIds));
    }

    static final Map<String, KotlinCompilerPlugin>
            kotlinCompilerPluginByName = Arrays.stream(values()).collect(Collectors.toMap((plugin) -> plugin.pluginName, (plugin) -> plugin));

    static boolean isLegacyExtensionWithUnalignedVersion(String className) {
        return LEGACY_EXTENSIONS.contains(className);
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
