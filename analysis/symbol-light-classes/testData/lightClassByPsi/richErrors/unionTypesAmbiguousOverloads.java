public class Base /* test.Base*/ {
  public  Base();//  .ctor()
}

public final class Foo /* test.Foo*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String toString();//  toString()

  public  Foo();//  .ctor()

  public boolean equals(@org.jetbrains.annotations.Nullable() @org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(@org.jetbrains.annotations.Nullable() java.lang.Object)

  public int hashCode();//  hashCode()
}

public final class UnionTypesAmbiguousOverloads /* test.UnionTypesAmbiguousOverloads*/ {
  @kotlin.jvm.JvmName(name = "arrayParameter")
  public final void arrayParameter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Number @org.jetbrains.annotations.NotNull() []);//  arrayParameter(@org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.NotNull() java.lang.Number @org.jetbrains.annotations.NotNull() [])

  @kotlin.jvm.JvmName(name = "arrayParameter")
  public final void arrayParameter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String @org.jetbrains.annotations.NotNull() []);//  arrayParameter(@org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.NotNull() java.lang.String @org.jetbrains.annotations.NotNull() [])

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String returnType(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object);//  returnType(@org.jetbrains.annotations.NotNull() java.lang.Object)

  public  UnionTypesAmbiguousOverloads();//  .ctor()

  public final int returnType(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object);//  returnType(@org.jetbrains.annotations.NotNull() java.lang.Object)
}
