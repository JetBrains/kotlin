// MODULE: main
// FILE: sample/SubjectTags.java
package sample;

import java.io.ObjectStreamField;

/**
 * JavaDoc block tags with subjects.
 *
 * @param <T> the type parameter
 * @param missingParameter an unresolved parameter name
 * @param
 * @see SubjectTags the documented class
 * @see #serialField the documented field
 * @see "a quoted string is content, not a subject"
 * @see <a href="https://example.com">an HTML link is content, not a subject</a>
 * @provides Service the service provided by the module
 * @uses Service the service used by the module
 */
public class SubjectTags<T> {
    /**
     * Components of the serialized form.
     *
     * @serialField serialField String the whole field-name field-type description triple remains content
     * @serialField missingSerialField String a serial-field name remains in content and has no target
     */
    public static final ObjectStreamField[] serialPersistentFields = {
            new ObjectStreamField("serialField", String.class),
            new ObjectStreamField("missingSerialField", String.class),
    };

    /**
     * Field referenced by the class-level tags.
     */
    public String serialField;

    /**
     * Method with a value parameter.
     *
     * @param p the value parameter, see {@link SubjectTags the class} for details
     * @throws IllegalStateException when the state is illegal, see {@link #serialField}
     * @exception IllegalArgumentException when the argument is illegal
     */
    public void m(int p) {
    }
}

interface Service {
}
