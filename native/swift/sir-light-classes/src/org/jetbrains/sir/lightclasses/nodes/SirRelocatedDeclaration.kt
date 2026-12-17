/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.sir.lightclasses.nodes

import org.jetbrains.kotlin.sir.SirAttribute
import org.jetbrains.kotlin.sir.SirBridge
import org.jetbrains.kotlin.sir.SirDeclaration
import org.jetbrains.kotlin.sir.SirDeclarationParent
import org.jetbrains.kotlin.sir.SirFixity
import org.jetbrains.kotlin.sir.SirFunction
import org.jetbrains.kotlin.sir.SirFunctionBody
import org.jetbrains.kotlin.sir.SirGetter
import org.jetbrains.kotlin.sir.SirModality
import org.jetbrains.kotlin.sir.SirOrigin
import org.jetbrains.kotlin.sir.SirParameter
import org.jetbrains.kotlin.sir.SirSetter
import org.jetbrains.kotlin.sir.SirSubscript
import org.jetbrains.kotlin.sir.SirType
import org.jetbrains.kotlin.sir.SirTypeParameter
import org.jetbrains.kotlin.sir.SirVariable
import org.jetbrains.kotlin.sir.SirVisibility

/**
 * Creates a relocated declaration.
 * Mirrors the `source` declaration, but allows for changing parent.
 *
 * @param source The original declaration
 * @param withoutBridges `true` if bridges should be excluded
 * @return The relocated declaration, or `null` for unsupported declaration types
 */
@Suppress("FunctionName")
internal fun SirRelocatedDeclaration(
    source: SirDeclaration,
    withoutBridges: Boolean = false,
): SirDeclaration? = when (source) {
    is SirFunction -> SirRelocatedFunction(source, withoutBridges)
    is SirVariable -> SirRelocatedVariable(source, withoutBridges)
    is SirSubscript -> SirRelocatedSubscript(source)
    else -> null
}

/**
 * Relocated function
 * Mirrors the `source` declaration, but allows for changing parent.
 *
 * @property source The original declaration
 * @property withoutBridges `true` if bridges should be excluded
 */
internal class SirRelocatedFunction(
    val source: SirFunction,
    private val withoutBridges: Boolean = false,
) : SirFunction() {
    override lateinit var parent: SirDeclarationParent

    override val origin: SirOrigin get() = source.origin
    override val visibility: SirVisibility get() = source.visibility
    override val documentation: String? get() = source.documentation
    private var _name: String? = null
    override var name: String
        get() = _name ?: source.name
        set(newValue) { _name = newValue }
    override val returnType: SirType get() = source.returnType
    override val isOverride: Boolean get() = false
    override val isInstance: Boolean get() = source.isInstance
    override val modality: SirModality get() = SirModality.UNSPECIFIED
    override val fixity: SirFixity? get() = source.fixity
    override val attributes: List<SirAttribute> get() = source.attributes
    override val typeParameters: List<SirTypeParameter> get() = source.typeParameters
    override val contextParameter: SirParameter? get() = source.contextParameter
    override val extensionReceiverParameter: SirParameter? get() = source.extensionReceiverParameter
    override val parameters: List<SirParameter> get() = source.parameters
    override val errorType: SirType get() = source.errorType
    override val isAsync: Boolean get() = source.isAsync
    override val bridges: List<SirBridge> get() = if (withoutBridges) emptyList() else source.bridges

    override var body: SirFunctionBody?
        get() = source.body
        set(newValue) { source.body = newValue }
}

/**
 * Relocated variable
 * Mirrors the `source` declaration, but allows for changing parent.
 * @property withoutBridges `true` if bridges should be excluded
 *
 * @property source The original declaration
 */
internal class SirRelocatedVariable(
    val source: SirVariable,
    private val withoutBridges: Boolean = false,
) : SirVariable() {
    override lateinit var parent: SirDeclarationParent

    override val origin: SirOrigin get() = source.origin
    override val visibility: SirVisibility get() = source.visibility
    override val documentation: String? get() = source.documentation
    override val name: String get() = source.name
    override val type: SirType get() = source.type
    override val isOverride: Boolean get() = false
    override val isInstance: Boolean get() = true
    override val isConstant: Boolean get() = source.isConstant
    override val modality: SirModality get() = SirModality.UNSPECIFIED
    override val attributes: List<SirAttribute> get() = source.attributes
    override val getter: SirGetter? = source.getter?.let {
        SirRelocatedGetter(it, withoutBridges).apply { parent = this@SirRelocatedVariable }
    }
    override val setter: SirSetter? = source.setter?.let {
        SirRelocatedSetter(it, withoutBridges).apply { parent = this@SirRelocatedVariable }
    }
    override val bridges: List<SirBridge> get() = if (withoutBridges) emptyList() else source.bridges
}

/**
 * Relocated subscript
 * Mirrors the `source` declaration, but allows for changing parent.
 *
 * @property source The original declaration
 */
internal class SirRelocatedSubscript(
    val source: SirSubscript,
    private val withoutBridges: Boolean = false,
) : SirSubscript() {
    override lateinit var parent: SirDeclarationParent

    override val origin: SirOrigin get() = source.origin
    override val visibility: SirVisibility get() = source.visibility
    override val documentation: String? get() = source.documentation
    override val attributes: List<SirAttribute> get() = source.attributes
    override val isOverride: Boolean get() = source.isOverride
    override val isInstance: Boolean get() = source.isInstance
    override val modality: SirModality get() = source.modality
    override val typeParameters: List<SirTypeParameter> get() = source.typeParameters
    override val parameters: List<SirParameter> get() = source.parameters
    override val returnType: SirType get() = source.returnType
    override val getter: SirGetter = SirRelocatedGetter(source.getter, withoutBridges).apply { parent = this@SirRelocatedSubscript }
    override val setter: SirSetter? = source.setter?.let {
        SirRelocatedSetter(it, withoutBridges).apply { parent = this@SirRelocatedSubscript }
    }
}

private class SirRelocatedGetter(
    val source: SirGetter,
    private val withoutBridges: Boolean = false,
) : SirGetter() {
    override lateinit var parent: SirDeclarationParent

    override val origin: SirOrigin get() = source.origin
    override val visibility: SirVisibility get() = source.visibility
    override val documentation: String? get() = source.documentation
    override val attributes: List<SirAttribute> get() = source.attributes
    override val bridges: List<SirBridge> get() = if (withoutBridges) emptyList() else source.bridges
    override var body: SirFunctionBody?
        get() = source.body
        set(value) { source.body = value }
    override val errorType: SirType get() = source.errorType
    override val isAsync: Boolean get() = source.isAsync
}

private class SirRelocatedSetter(
    val source: SirSetter,
    private val withoutBridges: Boolean = false,
) : SirSetter() {
    override lateinit var parent: SirDeclarationParent

    override val origin: SirOrigin get() = source.origin
    override val visibility: SirVisibility get() = source.visibility
    override val documentation: String? get() = source.documentation
    override val attributes: List<SirAttribute> get() = source.attributes
    override val bridges: List<SirBridge> get() = if (withoutBridges) emptyList() else source.bridges
    override var body: SirFunctionBody?
        get() = source.body
        set(value) { source.body = value }
    override val errorType: SirType get() = source.errorType
    override val isAsync: Boolean get() = source.isAsync
    override val parameterName: String get() = source.parameterName
}
