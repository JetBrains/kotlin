public abstract sealed interface A /* A*/ permits A.B {
  public static final class B /* A.B*/ implements A {
    @org.jetbrains.annotations.NotNull()
    public static final A.B INSTANCE;

    @org.jetbrains.annotations.NotNull()
    public java.lang.String toString();//  toString()

    private  B();//  .ctor()

    public boolean equals(@org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(java.lang.Object)

    public int hashCode();//  hashCode()
  }
}
