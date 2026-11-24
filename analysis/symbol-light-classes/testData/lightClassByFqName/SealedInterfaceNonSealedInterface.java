public abstract sealed interface A /* A*/ permits A.B {
  public static abstract non-sealed interface B /* A.B*/ extends A {
  }
}
