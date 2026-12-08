@java.lang.annotation.Retention(value = java.lang.annotation.RetentionPolicy.RUNTIME)
public abstract @interface Anno /* Anno*/ {
}

public final class Bar /* Bar*/ extends Foo implements Named {
  @org.jetbrains.annotations.NotNull()
  private @org.jetbrains.annotations.NotNull() java.lang.String openProperty = "" /* initializer type: java.lang.String */;

  private java.lang.Object name;

  private java.lang.Object overriddenByLateinitVal;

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

  @java.lang.Override()
  public void setOverriddenByLateinitVal(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setOverriddenByLateinitVal(@org.jetbrains.annotations.NotNull() java.lang.String)

  public  Bar();//  .ctor()

  public void setName(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setName(@org.jetbrains.annotations.NotNull() java.lang.String)
}

public class Foo /* Foo*/ {
  /* deprecated */ private java.lang.Object deprecated;

  private java.lang.Object annotated;

  private java.lang.Object internalProperty;

  private java.lang.Object list;

  private java.lang.Object nullable;

  private java.lang.Object openProperty;

  private java.lang.Object overriddenByLateinitVal;

  private java.lang.Object plain;

  private java.lang.Object primitive;

  private java.lang.Object privateProperty;

  private java.lang.Object protectedProperty;

  private java.lang.Object withAnnotatedSetter;

  private java.lang.Object withInternalSetter;

  private java.lang.Object withPrivateSetter;

  private java.lang.Object withPropertyAnnotation;

  private java.lang.Object withProtectedSetter;

  /* deprecated */ public final void setDeprecated(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setDeprecated(@org.jetbrains.annotations.NotNull() java.lang.String)

  @Anno()
  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getAnnotated();//  getAnnotated()

  @Anno()
  public final void setAnnotated(@ParamAnno() @org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setAnnotated(@org.jetbrains.annotations.NotNull() java.lang.String)

  @Anno()
  public final void setWithAnnotatedSetter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setWithAnnotatedSetter(@org.jetbrains.annotations.NotNull() java.lang.String)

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

  @org.jetbrains.annotations.Nullable()
  public final @org.jetbrains.annotations.Nullable() java.lang.String getNullable();//  getNullable()

  private final @org.jetbrains.annotations.NotNull() java.lang.String getPrivateProperty();//  getPrivateProperty()

  private final void setPrivateProperty(@org.jetbrains.annotations.NotNull() java.lang.String);//  setPrivateProperty(@org.jetbrains.annotations.NotNull() java.lang.String)

  private final void setWithPrivateSetter(@org.jetbrains.annotations.NotNull() java.lang.String);//  setWithPrivateSetter(@org.jetbrains.annotations.NotNull() java.lang.String)

  protected final void setProtectedProperty(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setProtectedProperty(@org.jetbrains.annotations.NotNull() java.lang.String)

  protected final void setWithProtectedSetter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setWithProtectedSetter(@org.jetbrains.annotations.NotNull() java.lang.String)

  public  Foo();//  .ctor()

  public final int getPrimitive();//  getPrimitive()

  public final void setInternalProperty$light_idea_test_case(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setInternalProperty$light_idea_test_case(@org.jetbrains.annotations.NotNull() java.lang.String)

  public final void setList(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.util.List<@org.jetbrains.annotations.NotNull() java.lang.String>);//  setList(@org.jetbrains.annotations.NotNull() java.util.List<@org.jetbrains.annotations.NotNull() java.lang.String>)

  public final void setNullable(@org.jetbrains.annotations.Nullable() @org.jetbrains.annotations.Nullable() java.lang.String);//  setNullable(@org.jetbrains.annotations.Nullable() java.lang.String)

  public final void setPlain(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setPlain(@org.jetbrains.annotations.NotNull() java.lang.String)

  public final void setPrimitive(int);//  setPrimitive(int)

  public final void setWithInternalSetter$light_idea_test_case(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setWithInternalSetter$light_idea_test_case(@org.jetbrains.annotations.NotNull() java.lang.String)

  public final void setWithPropertyAnnotation(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setWithPropertyAnnotation(@org.jetbrains.annotations.NotNull() java.lang.String)

  public void setOpenProperty(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setOpenProperty(@org.jetbrains.annotations.NotNull() java.lang.String)

  public void setOverriddenByLateinitVal(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setOverriddenByLateinitVal(@org.jetbrains.annotations.NotNull() java.lang.String)
}

public final class Generic /* Generic*/<T>  {
  private java.lang.Object value;

  public  Generic();//  .ctor()

  public final T getValue();//  getValue()

  public final void setValue(T);//  setValue(T)
}

public abstract interface Named /* Named*/ {
  @org.jetbrains.annotations.NotNull()
  public abstract @org.jetbrains.annotations.NotNull() java.lang.String getName();//  getName()
}

@java.lang.annotation.Retention(value = java.lang.annotation.RetentionPolicy.RUNTIME)
public abstract @interface ParamAnno /* ParamAnno*/ {
}
