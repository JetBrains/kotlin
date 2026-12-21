// MODULE: main
// FILE: sample/Test.kt
package sample

interface IllegalTimeZoneException
interface UTC

/**
 * ...
 * How exactly the time zone is acquired is system-dependent. The current implementation:
 * - JVM: `java.time.ZoneId.systemDefault()` is queried.
 * - Kotlin/Native:
 *     - Darwin: first, `NSTimeZone.resetSystemTimeZone` is called to clear the cache of the system timezone.
 *       Then, `NSTimeZone.systemTimeZone.name` is used to obtain the up-to-date timezone name.
 *     - Linux: this function checks the `/etc/localtime` symbolic link.
 *       If the link is missing, [UTC] is used.
 *       If the file is not a link but a plain file,
 *       the contents of `/etc/timezone` are additionally checked for the timezone name.
 *       [IllegalTimeZoneException] is thrown if the timezone name cannot be determined
 *       or is invalid.
 * ...
 */
fun currentSystemDefault() {}
