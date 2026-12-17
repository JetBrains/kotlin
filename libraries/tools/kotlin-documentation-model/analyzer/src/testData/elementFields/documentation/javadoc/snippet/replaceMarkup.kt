// TODO KT-92988: `@replace` is not applied
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet :
 * public class Example {
 *     String config = "oldValue"; // @replace substring="oldValue" replacement="newValue"
 *     System.out.println("Hello World!");  // @replace regex='".*"' replacement="..."
 *
 *     // @replace region="credentials" regex="secret\d+" replacement="***"
 *     String password2 = "secret321";
 *     String password1 = "secret123";
 *     // @end region="credentials"
 *
 *     System.out.println("Hello World!");  // @replace regex='"(.*)"' replacement='"I said, $1"'
 * }}
 */
public class Test {}
