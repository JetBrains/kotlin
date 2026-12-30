public abstract sealed interface A /* A*/ permits A.B {
  public static abstract interface B /* A.B*/ extends A {
  }
}
