@java.lang.annotation.Retention(value = java.lang.annotation.RetentionPolicy.RUNTIME)
public abstract @interface Anno /* Anno*/ {
}

public final class Bar /* Bar*/ extends Foo implements Named {
  @org.jetbrains.annotations.NotNull()
  private java.lang.String openProperty;

  public final java.lang.String name;

  public final java.lang.String overriddenByLateinitVal;

  @org.jetbrains.annotations.NotNull()
  public java.lang.String getName();//  getName()

  @org.jetbrains.annotations.NotNull()
  public java.lang.String getOpenProperty();//  getOpenProperty()

  @org.jetbrains.annotations.NotNull()
  public java.lang.String getOverriddenByLateinitVal();//  getOverriddenByLateinitVal()

  public  Bar();//  .ctor()

  public void setOpenProperty(@org.jetbrains.annotations.NotNull() java.lang.String);//  setOpenProperty(java.lang.String)
}

public class Foo /* Foo*/ {
  /* deprecated */ public final java.lang.String deprecated;

  private final java.lang.String nullable;

  private final java.lang.String privateProperty;

  protected final java.lang.String protectedProperty;

  public final java.lang.Integer primitive;

  public final java.lang.String annotated;

  public final java.lang.String internalProperty;

  public final java.lang.String openProperty;

  public final java.lang.String overriddenByLateinitVal;

  public final java.lang.String plain;

  public final java.lang.String withAnnotatedSetter;

  public final java.lang.String withInternalSetter;

  public final java.lang.String withPrivateSetter;

  public final java.lang.String withPropertyAnnotation;

  public final java.lang.String withProtectedSetter;

  public final java.util.List<java.lang.String> list;

  @Anno()
  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getAnnotated();//  getAnnotated()

  @org.jetbrains.annotations.NotNull()
  /* deprecated */ public final java.lang.String getDeprecated();//  getDeprecated()

  @org.jetbrains.annotations.NotNull()
  protected final java.lang.String getProtectedProperty();//  getProtectedProperty()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getInternalProperty$main();//  getInternalProperty$main()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getPlain();//  getPlain()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getWithAnnotatedSetter();//  getWithAnnotatedSetter()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getWithInternalSetter();//  getWithInternalSetter()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getWithPrivateSetter();//  getWithPrivateSetter()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getWithPropertyAnnotation();//  getWithPropertyAnnotation()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getWithProtectedSetter();//  getWithProtectedSetter()

  @org.jetbrains.annotations.NotNull()
  public final java.util.List<java.lang.String> getList();//  getList()

  @org.jetbrains.annotations.NotNull()
  public java.lang.String getOpenProperty();//  getOpenProperty()

  @org.jetbrains.annotations.NotNull()
  public java.lang.String getOverriddenByLateinitVal();//  getOverriddenByLateinitVal()

  @org.jetbrains.annotations.Nullable()
  public final java.lang.String getNullable();//  getNullable()

  public  Foo();//  .ctor()

  public final int getPrimitive();//  getPrimitive()
}

public final class Generic /* Generic*/<T>  {
  public final T value;

  public  Generic();//  .ctor()

  public final T getValue();//  getValue()
}

public abstract interface Named /* Named*/ {
  @org.jetbrains.annotations.NotNull()
  public abstract java.lang.String getName();//  getName()
}

@java.lang.annotation.Retention(value = java.lang.annotation.RetentionPolicy.RUNTIME)
public abstract @interface ParamAnno /* ParamAnno*/ {
}
