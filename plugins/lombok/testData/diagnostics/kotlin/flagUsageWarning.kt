// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB
// FULL_JDK
// WITH_ADVANCED_LOGGERS

// FILE: test.kt

import lombok.extern.java.Log
import lombok.extern.slf4j.Slf4j
import lombok.extern.log4j.Log4j
import lombok.extern.apachecommons.CommonsLog
import lombok.extern.flogger.Flogger
import lombok.extern.jbosslog.JBossLog
import lombok.extern.log4j.Log4j2
import lombok.extern.slf4j.XSlf4j
import lombok.ToString
import lombok.EqualsAndHashCode
import lombok.Builder
import lombok.experimental.SuperBuilder
import lombok.NoArgsConstructor
import lombok.AllArgsConstructor
import lombok.RequiredArgsConstructor
import lombok.experimental.UtilityClass

<!FLAG_USAGE_WARNING!>@Log<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class LogExampleWarning

<!FLAG_USAGE_WARNING!>@Slf4j<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class Slf4jExampleWarning

<!FLAG_USAGE_WARNING!>@Log4j<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class Log4jExampleWarning

<!FLAG_USAGE_WARNING!>@CommonsLog<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class CommonsLogExampleWarning

<!FLAG_USAGE_WARNING!>@Flogger<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class FloggerExampleWarning

<!FLAG_USAGE_WARNING!>@JBossLog<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class JBossLogExampleWarning

<!FLAG_USAGE_WARNING!>@Log4j2<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class Log4j2ExampleWarning

<!FLAG_USAGE_WARNING!>@XSlf4j<!> // Warning because `lombok.log.flagUsage` is applicable for all log annotations
class XSlf4jExampleWarning

<!FLAG_USAGE_WARNING!>@ToString<!>
class ToStringExampleWarning(val x: Int)

<!FLAG_USAGE_WARNING!>@EqualsAndHashCode<!>
class EqualsAndHashCodeExampleWarning(val x: Int)

<!FLAG_USAGE_WARNING!>@Builder<!>
class BuilderExampleWarning(val x: Int)

// `@SuperBuilder` isn't supported on Kotlin-origin classes yet (ANNOTATION_IS_NOT_SUPPORTED),
// but `lombok.superBuilder.flagUsage` is still wired up and fires independently.
<!ANNOTATION_IS_NOT_SUPPORTED, FLAG_USAGE_WARNING!>@SuperBuilder<!>
class SuperBuilderExampleWarning

// The same for `@SuperBuilder` from the main package (since Lombok 1.18.48).
<!ANNOTATION_IS_NOT_SUPPORTED, FLAG_USAGE_WARNING!>@lombok.SuperBuilder<!>
class SuperBuilderFromMainPackageExampleWarning

<!FLAG_USAGE_WARNING!>@NoArgsConstructor<!>
class NoArgsConstructorExampleWarning

// `@AllArgsConstructor` and `@RequiredArgsConstructor` aren't supported on Kotlin-origin classes
// (ANNOTATION_IS_NOT_SUPPORTED), but their `flagUsage` config is a separate matter, as with `@SuperBuilder`.
<!ANNOTATION_IS_NOT_SUPPORTED, FLAG_USAGE_WARNING!>@AllArgsConstructor<!>
class AllArgsConstructorExampleWarning(val x: Int)

<!ANNOTATION_IS_NOT_SUPPORTED, FLAG_USAGE_WARNING!>@RequiredArgsConstructor<!>
class RequiredArgsConstructorExampleWarning(val x: Int)

<!FLAG_USAGE_WARNING!>@UtilityClass<!>
class UtilityClassExampleError

class NotAnnotated

// FILE: lombok.config

lombok.log.flagUsage=warning
lombok.toString.flagUsage=warning
lombok.equalsAndHashCode.flagUsage=warning
lombok.builder.flagUsage=warning
lombok.superBuilder.flagUsage=warning
lombok.noArgsConstructor.flagUsage=warning
lombok.allArgsConstructor.flagUsage=warning
lombok.requiredArgsConstructor.flagUsage=warning
lombok.utilityClass.flagUsage=warning

/* GENERATED_FIR_TAGS: classDeclaration, primaryConstructor, propertyDeclaration */
