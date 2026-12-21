// TODO KT-92988: `@replace` is not applied
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet :
 * String s = "hello".toUpperCase().trim(); // @link substring="toUpperCase" target="String#toUpperCase()" @link substring="trim" target="String#trim()" @replace substring="hello" replacement="..."
 * }
 */
public class Test {}
