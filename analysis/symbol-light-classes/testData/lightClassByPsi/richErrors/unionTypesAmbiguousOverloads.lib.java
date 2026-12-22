public class Base /* test.Base*/ {
  public  Base();//  .ctor()
}

public final class Foo /* test.Foo*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public java.lang.String toString();//  toString()

  public  Foo();//  .ctor()

  public boolean equals(@org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(java.lang.Object)

  public int hashCode();//  hashCode()
}

public final class UnionTypesAmbiguousOverloads /* test.UnionTypesAmbiguousOverloads*/ {
  @kotlin.jvm.JvmName(name = "arrayParameter")
  public final void arrayParameter(@org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.NotNull() java.lang.Number[]);//  arrayParameter(java.lang.Object, java.lang.Number[])

  @kotlin.jvm.JvmName(name = "arrayParameter")
  public final void arrayParameter(@org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.NotNull() java.lang.String[]);//  arrayParameter(java.lang.Object, java.lang.String[])

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String returnType(@org.jetbrains.annotations.NotNull() java.lang.Object);//  returnType(java.lang.Object)

  public  UnionTypesAmbiguousOverloads();//  .ctor()

  public final int returnType-CRrTtCE(@org.jetbrains.annotations.NotNull() java.lang.Object);//  returnType-CRrTtCE(java.lang.Object)
}
