public abstract sealed interface A /* A*/ {
  public static abstract sealed interface B /* A.B*/ extends A {
  }

  public static final class C /* A.C*/ implements A.B {
    public  C();//  .ctor()
  }
}
