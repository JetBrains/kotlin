// MODULE: main
// FILE: sample/SuperInterface.java
package sample;

/**
 * Super interface docs
 */
public interface SuperInterface {}

// FILE: sample/Superclass.java
package sample;

/**
 * Super class docs
 */
public class Superclass {}

// FILE: sample/Subclass.java
package sample;

/**
 * Subclass docs. {@inheritDoc} End of subclass docs
 */
public class Subclass extends Superclass implements SuperInterface {}
