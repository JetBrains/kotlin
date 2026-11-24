public abstract sealed class A /* A*/ {
  private  A();//  .ctor()

  public static abstract sealed class B /* A.B*/ extends A {
    private  B();//  .ctor()
  }

  public static final class C /* A.C*/ extends A.B {
    public  C();//  .ctor()
  }
}
