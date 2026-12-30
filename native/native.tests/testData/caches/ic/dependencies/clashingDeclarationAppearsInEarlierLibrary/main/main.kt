import kotlin.test.*
import user.*

// twin.f() is declared only by lib2.
@Test
fun runTest() {
    assertEquals(2, callF())
}
