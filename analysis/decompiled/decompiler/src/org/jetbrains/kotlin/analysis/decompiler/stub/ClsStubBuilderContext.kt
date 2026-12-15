/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.decompiler.stub

import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.NameResolver
import org.jetbrains.kotlin.metadata.deserialization.TypeTable
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirementTable
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.protobuf.MessageLiteOrBuilder
import org.jetbrains.kotlin.serialization.deserialization.ClassDataFinder
import org.jetbrains.kotlin.serialization.deserialization.ProtoContainer
import org.jetbrains.kotlin.serialization.deserialization.getName

internal data class AnnotationWithTarget(val annotationWithArgs: AnnotationWithArgs, val target: AnnotationUseSiteTarget?)

internal class ClsStubBuilderComponents(
    val classDataFinder: ClassDataFinder,
    val annotationLoader: ClsAnnotationLoader,
    val virtualFileForDebug: VirtualFile,
) {
    fun createContext(
        nameResolver: NameResolver,
        packageFqName: FqName,
        typeTable: TypeTable,
        versionRequirementTable: VersionRequirementTable,
        packagePartClassFileMajorVersion: Int?,
    ): ClsStubBuilderContext = ClsStubBuilderContext(
        components = this,
        nameResolver = nameResolver,
        containerFqName = packageFqName,
        typeParameters = EmptyTypeParameters,
        typeTable = typeTable,
        versionRequirementTable = versionRequirementTable,
        protoContainer = null,
        packagePartClassFileMajorVersion = packagePartClassFileMajorVersion,
    )
}

internal interface TypeParameters {
    operator fun get(id: Int): Name

    fun child(nameResolver: NameResolver, innerTypeParameters: List<ProtoBuf.TypeParameter>) =
        TypeParametersImpl(nameResolver, innerTypeParameters, parent = this)
}

internal object EmptyTypeParameters : TypeParameters {
    override fun get(id: Int): Name {
        return Name.identifier("`Unable to load type parameter $id`")
    }
}

internal class TypeParametersImpl(
    nameResolver: NameResolver,
    typeParameterProtos: Collection<ProtoBuf.TypeParameter>,
    private val parent: TypeParameters
) : TypeParameters {
    private val typeParametersById = typeParameterProtos.map { Pair(it.id, nameResolver.getName(it.name)) }.toMap()

    override fun get(id: Int): Name = typeParametersById[id] ?: parent[id]
}

internal class ClsStubBuilderContext(
    val components: ClsStubBuilderComponents,
    val nameResolver: NameResolver,
    val containerFqName: FqName,
    val typeParameters: TypeParameters,
    val typeTable: TypeTable,
    val versionRequirementTable: VersionRequirementTable,
    val protoContainer: ProtoContainer.Class?,
    /**
     * The major version of the class file of the package part whose declarations are built, or `null` if it is not a class file.
     */
    val packagePartClassFileMajorVersion: Int?,
)

internal fun ClsStubBuilderContext.child(
    typeParameterList: List<ProtoBuf.TypeParameter>,
    name: Name? = null,
    nameResolver: NameResolver = this.nameResolver,
    typeTable: TypeTable = this.typeTable,
    versionRequirementTable: VersionRequirementTable = this.versionRequirementTable,
    protoContainer: ProtoContainer.Class? = this.protoContainer
): ClsStubBuilderContext = ClsStubBuilderContext(
    this.components,
    nameResolver,
    if (name != null) this.containerFqName.child(name) else this.containerFqName,
    this.typeParameters.child(nameResolver, typeParameterList),
    typeTable,
    versionRequirementTable,
    protoContainer,
    packagePartClassFileMajorVersion,
)

/**
 * Returns the version requirements of [proto], or `null` if it has none.
 * [proto] must be the class of this context or a declaration in its container.
 */
internal fun ClsStubBuilderContext.loadVersionRequirements(proto: MessageLiteOrBuilder): List<VersionRequirement>? =
    VersionRequirement.create(proto, nameResolver, versionRequirementTable).ifEmpty { null }
