/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.apache.maven.repository.RepositorySystem;
import org.codehaus.plexus.PlexusContainer;
import org.codehaus.plexus.component.repository.exception.ComponentLookupException;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.ArtifactTypeRegistry;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.resolution.DependencyRequest;
import org.eclipse.aether.resolution.DependencyResolutionException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.cli.common.CLICompiler;
import org.jetbrains.kotlin.cli.common.ExitCode;
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments;
import org.jetbrains.kotlin.cli.common.messages.MessageCollector;
import org.jetbrains.kotlin.com.google.common.base.Joiner;
import org.jetbrains.kotlin.com.intellij.openapi.diagnostic.Logger;
import org.jetbrains.kotlin.com.intellij.openapi.util.io.FileUtil;
import org.jetbrains.kotlin.com.intellij.util.ArrayUtil;
import org.jetbrains.kotlin.config.KotlinCompilerVersion;
import org.jetbrains.kotlin.config.Services;

import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.jetbrains.kotlin.maven.MavenToolingDiagnostic.ReportingFrequency.ONCE_PER_PROJECT;
import static org.jetbrains.kotlin.maven.Util.joinArrays;

public abstract class KotlinCompileMojoBase<A extends CommonCompilerArguments> extends AbstractMojo {
    @Component
    private PlexusContainer container;

    @Component
    private MojoExecution mojoExecution;

    @Component
    private org.eclipse.aether.RepositorySystem repositorySystem;

    @Component
    protected RepositorySystem system;

    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    protected MavenSession session;

    /**
     * The source directories containing the sources to be compiled.
     */
    @Parameter
    private List<String> sourceDirs;

    /**
     * A list of kotlin compiler plugins to be applied.
     */
    @Parameter
    private List<String> compilerPlugins;

    /**
     * A list of plugin options in format (pluginId):(parameter)=(value)
     */
    @Parameter
    private List<String> pluginOptions;

    /**
     * Settings of the all-open compiler plugin; the presence of the <allOpen> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.AllOpenSettings allOpen;

    /**
     * Settings of the all-open Spring preset; the presence of the <spring> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.SpringSettings spring;

    /**
     * Settings of the no-arg compiler plugin; the presence of the <noArg> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.NoArgSettings noArg;

    /**
     * Settings of the no-arg and all-open JPA presets; the presence of the <jpa> tag enables the plugins.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.JpaSettings jpa;

    /**
     * Settings of the sam-with-receiver compiler plugin; the presence of the <samWithReceiver> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.SamWithReceiverSettings samWithReceiver;

    /**
     * Settings of the Lombok compiler plugin; the presence of the <lombok> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.LombokSettings lombok;

    /**
     * Settings of the power-assert compiler plugin; the presence of the <powerAssert> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.PowerAssertSettings powerAssert;

    /**
     * Settings of the kotlinx.serialization compiler plugin; the presence of the <serialization> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.SerializationSettings serialization;

    /**
     * Settings of the Kotlin DataFrame compiler plugin; the presence of the <dataframe> tag enables the plugin.
     */
    @Parameter
    @Nullable
    CompilerPluginSettings.DataFrameSettings dataframe;

    protected List<String> getSourceFilePaths() {
        List<String> sourceFilePaths = new ArrayList<>();
        if (sourceDirs != null && !sourceDirs.isEmpty()) sourceFilePaths.addAll(sourceDirs);
        sourceFilePaths.addAll(project.getCompileSourceRoots());

        return sourceFilePaths.stream().map(path -> new File(path).toPath().normalize().toString())
                .distinct().collect(Collectors.toList());
    }

    @NotNull
    private List<File> getSourceDirs() {
        List<String> sources = getSourceFilePaths();
        List<File> result = new ArrayList<>(sources.size());

        for (String source : sources) {
            addSourceRoots(result, source);
        }

        return result;
    }

    private void addSourceRoots(List<File> result, String source) {
        File f = new File(source);
        if (f.isAbsolute()) {
            result.add(f);
        } else {
            result.add(new File(project.getBasedir(), source));
        }
    }

    /**
     * Suppress all warnings.
     */
    @Parameter(defaultValue = "false")
    public boolean nowarn;

    @Parameter(defaultValue = "${project}", required = true, readonly = true)
    public MavenProject project;

    /**
     * The directory for compiled classes.
     */
    @Parameter(defaultValue = "${project.build.outputDirectory}", required = true, readonly = true)
    public String output;

    /**
     * The directory for compiled tests classes.
     */
    @Parameter(defaultValue = "${project.build.testOutputDirectory}", required = true, readonly = true)
    public String testOutput;

    /**
     * Kotlin compilation module, as alternative to source files or folders.
     */
    @Parameter(readonly = true)
    @Deprecated
    public String module;

    /**
     * Kotlin compilation module, as alternative to source files or folders (for tests).
     */
    @Parameter(readonly = true)
    @Deprecated
    public String testModule;


    @Parameter(property = "kotlin.compiler.languageVersion")
    protected String languageVersion;


    @Parameter(property = "kotlin.compiler.apiVersion")
    protected String apiVersion;

    /**
     * possible values are: enable, error, warn
     */
    @Parameter(property = "kotlin.compiler.experimental.coroutines")
    @Nullable
    protected String experimentalCoroutines;

    /**
     * Additional command line arguments for Kotlin compiler.
     */
    @Parameter
    public List<String> args;

    private final static Pattern OPTION_PATTERN = Pattern.compile("([^:]+):([^=]+)=(.*)");

    static {
        if (System.getProperty("kotlin.compiler.X.enable.idea.logger") != null) {
            Logger.setFactory(IdeaCoreLoggerFactory.class);
        }
    }

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        getLog().debug("Kotlin version " + KotlinCompilerVersion.VERSION +
                " (JRE " + System.getProperty("java.runtime.version") + ")");

        if (!hasKotlinFilesInSources()) {
            getLog().info("No sources to compile");
            return;
        }

        reportConfigurationDiagnostics();

        A arguments = createCompilerArguments();
        CLICompiler<A> compiler = createCompiler();

        List<File> sourceRoots = getSourceRoots();

        configureCompilerArguments(arguments, compiler, sourceRoots);
        printCompilerArgumentsIfDebugEnabled(arguments, compiler);

        MavenPluginLogMessageCollector messageCollector = new MavenPluginLogMessageCollector(getLog());

        ExitCode exitCode = execCompiler(compiler, messageCollector, arguments, sourceRoots);

        if (exitCode != ExitCode.OK) {
            messageCollector.throwKotlinCompilerException();
        }
    }

    private void reportConfigurationDiagnostics() throws MojoExecutionException {
        List<String> legacyWrapperDependencies = mojoExecution.getPlugin().getDependencies().stream()
                .filter(KotlinCompilerPlugin::isLegacyWrapperDependency)
                .map(dependency -> dependency.getGroupId() + ":" + dependency.getArtifactId() + ":" + dependency.getVersion())
                .collect(Collectors.toList());
        if (!legacyWrapperDependencies.isEmpty()) {
            MavenToolingDiagnostics.redundantKotlinMavenPluginDependencies(legacyWrapperDependencies)
                    .report(ONCE_PER_PROJECT, session, project, getLog());
        }

        LegacyCompilerPluginsMigration migration = LegacyCompilerPluginsMigration.create(
                compilerPlugins, pluginOptions, project != null ? project.getBasedir() : null
        );
        if (migration.hasMigratablePlugins()) {
            MavenToolingDiagnostics.legacyCompilerPluginsConfiguration(migration.migratedPluginNames())
                    .report(ONCE_PER_PROJECT, session, project, getLog());
            MavenToolingDiagnostics.compilerPluginsSettingsDslMigration(migration).report(ONCE_PER_PROJECT, session, project, getLog());
        }
    }

    @NotNull
    protected ExitCode execCompiler(
            CLICompiler<A> compiler,
            MessageCollector messageCollector,
            A arguments,
            List<File> sourceRoots
    ) throws MojoExecutionException {
        ArrayList<String> freeArgs = new ArrayList<>(arguments.getFreeArgs());
        for (File sourceRoot : sourceRoots) {
            freeArgs.add(sourceRoot.getPath());
        }
        arguments.setFreeArgs(freeArgs);
        return compiler.exec(messageCollector, Services.EMPTY, arguments);
    }

    private boolean hasKotlinFilesInSources() throws MojoExecutionException {
        for (File root : getSourceDirs()) {
            if (root.exists()) {
                boolean sourcesExists =
                        !FileUtil.processFilesRecursively(root, file -> !file.getName().endsWith(".kt") && !file.getName().endsWith(".kts"));
                if (sourcesExists) return true;
            }
        }

        return false;
    }

    private void printCompilerArgumentsIfDebugEnabled(@NotNull A arguments, @NotNull CLICompiler<A> compiler) {
        if (getLog().isDebugEnabled()) {
            getLog().debug("Invoking compiler " + compiler + " with arguments:");
            try {
                Field[] fields = arguments.getClass().getFields();
                for (Field f : fields) {
                    Object value = f.get(arguments);

                    String valueString;
                    if (value instanceof Object[]) {
                        valueString = Arrays.deepToString((Object[]) value);
                    } else if (value != null) {
                        valueString = String.valueOf(value);
                    } else {
                        valueString = "(null)";
                    }

                    getLog().debug(f.getName() + "=" + valueString);
                }
                getLog().debug("End of arguments");
            } catch (Exception e) {
                getLog().warn("Failed to print compiler arguments: " + e, e);
            }
        }
    }

    @NotNull
    protected abstract CLICompiler<A> createCompiler();

    @NotNull
    protected abstract A createCompilerArguments();

    protected abstract void configureSpecificCompilerArguments(@NotNull A arguments, @NotNull List<File> sourceRoots) throws MojoExecutionException;

    @NotNull
    private List<String> getCompilerPluginClassPaths() throws MojoExecutionException {
        List<Dependency> dependencies = new ArrayList<>(mojoExecution.getPlugin().getDependencies());
        KotlinCompilerPlugin.injectBuiltinCompilerPluginDependencies(
                project,
                dependencies,
                Stream.concat(orEmpty(compilerPlugins).stream(), getDslConfiguredPluginNames().stream()),
                mojoExecution.getVersion()
        );
        if (dependencies.isEmpty()) return Collections.emptyList();

        RepositorySystemSession repositorySession = session.getRepositorySession();
        ArtifactTypeRegistry artifactTypes = repositorySession.getArtifactTypeRegistry();
        CollectRequest request = new CollectRequest();
        request.setRepositories(project.getRemotePluginRepositories());
        for (Dependency dependency : dependencies) {
            request.addDependency(MavenDependencyConverter.convertMavenToAetherDependency(dependency, artifactTypes));
        }

        try {
            return repositorySystem.resolveDependencies(repositorySession, new DependencyRequest(request, null))
                    .getArtifactResults().stream()
                    .map(result -> result.getArtifact().getFile().getAbsolutePath())
                    .collect(Collectors.toList());
        } catch (DependencyResolutionException e) {
            throw new MojoExecutionException("Could not resolve Kotlin compiler plugin dependencies: " + e.getMessage(), e);
        }
    }

    private KotlinMavenPluginExtension lookupCompilerPluginExtension(String pluginName) throws ComponentLookupException {
        getLog().debug("Looking for plugin " + pluginName);
        KotlinMavenPluginExtension extension = container.lookup(KotlinMavenPluginExtension.class, pluginName);
        String className = extension.getClass().getName();
        getLog().debug("Got plugin instance " + pluginName + " of type " + className);
        if (KotlinCompilerPlugin.isLegacyExtensionWithUnalignedVersion(className)) {
            // The legacy kotlin-maven-* wrapper dependency that provides it is reported by RedundantKotlinMavenPluginDependencies
            getLog().debug("Ignoring an unaligned version of Kotlin compiler plugin '" + pluginName + "' loaded from " + className);
            return null;
        } else {
            return extension;
        }
    }

    @NotNull
    private List<String> renderCompilerPluginOptions(@NotNull Collection<PluginOption> options) {
        List<String> renderedOptions = new ArrayList<>(options.size());
        for (PluginOption option : options) {
            renderedOptions.add(option.toString());
        }
        return renderedOptions;
    }

    @NotNull
    private Set<PluginOption> getCompilerPluginOptions() throws PluginNotFoundException, PluginOptionIllegalFormatException {
        if (mojoExecution == null) {
            throw new IllegalStateException("No mojoExecution injected");
        }

        Set<PluginOption> pluginOptions = new LinkedHashSet<>();

        Map<String, String> compilerPluginIdByPluginName = new HashMap<>();
        Set<String> pluginNames = new LinkedHashSet<>(orEmpty(compilerPlugins));
        pluginNames.addAll(getDslConfiguredPluginNames());
        if (pluginNames.contains(KotlinCompilerPlugin.JPA.pluginName)) {
            pluginNames.add(KotlinCompilerPlugin.ALL_OPEN.pluginName);
        }
        for (String pluginName : pluginNames) {
            KotlinCompilerPlugin builtInPlugin = KotlinCompilerPlugin.kotlinCompilerPluginByName.get(pluginName);
            if (builtInPlugin != null) {
                compilerPluginIdByPluginName.put(pluginName, builtInPlugin.compilerPluginId);
                getLog().info("Applied plugin: '" + pluginName + "'");
                pluginOptions.addAll(builtInPlugin.presetOptions());
            }

            KotlinMavenPluginExtension extension;
            try {
                // Lookup even if the plugin is a builtin to find unaligned compiler plugin applications
                extension = lookupCompilerPluginExtension(pluginName);
            } catch (ComponentLookupException e) {
                if (builtInPlugin == null) {
                    getLog().debug("Unable to get plugin instance " + pluginName);
                    throw new PluginNotFoundException(pluginName, e);
                }
                continue;
            }

            if (extension == null) continue;

            // This is a third-party plugin
            if (extension.isApplicable(project, mojoExecution)) {
                getLog().info("Applied plugin: '" + pluginName + "'");
                pluginOptions.addAll(extension.getPluginOptions(project, mojoExecution));
            }
            compilerPluginIdByPluginName.put(pluginName, extension.getCompilerPluginId());
        }

        for (CompilerPluginSettings settings : getSettingsBeans()) {
            pluginOptions.addAll(settings.toPluginOptions());
        }

        if (this.pluginOptions != null) {
            pluginOptions.addAll(parseUserProvidedPluginOptions(this.pluginOptions, compilerPluginIdByPluginName));
        }

        Map<String, List<PluginOption>> optionsByPluginName = new LinkedHashMap<>();
        for (PluginOption option : pluginOptions) {
            optionsByPluginName.computeIfAbsent(option.pluginName, key -> new ArrayList<>()).add(option);
        }

        for (Map.Entry<String, List<PluginOption>> entry : optionsByPluginName.entrySet()) {
            assert !entry.getValue().isEmpty();

            String pluginName = entry.getValue().get(0).pluginName;

            StringBuilder renderedOptions = new StringBuilder("[");
            for (PluginOption option : entry.getValue()) {
                if (renderedOptions.length() > 1) {
                    renderedOptions.append(", ");
                }
                renderedOptions.append(option.key).append(": ").append(option.value);
            }
            renderedOptions.append("]");

            getLog().debug("Options for plugin " + pluginName + ": " + renderedOptions);
        }

        return pluginOptions;
    }

    /**
     * Bundled compiler plugins the user asked for through the settings DSL: a tag present in the mojo
     * configuration, or a populated settings bean. An empty tag (e.g. {@code <spring/>}) enables the plugin
     * without populating any bean, hence the raw configuration scan.
     */
    @NotNull
    private Set<String> getDslConfiguredPluginNames() {
        Set<String> pluginNames = new LinkedHashSet<>();
        KotlinCompilerPlugin.dslConfiguredPluginNames(mojoExecution == null ? null : mojoExecution.getConfiguration())
                .forEach(pluginNames::add);
        for (CompilerPluginSettings settings : getSettingsBeans()) {
            pluginNames.add(settings.getPlugin().pluginName);
        }
        return pluginNames;
    }

    /**
     * The settings beans populated from the plugin configuration, in the order the plugins are declared in
     * [KotlinCompilerPlugin].
     */
    @NotNull
    private List<CompilerPluginSettings> getSettingsBeans() {
        List<CompilerPluginSettings> beans = new ArrayList<>(KotlinCompilerPlugin.values().length);
        for (KotlinCompilerPlugin plugin : KotlinCompilerPlugin.values()) {
            CompilerPluginSettings settings = plugin.settingsGetter.apply(this);
            if (settings != null) {
                beans.add(settings);
            }
        }
        return beans;
    }

    @NotNull
    private static List<PluginOption> parseUserProvidedPluginOptions(
            @NotNull List<String> rawOptions,
            @NotNull Map<String, String> compilerPluginIdByPluginName
    ) throws PluginOptionIllegalFormatException, PluginNotFoundException {
        List<PluginOption> pluginOptions = new ArrayList<>(rawOptions.size());

        for (String rawOption : rawOptions) {
            Matcher matcher = OPTION_PATTERN.matcher(rawOption);
            if (!matcher.matches()) {
                throw new PluginOptionIllegalFormatException(rawOption);
            }

            String pluginName = matcher.group(1);
            String key = matcher.group(2);
            String value = matcher.group(3);
            String pluginId = compilerPluginIdByPluginName.get(pluginName);
            if (pluginId == null) {
                throw new PluginNotFoundException(pluginName);
            }

            pluginOptions.add(new PluginOption(pluginName, pluginId, key, value));
        }

        return pluginOptions;
    }

    @NotNull
    private List<File> getSourceRoots() throws MojoExecutionException {
        List<File> sourceRoots = new ArrayList<>();
        for (File sourceDir : getSourceDirs()) {
            if (sourceDir.exists()) {
                sourceRoots.add(sourceDir);
            }
            // unfortunately there is no good way to detect generated sources directory so we simply keep hardcoded value
            else if (!sourceDir.getPath().contains("generated-sources")) {
                getLog().warn("Source root doesn't exist: " + sourceDir);
            }
        }
        if (sourceRoots.isEmpty()) {
            throw new MojoExecutionException("No source roots to compile");
        }
        getLog().debug("Compiling Kotlin sources from " + sourceRoots);
        return sourceRoots;
    }

    private void configureCompilerArguments(@NotNull A arguments, @NotNull CLICompiler<A> compiler, @NotNull List<File> sourceRoots) throws MojoExecutionException {
        if (getLog().isDebugEnabled()) {
            arguments.setVerbose(true);
        }

        arguments.setSuppressWarnings(nowarn);
        arguments.setLanguageVersion(languageVersion);
        arguments.setApiVersion(apiVersion);

        configureSpecificCompilerArguments(arguments, sourceRoots);

        if (args != null && args.contains(null)) {
            throw new MojoExecutionException("Empty compiler argument passed in the <configuration> section");
        }

        try {
            compiler.parseArguments(ArrayUtil.toStringArray(args), arguments);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage());
        }

        if (arguments.getNoInline()) {
            getLog().info("Method inlining is turned off");
        }

        List<String> pluginClassPaths = getCompilerPluginClassPaths();
        if (!pluginClassPaths.isEmpty()) {
            if (arguments.getPluginClasspaths() == null || arguments.getPluginClasspaths().length == 0) {
                arguments.setPluginClasspaths(pluginClassPaths.toArray(new String[pluginClassPaths.size()]));
            } else {
                for (String path : pluginClassPaths) {
                    if (ArrayUtil.indexOf(arguments.getPluginClasspaths(), path) < 0) {
                        arguments.setPluginClasspaths(ArrayUtil.append(arguments.getPluginClasspaths(), path));
                    }
                }
            }
        }
        if (getLog().isDebugEnabled() && !(arguments.getPluginClasspaths().length == 0)) {
            getLog().debug(String.format(
                    "[%s %s (%s)] Plugin classpaths are: %s",
                    project.getId(), mojoExecution.getGoal(), mojoExecution.getExecutionId(),
                    Joiner.on(", ").join(arguments.getPluginClasspaths())
            ));
        }

        List<String> pluginArguments;
        try {
            pluginArguments = renderCompilerPluginOptions(getCompilerPluginOptions());
        } catch (PluginNotFoundException | PluginOptionIllegalFormatException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }

        if (!pluginArguments.isEmpty()) {
            if (getLog().isDebugEnabled()) {
                getLog().debug("Plugin options are: " + Joiner.on(", ").join(pluginArguments));
            }

            arguments.setPluginOptions(joinArrays(
                    arguments.getPluginOptions(),
                    pluginArguments.toArray(new String[pluginArguments.size()])));
        }
    }

    public static class PluginNotFoundException extends Exception {
        PluginNotFoundException(String pluginId, Throwable cause) {
            super("Plugin not found: " + pluginId, cause);
        }

        PluginNotFoundException(String pluginId) {
            super("Plugin not found: " + pluginId);
        }
    }

    public static class PluginOptionIllegalFormatException extends Exception {
        PluginOptionIllegalFormatException(String option) {
            super("Plugin option has an illegal format: " + option);
        }
    }

    @NotNull
    private static <T> List<T> orEmpty(@Nullable List<T> in) {
        if (in == null) {
            return Collections.emptyList();
        }

        return in;
    }
}
