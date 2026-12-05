/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

public typealias SyntaxId = Int

/**
 * The number of all syntax IDs, including [BasicSyntaxElementTypeIds.NO_ID]: every ID is less than it.
 * Remember to update it after adding new IDs after [KDocSyntaxNodeTypeIds.KDOC_NAME].
 */
public const val SYNTAX_ELEMENT_TYPES_COUNT: Int = KDocSyntaxNodeTypeIds.KDOC_NAME + 1
