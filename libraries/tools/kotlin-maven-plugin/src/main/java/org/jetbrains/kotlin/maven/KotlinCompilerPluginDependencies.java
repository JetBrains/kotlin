/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.apache.maven.model.Dependency;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class KotlinCompilerPluginDependencies {
    static final String ALL_OPEN = "all-open";

    private static final String KOTLIN_GROUP_ID = "org.jetbrains.kotlin";

    private KotlinCompilerPluginDependencies() {
    }

    static Set<String> artifactIds(Stream<String> compilerPlugins) {
        return compilerPlugins.filter(Objects::nonNull)
                .map(KotlinCompilerPluginDependencies::artifactId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String artifactId(String compilerPlugin) {
        switch (compilerPlugin) {
            case ALL_OPEN:
            case "spring":
                return "kotlin-maven-allopen";
            case "no-arg":
            case "jpa":
                return "kotlin-maven-noarg";
            case "kotlinx-serialization":
                return "kotlin-maven-serialization";
            case "kotlin-dataframe":
                return "kotlin-maven-dataframe";
            case "lombok":
            case "power-assert":
            case "sam-with-receiver":
                return "kotlin-maven-" + compilerPlugin;
            default:
                return null; // ???
        }
    }

    static void addMissing(List<Dependency> dependencies, Set<String> artifactIds, String version) {
        for (String artifactId : artifactIds) {
            // Version???
            if (dependencies.stream().anyMatch(dependency ->
                    KOTLIN_GROUP_ID.equals(dependency.getGroupId()) && artifactId.equals(dependency.getArtifactId()))) {
                continue;
            }

            Dependency dependency = new Dependency();
            dependency.setGroupId(KOTLIN_GROUP_ID);
            dependency.setArtifactId(artifactId);
            dependency.setVersion(version);
            dependencies.add(dependency);
        }
    }
}
