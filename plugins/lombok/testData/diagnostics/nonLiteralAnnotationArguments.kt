// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86817
// WITH_STDLIB
// FULL_JDK
// WITH_ADVANCED_LOGGERS

import lombok.*
import lombok.extern.apachecommons.CommonsLog
import lombok.extern.flogger.Flogger
import lombok.extern.java.Log
import lombok.extern.jbosslog.JBossLog
import lombok.extern.log4j.Log4j
import lombok.extern.log4j.Log4j2
import lombok.extern.slf4j.*

const val CONST_STATIC_NAME = "make"
const val CONST_TOPIC = "topic"
const val CALL_SUPER = false

@Data(staticConstructor = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_STATIC_NAME<!>)
class DataNonLiteralStaticConstructor(val name: String)

@NoArgsConstructor(staticName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_STATIC_NAME<!>, force = true)
class NoArgsNonLiteralStaticName(val name: String)

@Builder(
    builderClassName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_STATIC_NAME<!>,
    buildMethodName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>"build" + CONST_STATIC_NAME<!>,
    builderMethodName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_STATIC_NAME<!>,
    setterPrefix = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_STATIC_NAME<!>,
)
class BuilderNonLiteralNames(val name: String)

@Builder
class BuilderNonLiteralSingular(
    @Singular(<!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_STATIC_NAME<!>) val sheep: List<String>,
)

@Log(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_TOPIC<!>)
class LogNonLiteralTopic

@Slf4j(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_TOPIC<!>)
class Slf4jNonLiteralTopic

@Log4j(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>"topic" + CONST_TOPIC<!>)
class Log4jNonLiteralTopic

@CommonsLog(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_TOPIC<!>)
class CommonsLogNonLiteralTopic

@JBossLog(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_TOPIC<!>)
class JBossLogNonLiteralTopic

@Log4j2(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_TOPIC<!>)
class Log4j2NonLiteralTopic

@XSlf4j(topic = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL!>CONST_TOPIC<!>)
class XSlf4jNonLiteralTopic

@Flogger
class FloggerExample

@ToString(callSuper = CALL_SUPER)
class ToStringNonLiteralCallSuper

@EqualsAndHashCode(callSuper = CALL_SUPER)
class EqualsAndHashCodeNonLiteralCallSuper

/* GENERATED_FIR_TAGS: additiveExpression, classDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
