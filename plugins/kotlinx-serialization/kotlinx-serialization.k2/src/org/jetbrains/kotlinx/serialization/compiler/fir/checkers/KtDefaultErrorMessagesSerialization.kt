/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlinx.serialization.compiler.fir.checkers

import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirDiagnosticRenderers

object KtDefaultErrorMessagesSerialization : BaseDiagnosticRendererFactory() {
    override val MAP by KtDiagnosticFactoryToRendererMap("Serialization") { map ->
        map.put(
            FirSerializationErrors.INLINE_CLASSES_NOT_SUPPORTED,
            "Inline classes require version {0} or later of the runtime serialization library, while your classpath has {1}.",
            CommonRenderers.STRING,
            CommonRenderers.STRING,
        )
        map.put(
            FirSerializationErrors.PLUGIN_IS_NOT_ENABLED,
            "The kotlinx.serialization compiler plugin is not applied to the module, so this annotation will not be processed. " +
                    "Make sure the build script is set up correctly and re-import the project."
        )
        map.put(
            FirSerializationErrors.ANONYMOUS_OBJECTS_NOT_SUPPORTED,
            "Anonymous objects and classes contained in them are not serializable."
        )
        map.put(
            FirSerializationErrors.INNER_CLASSES_NOT_SUPPORTED,
            "Inner serializable classes (with a reference to outer this) are not supported. Remove the @Serializable annotation or the 'inner' keyword."
        )
        map.put(
            FirSerializationErrors.COMPANION_OBJECT_AS_CUSTOM_SERIALIZER_DEPRECATED,
            "Class {0} has an implicit custom serializer as its companion object. This behavior is not properly reflected by the @Serializable annotation without arguments and is therefore deprecated. " +
                    "To use the companion object as the default serializer for {0}, explicitly specify it in the annotation on {0}: @Serializable({0}.Companion::class). " +
                    "For more details, refer to this YouTrack ticket: https://youtrack.jetbrains.com/issue/KT-54441",
            FirDiagnosticRenderers.DECLARATION_NAME
        )
        map.put(
            FirSerializationErrors.COMPANION_OBJECT_SERIALIZER_INSIDE_OTHER_SERIALIZABLE_CLASS,
            "This class is a companion object for @Serializable class {0}, but itself is an external serializer for another class {1}. " +
                    "Such declarations are potentially problematic and confusing to users and are therefore deprecated. " +
                    "Define external serializers as non-companion objects, preferably top-level objects. " +
                    "For more details, refer to this YouTrack ticket: https://youtrack.jetbrains.com/issue/KT-54441",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.COMPANION_OBJECT_SERIALIZER_INSIDE_NON_SERIALIZABLE_CLASS,
            "This class is a companion object for non-serializable class {0}, but itself is an external serializer for another class {1}. " +
                    "Such declarations are potentially problematic and confusing to users and are therefore deprecated. " +
                    "Define external serializers as non-companion objects, preferably top-level objects. " +
                    "For more details, refer to this YouTrack ticket: https://youtrack.jetbrains.com/issue/KT-54441",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.COMPANION_OBJECT_IS_SERIALIZABLE_INSIDE_SERIALIZABLE_CLASS,
            "This class is a companion object for a @Serializable class {0}. Companion objects of serializable classes cannot be serializable with other serializers, " +
                    "because this may lead to runtime errors and incorrect results. The only case where this is allowed is when both class {0} and its companion " +
                    "have the same serializer specified in the @Serializable(with = ...) annotation. " +
                    "See https://youtrack.jetbrains.com/issue/KT-70110 for details.",
            FirDiagnosticRenderers.DECLARATION_NAME
        )
        map.put(
            FirSerializationErrors.SERIALIZER_FUNCTION_CLASH_IN_COMPANION,
            "Function ''{0}'' clashes with the one that the serialization plugin generates here, " +
                    "which makes the generated function unreachable. Rename this function or change its signature.",
            CommonRenderers.STRING
        )
        map.put(
            FirSerializationErrors.COMPANION_BLOCK_SERIALIZER_PROVIDER_UNSUPPORTED,
            "Serializer providers declared in a companion block are unsupported and have no effect. " +
                    "Declare the function in companion object instead."
        )
        map.put(
            FirSerializationErrors.PRIVATE_COMPANION_OF_SERIALIZABLE,
            "The companion object of serializable class ''{0}'' is private, which makes the generated " +
                    "''{1}.serializer'' function inaccessible from other classes, from ''serializer<T>()'', " +
                    "and from reflective serializer lookup. Make the companion object non-private.",
            FirDiagnosticRenderers.DECLARATION_NAME,
            FirDiagnosticRenderers.DECLARATION_NAME,
        )
        map.put(
            FirSerializationErrors.EXPLICIT_SERIALIZABLE_IS_REQUIRED,
            "Explicit @Serializable annotation on enum class is required when @SerialName or @SerialInfo annotations are used on its members."
        )
        map.put(
            FirSerializationErrors.SERIALIZABLE_ANNOTATION_IGNORED,
            "The @Serializable annotation without arguments can be used only on sealed interfaces. " +
                    "Non-sealed interfaces are polymorphically serializable by default."
        )
        map.put(
            FirSerializationErrors.NON_SERIALIZABLE_PARENT_MUST_HAVE_NOARG_CTOR,
            "Impossible to make this class serializable because its parent is not serializable and does not have exactly one constructor without parameters."
        )
        map.put(
            FirSerializationErrors.PRIMARY_CONSTRUCTOR_PARAMETER_IS_NOT_A_PROPERTY,
            "This class is not serializable automatically because it has primary constructor parameters that are not properties."
        )
        map.put(
            FirSerializationErrors.DUPLICATE_SERIAL_NAME,
            "Serializable class has a duplicate serial name for property ''{0}'', either in the class itself or in its supertypes.",
            CommonRenderers.STRING
        )
        map.put(
            FirSerializationErrors.DUPLICATE_SERIAL_NAME_ENUM,
            "Enum class ''{0}'' has a duplicate serial name ''{1}'' in entry ''{2}''.",
            FirDiagnosticRenderers.SYMBOL,
            CommonRenderers.STRING,
            CommonRenderers.STRING
        )
        map.put(
            FirSerializationErrors.SERIALIZER_NOT_FOUND,
            "Serializer was not found for type ''{0}''. " +
                    "To use a context serializer as the fallback, explicitly annotate type or property with ''@Contextual''.",
            FirDiagnosticRenderers.RENDER_TYPE_WITH_ANNOTATIONS
        )
        map.put(
            FirSerializationErrors.SERIALIZER_NULLABILITY_INCOMPATIBLE,
            "Type ''{1}'' is non-nullable and therefore cannot be serialized with a serializer for nullable type ''{0}''.",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.SERIALIZER_TYPE_INCOMPATIBLE,
            "Class ''{1}'', which is a serializer for type ''{2}'', is applied here to type ''{0}''. This may lead to errors or incorrect behavior.",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.ABSTRACT_SERIALIZER_TYPE,
            "Custom serializer ''{1}'' on serializable type ''{0}'' cannot be instantiated. It is not allowed to specify an interface, abstract class, or sealed class as a custom serializer.",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.LOCAL_SERIALIZER_USAGE,
            "Class ''{0}'' cannot be used as a serializer since it is local.",
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.CUSTOM_SERIALIZER_PARAM_ILLEGAL_COUNT,
            "Custom serializer ''{0}'' cannot be used for ''{1}'' since it has an invalid number of parameters in the primary constructor: {2}",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE,
            CommonRenderers.STRING
        )
        map.put(
            FirSerializationErrors.CUSTOM_SERIALIZER_PARAM_ILLEGAL_TYPE,
            "Custom serializer ''{0}'' cannot be used for ''{1}''. The type of parameter ''{2}'' in the serializer''s primary constructor must be ''KSerializer''.",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE,
            CommonRenderers.STRING
        )
        map.put(
            FirSerializationErrors.CUSTOM_SERIALIZER_MAY_BE_INACCESSIBLE,
            "Custom serializer ''{0}'' is private, while the type ''{1}'' is not. This can cause ''serializer not found'' errors on use sites. Consider aligning the visibilities.",
            FirDiagnosticRenderers.DECLARATION_NAME,
            FirDiagnosticRenderers.DECLARATION_NAME
        )
        map.put(
            FirSerializationErrors.SERIALIZABLE_WITH_ON_TYPE_HAS_NO_EFFECT,
            "@Serializable(with = ...) on a type is only taken into account for types of serializable class properties. " +
                    "Here it has no effect, pass the serializer explicitly."
        )
        map.put(
            FirSerializationErrors.TRANSIENT_MISSING_INITIALIZER,
            "This property is marked as @Transient and therefore must have an initializing expression."
        )
        map.put(
            FirSerializationErrors.TRANSIENT_IS_REDUNDANT,
            "Property does not have a backing field, which makes it non-serializable, and therefore @Transient is redundant."
        )
        map.put(
            FirSerializationErrors.INCORRECT_TRANSIENT,
            "@kotlin.jvm.Transient does not affect @Serializable classes. Use @kotlinx.serialization.Transient instead."
        )
        map.put(
            FirSerializationErrors.GENERIC_ARRAY_ELEMENT_NOT_SUPPORTED,
            "Serialization of arrays with generic type arguments is impossible because of an unknown compile-time type."
        )
        map.put(
            FirSerializationErrors.DYNAMIC_TYPE_NOT_SUPPORTED,
            "Properties of the 'dynamic' type cannot be serialized, because there is no compile-time type to pick a serializer for. " +
                    "Use a statically typed property, or mark this one with @Transient."
        )
        map.put(
            FirSerializationErrors.REQUIRED_KOTLIN_TOO_HIGH,
            "Your current Kotlin version is {0}, while the kotlinx.serialization core runtime {1} requires at least Kotlin {2}. " +
                    "Please update your Kotlin compiler and IDE plugin.",
            CommonRenderers.STRING,
            CommonRenderers.STRING,
            CommonRenderers.STRING
        )

        map.put(
            FirSerializationErrors.PROVIDED_RUNTIME_TOO_LOW,
            "Your current kotlinx.serialization core version is {0}, while the current Kotlin compiler plugin {1} requires at least {2}. " +
                    "Please update your kotlinx.serialization runtime dependency.",
            CommonRenderers.STRING,
            CommonRenderers.STRING,
            CommonRenderers.STRING
        )

        map.put(
            FirSerializationErrors.INCONSISTENT_INHERITABLE_SERIALINFO,
            "Argument values for inheritable serial info annotation ''{0}'' must be the same as the values in the parent type ''{1}''.",
            FirDiagnosticRenderers.RENDER_TYPE,
            FirDiagnosticRenderers.RENDER_TYPE
        )
        map.put(
            FirSerializationErrors.META_SERIALIZABLE_NOT_APPLICABLE,
            "@MetaSerializable annotation can be used only on top-level annotation classes."
        )
        map.put(
            FirSerializationErrors.SERIALIZABLE_ANNOTATION_TYPEALIAS_UNSUPPORTED,
            "Classes annotated through a typealias of @Serializable are not supported. " +
                    "Use the @Serializable annotation directly, or declare your own annotation marked with @MetaSerializable."
        )
        map.put(
            FirSerializationErrors.INHERITABLE_SERIALINFO_CANT_BE_REPEATABLE,
            "Repeatable serial info annotations cannot be inheritable. Either remove @Repeatable or use a regular @SerialInfo annotation."
        )
        map.put(
            FirSerializationErrors.SERIALINFO_INAPPLICABLE_TARGET,
            "@SerialInfo is only meaningful on class- or property-targeted annotations, but this annotation is also applicable to: {0}. " +
                    "Applying it to these targets has no effect and may lead to behavior changes in future versions. " +
                    "Restrict its @Target to CLASS and/or PROPERTY.",
            CommonRenderers.STRING
        )
        map.put(
            FirSerializationErrors.INHERITABLE_SERIALINFO_INAPPLICABLE_TARGET,
            "@InheritableSerialInfo is only supported on class-targeted annotations, but this annotation is also applicable to: {0}. " +
                    "Allowing it on these targets has no effect and may lead to behavior changes in future versions. " +
                    "Restrict its @Target to CLASS.",
            CommonRenderers.STRING
        )

        map.put(
            FirSerializationErrors.EXTERNAL_SERIALIZER_USELESS,
            "@Serializer annotation has no effect on class ''{0}'', because all members of KSerializer are already overridden.",
            FirDiagnosticRenderers.SYMBOL,
        )

        map.put(
            FirSerializationErrors.EXTERNAL_CLASS_NOT_SERIALIZABLE,
            "Cannot generate external serializer ''{0}'': class ''{1}'' has constructor parameters which are not properties and therefore it is not serializable automatically.",
            FirDiagnosticRenderers.SYMBOL,
            FirDiagnosticRenderers.RENDER_TYPE
        )

        map.put(
            FirSerializationErrors.EXTERNAL_CLASS_IN_ANOTHER_MODULE,
            "Cannot generate external serializer ''{0}'': class ''{1}'' is defined in another module.",
            FirDiagnosticRenderers.SYMBOL,
            FirDiagnosticRenderers.RENDER_TYPE
        )

        map.put(
            FirSerializationErrors.EXTERNAL_SERIALIZER_NO_SUITABLE_CONSTRUCTOR,
            "Cannot generate external serializer ''{0}'': it must have a constructor with {2} value parameters, because class ''{1}'' has type parameters.",
            FirDiagnosticRenderers.SYMBOL,
            FirDiagnosticRenderers.RENDER_TYPE,
            CommonRenderers.STRING
        )

        map.put(
            FirSerializationErrors.KEEP_SERIALIZER_ANNOTATION_USELESS,
            "@KeepGeneratedSerializer annotation has no effect, it is only allowed on classes marked with @Serializable(CustomSerializer::class)."
        )
        map.put(
            FirSerializationErrors.KEEP_SERIALIZER_ANNOTATION_ON_POLYMORPHIC,
            "@KeepGeneratedSerializer annotation is not applicable for abstract or sealed classes and interfaces."
        )
        map.put(
            FirSerializationErrors.PROTOBUF_PROTO_NUM_DUPLICATED,
            "The value specified in the @ProtoNumber annotation on field ''{0}'' duplicates field numbers of fields: {1}",
            CommonRenderers.STRING,
            CommonRenderers.STRING
        )

        map.put(
            FirSerializationErrors.PROTOBUF_ANNOTATION_INAPPLICABLE_TYPE,
            "@{0} has no effect on a property of type ''{2}'': it is only applicable to {1}.",
            CommonRenderers.STRING,
            CommonRenderers.STRING,
            FirDiagnosticRenderers.RENDER_TYPE
        )

        map.put(
            FirSerializationErrors.JSON_FORMAT_REDUNDANT_DEFAULT,
            "Redundant creation of Json default format. Creating instances for each use can be slow."
        )
        map.put(
            FirSerializationErrors.JSON_FORMAT_REDUNDANT,
            "Redundant creation of Json format. Creating instances for each use can be slow."
        )
    }
}
