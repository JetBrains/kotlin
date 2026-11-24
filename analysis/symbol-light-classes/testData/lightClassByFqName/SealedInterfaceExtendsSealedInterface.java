public abstract sealed interface A /* A*/ permits A.B {
  public static abstract sealed interface B /* A.B*/ extends A permits A.C {
  }

  public static final class C /* A.C*/ implements A.B {
    public  C();//  .ctor()
  }
}
