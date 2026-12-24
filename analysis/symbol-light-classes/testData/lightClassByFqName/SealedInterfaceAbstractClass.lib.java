public abstract sealed interface A /* A*/ permits A.B {
  public abstract void f();//  f()

  public static abstract class B /* A.B*/ implements A {
    public  B();//  .ctor()
  }
}
