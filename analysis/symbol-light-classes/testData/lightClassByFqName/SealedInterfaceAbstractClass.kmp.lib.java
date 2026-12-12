public abstract interface A /* A*/ {
  public abstract void f();//  f()

  public static abstract class B /* A.B*/ implements A {
    public  B();//  .ctor()
  }
}
