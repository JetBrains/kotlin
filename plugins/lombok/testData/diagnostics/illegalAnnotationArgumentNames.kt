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

@Data(staticConstructor = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"1abc"<!>)
class DataIllegalStaticConstructor(val name: String)

@Data(staticConstructor = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"class"<!>)
class DataKeywordStaticConstructor(val name: String)

@NoArgsConstructor(staticName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"!@#$%^&*()"<!>, force = true)
class NoArgsIllegalStaticName(val name: String)

@NoArgsConstructor(staticName = "", force = true)
class NoArgsEmptyStaticName(val name: String)

@Builder(
    builderClassName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"my builder"<!>,
    buildMethodName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"build!"<!>,
    builderMethodName = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"build er"<!>,
    setterPrefix = <!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"with-"<!>,
)
class BuilderIllegalNames(val name: String)

@Builder(builderMethodName = "")
class BuilderSuppressedFactory(val name: String)

@Builder
class BuilderIllegalSingular(
    @Singular(<!LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER!>"1x"<!>) val sheep: List<String>,
)

@Log(topic = "my topic")
class LogNonIdentifierTopic

@Slf4j(topic = "my topic")
class Slf4jNonIdentifierTopic

@Log4j(topic = "my topic")
class Log4jNonIdentifierTopic

@CommonsLog(topic = "my topic")
class CommonsLogNonIdentifierTopic

@JBossLog(topic = "my topic")
class JBossLogNonIdentifierTopic

@Log4j2(topic = "my topic")
class Log4j2NonIdentifierTopic

@XSlf4j(topic = "my topic")
class XSlf4jNonIdentifierTopic

@Flogger
class FloggerExample

@ToString
class ToStringExample

@EqualsAndHashCode
class EqualsAndHashCodeExample

/* GENERATED_FIR_TAGS: classDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
