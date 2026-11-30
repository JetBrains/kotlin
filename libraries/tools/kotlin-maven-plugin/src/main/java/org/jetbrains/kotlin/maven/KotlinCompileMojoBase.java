/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.artifact.resolver.ArtifactResolutionRequest;
import org.apache.maven.artifact.resolver.ArtifactResolutionResult;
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
import org.codehaus.plexus.util.xml.Xpp3Dom;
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
import org.jetbrains.kotlin.test.AllOpenSettings;
import org.jetbrains.kotlin.test.DataFrameSettings;
import org.jetbrains.kotlin.test.JpaSettings;
import org.jetbrains.kotlin.test.LombokSettings;
import org.jetbrains.kotlin.test.NoArgSettings;
import org.jetbrains.kotlin.test.PowerAssertSettings;
import org.jetbrains.kotlin.test.SamWithReceiverSettings;
import org.jetbrains.kotlin.test.SerializationSettings;
import org.jetbrains.kotlin.test.SpringSettings;

import java.io.File;
import java.lang.reflect.Field;
import java.net.URISyntaxException;
import java.security.CodeSource;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.jetbrains.kotlin.maven.Util.joinArrays;

public abstract class KotlinCompileMojoBase<A extends CommonCompilerArguments> extends AbstractMojo {
    @Component
    private PlexusContainer container;

    @Component
    private MojoExecution mojoExecution;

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

    @Parameter(alias = "all-open")
    @Nullable
    private AllOpenSettings allOpen;

    @Parameter
    @Nullable
    private SpringSettings spring;

    @Parameter(alias = "no-arg")
    @Nullable
    private NoArgSettings noArg;

    @Parameter
    @Nullable
    private JpaSettings jpa;

    @Parameter(alias = "sam-with-receiver")
    @Nullable
    private SamWithReceiverSettings samWithReceiver;

    @Parameter
    @Nullable
    private LombokSettings lombok;

    @Parameter(alias = "power-assert")
    @Nullable
    private PowerAssertSettings powerAssert;

    @Parameter(alias = "kotlinx-serialization")
    @Nullable
    private SerializationSettings kotlinxSerialization;

    @Parameter(alias = "kotlin-dataframe")
    @Nullable
    private DataFrameSettings dataFrame;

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
    private List<String> getCompilerPluginClassPaths(@NotNull Map<String, KotlinMavenPluginExtension> plugins) {
        Set<File> files = new LinkedHashSet<>();

        ArtifactRepository localRepo = session == null ? null : session.getLocalRepository();
        List<ArtifactRepository> remoteRepos = session == null ? null : session.getCurrentProject().getPluginArtifactRepositories();

        for (Dependency dependency : mojoExecution.getPlugin().getDependencies()) {
            if (CompilerPluginWrapperArtifacts.isWrapperArtifact(dependency.getGroupId(), dependency.getArtifactId())) {
                getLog().warn(CompilerPluginWrapperArtifacts.mojoWarning(dependency.getArtifactId()));
            }

            Artifact artifact = system.createDependencyArtifact(dependency);

            ArtifactResolutionRequest request = new ArtifactResolutionRequest().setArtifact(artifact);
            if (localRepo != null) request.setLocalRepository(localRepo);
            if (remoteRepos != null) request.setRemoteRepositories(remoteRepos);
            if (localRepo != null || remoteRepos != null) request.setResolveTransitively(true);

            ArtifactResolutionResult resolved = system.resolve(request);

            for (Artifact resolvedArtifact : resolved.getArtifacts()) {
                File file = resolvedArtifact.getFile();

                if (file != null && file.exists()) {
                    files.add(file);
                }
            }
        }

        // Compiler plugins provided by the plugin itself: the wrapper jars are already in the plugin classrealm,
        // and each of them shades the compiler plugin classes it provides
        for (KotlinMavenPluginExtension plugin : plugins.values()) {
            CodeSource codeSource = plugin.getClass().getProtectionDomain().getCodeSource();
            if (codeSource == null) continue;

            try {
                File file = new File(codeSource.getLocation().toURI());
                if (file.isFile() && !file.getName().startsWith("kotlin-maven-plugin-")) {
                    files.add(file);
                }
            } catch (URISyntaxException e) {
                getLog().debug("Unable to locate the jar providing compiler plugin " + plugin.getCompilerPluginId());
            }
        }

        List<String> result = new ArrayList<>(files.size());
        for (File file : files) {
            result.add(file.getAbsolutePath());
        }

        return result;
    }

    @NotNull
    private Map<String, KotlinMavenPluginExtension> loadCompilerPlugins() throws PluginNotFoundException {
        Set<String> requestedPluginNames = new LinkedHashSet<>(orEmpty(compilerPlugins));
        requestedPluginNames.addAll(getRequestedExtensionTags());
        if (requestedPluginNames.isEmpty()) return Collections.emptyMap();

        Map<String, KotlinMavenPluginExtension> loadedPlugins = new HashMap<>();
        for (String pluginName : requestedPluginNames) {
            getLog().debug("Looking for plugin " + pluginName);
            try {
                KotlinMavenPluginExtension extension = container.lookup(KotlinMavenPluginExtension.class, pluginName);
                loadedPlugins.put(pluginName, extension);
                if ("jpa".equals(pluginName)) {
                    // "jpa" compiler plugin should also apply 'all-open' plugin
                    loadedPlugins.put("all-open", container.lookup(KotlinMavenPluginExtension.class, "all-open"));
                }
                getLog().debug("Got plugin instance " + pluginName + " of type " + extension.getClass().getName());
            } catch (ComponentLookupException e) {
                getLog().debug("Unable to get plugin instance " + pluginName);
                throw new PluginNotFoundException(pluginName, e);
            }
        }
        return loadedPlugins;
    }

    @NotNull
    private List<String> renderCompilerPluginOptions(@NotNull List<PluginOption> options) {
        List<String> renderedOptions = new ArrayList<>(options.size());
        for (PluginOption option : options) {
            renderedOptions.add(option.toString());
        }
        return renderedOptions;
    }

    @NotNull
    private List<PluginOption> getCompilerPluginOptions(@NotNull Map<String, KotlinMavenPluginExtension> plugins) throws PluginNotFoundException, PluginOptionIllegalFormatException {
        if (mojoExecution == null) {
            throw new IllegalStateException("No mojoExecution injected");
        }

        List<PluginOption> pluginOptions = new ArrayList<>();

        // Get options for extension-provided compiler plugins

        for (Map.Entry<String, KotlinMavenPluginExtension> pluginEntry : plugins.entrySet()) {
            String pluginName = pluginEntry.getKey();
            KotlinMavenPluginExtension plugin = pluginEntry.getValue();

            // applied plugin (...) to info()
            if (plugin.isApplicable(project, mojoExecution)) {
                getLog().info("Applied plugin: '" + pluginName + "'");
                List<PluginOption> optionsForPlugin = plugin.getPluginOptions(project, mojoExecution);
                if (!optionsForPlugin.isEmpty()) {
                    pluginOptions.addAll(optionsForPlugin);
                }
            }
        }

        pluginOptions.addAll(getConfiguredSettingsOptions(plugins));

        if (this.pluginOptions != null) {
            pluginOptions.addAll(parseUserProvidedPluginOptions(this.pluginOptions, plugins));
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

    @NotNull
    private static List<PluginOption> parseUserProvidedPluginOptions(
            @NotNull List<String> rawOptions,
            @NotNull Map<String, KotlinMavenPluginExtension> plugins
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
            KotlinMavenPluginExtension plugin = plugins.get(pluginName);
            if (plugin == null) {
                throw new PluginNotFoundException(pluginName);
            }

            pluginOptions.add(new PluginOption(pluginName, plugin.getCompilerPluginId(), key, value));
        }

        return pluginOptions;
    }

    /**
     * Names of the configuration tags (and Plexus component hints) of the first-party compiler plugin
     * extensions bundled with the plugin.
     */
    private static final Set<String> EXTENSION_CONFIG_TAGS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            AllOpenSettings.TAG_NAME, SpringSettings.TAG_NAME, NoArgSettings.TAG_NAME, JpaSettings.TAG_NAME,
            SamWithReceiverSettings.TAG_NAME, LombokSettings.TAG_NAME, PowerAssertSettings.TAG_NAME,
            SerializationSettings.TAG_NAME, DataFrameSettings.TAG_NAME
    )));

    /**
     * Returns the extension tags present in the given mojo configuration, e.g. {@code <all-open/>}.
     */
    @NotNull
    static Set<String> getConfiguredExtensionTags(@Nullable Xpp3Dom configuration) {
        if (configuration == null) return Collections.emptySet();

        Set<String> tags = new LinkedHashSet<>();
        for (Xpp3Dom child : configuration.getChildren()) {
            if (EXTENSION_CONFIG_TAGS.contains(child.getName())) {
                tags.add(child.getName());
            }
        }
        return tags;
    }

    /**
     * Extension tags the user asked for, either via a settings tag in the configuration
     * (also when the tag is empty, e.g. {@code <spring/>}), or via a populated settings bean.
     */
    @NotNull
    private Set<String> getRequestedExtensionTags() {
        Set<String> tags = new LinkedHashSet<>(getConfiguredExtensionTags(
                mojoExecution == null ? null : mojoExecution.getConfiguration()));

        for (Map.Entry<String, CompilerPluginSettings> entry : getSettingsBeans().entrySet()) {
            if (entry.getValue() != null) {
                tags.add(entry.getKey());
            }
        }
        return tags;
    }

    @NotNull
    private Map<String, CompilerPluginSettings> getSettingsBeans() {
        Map<String, CompilerPluginSettings> beans = new LinkedHashMap<>();
        if (allOpen != null) beans.put(allOpen.getTagName(), allOpen);
        if (spring != null) beans.put(spring.getTagName(), spring);
        if (noArg != null) beans.put(noArg.getTagName(), noArg);
        if (jpa != null) beans.put(jpa.getTagName(), jpa);
        if (samWithReceiver != null) beans.put(samWithReceiver.getTagName(), samWithReceiver);
        if (lombok != null) beans.put(lombok.getTagName(), lombok);
        if (powerAssert != null) beans.put(powerAssert.getTagName(), powerAssert);
        if (kotlinxSerialization != null) beans.put(kotlinxSerialization.getTagName(), kotlinxSerialization);
        if (dataFrame != null) beans.put(dataFrame.getTagName(), dataFrame);
        return beans;
    }

    @NotNull
    private List<PluginOption> getConfiguredSettingsOptions(@NotNull Map<String, KotlinMavenPluginExtension> plugins) {
        List<PluginOption> options = new ArrayList<>();

        for (Map.Entry<String, CompilerPluginSettings> entry : getSettingsBeans().entrySet()) {
            @Nullable CompilerPluginSettings settings = entry.getValue();
            if (settings == null) continue;

            KotlinMavenPluginExtension extension = plugins.get(entry.getKey());
            if (extension == null) continue;

            options.addAll(settings.toPluginOptions(extension));
        }
        return options;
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

        Map<String, KotlinMavenPluginExtension> loadedPlugins;
        try {
            loadedPlugins = loadCompilerPlugins();
        } catch (PluginNotFoundException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }

        List<String> pluginClassPaths = getCompilerPluginClassPaths(loadedPlugins);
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

            if (getLog().isDebugEnabled()) {
                getLog().debug("Plugin classpaths are: " + Joiner.on(", ").join(arguments.getPluginClasspaths()));
            }

        }

        List<String> pluginArguments;
        try {
            pluginArguments = renderCompilerPluginOptions(getCompilerPluginOptions(loadedPlugins));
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
