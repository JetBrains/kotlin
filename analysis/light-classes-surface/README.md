# Light Classes Surface

The light class types that IntelliJ IDEA and its plugins reference directly: `KtLightClass`, `KtLightMethod`, `KtLightField` and the
other `KtLight*` interfaces, their base classes (`KtLightElementBase`, `KtFakeLightClass`, `FakeFileForLightClass`), and the
`KotlinAsJavaSupport` service that provides light classes. See [Light Classes](../symbol-light-classes/README.md) for what light classes
are and how they are implemented.

The module is published in the `kotlin-analysis-api-implementation-light-classes` artifact – it isn't a part of the Analysis API Surface,
and clients should generally prefer using `KaElementJavaView` and `KaSymbolJavaView`. However, the module only depends on the Surface,
so usages in IntelliJ IDEA do not need to pull the entire `kotlin-analysis-api-implementation` into the classpath.
