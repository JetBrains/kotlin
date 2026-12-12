// ISSUE: KT-86149
// WITH_STDLIB

import lombok.Builder
import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

private var counter = 0

@SuperBuilder
open class Settings(
    @Builder.Default val timeout: Int = 30,
    @Builder.Default val name: String = "default",
    val required: String,
)

@SuperBuilder
class ExtendedSettings(
    timeout: Int,
    name: String,
    required: String,
    @Builder.Default val retries: Int = 3,
    @Builder.Default val tags: List<String> = listOf("a", "b"),
    // Evaluated anew for every `build()` which doesn't set it.
    @Builder.Default val serial: Int = ++counter,
) : Settings(timeout, name, required)

fun box(): String {
    val defaults = ExtendedSettings.builder().required("r").build()
    assertEquals(30, defaults.timeout)
    assertEquals("default", defaults.name)
    assertEquals("r", defaults.required)
    assertEquals(3, defaults.retries)
    assertEquals(listOf("a", "b"), defaults.tags)
    assertEquals(1, defaults.serial)

    val custom = ExtendedSettings.builder()
        .timeout(10)
        .name("custom")
        .required("q")
        .retries(0)
        .tags(emptyList())
        .serial(100)
        .build()
    assertEquals(10, custom.timeout)
    assertEquals("custom", custom.name)
    assertEquals("q", custom.required)
    assertEquals(0, custom.retries)
    assertEquals(emptyList(), custom.tags)
    assertEquals(100, custom.serial)

    assertEquals(2, ExtendedSettings.builder().required("r").build().serial)

    val parent = Settings.builder().required("p").name("n").build()
    assertEquals(30, parent.timeout)
    assertEquals("n", parent.name)

    return "OK"
}
