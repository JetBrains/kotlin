public final class DeprecatedKt /* foo.DeprecatedKt*/ {
  /* deprecated */ private static boolean deprecatedVariable;

  /* deprecated */ private static int deprecatedErrorVariable;

  @org.jetbrains.annotations.NotNull()
  private static java.lang.String deprecatedAccessors;

  @org.jetbrains.annotations.NotNull()
  private static java.lang.String deprecatedErrorAccessors;

  /* deprecated */ public static final boolean getDeprecatedVariable();//  getDeprecatedVariable()

  /* deprecated */ public static final int getDeprecatedErrorVariable();//  getDeprecatedErrorVariable()

  /* deprecated */ public static final void setDeprecatedErrorVariable(int);//  setDeprecatedErrorVariable(int)

  /* deprecated */ public static final void setDeprecatedVariable(boolean);//  setDeprecatedVariable(boolean)

  @kotlin.Deprecated(message = "deprecated function")
  public static final void deprecatedFunction(int);//  deprecatedFunction(int)

  @kotlin.Deprecated(message = "deprecated getter")
  @org.jetbrains.annotations.NotNull()
  public static final java.lang.String getDeprecatedAccessors();//  getDeprecatedAccessors()

  @kotlin.Deprecated(message = "deprecated setter")
  public static final void setDeprecatedAccessors(@org.jetbrains.annotations.NotNull() java.lang.String);//  setDeprecatedAccessors(java.lang.String)

  @kotlin.Deprecated(message = "error function", replaceWith = @kotlin.ReplaceWith(expression = "function", imports = {}), level = kotlin.DeprecationLevel.ERROR)
  public static final void deprecatedErrorFunction();//  deprecatedErrorFunction()

  @kotlin.Deprecated(message = "error getter", replaceWith = @kotlin.ReplaceWith(expression = "new getter", imports = {}), level = kotlin.DeprecationLevel.ERROR)
  @org.jetbrains.annotations.NotNull()
  public static final java.lang.String getDeprecatedErrorAccessors();//  getDeprecatedErrorAccessors()

  @kotlin.Deprecated(message = "error setter", replaceWith = @kotlin.ReplaceWith(expression = "new setter", imports = {}), level = kotlin.DeprecationLevel.ERROR)
  public static final void setDeprecatedErrorAccessors(@org.jetbrains.annotations.NotNull() java.lang.String);//  setDeprecatedErrorAccessors(java.lang.String)
}
