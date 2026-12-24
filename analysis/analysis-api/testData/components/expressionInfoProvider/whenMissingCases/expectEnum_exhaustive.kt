// LANGUAGE: +MultiPlatformProjects
// TARGET_PLATFORM: Common

expect enum class Direction {
    NORTH, SOUTH
}

fun test(direction: Direction) {
    <caret>when (direction) {
        Direction.NORTH -> {}
        Direction.SOUTH -> {}
    }
}
