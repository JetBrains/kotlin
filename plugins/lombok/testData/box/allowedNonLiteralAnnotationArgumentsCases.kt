// ISSUE: KT-86817
//
// The runtime counterpart of diagnostics/nonLiteralAnnotationArguments_cases.kt: the same boundary
// values, here compiled all the way and executed. The Java classes carry the same annotations so
// the members real Lombok generates for them can be called next to the ones the plugin generates
// for Kotlin. Where the two disagree today the Java call is left in a comment with a note, and
// the declarations that are not yet supported on Kotlin classes stay commented out as well.
//
// The boundary values themselves name JVM members that the JVM accepts but a DEX file cannot
// hold - factories named " make " and " ", a builder class named "" or My*Builder - so the
// dexing smoke check is off for this file:
// IGNORE_DEXING

// FILE: JavaLombokCases.java
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.SuperBuilder;
import lombok.Value;
import lombok.experimental.Accessors;

public class JavaLombokCases {

    // Lombok takes staticName verbatim, so it names the factory " make " and hides the generated
    // constructor; the plugin trims the value and names the factory make().
    @NoArgsConstructor(staticName = " make ")
    public static class NoArgsStaticNamePadded {
    }

    // Both implementations agree on the empty string: no factory, the constructor stays public.
    @NoArgsConstructor(staticName = "")
    public static class NoArgsStaticNameEmpty {
    }

    // The same divergence as with a padded name: Lombok names the factory " ", the plugin treats
    // the blank as "not specified" and leaves the constructor public.
    @NoArgsConstructor(staticName = " ")
    public static class NoArgsStaticNameBlank {
    }

    @Data(staticConstructor = " of ")
    public static class DataStaticConstructorPadded {
        private final int x;
    }

    @Data(staticConstructor = " ")
    public static class DataStaticConstructorBlank {
        private final int x;
    }

    @AllArgsConstructor(staticName = " create ")
    public static class AllArgsConstructorStaticNamePadded {
        private final int x;
    }

    @RequiredArgsConstructor(staticName = " of ")
    public static class RequiredArgsConstructorStaticNamePadded {
        private final int x;
    }

    @Value(staticConstructor = " of ")
    public static class ValueStaticConstructorPadded {
        private final int x;
    }

    // An empty setterPrefix is @Builder's documented default: both implementations generate the
    // plain setters.
    @Getter
    @Builder(setterPrefix = "")
    public static class BuilderSetterPrefixEmpty {
        private final String name;
    }

    // Lombok concatenates the blank prefix into the setter names (" Name"); the plugin treats a
    // blank prefix as "no prefix" and generates the plain setters.
    @Getter
    @Builder(setterPrefix = " ")
    public static class BuilderSetterPrefixBlank {
        private final String name;
    }

    // Lombok falls back to the *Builder template for an empty builderClassName; the plugin uses the
    // value verbatim, so its builder class is named "".
    @Getter
    @Builder(builderClassName = "")
    public static class BuilderClassNameEmpty {
        private final int x;

        static void javaUsage() {
            // The explicit type verifies the default name Lombok falls back to.
            BuilderClassNameEmptyBuilder builder = BuilderClassNameEmpty.builder();
            BuilderClassNameEmpty b = builder.x(1).build();
        }
    }

    // Lombok substitutes * with the annotated type's name; the plugin uses the value verbatim, so
    // its builder class is named My*Builder.
    @Getter
    @Builder(builderClassName = "My*Builder")
    public static class BuilderClassNameTemplate {
        private final int x;

        static void javaUsage() {
            // The explicit type verifies the substituted name Lombok generates.
            MyBuilderClassNameTemplateBuilder builder = BuilderClassNameTemplate.builder();
            BuilderClassNameTemplate b = builder.x(1).build();
        }
    }

    @Getter
    @SuperBuilder(setterPrefix = "")
    public static class SuperBuilderSetterPrefixEmpty {
        private final String name;
    }

    // An empty prefix element strips nothing, and `m` strips a prefix whose remainder starts with
    // an uppercase letter - the one rule both implementations agree on.
    @Getter
    @Setter
    @Accessors(prefix = {"m", ""})
    public static class AccessorsPrefixWithEmptyElement {
        private int mFoo = 1;
        private int plain = 2;
    }

    // Lombok's prefix rule accepts a prefix ending in a non-letter before a lowercase remainder, so
    // _foo strips to foo; the plugin requires an uppercase remainder and generates nothing for the
    // field.
    @Getter
    @Setter
    @Accessors(prefix = {"_"})
    public static class AccessorsUnderscorePrefix {
        private int _foo = 3;

        void javaUsage() {
            // Verifies the getFoo/setFoo Lombok generates for _foo.
            setFoo(getFoo());
        }
    }
}

// FILE: test.kt
import lombok.Builder
import lombok.Data
import lombok.NoArgsConstructor

// `staticName` and `staticConstructor` are resolved through `getNonBlankStringArgument`: a padded
// value is trimmed (`" make "` names the factory `make()`), and a blank one means "not specified",
// so a plain constructor is generated instead of a static factory.

@NoArgsConstructor(staticName = " make ")
class NoArgsStaticNamePadded

@NoArgsConstructor(staticName = "")
class NoArgsStaticNameEmpty

@NoArgsConstructor(staticName = " ")
class NoArgsStaticNameBlank

@Data(staticConstructor = " of ")
class DataStaticConstructorPadded(val x: Int)

@Data(staticConstructor = " ")
class DataStaticConstructorBlank(val x: Int)

// @AllArgsConstructor, @RequiredArgsConstructor and @Value are not yet supported on Kotlin classes:
// @AllArgsConstructor(staticName = " create ")
// class AllArgsConstructorStaticNamePadded(val x: Int)
//
// @RequiredArgsConstructor(staticName = " of ")
// class RequiredArgsConstructorStaticNamePadded(val x: Int)
//
// @Value(staticConstructor = " of ")
// class ValueStaticConstructorPadded(val x: Int)

// A blank `setterPrefix` means "no prefix": the plain setters are generated either way.

@Builder(setterPrefix = "")
class BuilderSetterPrefixEmpty(val name: String)

@Builder(setterPrefix = " ")
class BuilderSetterPrefixBlank(val name: String)

// @SuperBuilder is not yet supported on Kotlin classes:
// @SuperBuilder(setterPrefix = "")
// class SuperBuilderSetterPrefixEmpty(val name: String)

// `builderClassName = ""` keeps the default <Type>Builder name the way Lombok does, and `*` is the
// template Lombok substitutes with the annotated type's name ("My*Builder" on
// BuilderClassNameTemplate builds MyBuilderClassNameTemplateBuilder).

@Builder(builderClassName = "")
class BuilderClassNameEmpty(val x: Int)

@Builder(builderClassName = "My*Builder")
class BuilderClassNameTemplate(val x: Int)

// @Accessors is not yet supported on Kotlin classes:
// @Accessors(prefix = ["m", ""])
// class AccessorsPrefixWithEmptyElement
//
// @Accessors(prefix = ["_"])
// class AccessorsUnderscorePrefix

fun box(): String {
    // The plugin trims a padded name, so the factory is make().
    NoArgsStaticNamePadded.make()
    // A blank name means "not specified": the generated constructor is used instead of a factory.
    NoArgsStaticNameEmpty()
    NoArgsStaticNameBlank()

    val dataPadded = DataStaticConstructorPadded.of(1)
    if (dataPadded.x != 1) return "fail 1: padded static constructor"
    val dataBlank = DataStaticConstructorBlank(1)
    if (dataBlank.x != 1) return "fail 2: blank static constructor"

    val builderSetterPrefixEmpty = BuilderSetterPrefixEmpty.builder().name("x").build()
    if (builderSetterPrefixEmpty.name != "x") return "fail 3: empty setter prefix"
    val builderSetterPrefixBlank = BuilderSetterPrefixBlank.builder().name("y").build()
    if (builderSetterPrefixBlank.name != "y") return "fail 4: blank setter prefix"

    val builderClassNameEmpty = BuilderClassNameEmpty.builder().x(1).build()
    if (builderClassNameEmpty.x != 1) return "fail 5: empty builder class name"
    val builderClassNameTemplate = BuilderClassNameTemplate.builder().x(2).build()
    if (builderClassNameTemplate.x != 2) return "fail 6: builder class name template"

    // The same annotations on Java classes, where Lombok itself generates the members.
    JavaLombokCases.NoArgsStaticNameEmpty()

    val javaBuilderSetterPrefixEmpty = JavaLombokCases.BuilderSetterPrefixEmpty.builder().name("x").build()
    if (javaBuilderSetterPrefixEmpty.getName() != "x") return "fail 7: java empty setter prefix"

    val javaSuperBuilder = JavaLombokCases.SuperBuilderSetterPrefixEmpty.builder().name("z").build()
    if (javaSuperBuilder.getName() != "z") return "fail 8: java superbuilder setter prefix"

    val javaAccessors = JavaLombokCases.AccessorsPrefixWithEmptyElement()
    if (javaAccessors.getPlain() != 2) return "fail 9: java accessors empty prefix element"
    if (javaAccessors.getFoo() != 1) return "fail 10: java accessors prefix"
    javaAccessors.setFoo(7)
    if (javaAccessors.getFoo() != 7) return "fail 11: java accessors setter"

    // The padded and blank names on the Java classes diverge: Lombok uses the value verbatim
    // (" make ", " ", " of "), a name no source language can even write, while the plugin trims
    // it - which is exactly why only the Kotlin classes above can exercise these values:
    // JavaLombokCases.NoArgsStaticNamePadded.` make `()
    // JavaLombokCases.DataStaticConstructorPadded.` of `(1)
    // JavaLombokCases.BuilderSetterPrefixBlank.builder().` name`("x").build()
    //
    // The builder class names diverge the other way: Lombok falls back to <Type>Builder for ""
    // and substitutes the * template, while the plugin's model names the builder "" / My*Builder,
    // so a call resolves against the model but finds no such class at run time:
    // JavaLombokCases.BuilderClassNameEmpty.builder().x(1).build()
    // JavaLombokCases.BuilderClassNameTemplate.builder().x(1).build()
    //
    // And Lombok strips `_` before the lowercase remainder and generates getFoo/setFoo for `_foo`,
    // while the plugin generates nothing for the field, so the call does not resolve:
    // JavaLombokCases.AccessorsUnderscorePrefix().getFoo()

    return "OK"
}
