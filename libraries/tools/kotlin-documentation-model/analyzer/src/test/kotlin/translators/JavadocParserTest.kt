/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package translators

import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.links.Callable
import org.jetbrains.dokka.links.DRI
import org.jetbrains.dokka.links.JavaClassReference
import org.jetbrains.dokka.model.DClass
import org.jetbrains.dokka.model.DModule
import org.jetbrains.dokka.model.childrenOfType
import org.jetbrains.dokka.model.dfs
import org.jetbrains.dokka.model.DFunction
import org.jetbrains.dokka.model.DProperty
import org.jetbrains.dokka.model.doc.*
import org.jetbrains.dokka.model.firstChildOfType
import org.jetbrains.dokka.model.firstMemberOfType
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import utils.text
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@MustRunOnChangesInAnalysisApi
class JavadocParserTest : BaseAbstractTest() {

    @Test
    fun `should not fail for javadoc links with type parameters #4117`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/java")
                }
            }
        }

        testInline(
            """
            /src/main/java/sample/Foo.java
            import java.util.List;

            public class Foo {
                /**
                 * {@link List<I>}
                 * @see List<I>
                 */
                public <I> List<I> foo() {
                    return null;
                }
            }
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = {
                val fn = it.dfs {
                    it.name == "foo"
                } as DFunction
                val  description = fn.documentation.values.single().children[0] as Description
                val  see = fn.documentation.values.single().children[1] as See

                with(description.dfs { it is DocumentationLink } as DocumentationLink)  {
                    assertEquals("List", dri.classNames)
                    assertEquals("java.util", dri.packageName)
                    assertNull(dri.callable)
                    assertEquals("List", this.text())
                }
                with(see)  {
                    assertEquals("List", address?.classNames)
                    assertEquals("java.util", address?.packageName)
                    assertNull(address?.callable)
                    assertEquals("java.util.List", name)
                }
            }
        }
    }

    @Test
    @Ignore("https://github.com/Kotlin/dokka/issues/4572")
    fun `should resolve javadoc link to a method overriding a classpath method #4543`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/java")
                }
            }
        }

        testInline(
            """
            /src/main/java/sample/StringList.java
            package sample;
            import java.util.LinkedList;

            public class StringList extends LinkedList<String> {
                /**
                 * no class: {@link #getFirst() a}
                 * with class: {@link StringList#getFirst() b}
                 * parent: {@link LinkedList#getFirst() c}
                 */
                @Override
                public String getFirst() {
                    return super.getFirst();
                }
            }
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                val getter = assertNotNull((module.dfs { it.name == "first" && it is DProperty } as DProperty).getter)
                val description = getter.documentation.values.single().children
                    .filterIsInstance<Description>().single()

                val allLinks = mutableListOf<DocumentationLink>()
                fun collect(node: DocTag) {
                    if (node is DocumentationLink) allLinks += node
                    node.children.forEach { collect(it) }
                }
                description.children.forEach { collect(it) }

                // All three links must resolve, and the ones without an explicit parent class
                // must point to the overriding (child) declaration in StringList, not the parent.
                assertEquals(3, allLinks.size, "Expected all three @link references to resolve")

                val noClassLink = allLinks.single { it.text().trim() == "a" }
                val withClassLink = allLinks.single { it.text().trim() == "b" }
                val parentLink = allLinks.single { it.text().trim() == "c" }

                assertEquals(DRI("sample", "StringList", Callable("getFirst", null, emptyList())), noClassLink.dri)
                assertEquals(DRI("sample", "StringList", Callable("getFirst", null, emptyList())), withClassLink.dri)
                assertEquals(DRI("java.util", "LinkedList", Callable("getFirst", null, emptyList())), parentLink.dri)

                assertEquals(
                    0,
                    logger.warningsCount,
                    "There should be no unresolved JavaDoc link warnings"
                )
            }
        }
    }

    @Test
    fun `should resolve ambiguous JavaDoc link to several overloads`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/java")
                }
            }
        }

        testInline(
            """
            /src/main/java/sample/Overloads.java
            package sample;

            public class Overloads {
                /**
                 * link: {@link #foo n}
                 */
                public void doc() {}

                public void foo(int x) {}
                public void foo(String s) {}
            }
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                val doc = module.dfs { it.name == "doc" && it is DFunction } as DFunction
                val description = doc.documentation.values.single().children
                    .filterIsInstance<Description>().single()

                val allLinks = mutableListOf<DocumentationLink>()
                fun collect(node: DocTag) {
                    if (node is DocumentationLink) allLinks += node
                    node.children.forEach { collect(it) }
                }
                description.children.forEach { collect(it) }

                // A paren-less reference carries no signature to pick a specific overload. Since Dokka
                // links to a single declaration, it must still resolve to one of the existing overloads.
                val link = allLinks.single { it.text().trim() == "n" }
                assertEquals(DRI("sample", "Overloads", Callable("foo", null, listOf(JavaClassReference("int")))), link.dri)

                assertEquals(
                    0,
                    logger.warningsCount,
                    "There should be no unresolved JavaDoc link warnings"
                )
            }
        }
    }

    @Test
    fun `should not fail on JavaDoc link to a class of an independent source set`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    name = "first"
                    sourceRoots = listOf("src/first/java")
                }
                sourceSet {
                    name = "second"
                    sourceRoots = listOf("src/second/java")
                }
            }
        }

        testInline(
            """
            /src/first/java/first/Target.java
            package first;

            public class Target {}

            /src/second/java/second/Source.java
            package second;

            /**
             * link: {@link first.Target t}
             */
            public class Source {}
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                // `first.Target` lives outside the analysis scope of the `second` source set, so resolving
                // its symbol throws. The link must degrade gracefully instead of failing the whole run.
                val source = module.dfs { it.name == "Source" && it is DClass } as DClass
                val description = source.documentation.values.single().children
                    .filterIsInstance<Description>().single()

                val allLinks = mutableListOf<DocumentationLink>()
                fun collect(node: DocTag) {
                    if (node is DocumentationLink) allLinks += node
                    node.children.forEach { collect(it) }
                }
                description.children.forEach { collect(it) }

                assertTrue(allLinks.isEmpty(), "The link to a class of an independent source set must not resolve")
            }
        }
    }

    private fun performJavadocTest(testOperation: (DModule) -> Unit) {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/java")
                }
            }
        }

        testInline(
            """
            |/src/main/java/sample/Date2.java
			|/**
            | * The class <code>Date</code> represents a specific instant
            | * in time, with millisecond precision.
            | * <p>
            | * Prior to JDK&nbsp;1.1, the class <code>Date</code> had two additional
            | * functions.  It allowed the interpretation of dates as year, month, day, hour,
            | * minute, and second values.  It also allowed the formatting and parsing
            | * of date strings.  Unfortunately, the API for these functions was not
            | * amenable to internationalization.  As of JDK&nbsp;1.1, the
            | * <code>Calendar</code> class should be used to convert between dates and time
            | * fields and the <code>DateFormat</code> class should be used to format and
            | * parse date strings.
            | * The corresponding methods in <code>Date</code> are deprecated.
            | * <p>
            | * Although the <code>Date</code> class is intended to reflect
            | * coordinated universal time (UTC), it may not do so exactly,
            | * depending on the host environment of the Java Virtual Machine.
            | * Nearly all modern operating systems assume that 1&nbsp;day&nbsp;=
            | * 24&nbsp;&times;&nbsp;60&nbsp;&times;&nbsp;60&nbsp;= 86400 seconds
            | * in all cases. In UTC, however, about once every year or two there
            | * is an extra second, called a "leap second." The leap
            | * second is always added as the last second of the day, and always
            | * on December 31 or June 30. For example, the last minute of the
            | * year 1995 was 61 seconds long, thanks to an added leap second.
            | * Most computer clocks are not accurate enough to be able to reflect
            | * the leap-second distinction.
            | * <p>
            | * Some computer standards are defined in terms of Greenwich mean
            | * time (GMT), which is equivalent to universal time (UT).  GMT is
            | * the "civil" name for the standard; UT is the
            | * "scientific" name for the same standard. The
            | * distinction between UTC and UT is that UTC is based on an atomic
            | * clock and UT is based on astronomical observations, which for all
            | * practical purposes is an invisibly fine hair to split. Because the
            | * earth's rotation is not uniform (it slows down and speeds up
            | * in complicated ways), UT does not always flow uniformly. Leap
            | * seconds are introduced as needed into UTC so as to keep UTC within
            | * 0.9 seconds of UT1, which is a version of UT with certain
            | * corrections applied. There are other time and date systems as
            | * well; for example, the time scale used by the satellite-based
            | * global positioning system (GPS) is synchronized to UTC but is
            | * <i>not</i> adjusted for leap seconds. An interesting source of
            | * further information is the U.S. Naval Observatory, particularly
            | * the Directorate of Time at:
            | * <blockquote><pre>
            | *     <a href=http://tycho.usno.navy.mil>http://tycho.usno.navy.mil</a>
            | * </pre></blockquote>
            | * <p>
            | * and their definitions of "Systems of Time" at:
            | * <blockquote><pre>
            | *     <a href=http://tycho.usno.navy.mil/systime.html>http://tycho.usno.navy.mil/systime.html</a>
            | * </pre></blockquote>
            | * <p>
            | * In all methods of class <code>Date</code> that accept or return
            | * year, month, date, hours, minutes, and seconds values, the
            | * following representations are used:
            | * <ul>
            | * <li>A year <i>y</i> is represented by the integer
            | *     <i>y</i>&nbsp;<code>-&nbsp;1900</code>.
            | * <li>A month is represented by an integer from 0 to 11; 0 is January,
            | *     1 is February, and so forth; thus 11 is December.
            | * <li>A date (day of month) is represented by an integer from 1 to 31
            | *     in the usual manner.
            | * <li>An hour is represented by an integer from 0 to 23. Thus, the hour
            | *     from midnight to 1 a.m. is hour 0, and the hour from noon to 1
            | *     p.m. is hour 12.
            | * <li>A minute is represented by an integer from 0 to 59 in the usual manner.
            | * <li>A second is represented by an integer from 0 to 61; the values 60 and
            | *     61 occur only for leap seconds and even then only in Java
            | *     implementations that actually track leap seconds correctly. Because
            | *     of the manner in which leap seconds are currently introduced, it is
            | *     extremely unlikely that two leap seconds will occur in the same
            | *     minute, but this specification follows the date and time conventions
            | *     for ISO C.
            | * </ul>
            | * <pre class="prettyprint">
            | * &lt;androidx.fragment.app.FragmentContainerView
            | *        xmlns:android="http://schemas.android.com/apk/res/android"
            | *        xmlns:app="http://schemas.android.com/apk/res-auto"
            | *        android:id="@+id/fragment_container_view"
            | *        android:layout_width="match_parent"
            | *        android:layout_height="match_parent"&gt;
            | * &lt;/androidx.fragment.app.FragmentContainerView&gt;
            | * </pre>
            | * <p>
            | * In all cases, arguments given to methods for these purposes need
            | * not fall within the indicated ranges; for example, a date may be
            | * specified as January 32 and is interpreted as meaning February 1.
            | *
            | * <pre class="prettyprint">
            | * class MyFragment extends Fragment {
            | *   public MyFragment() {
            | *     super(R.layout.fragment_main);
            | *   }
            | * }
            | * </pre>
            |
            | * @author  James Gosling
            | * @author  Arthur van Hoff
            | * @author  Alan Liu
            | * @see     java.text.DateFormat
            | * @see     java.util.Calendar
            | * @since   JDK1.0
            | * @apiSince 1
            | */
            |public class Date2 implements java.io.Serializable, java.lang.Cloneable, java.lang.Comparable<java.util.Date> {
            |    void x() { }
            |}
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = testOperation
        }
    }

    @Test
    fun `correctly parsed list`() {
        performJavadocTest { module ->
            val dateDescription = module.descriptionOf("Date2")!!
            assertEquals(6, dateDescription.firstChildOfType<Ul>().children.filterIsInstance<Li>().size)
        }
    }

    @Test
    fun `correctly parsed author tags`() {
        performJavadocTest { module ->
            val authors = module.findClasslike().documentation.values.single().childrenOfType<Author>()
            assertEquals(3, authors.size)
            assertEquals("James Gosling", authors[0].firstMemberOfType<Text>().text())
            assertEquals("Arthur van Hoff", authors[1].firstMemberOfType<Text>().text())
            assertEquals("Alan Liu", authors[2].firstMemberOfType<Text>().text())
        }
    }

    @Test
    fun `correctly parsed see tags`() {
        performJavadocTest { module ->
            val sees = module.findClasslike().documentation.values.single().childrenOfType<See>()
            assertEquals(2, sees.size)
            assertEquals(DRI("java.text", "DateFormat"), sees[0].address)
            assertEquals("java.text.DateFormat", sees[0].name)
            assertEquals(DRI("java.util", "Calendar"), sees[1].address)
            assertEquals("java.util.Calendar", sees[1].name)
        }
    }

    @Test
    fun `correctly parsed code block`(){
        performJavadocTest { module ->
            val dateDescription = module.descriptionOf("Date2")!!
            val preTagContent = dateDescription.firstChildOfType<Pre>().firstChildOfType<Text>()
            val expectedText = """<androidx.fragment.app.FragmentContainerView
       xmlns:android="http://schemas.android.com/apk/res/android"
       xmlns:app="http://schemas.android.com/apk/res-auto"
       android:id="@+id/fragment_container_view"
       android:layout_width="match_parent"
       android:layout_height="match_parent">
</androidx.fragment.app.FragmentContainerView>""".trimIndent()
            assertEquals(expectedText.trim(), preTagContent.body.trim())
        }
    }

    @Test
    fun `correctly parsed code block with curly braces (which PSI has problem with)`() {
        performJavadocTest { module ->
            val dateDescription = module.descriptionOf("Date2")!!
            val preTagContent = dateDescription.childrenOfType<Pre>()[1].firstChildOfType<Text>()
            val expectedText = """class MyFragment extends Fragment {
  public MyFragment() {
    super(R.layout.fragment_main);
  }
}""".trimIndent()
            assertEquals(expectedText.trim(), preTagContent.body.trim())
        }
    }

}
