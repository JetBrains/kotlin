// MODULE: main
// FILE: com/example/package/CollectionExtensions.kt
package com.example.util

object CollectionExtensions {
    val property = "Hi"

    fun emptyList() {}
    fun emptyMap() {}
    fun emptySet() {}
}

// FILE: com/example/foo.kt
package com.example

import com.example.util.CollectionExtensions.emptyMap
import com.example.util.CollectionExtensions.emptyList
import com.example.util.CollectionExtensions.emptySet
import com.example.util.CollectionExtensions.property

/**
 * @see [List] stdlib list
 * @see [Map] stdlib map
 * @see [emptyMap] static emptyMap
 * @see [emptyList] static emptyList
 * @see [emptySet] static emptySet
 * @see [property] static property
 */
fun foo() {}
