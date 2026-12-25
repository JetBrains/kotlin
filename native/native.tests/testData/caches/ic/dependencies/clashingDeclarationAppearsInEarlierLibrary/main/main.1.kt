import kotlin.test.*
import user.*

// twin.f() is declared by both lib1 and lib2, and lib1 comes first.
@Test
fun runTest() {
    assertEquals(1, callF())
}
