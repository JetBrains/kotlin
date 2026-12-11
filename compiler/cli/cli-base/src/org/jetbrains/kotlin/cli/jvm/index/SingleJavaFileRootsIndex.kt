/*
 * Copyright 2010-2017 JetBrains s.r.o.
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

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiPackage
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet
import org.jetbrains.kotlin.load.java.decodeJavaSourceText
import org.jetbrains.kotlin.load.java.readJavaSourceFileInfo
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.VirtualFileBackedClassFileHandle
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.VirtualFileBasedApi
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.SmartList
import java.nio.file.Files
import java.nio.file.Path

class SingleJavaFileRootsIndex(private val roots: List<JavaRoot>, private val rootRegistry: JavaRootRegistry) {
    init {
        for (root in roots) {
            if (rootRegistry.location(root.id) !is JvmRootLocation.LocalFile) {
                val file = rootRegistry.virtualFile(root)
                assert(!file.isDirectory) { "Should not be a directory: $file" }
            }
        }
    }

    private var nextRootIndex = 0
    private val classes: MutableMap<ClassId, BinaryClassFileHandle> = Object2ObjectOpenHashMap()
    private val classesByPackage: MutableMap<FqName, MutableList<ClassId>> = Object2ObjectOpenHashMap()
    private val allPackages: MutableSet<FqName> = ObjectOpenHashSet()

    @VirtualFileBasedApi
    fun findJavaSourceClass(classId: ClassId): VirtualFile? = findJavaSourceClassFile(classId)?.virtualFile

    fun findJavaSourceClassFile(classId: ClassId): BinaryClassFileHandle? {
        if (classId.isNestedClass) return null
        classes[classId]?.let { return it }
        while (nextRootIndex < roots.size) {
            indexNextRoot()
            classes[classId]?.let { return it }
        }
        return null
    }

    fun hasPackage(packageFqName: FqName): Boolean {
        if (packageFqName.isRoot) return false
        if (packageFqName in allPackages) return true
        while (nextRootIndex < roots.size) {
            indexNextRoot()
            if (packageFqName in allPackages) return true
        }
        return false
    }

    fun findJavaSourceClasses(packageFqName: FqName): List<ClassId> {
        while (nextRootIndex < roots.size) {
            indexNextRoot()
        }
        return classesByPackage[packageFqName] ?: emptyList()
    }

    private fun indexNextRoot() {
        val root = roots[nextRootIndex++]
        val [fileName, handle] = when (val location = rootRegistry.location(root.id)) {
            is JvmRootLocation.LocalFile -> {
                val path = location.path
                path.fileName.toString() to PathJavaSourceClassFileHandle(path, root, rootRegistry)
            }
            else -> {
                val file = rootRegistry.virtualFile(root)
                file.name to VfsClassFileHandle(file, root)
            }
        }
        for (classId in readClassIds(fileName, decodeJavaSourceText(handle.readBytes()))) {
            classes.putIfAbsent(classId, handle)
            classesByPackage.getOrPut(classId.packageFqName) { SmartList() }.add(classId)
            var pkg = classId.packageFqName
            while (!pkg.isRoot && allPackages.add(pkg)) {
                pkg = pkg.parent()
            }
        }
    }

    private fun readClassIds(fileName: String, content: String): List<ClassId> {
        val info = readJavaSourceFileInfo(content)
        val packageFqName = info.packageName?.let(::FqName) ?: FqName.ROOT
        val result = info.topLevelClassNames.mapTo(ArrayList(1)) { ClassId(packageFqName, Name.identifier(it)) }
        if (fileName.substringBeforeLast('.', fileName) == PsiPackage.PACKAGE_INFO_CLASS) {
            result.add(ClassId(packageFqName, PACKAGE_INFO_CLASS_NAME))
        }
        return result
    }

    companion object {
        internal val PACKAGE_INFO_CLASS_NAME = Name.identifier(PsiPackage.PACKAGE_INFO_CLASS)
    }
}

private class PathJavaSourceClassFileHandle(
    private val path: Path,
    private val root: JavaRoot,
    private val rootRegistry: JavaRootRegistry,
) : VirtualFileBackedClassFileHandle {
    private val fileName = path.fileName.toString()

    @VirtualFileBasedApi
    override val virtualFile: VirtualFile
        get() = rootRegistry.virtualFile(root)

    override val nameWithoutExtension: String
        get() = fileName.substringBeforeLast('.', fileName)

    override val extension: String
        get() = fileName.substringAfterLast('.', "")

    override val rootId = root.id

    override val rootPath: Path?
        get() = root.libraryPath()

    override val pathForDiagnostics: String
        get() = path.toString()

    override fun readBytes(): ByteArray = Files.readAllBytes(path)

    override fun sibling(nameWithExtension: String): BinaryClassFileHandle? = null

    override fun equals(other: Any?): Boolean = this === other || other is PathJavaSourceClassFileHandle && rootId == other.rootId

    override fun hashCode(): Int = rootId.hashCode()

    override fun toString(): String = pathForDiagnostics
}
