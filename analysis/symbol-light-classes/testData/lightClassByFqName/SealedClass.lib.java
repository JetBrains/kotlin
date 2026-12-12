public abstract sealed class A /* A*/ permits A.B {
  private  A();//  .ctor()

  public static final class B /* A.B*/ extends A {
    @org.jetbrains.annotations.NotNull()
    public static final A.B INSTANCE;

    @org.jetbrains.annotations.NotNull()
    public java.lang.String toString();//  toString()

    private  B();//  .ctor()

    public boolean equals(@org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(java.lang.Object)

    public int hashCode();//  hashCode()
  }
}
