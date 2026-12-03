// RUN_PIPELINE_TILL: CODEGEN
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

@Data(staticConstructor = CONST_STATIC_NAME)
class DataNonLiteralStaticConstructor(val name: String)

@NoArgsConstructor(staticName = CONST_STATIC_NAME, force = true)
class NoArgsNonLiteralStaticName(val name: String)

@Builder(
    builderClassName = CONST_STATIC_NAME,
    buildMethodName = "build" + CONST_STATIC_NAME,
    builderMethodName = CONST_STATIC_NAME,
    setterPrefix = CONST_STATIC_NAME,
)
class BuilderNonLiteralNames(val name: String)

@Builder
class BuilderNonLiteralSingular(
    @Singular(CONST_STATIC_NAME) val sheep: List<String>,
)

@Log(topic = CONST_TOPIC)
class LogNonLiteralTopic

@Slf4j(topic = CONST_TOPIC)
class Slf4jNonLiteralTopic

@Log4j(topic = "topic" + CONST_TOPIC)
class Log4jNonLiteralTopic

@CommonsLog(topic = CONST_TOPIC)
class CommonsLogNonLiteralTopic

@JBossLog(topic = CONST_TOPIC)
class JBossLogNonLiteralTopic

@Log4j2(topic = CONST_TOPIC)
class Log4j2NonLiteralTopic

@XSlf4j(topic = CONST_TOPIC)
class XSlf4jNonLiteralTopic

@Flogger
class FloggerExample

@ToString(callSuper = CALL_SUPER)
class ToStringNonLiteralCallSuper

@EqualsAndHashCode(callSuper = CALL_SUPER)
class EqualsAndHashCodeNonLiteralCallSuper

/* GENERATED_FIR_TAGS: additiveExpression, classDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
