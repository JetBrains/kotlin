/*
 * Copyright 2010-2015 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.jetbrains.kotlin.parcelize.fir.diagnostics

import org.jetbrains.kotlin.diagnostics.*
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.ABSTRACT_MODIFIER
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.DELEGATED_SUPERTYPE_BY_KEYWORD
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.INNER_MODIFIER
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.NAME_IDENTIFIER
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.OVERRIDE_MODIFIER
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType

object KtErrorsParcelize : KtDiagnosticsContainer() {
    val PARCELABLE_CANT_BE_NON_SEALED_INTERFACE by error0(NAME_IDENTIFIER)
    val PARCELABLE_CANT_BE_ANNOTATION_CLASS by error0(NAME_IDENTIFIER)
    val PARCELABLE_CANT_BE_ANONYMOUS_OBJECT by error0(NAME_IDENTIFIER)
    val PARCELABLE_DELEGATE_IS_NOT_ALLOWED by error0(DELEGATED_SUPERTYPE_BY_KEYWORD)
    val PARCELABLE_SHOULD_NOT_BE_ENUM_CLASS by error0()
    val PARCELABLE_SHOULD_BE_INSTANTIABLE by error0(ABSTRACT_MODIFIER)
    val PARCELABLE_CANT_BE_INNER_CLASS by error0(INNER_MODIFIER)
    val PARCELABLE_CANT_BE_LOCAL_CLASS by error0(NAME_IDENTIFIER)
    val NO_PARCELABLE_SUPERTYPE by error0(NAME_IDENTIFIER)
    val PARCELABLE_SHOULD_HAVE_PRIMARY_CONSTRUCTOR by error0(NAME_IDENTIFIER)
    val PARCELABLE_PRIMARY_CONSTRUCTOR_IS_EMPTY by warning0(NAME_IDENTIFIER)
    val PARCELABLE_CONSTRUCTOR_PARAMETER_SHOULD_BE_VAL_OR_VAR by error0(NAME_IDENTIFIER)
    val PROPERTY_WONT_BE_SERIALIZED by warning0(NAME_IDENTIFIER)
    val OVERRIDING_WRITE_TO_PARCEL_IS_NOT_ALLOWED by error0(OVERRIDE_MODIFIER)
    val CREATOR_DEFINITION_IS_NOT_ALLOWED by error0(NAME_IDENTIFIER)
    val PARCELABLE_TYPE_NOT_SUPPORTED by error0()
    val PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<ConeKotlinType> by error1<ConeKotlinType>()
    val PARCELABLE_RECURSIVE_DATA_CLASS_NOT_SUPPORTED: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<ConeKotlinType> by error1<ConeKotlinType>()
    val PARCELER_SHOULD_BE_OBJECT by error0()
    val PARCELER_TYPE_INCOMPATIBLE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory2<ConeKotlinType, ConeKotlinType> by error2<ConeKotlinType, ConeKotlinType>()
    val DUPLICATING_TYPE_PARCELERS by error0()
    val REDUNDANT_TYPE_PARCELER: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<FirClassSymbol<*>> by warning1<FirClassSymbol<*>>()
    val CLASS_SHOULD_BE_PARCELIZE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<FirClassSymbol<*>> by error1<FirClassSymbol<*>>()
    val FORBIDDEN_DEPRECATED_ANNOTATION by error0()
    val DEPRECATED_ANNOTATION by warning0()
    val DEPRECATED_PARCELER by error0()
    val INAPPLICABLE_IGNORED_ON_PARCEL by warning0()
    val INAPPLICABLE_IGNORED_ON_PARCEL_CONSTRUCTOR_PROPERTY by error0()
    val INAPPLICABLE_DATA_CLASS by warning0()
    val VALUE_PARAMETER_USED_IN_CLASS_BODY by error0()

    val POLYMORPHIC_SEALED_MUST_BE_SEALED by error0(NAME_IDENTIFIER)
    val POLYMORPHIC_SEALED_WITHOUT_PARCELIZE by error0(NAME_IDENTIFIER)
    val POLYMORPHIC_SEALED_CANNOT_HAVE_OPEN_SUBCLASSES by error0(NAME_IDENTIFIER)
    val POLYMORPHIC_SEALED_CANNOT_HAVE_ABSTRACT_SUBCLASSES by error0(NAME_IDENTIFIER)
    val POLYMORPHIC_SEALED_CANNOT_HAVE_SEALED_SUBCLASSES by error0(NAME_IDENTIFIER)
    val POLYMORPHIC_SEALED_SUBCLASS_MUST_BE_NESTED by error0(NAME_IDENTIFIER)
    val MULTIPLE_POLYMORPHIC_SEALED_SUPERTYPES by error0(NAME_IDENTIFIER)
    val DUPLICATE_PARCEL_TAG by error0()
    val INCONSISTENT_PARCEL_TAG by error0(NAME_IDENTIFIER)
    val INAPPLICABLE_PARCEL_TAG by error0()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = KtDefaultErrorMessagesParcelize
}
