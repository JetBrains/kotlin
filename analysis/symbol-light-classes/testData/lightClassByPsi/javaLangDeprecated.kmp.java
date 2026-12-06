public final class DeprecatedClass /* DeprecatedClass*/ {
  private final int propertyWithDeprecatedField = 1 /* initializer type: int */;

  private final int propertyWithExplicitlyDeprecatedField = 1 /* initializer type: int */;

  private int propertyWithDeprecatedAccessors = 1 /* initializer type: int */;

  public  DeprecatedClass();//  .ctor()

  public  DeprecatedClass(int);//  .ctor(int)

  public final int getPropertyWithDeprecatedAccessors();//  getPropertyWithDeprecatedAccessors()

  public final int getPropertyWithDeprecatedField();//  getPropertyWithDeprecatedField()

  public final int getPropertyWithExplicitlyDeprecatedField();//  getPropertyWithExplicitlyDeprecatedField()

  public final void deprecatedFunction();//  deprecatedFunction()

  public final void setPropertyWithDeprecatedAccessors(int);//  setPropertyWithDeprecatedAccessors(int)
}

public enum EnumClass /* EnumClass*/ {
  DeprecatedEntry;

  @org.jetbrains.annotations.NotNull()
  public static @org.jetbrains.annotations.NotNull() EnumClass @org.jetbrains.annotations.NotNull() [] values();//  values()

  @org.jetbrains.annotations.NotNull()
  public static @org.jetbrains.annotations.NotNull() EnumClass valueOf(@org.jetbrains.annotations.NotNull() java.lang.String) throws java.lang.IllegalArgumentException, java.lang.NullPointerException;//  valueOf(@org.jetbrains.annotations.NotNull() java.lang.String)

  @org.jetbrains.annotations.NotNull()
  public static @org.jetbrains.annotations.NotNull() kotlin.enums.EnumEntries<@org.jetbrains.annotations.NotNull() EnumClass> getEntries();//  getEntries()

  private  EnumClass();//  .ctor()
}
