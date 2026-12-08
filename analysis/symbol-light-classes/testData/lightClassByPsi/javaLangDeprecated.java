@java.lang.Deprecated()
/* not deprecated */ public final class DeprecatedClass /* DeprecatedClass*/ {
  @java.lang.Deprecated()
  /* not deprecated */ private final int propertyWithDeprecatedField = 1 /* initializer type: int */;

  @java.lang.Deprecated()
  /* not deprecated */ private final int propertyWithExplicitlyDeprecatedField = 1 /* initializer type: int */;

  private int propertyWithDeprecatedAccessors = 1 /* initializer type: int */;

  @java.lang.Deprecated()
  /* not deprecated */ public  DeprecatedClass();//  .ctor()

  @java.lang.Deprecated()
  /* not deprecated */ public  DeprecatedClass(int);//  .ctor(int)

  @java.lang.Deprecated()
  /* not deprecated */ public final int getPropertyWithDeprecatedAccessors();//  getPropertyWithDeprecatedAccessors()

  @java.lang.Deprecated()
  /* not deprecated */ public final void deprecatedFunction();//  deprecatedFunction()

  @java.lang.Deprecated()
  /* not deprecated */ public final void setPropertyWithDeprecatedAccessors(int);//  setPropertyWithDeprecatedAccessors(int)

  public final int getPropertyWithDeprecatedField();//  getPropertyWithDeprecatedField()

  public final int getPropertyWithExplicitlyDeprecatedField();//  getPropertyWithExplicitlyDeprecatedField()
}

public enum EnumClass /* EnumClass*/ {
  @java.lang.Deprecated() /* not deprecated */ DeprecatedEntry;

  @org.jetbrains.annotations.NotNull()
  public static @org.jetbrains.annotations.NotNull() EnumClass @org.jetbrains.annotations.NotNull() [] values();//  values()

  @org.jetbrains.annotations.NotNull()
  public static @org.jetbrains.annotations.NotNull() EnumClass valueOf(@org.jetbrains.annotations.NotNull() java.lang.String) throws java.lang.IllegalArgumentException, java.lang.NullPointerException;//  valueOf(@org.jetbrains.annotations.NotNull() java.lang.String)

  @org.jetbrains.annotations.NotNull()
  public static @org.jetbrains.annotations.NotNull() kotlin.enums.EnumEntries<@org.jetbrains.annotations.NotNull() EnumClass> getEntries();//  getEntries()

  private  EnumClass();//  .ctor()
}
