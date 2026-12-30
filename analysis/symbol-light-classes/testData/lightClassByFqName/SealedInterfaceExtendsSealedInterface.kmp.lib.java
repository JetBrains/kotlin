public abstract interface A /* A*/ {
  public static abstract interface B /* A.B*/ extends A {
  }

  public static final class C /* A.C*/ implements A.B {
    public  C();//  .ctor()
  }
}
