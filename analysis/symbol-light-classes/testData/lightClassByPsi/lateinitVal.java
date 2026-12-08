@java.lang.annotation.Retention(value = java.lang.annotation.RetentionPolicy.RUNTIME)
public abstract @interface Anno /* Anno*/ {
}

public final class Bar /* Bar*/ extends Foo implements Named {
  @org.jetbrains.annotations.NotNull()
  private @org.jetbrains.annotations.NotNull() java.lang.String openProperty = "" /* initializer type: java.lang.String */;

  public final @org.jetbrains.annotations.NotNull() java.lang.String name;

  public final @org.jetbrains.annotations.NotNull() java.lang.String overriddenByLateinitVal;

  @java.lang.Override()
  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String getName();//  getName()

  @java.lang.Override()
  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String getOpenProperty();//  getOpenProperty()

  @java.lang.Override()
  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String getOverriddenByLateinitVal();//  getOverriddenByLateinitVal()

  @java.lang.Override()
  public void setOpenProperty(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setOpenProperty(@org.jetbrains.annotations.NotNull() java.lang.String)

  public  Bar();//  .ctor()
}

public class Foo /* Foo*/ {
  /* deprecated */ public final @org.jetbrains.annotations.NotNull() java.lang.String deprecated;

  private final @org.jetbrains.annotations.NotNull() java.lang.String privateProperty;

  private final @org.jetbrains.annotations.NotNull() java.lang.String withPrivateSetter;

  protected final @org.jetbrains.annotations.NotNull() java.lang.String protectedProperty;

  protected final @org.jetbrains.annotations.NotNull() java.lang.String withProtectedSetter;

  public final @org.jetbrains.annotations.NotNull() java.lang.String annotated;

  public final @org.jetbrains.annotations.NotNull() java.lang.String internalProperty;

  public final @org.jetbrains.annotations.NotNull() java.lang.String openProperty;

  public final @org.jetbrains.annotations.NotNull() java.lang.String overriddenByLateinitVal;

  public final @org.jetbrains.annotations.NotNull() java.lang.String plain;

  public final @org.jetbrains.annotations.NotNull() java.lang.String withAnnotatedSetter;

  public final @org.jetbrains.annotations.NotNull() java.lang.String withInternalSetter;

  public final @org.jetbrains.annotations.NotNull() java.lang.String withPropertyAnnotation;

  public final @org.jetbrains.annotations.NotNull() java.util.List<@org.jetbrains.annotations.NotNull() java.lang.String> list;

  public final @org.jetbrains.annotations.Nullable() java.lang.String nullable;

  public final int primitive;

  @Anno()
  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getAnnotated();//  getAnnotated()

  @org.jetbrains.annotations.NotNull()
  /* deprecated */ public final @org.jetbrains.annotations.NotNull() java.lang.String getDeprecated();//  getDeprecated()

  @org.jetbrains.annotations.NotNull()
  protected final @org.jetbrains.annotations.NotNull() java.lang.String getProtectedProperty();//  getProtectedProperty()

  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String getOpenProperty();//  getOpenProperty()

  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String getOverriddenByLateinitVal();//  getOverriddenByLateinitVal()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getInternalProperty$light_idea_test_case();//  getInternalProperty$light_idea_test_case()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getPlain();//  getPlain()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getWithAnnotatedSetter();//  getWithAnnotatedSetter()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getWithInternalSetter();//  getWithInternalSetter()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getWithPrivateSetter();//  getWithPrivateSetter()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getWithPropertyAnnotation();//  getWithPropertyAnnotation()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getWithProtectedSetter();//  getWithProtectedSetter()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.util.List<@org.jetbrains.annotations.NotNull() java.lang.String> getList();//  getList()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.Nullable() java.lang.String getNullable();//  getNullable()

  @org.jetbrains.annotations.NotNull()
  public final int getPrimitive();//  getPrimitive()

  public  Foo();//  .ctor()
}

public final class Generic /* Generic*/<T>  {
  public final T value;

  @org.jetbrains.annotations.NotNull()
  public final T getValue();//  getValue()

  public  Generic();//  .ctor()
}

public abstract interface Named /* Named*/ {
  @org.jetbrains.annotations.NotNull()
  public abstract @org.jetbrains.annotations.NotNull() java.lang.String getName();//  getName()
}

@java.lang.annotation.Retention(value = java.lang.annotation.RetentionPolicy.RUNTIME)
public abstract @interface ParamAnno /* ParamAnno*/ {
}
