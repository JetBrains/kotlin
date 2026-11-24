public abstract sealed class A /* A*/ permits A.B {
  private  A();//  .ctor()

  public static final class B /* A.B*/ extends A {
    @org.jetbrains.annotations.NotNull()
    public static final @org.jetbrains.annotations.NotNull() A.B INSTANCE;

    @org.jetbrains.annotations.NotNull()
    public @org.jetbrains.annotations.NotNull() java.lang.String toString();//  toString()

    private  B();//  .ctor()

    public boolean equals(@org.jetbrains.annotations.Nullable() @org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(@org.jetbrains.annotations.Nullable() java.lang.Object)

    public int hashCode();//  hashCode()
  }
}
