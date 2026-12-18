/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.io.Writer
import javax.annotation.processing.Filer
import javax.annotation.processing.FilerException
import javax.lang.model.element.Element
import javax.tools.FileObject
import javax.tools.JavaFileManager
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.StandardLocation

internal class ClassfileFiler(private val sourcesDir: File, private val classesDir: File) : Filer {
    private val createdTypes = mutableSetOf<String>()
    private val openedFiles = mutableSetOf<File>()

    /** How many source and class files were created. */
    val createdTypeCount: Int get() = createdTypes.size

    override fun createSourceFile(name: CharSequence, vararg originatingElements: Element?): JavaFileObject =
        createTypeFile(name, sourcesDir, JavaFileObject.Kind.SOURCE)

    override fun createClassFile(name: CharSequence, vararg originatingElements: Element?): JavaFileObject =
        createTypeFile(name, classesDir, JavaFileObject.Kind.CLASS)

    override fun createResource(
        location: JavaFileManager.Location,
        moduleAndPkg: CharSequence,
        relativeName: CharSequence,
        vararg originatingElements: Element?,
    ): FileObject = open(resourceFile(location, moduleAndPkg, relativeName), JavaFileObject.Kind.OTHER)

    override fun getResource(location: JavaFileManager.Location, moduleAndPkg: CharSequence, relativeName: CharSequence): FileObject {
        val file = resourceFile(location, moduleAndPkg, relativeName)
        if (file in openedFiles) throw FilerException("Attempt to read a file opened for writing: $file")
        if (!file.isFile) throw FileNotFoundException(file.path)
        return FilerFile(file, JavaFileObject.Kind.OTHER)
    }

    private fun createTypeFile(name: CharSequence, dir: File, kind: JavaFileObject.Kind): JavaFileObject {
        val typeName = checkNoModule(name)
        if (!createdTypes.add(typeName)) throw FilerException("Attempt to recreate a file for type $typeName")
        return open(dir.resolve(typeName.replace('.', '/') + kind.extension), kind)
    }

    private fun open(file: File, kind: JavaFileObject.Kind): JavaFileObject {
        if (!openedFiles.add(file.normalize())) throw FilerException("Attempt to reopen a file: $file")
        return FilerFile(file, kind)
    }

    private fun resourceFile(location: JavaFileManager.Location, moduleAndPkg: CharSequence, relativeName: CharSequence): File {
        val dir = when (location) {
            StandardLocation.SOURCE_OUTPUT -> sourcesDir
            StandardLocation.CLASS_OUTPUT -> classesDir
            else -> throw IllegalArgumentException("Unsupported location: ${location.name}")
        }
        val segments = relativeName.split('/')
        require(!File(relativeName.toString()).isAbsolute && "." !in segments && ".." !in segments) { "Not a relative name: $relativeName" }
        val pkg = checkNoModule(moduleAndPkg)
        return dir.resolve(pkg.replace('.', '/')).resolve(relativeName.toString()).normalize()
    }

    // Modules are not modeled, so a "module/" prefix is an error.
    private fun checkNoModule(name: CharSequence): String {
        if ('/' in name) throw FilerException("Modules are not supported: $name")
        return name.toString()
    }
}

private class FilerFile(private val file: File, kind: JavaFileObject.Kind) : SimpleJavaFileObject(file.toURI(), kind) {
    override fun openOutputStream(): OutputStream {
        file.parentFile.mkdirs()
        return file.outputStream()
    }

    override fun openWriter(): Writer = openOutputStream().writer()
    override fun openInputStream(): InputStream = file.inputStream()
    override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = file.readText()
}
