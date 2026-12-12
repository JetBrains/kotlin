public abstract sealed interface A /* A*/ permits A.B {
  public static class B /* A.B*/ implements A {
    public  B();//  .ctor()
  }
}
