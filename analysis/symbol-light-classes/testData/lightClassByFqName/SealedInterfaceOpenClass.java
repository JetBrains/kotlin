public abstract sealed interface A /* A*/ permits A.B {
  public static non-sealed class B /* A.B*/ implements A {
    public  B();//  .ctor()
  }
}
