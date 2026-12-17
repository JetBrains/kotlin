// MODULE: main
// FILE: sample/Test.kt
package sample

interface Call

/**
 * @constructor reference in constructor [AllKDocTagsClass]
 */
class AllKDocTagsClass(paramInt: Int, paramStr: String = "100")

/**
 * @constructor text some description with reference.
 *     But with a few lines and indent [Call]
 */
class A(val text: String)
