public abstract sealed class A /* A*/ permits A.B {
  private  A();//  .ctor()

  public static abstract sealed class B /* A.B*/ extends A permits A.C {
    private  B();//  .ctor()
  }

  public static final class C /* A.C*/ extends A.B {
    public  C();//  .ctor()
  }
}
