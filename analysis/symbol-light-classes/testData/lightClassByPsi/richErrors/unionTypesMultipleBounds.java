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

public final class UnionTypes /* test.UnionTypes*/ {
  public  UnionTypes();//  .ctor()

  public final <T extends java.lang.Comparable<? super @org.jetbrains.annotations.NotNull() T>> void boundWithInterface(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super @org.jetbrains.annotations.NotNull() T>>  boundWithInterface(@org.jetbrains.annotations.NotNull() T)

  public final <T extends test.Base> void classAndUnionBound(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T extends test.Base>  classAndUnionBound(@org.jetbrains.annotations.NotNull() T)
}
