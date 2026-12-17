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

public final class UnionConstructor /* test.UnionConstructor*/ {
  private  UnionConstructor(java.lang.Object);//  .ctor(java.lang.Object)

  public  UnionConstructor(int);//  .ctor(int)
}

public final class UnionTypes /* test.UnionTypes*/ {
  @org.jetbrains.annotations.NotNull()
  public final java.lang.Object returnType-Ihqns2Q();//  returnType-Ihqns2Q()

  private final void bound-impl(java.lang.Object);//  bound-impl(java.lang.Object)

  private final void boundWithInterface-impl(java.lang.Object);//  boundWithInterface-impl(java.lang.Object)

  private final void classAndUnionBound-impl(java.lang.Object);//  classAndUnionBound-impl(java.lang.Object)

  public  UnionTypes();//  .ctor()

  public final <T extends java.lang.CharSequence> void boundWithInterface(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.CharSequence>  boundWithInterface(T)

  public final <T extends java.lang.Comparable<? super T>> void bound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  bound(T)

  public final <T extends java.lang.Comparable<? super T>> void classAndUnionBound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  classAndUnionBound(T)

  public final void aliasParameter(int);//  aliasParameter(int)

  public final void aliasParameter-FjYo42Q(@org.jetbrains.annotations.NotNull() java.lang.Object);//  aliasParameter-FjYo42Q(java.lang.Object)

  public final void parameter(int);//  parameter(int)

  public final void parameter-CRrTtCE(@org.jetbrains.annotations.NotNull() java.lang.Object);//  parameter-CRrTtCE(java.lang.Object)
}

public final class UnionTypesKt /* test.UnionTypesKt*/ {
}
