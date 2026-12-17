/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.maven.kapt;

import org.apache.maven.artifact.handler.manager.ArtifactHandlerManager;
import org.apache.maven.artifact.resolver.ResolutionErrorHandler;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.compiler.DependencyCoordinate;
import org.apache.maven.plugins.annotations.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.cli.common.CLICompiler;
import org.jetbrains.kotlin.cli.common.ExitCode;
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments;
import org.jetbrains.kotlin.cli.common.messages.MessageCollector;
import org.jetbrains.kotlin.maven.K2JVMCompileMojo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.util.*;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

import static org.jetbrains.kotlin.maven.Util.joinArrays;
import static org.jetbrains.kotlin.maven.kapt.AnnotationProcessingManager.*;

/**
 * @noinspection UnusedDeclaration
 */
@Mojo(name = "kapt", defaultPhase = LifecyclePhase.PROCESS_RESOURCES, requiresDependencyResolution = ResolutionScope.COMPILE)
public class KaptJVMCompilerMojo extends K2JVMCompileMojo {
    private static final String ANNOTATION_PROCESSOR_SERVICE_FILE = "META-INF/services/javax.annotation.processing.Processor";

    @Parameter
    private String[] annotationProcessors;

    @Parameter
    private List<DependencyCoordinate> annotationProcessorPaths;

    @Parameter
    private String aptMode = "stubsAndApt";

    @Parameter
    private boolean useLightAnalysis = true;

    @Parameter
    private boolean correctErrorTypes = false;

    @Parameter
    private boolean mapDiagnosticLocations = false;

    private enum StubGenerationScheme {
        // NOTE: these values are intentionally lowercase
        jtree,
        direct,
    }

    /**
     * Selects how kapt generates Java stubs.
     * {@code direct} (the default) generates Java text directly.
     * {@code jtree} is the historical scheme that uses javac AST and will be deprecated eventually.
     */
    @Parameter(property = "kapt.stub.generation.scheme", defaultValue = "direct")
    private StubGenerationScheme stubGenerationScheme;

    /**
     * Number of threads writing the generated Java stubs; {@code 1} (the default) writes them sequentially.
     * Only used with the {@code direct} stub generation scheme; with {@code jtree} kapt warns and writes sequentially.
     *
     * Can be configured as:
     * - Mojo parameter: {@code <stubWriterThreads>4</stubWriterThreads>}
     * - Maven property: {@code -Dkapt.stub.writer.threads=4}
     */
    @Parameter(property = "kapt.stub.writer.threads", defaultValue = "1")
    private int stubWriterThreads;

    /**
     * Skip function body resolution during stub generation:
     * {@code <headerMode>true</headerMode>} or {@code -Dkapt.header.mode=true}.
     */
    @Parameter(property = "kapt.header.mode", defaultValue = "false")
    private boolean headerMode;

    @Parameter
    private List<String> annotationProcessorArgs;

    @Parameter
    private List<String> javacOptions;

    /**
     * Use the compile classpath for annotation processor discovery in addition to {@code annotationProcessorPaths}.
     * If unset, this option is not passed to kapt; for the current kapt version, the default is {@code true}.
     *
     * Can be configured as:
     * - Mojo parameter: {@code <includeCompileClasspath>true|false</includeCompileClasspath>}
     * - Maven property: {@code -Dkapt.include.compile.classpath=true|false}
     *
     * Note that the discovery from the compile classpath is deprecated; prefer declaring processors in
     * {@code <annotationProcessorPaths>} and setting this option to {@code false}.
     */
    @Parameter(property = "kapt.include.compile.classpath")
    private Boolean includeCompileClasspath;

    // Components for AnnotationProcessingManager

    @Component
    private ArtifactHandlerManager artifactHandlerManager;

    @Component
    private ResolutionErrorHandler resolutionErrorHandler;

    private AnnotationProcessingManager.ResolvedArtifacts cachedResolvedArtifacts;

    private AnnotationProcessingManager.ResolvedArtifacts resolveAnnotationProcessors() throws MojoExecutionException {
        if (cachedResolvedArtifacts != null) {
            return cachedResolvedArtifacts;
        }

        AnnotationProcessingManager.ResolvedArtifacts resolvedArtifacts;
        try {
            AnnotationProcessingManager cachedAnnotationProcessingManager = new AnnotationProcessingManager(
                    artifactHandlerManager, session, project, system, resolutionErrorHandler);
            resolvedArtifacts = cachedAnnotationProcessingManager.resolveAnnotationProcessors(annotationProcessorPaths);
        } catch (Exception e) {
            throw new MojoExecutionException("Error while processing kapt options", e);
        }
        cachedResolvedArtifacts = resolvedArtifacts;
        return resolvedArtifacts;
    }

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        checkAnnotationProcessorClasspath();
        if (shouldSkipAnnotationProcessing()) {
            getLog().info("Skipping kapt: no annotation processors to run");
            dropStaleAnnotationProcessingOutputs();
            return;
        }

        super.execute();
    }

    private void dropStaleAnnotationProcessingOutputs() {
        String sourceSetName = getSourceSetName();
        deleteRecursivelySafe(getGeneratedSourcesDirectory(project, sourceSetName));
        deleteRecursivelySafe(getGeneratedKotlinSourcesDirectory(project, sourceSetName));
        deleteRecursivelySafe(getStubsDirectory(project, sourceSetName));
    }

    private boolean shouldSkipAnnotationProcessing() {
        // "stubs"-only mode generates Java stubs without running annotation processing, so it always
        // has work to do; an unknown aptMode is left to the compiler to report
        if (!"stubsAndApt".equals(aptMode) && !"apt".equals(aptMode)) return false;

        // Kapt skips all annotation processing when the annotation processor classpath is empty:
        // neither compile-classpath discovery nor explicit <annotationProcessors> run on top of
        // an empty <annotationProcessorPaths>, so there is nothing to do. See KT-92572.
        return annotationProcessorPaths == null || annotationProcessorPaths.isEmpty();
    }

    @NotNull
    private List<KaptOption> getKaptOptions(
            @NotNull K2JVMCompilerArguments arguments,
            @NotNull AnnotationProcessingManager.ResolvedArtifacts resolvedArtifacts
    ) {
        List<KaptOption> options = new ArrayList<>();

        options.add(new KaptOption("aptMode", aptMode));
        options.add(new KaptOption("useLightAnalysis", useLightAnalysis));
        options.add(new KaptOption("correctErrorTypes", correctErrorTypes));
        options.add(new KaptOption("mapDiagnosticLocations", mapDiagnosticLocations));
        options.add(new KaptOption("stubGenerationScheme", stubGenerationScheme.name()));
        options.add(new KaptOption("processors", annotationProcessors));

        if (stubWriterThreads < 1) {
            // Warn and fall back rather than failing later in the compiler, and name the parameter the user set.
            getLog().warn(
                    "Option <stubWriterThreads> (-Dkapt.stub.writer.threads) was set to an invalid value: "
                            + stubWriterThreads + ". Using default value 1 instead.");
        } else if (stubWriterThreads != 1) {
            options.add(new KaptOption("stubWriterThreads", String.valueOf(stubWriterThreads)));
        }

        if (headerMode) {
            options.add(new KaptOption("headerMode", true));
        }

        if (includeCompileClasspath != null) {
            options.add(new KaptOption("includeCompileClasspath", includeCompileClasspath));
        }

        if (arguments.getVerbose()) {
            options.add(new KaptOption("verbose", true));
        }

        for (String entry : resolvedArtifacts.annotationProcessingClasspath) {
            options.add(new KaptOption("apclasspath", entry));
        }

        String sourceSetName = getSourceSetName();
        File sourcesDirectory = getGeneratedSourcesDirectory(project, sourceSetName);
        File kotlinSourcesDirectory = getGeneratedKotlinSourcesDirectory(project, sourceSetName);
        File classesDirectory = getGeneratedClassesDirectory(project, sourceSetName);
        File stubsDirectory = getStubsDirectory(project, sourceSetName);

        addKaptSourcesDirectory(sourcesDirectory.getPath());
        addKaptSourcesDirectory(kotlinSourcesDirectory.getPath());

        mkdirsSafe(classesDirectory);
        mkdirsSafe(stubsDirectory);
        mkdirsSafe(kotlinSourcesDirectory);

        options.add(new KaptOption("sources", sourcesDirectory.getAbsolutePath()));
        options.add(new KaptOption("classes", classesDirectory.getAbsolutePath()));
        options.add(new KaptOption("stubs", stubsDirectory.getAbsolutePath()));

        options.add(new KaptOption("javacArguments", encodeOptionList(parseOptionList(javacOptions))));

        Map<String, String> allApOptions = parseOptionList(annotationProcessorArgs);
        allApOptions.put("kapt.kotlin.generated", kotlinSourcesDirectory.getAbsolutePath());
        options.add(new KaptOption("apoptions", encodeOptionList(allApOptions)));

        return options;
    }

    @NotNull
    @Override
    protected ExitCode execCompiler(
            CLICompiler<K2JVMCompilerArguments> compiler,
            MessageCollector messageCollector,
            K2JVMCompilerArguments arguments,
            List<File> sourceRoots
    ) throws MojoExecutionException {
        // Annotation processing can't run incrementally so we need to clear the directory for our stubs and generated sources
        // TODO separate directories for the generated class files, and recreate the generated classfile dir also
        String sourceSetName = getSourceSetName();
        recreateDirectorySafe(getGeneratedSourcesDirectory(project, sourceSetName));
        recreateDirectorySafe(getStubsDirectory(project, sourceSetName));
        recreateDirectorySafe(getGeneratedKotlinSourcesDirectory(project, sourceSetName));

        return super.execCompiler(compiler, messageCollector, arguments, sourceRoots);
    }

    @Override
    protected List<String> getSourceFilePaths() {
        File generatedSourcesDirectory = getGeneratedSourcesDirectory(project, getSourceSetName());
        File generatedKotlinSourcesDirectory = getGeneratedKotlinSourcesDirectory(project, getSourceSetName());

        return super.getSourceFilePaths()
                .stream()
                .filter(path -> {
                    File pathFile = new File(path);
                    return !pathFile.equals(generatedSourcesDirectory)
                            && !pathFile.equals(generatedKotlinSourcesDirectory);
                })
                .collect(Collectors.toList());
    }

    @Override
    protected List<String> getClasspath() {
        File compileTargetDirectory = new File(this.output);

        // TODO it seems for me that the target directory should not be in the compile classpath
        // We filter out it here, but it's definitely a work-around.
        return super.getClasspath()
                .stream()
                .filter(path -> !new File(path).equals(compileTargetDirectory))
                .collect(Collectors.toList());
    }

    protected void addKaptSourcesDirectory(@NotNull String path) {
        project.addCompileSourceRoot(path);
    }

    @Override
    protected void configureSpecificCompilerArguments(@NotNull K2JVMCompilerArguments arguments, @NotNull List<File> sourceRoots) throws MojoExecutionException {
        super.configureSpecificCompilerArguments(arguments, sourceRoots);

        AnnotationProcessingManager.ResolvedArtifacts resolvedArtifacts = resolveAnnotationProcessors();

        String[] kaptOptions = renderKaptOptions(getKaptOptions(arguments, resolvedArtifacts));
        arguments.setPluginOptions(joinArrays(arguments.getPluginOptions(), kaptOptions));

        String jdkToolsJarPath = getJdkToolsJarPath();
        arguments.setPluginClasspaths(
                joinArrays(
                        arguments.getPluginClasspaths(),
                        (jdkToolsJarPath == null)
                                ? new String[]{resolvedArtifacts.kaptCompilerPluginArtifact}
                                : new String[]{jdkToolsJarPath, resolvedArtifacts.kaptCompilerPluginArtifact}
                )
        );
    }

    private void checkAnnotationProcessorClasspath() throws MojoExecutionException {
        // Same deprecation warning as in Gradle plugin, see KaptTask.checkAnnotationProcessorClasspath()
        // But for Maven do not show it if the option is explicitly set to *any* value
        if (includeCompileClasspath != null) return;

        AnnotationProcessingManager.ResolvedArtifacts resolvedArtifacts = resolveAnnotationProcessors();
        Set<File> kaptClasspath = resolvedArtifacts.annotationProcessingClasspath.stream()
                .map(KaptJVMCompilerMojo::normalizeFile)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<File> processorsAbsentInKaptClasspath = getClasspath().stream()
                .map(KaptJVMCompilerMojo::normalizeFile)
                .filter(this::hasAnnotationProcessors)
                .filter(file -> !kaptClasspath.contains(file))
                .collect(Collectors.toList());

        if (processorsAbsentInKaptClasspath.isEmpty()) return;

        if (getLog().isInfoEnabled()) {
            getLog().warn(
                    "Annotation processors discovery from compile classpath is deprecated."
                            + "\nSet 'kapt.include.compile.classpath=false' to disable discovery."
                            + "\nThe following files, containing annotation processors, are not present in KAPT classpath:\n"
                            + processorsAbsentInKaptClasspath.stream()
                            .map(file -> "  '" + file + "'")
                            .collect(Collectors.joining("\n"))
                            + "\nAdd corresponding dependencies to the <annotationProcessorPaths> section of the kapt configuration."
            );
        } else {
            getLog().warn(
                    "Annotation processors discovery from compile classpath is deprecated."
                            + "\nSet 'kapt.include.compile.classpath=false' to disable discovery."
                            + "\nRun the build with '--info' for more details."
            );
        }
    }

    @NotNull
    private static File normalizeFile(@NotNull String path) {
        return new File(path).getAbsoluteFile().toPath().normalize().toFile();
    }

    private boolean hasAnnotationProcessors(@NotNull File file) {
        if (file.isDirectory()) {
            return new File(file, ANNOTATION_PROCESSOR_SERVICE_FILE).isFile();
        }

        if (file.isFile() && file.getName().endsWith(".jar")) {
            try (JarFile jarFile = new JarFile(file)) {
                return jarFile.getEntry(ANNOTATION_PROCESSOR_SERVICE_FILE) != null;
            } catch (IOException e) {
                getLog().debug("Unable to inspect " + file + " for annotation processors", e);
            }
        }

        return false;
    }

    @Nullable
    private String getJdkToolsJarPath() {
        String javaHomePath = System.getProperty("java.home");
        if (javaHomePath == null || javaHomePath.isEmpty()) {
            getLog().warn("Can't determine Java home, 'java.home' property does not exist");
            return null;
        }

        String jdkStringVersion = System.getProperty("java.specification.version");
        if (jdkStringVersion == null) return null;
        int jdkVersion;
        try {
            jdkVersion = Integer.parseInt(jdkStringVersion);
        } catch (NumberFormatException e) {
            // we got 1.8 or 1.6
            jdkVersion = 0;
        }
        if (jdkVersion >= 9) return null;

        File javaHome = new File(javaHomePath);
        File toolsJar = new File(javaHome, "lib/tools.jar");
        if (toolsJar.exists()) {
            return toolsJar.getAbsolutePath();
        }

        // We might be inside jre.
        if (javaHome.getName().equals("jre")) {
            toolsJar = new File(javaHome.getParent(), "lib/tools.jar");
            if (toolsJar.exists()) {
                return toolsJar.getAbsolutePath();
            }
        }

        getLog().debug(toolsJar.getAbsolutePath() + " does not exist");
        getLog().warn("'tools.jar' was not found, kapt may work unreliably");
        return null;
    }

    @NotNull
    private String[] renderKaptOptions(@NotNull List<KaptOption> options) {
        String[] result = new String[options.size()];
        int i = 0;
        for (KaptOption option : options) {
            result[i++] = option.toString();
        }
        return result;
    }

    @Override
    protected boolean isIncremental() {
        return false;
    }

    private void mkdirsSafe(@NotNull File directory) {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            getLog().warn("Unable to create directory " + directory);
        }
    }

    private void deleteRecursivelySafe(@NotNull File file) {
        if (!file.exists()) {
            return;
        }

        if (file.isDirectory()) {
            File[] children = file.listFiles();

            if (children != null) {
                for (File child : children) {
                    deleteRecursivelySafe(child);
                }
            }
        }

        if (!file.delete()) {
            getLog().warn("Unable to delete file " + file);
        }
    }

    private void recreateDirectorySafe(@NotNull File file) {
        if (file.exists()) {
            deleteRecursivelySafe(file);
        }
        mkdirsSafe(file);
    }

    private static Map<String, String> parseOptionList(@Nullable List<String> rawOptions) {
        Map<String, String> map = new LinkedHashMap<>();

        if (rawOptions == null) {
            return map;
        }

        for (String option : rawOptions) {
            if (option.isEmpty()) {
                continue;
            }

            int equalsIndex = option.indexOf("=");
            if (equalsIndex < 0) {
                map.put(option, "");
            } else {
                map.put(option.substring(0, equalsIndex).trim(), option.substring(equalsIndex + 1).trim());
            }
        }

        return map;
    }

    private static String encodeOptionList(Map<String, String> options) {
        try (ByteArrayOutputStream os = new ByteArrayOutputStream()) {
            @SuppressWarnings("IOResourceOpenedButNotSafelyClosed")
            ObjectOutputStream oos = new ObjectOutputStream(os);

            oos.writeInt(options.size());
            for (Map.Entry<String, String> entry : options.entrySet()) {
                oos.writeUTF(entry.getKey());
                oos.writeUTF(entry.getValue());
            }

            oos.flush();
            return Base64.getEncoder().encodeToString(os.toByteArray());
        } catch (IOException e) {
            // Should not occur
            throw new RuntimeException(e);
        }
    }
}
