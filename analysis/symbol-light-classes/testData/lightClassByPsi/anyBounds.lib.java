public final class AnyBounds /* AnyBounds*/ {
  @org.jetbrains.annotations.NotNull()
  public final <T> int[] anyBoundAndPrimitiveArrayReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  anyBoundAndPrimitiveArrayReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.Integer[] anyBoundAndPrimitiveArrayReturnType(T);// <T>  anyBoundAndPrimitiveArrayReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.Object[] anyBoundAndArrayReturnType(T);// <T>  anyBoundAndArrayReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.Object[] anyBoundAndInProjectedArrayReturnType(T);// <T>  anyBoundAndInProjectedArrayReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.String anyBoundAndReturnType(T);// <T>  anyBoundAndReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.String anyBoundAndSuspendFunction(@org.jetbrains.annotations.NotNull() T, @org.jetbrains.annotations.NotNull() kotlin.coroutines.Continuation<? super java.lang.String>);// <T>  anyBoundAndSuspendFunction(T, kotlin.coroutines.Continuation<? super java.lang.String>)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.String[] anyBoundAndArrayReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  anyBoundAndArrayReturnType(T)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.String[] anyBoundAndInProjectedArrayReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  anyBoundAndInProjectedArrayReturnType(T)

  @org.jetbrains.annotations.Nullable()
  public final <T> java.lang.Integer anyBoundAndNullableReturnType(T);// <T>  anyBoundAndNullableReturnType(T)

  @org.jetbrains.annotations.Nullable()
  public final <T> java.lang.Object anyBoundAndSuspendFunction(T, @org.jetbrains.annotations.NotNull() kotlin.coroutines.Continuation<? super java.lang.String>);// <T>  anyBoundAndSuspendFunction(T, kotlin.coroutines.Continuation<? super java.lang.String>)

  public  AnyBounds();//  .ctor()

  public final <T extends java.lang.CharSequence> void anyBoundWithInterface(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.CharSequence>  anyBoundWithInterface(T)

  public final <T extends java.lang.Comparable<? super T>> void aliasToAnyBound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  aliasToAnyBound(T)

  public final <T extends java.lang.Comparable<? super T>> void anyBound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  anyBound(T)

  public final <T extends java.lang.Comparable<? super T>> void nullableAnyBound(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Comparable<? super T>>  nullableAnyBound(T)

  public final <T extends java.lang.Object & java.lang.Comparable<? super T>> void anyBoundWithInterface(@org.jetbrains.annotations.NotNull() T);// <T extends java.lang.Object & java.lang.Comparable<? super T>>  anyBoundWithInterface(T)

  public final <T> int anyBoundAndNullableReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  anyBoundAndNullableReturnType(T)

  public final <T> int anyBoundAndReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  anyBoundAndReturnType(T)

  public final <T> int anyBoundAndUnitReturnType(@org.jetbrains.annotations.NotNull() T);// <T>  anyBoundAndUnitReturnType(T)

  public final <T> void aliasToAnyBound(@org.jetbrains.annotations.NotNull() T);// <T>  aliasToAnyBound(T)

  public final <T> void anyBound(@org.jetbrains.annotations.NotNull() T);// <T>  anyBound(T)

  public final <T> void anyBoundAndUnitReturnType(T);// <T>  anyBoundAndUnitReturnType(T)

  public final <T> void nullableAnyBound(T);// <T>  nullableAnyBound(T)
}

public final class AnyBoundsKt /* AnyBoundsKt*/ {
}

public final class OverrideWithPrimitiveReturnType /* OverrideWithPrimitiveReturnType*/ implements ReturnTypeBox<java.lang.Integer> {
  @org.jetbrains.annotations.NotNull()
  public <V> java.lang.Integer overrideWithPrimitiveReturnType(@org.jetbrains.annotations.NotNull() V);// <V>  overrideWithPrimitiveReturnType(V)

  @org.jetbrains.annotations.NotNull()
  public final <V> java.lang.String overrideWithPrimitiveReturnType(V);// <V>  overrideWithPrimitiveReturnType(V)

  public  OverrideWithPrimitiveReturnType();//  .ctor()
}

public abstract interface ReturnTypeBox /* ReturnTypeBox*/<T>  {
  public abstract <V> T overrideWithPrimitiveReturnType(@org.jetbrains.annotations.NotNull() V);// <V>  overrideWithPrimitiveReturnType(V)
}
