import org.jetbrains.kotlin.build.wasmtools.WasmToolsExtension

extensions.create<WasmToolsExtension>("wasmToolsKotlinBuild").apply {
    wasmToolsVersion.convention(
        versionCatalogs.named("libs").findVersion("wasmTools").get().requiredVersion
    )
}
