// MODULE: main
// FILE: sample/SuperSuperclass.java
package sample;

/**
 * Super super docs
 */
public class SuperSuperclass {}

// FILE: sample/Superclass.java
package sample;

public class Superclass extends SuperSuperclass {}

// FILE: sample/Subclass.java
package sample;

/**
 * Subclass docs. {@inheritDoc} End of subclass docs
 */
public class Subclass extends Superclass {}
