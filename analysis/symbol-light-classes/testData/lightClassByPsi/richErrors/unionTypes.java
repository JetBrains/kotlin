public final class Bar /* test.Bar*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String toString();//  toString()

  public  Bar();//  .ctor()

  public boolean equals(@org.jetbrains.annotations.Nullable() @org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(@org.jetbrains.annotations.Nullable() java.lang.Object)

  public int hashCode();//  hashCode()
}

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

public final class UnionConstructor /* test.UnionConstructor*/ {
  public  UnionConstructor(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object);//  .ctor(@org.jetbrains.annotations.NotNull() java.lang.Object)

  public  UnionConstructor(int);//  .ctor(int)
}

public final class UnionTypes /* test.UnionTypes*/ {
  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.Object returnType();//  returnType()

  public  UnionTypes();//  .ctor()

  public final <T extends java.lang.CharSequence> void boundWithInterface(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T extends java.lang.CharSequence>  boundWithInterface(@org.jetbrains.annotations.NotNull() T)

  public final <T extends java.lang.Comparable<? super @org.jetbrains.annotations.NotNull() T>> void bound(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super @org.jetbrains.annotations.NotNull() T>>  bound(@org.jetbrains.annotations.NotNull() T)

  public final <T extends java.lang.Comparable<? super @org.jetbrains.annotations.NotNull() T>> void classAndUnionBound(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super @org.jetbrains.annotations.NotNull() T>>  classAndUnionBound(@org.jetbrains.annotations.NotNull() T)

  public final <T> void bound(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T>  bound(@org.jetbrains.annotations.NotNull() T)

  public final <T> void boundWithInterface(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T>  boundWithInterface(@org.jetbrains.annotations.NotNull() T)

  public final <T> void classAndUnionBound(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() T);// <T>  classAndUnionBound(@org.jetbrains.annotations.NotNull() T)

  public final void aliasParameter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object);//  aliasParameter(@org.jetbrains.annotations.NotNull() java.lang.Object)

  public final void aliasParameter(int);//  aliasParameter(int)

  public final void parameter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.Object);//  parameter(@org.jetbrains.annotations.NotNull() java.lang.Object)

  public final void parameter(int);//  parameter(int)
}

public final class UnionTypesKt /* test.UnionTypesKt*/ {
}
