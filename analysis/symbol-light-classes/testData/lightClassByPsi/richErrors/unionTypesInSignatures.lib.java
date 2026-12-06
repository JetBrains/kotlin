public final class AccessDenied /* test.AccessDenied*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public static final test.AccessDenied INSTANCE;

  @org.jetbrains.annotations.NotNull()
  public java.lang.String toString();//  toString()

  private  AccessDenied();//  .ctor()

  public boolean equals(@org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(java.lang.Object)

  public int hashCode();//  hashCode()
}

public final class NotFound /* test.NotFound*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public java.lang.String toString();//  toString()

  public  NotFound();//  .ctor()

  public boolean equals(@org.jetbrains.annotations.Nullable() java.lang.Object);//  equals(java.lang.Object)

  public int hashCode();//  hashCode()
}

public final class UnionTypesInSignatures /* test.UnionTypesInSignatures*/ {
  @org.jetbrains.annotations.NotNull()
  private final java.lang.Object property;

  @org.jetbrains.annotations.Nullable()
  private java.lang.Object nullableProperty;

  @kotlin.jvm.JvmOverloads()
  public final void defaultValue();//  defaultValue()

  @kotlin.jvm.JvmOverloads()
  public final void defaultValue(@org.jetbrains.annotations.NotNull() java.lang.Object);//  defaultValue(java.lang.Object)

  @org.jetbrains.annotations.NotNull()
  public final java.lang.Object errors(@org.jetbrains.annotations.NotNull() java.lang.Object);//  errors(java.lang.Object)

  @org.jetbrains.annotations.NotNull()
  public final java.lang.Object getProperty();//  getProperty()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.Object primitive(@org.jetbrains.annotations.NotNull() java.lang.Object);//  primitive(java.lang.Object)

  @org.jetbrains.annotations.NotNull()
  public final java.util.Map<java.lang.String, java.lang.Object> typeArgument(@org.jetbrains.annotations.NotNull() java.util.List<? extends java.lang.Object>);//  typeArgument(java.util.List<? extends java.lang.Object>)

  @org.jetbrains.annotations.Nullable()
  public final java.lang.Object getNullableProperty();//  getNullableProperty()

  @org.jetbrains.annotations.Nullable()
  public final java.lang.Object nullable(@org.jetbrains.annotations.Nullable() java.lang.Object);//  nullable(java.lang.Object)

  @org.jetbrains.annotations.Nullable()
  public final java.lang.Object suspendFunction(@org.jetbrains.annotations.NotNull() kotlin.coroutines.Continuation<java.lang.Object>);//  suspendFunction(kotlin.coroutines.Continuation<java.lang.Object>)

  public  UnionTypesInSignatures(@org.jetbrains.annotations.NotNull() java.lang.Object, @org.jetbrains.annotations.Nullable() java.lang.Object);//  .ctor(java.lang.Object, java.lang.Object)

  public final /* vararg */ void varargParameter(@org.jetbrains.annotations.NotNull() java.lang.Object...);//  varargParameter(java.lang.Object[])

  public final void functionType(@org.jetbrains.annotations.NotNull() kotlin.jvm.functions.Function1<java.lang.Object, ? extends java.lang.Object>);//  functionType(kotlin.jvm.functions.Function1<java.lang.Object, ? extends java.lang.Object>)

  public final void receiver(@org.jetbrains.annotations.NotNull() java.lang.Object);//  receiver(java.lang.Object)

  public final void setNullableProperty(@org.jetbrains.annotations.Nullable() java.lang.Object);//  setNullableProperty(java.lang.Object)
}

public final class UnionTypesInSignaturesKt /* test.UnionTypesInSignaturesKt*/ {
  @org.jetbrains.annotations.NotNull()
  public static final java.lang.Object topLevel(@org.jetbrains.annotations.NotNull() java.lang.Object);//  topLevel(java.lang.Object)
}
