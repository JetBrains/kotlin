public final class Bar /* test.Bar*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public java.lang.String toString();//  toString()

  public  Bar();//  .ctor()

  public boolean equals(@org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(java.lang.Object)

  public int hashCode();//  hashCode()
}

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

public final class UnionTypes /* test.UnionTypes*/ {
  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.String unionBoundAndReturnType(T);// <T>  unionBoundAndReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final java.lang.Object returnType();//  returnType()

  @org.jetbrains.annotations.Nullable()
  public final <T> java.lang.Integer unionBoundAndNullableReturnType(T);// <T>  unionBoundAndNullableReturnType(T)

  public  UnionTypes();//  .ctor()

  public final <T extends java.lang.CharSequence> void boundWithInterface(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.CharSequence>  boundWithInterface(T)

  public final <T extends java.lang.Comparable<? super T>> void bound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  bound(T)

  public final <T extends java.lang.Comparable<? super T>> void classAndUnionBound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  classAndUnionBound(T)

  public final <T extends java.lang.Comparable<? super T>> void unionAndClassBound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  unionAndClassBound(T)

  public final <T extends java.lang.Object & java.lang.Comparable<? super T>> void boundWithInterface(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Object & java.lang.Comparable<? super T>>  boundWithInterface(T)

  public final <T extends test.Base> void classAndUnionBound(@org.jetbrains.annotations.NotNull() T);// <T extends test.Base>  classAndUnionBound(T)

  public final <T> int unionBoundAndNullableReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  unionBoundAndNullableReturnType(T)

  public final <T> int unionBoundAndReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  unionBoundAndReturnType(T)

  public final <T> void bound(@org.jetbrains.annotations.NotNull() T);// <T>  bound(T)

  public final <T> void unionAndClassBound(@org.jetbrains.annotations.NotNull() T);// <T>  unionAndClassBound(T)

  public final void aliasParameter(@org.jetbrains.annotations.NotNull() java.lang.Object);//  aliasParameter(java.lang.Object)

  public final void aliasParameter(int);//  aliasParameter(int)

  public final void parameter(@org.jetbrains.annotations.NotNull() java.lang.Object);//  parameter(java.lang.Object)

  public final void parameter(int);//  parameter(int)
}

public final class UnionTypesKt /* test.UnionTypesKt*/ {
}
