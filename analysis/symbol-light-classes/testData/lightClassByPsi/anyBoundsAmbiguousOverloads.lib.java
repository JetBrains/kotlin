public final class AnyBoundsAmbiguousOverloads /* AnyBoundsAmbiguousOverloads*/ {
  @kotlin.jvm.JvmName(name = "sameJvmName")
  public final <T, U extends java.lang.Comparable<? super U>> void sameJvmName(@org.jetbrains.annotations.NotNull() U);// <T, U extends java.lang.Comparable<? super U>>  sameJvmName(U)

  @kotlin.jvm.JvmName(name = "sameJvmName")
  public final <T, U extends java.lang.Object & java.lang.Comparable<? super U>> void sameJvmName(@org.jetbrains.annotations.NotNull() U);// <T, U extends java.lang.Object & java.lang.Comparable<? super U>>  sameJvmName(U)

  @org.jetbrains.annotations.NotNull()
  public final <T> java.lang.String returnType(T);// <T>  returnType(T)

  public  AnyBoundsAmbiguousOverloads();//  .ctor()

  public final <T> int returnType(@org.jetbrains.annotations.NotNull() T);// <T>  returnType(T)
}
