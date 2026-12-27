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

package org.jetbrains.kotlin.konan.properties

import org.jetbrains.kotlin.io.resolvablePropertyList
import org.jetbrains.kotlin.io.resolvablePropertyString
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.TargetDescription
import org.jetbrains.kotlin.konan.target.hostTargetSuffix
import java.util.*

fun Properties.hostString(name: String, host: KonanTarget): String?
    = this.resolvablePropertyString(name, suffix = host.name)

fun Properties.hostList(name: String, host: KonanTarget): List<String>
    = this.resolvablePropertyList(name, suffix = host.name)

fun Properties.targetString(name: String, target: KonanTarget): String?
    = this.resolvablePropertyString(name, suffix = target.name)?.let { expandSdkRoot(it, target) }

fun Properties.targetList(name: String, target: KonanTarget): List<String>
    = this.resolvablePropertyList(name, suffix = target.name).map { expandSdkRoot(it, target) }

fun Properties.hostTargetString(name: String, target: KonanTarget, host: KonanTarget): String?
    = this.resolvablePropertyString(name, suffix = hostTargetSuffix(host, target))?.let { expandSdkRoot(it, target) }

fun Properties.hostTargetList(name: String, target: KonanTarget, host: KonanTarget): List<String>
    = this.resolvablePropertyList(name, suffix = hostTargetSuffix(host, target)).map { expandSdkRoot(it, target) }

/** Expands references of a [TargetDescription] to its directory. Lists are split before that, because the path can contain spaces. */
private fun Properties.expandSdkRoot(value: String, target: KonanTarget): String =
    getProperty("sdkRoot.${target.name}")?.let { value.replace("@SDK@", it) } ?: value
