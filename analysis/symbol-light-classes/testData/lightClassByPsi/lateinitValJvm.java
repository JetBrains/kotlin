public final class Foo /* Foo*/ {
  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() Foo.Companion Companion;

  private java.lang.Object renamed;

  private java.lang.Object synchronized;

  private static java.lang.Object inCompanion;

  private static java.lang.Object privateInCompanion;

  private static java.lang.Object staticInCompanion;

  @kotlin.jvm.JvmName(name = "renamedGetter")
  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String renamedGetter();//  renamedGetter()

  @kotlin.jvm.JvmName(name = "renamedSetter")
  public final void renamedSetter(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  renamedSetter(@org.jetbrains.annotations.NotNull() java.lang.String)

  @kotlin.jvm.Synchronized()
  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getSynchronized();//  getSynchronized()

  @kotlin.jvm.Synchronized()
  public final void setSynchronized(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setSynchronized(@org.jetbrains.annotations.NotNull() java.lang.String)

  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() java.lang.String getStaticInCompanion();//  getStaticInCompanion()

  public  Foo();//  .ctor()

  public static final void setStaticInCompanion(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setStaticInCompanion(@org.jetbrains.annotations.NotNull() java.lang.String)

  class Companion ...
}

public static final class Companion /* Foo.Companion*/ {
  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getInCompanion();//  getInCompanion()

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getStaticInCompanion();//  getStaticInCompanion()

  private  Companion();//  .ctor()

  private final @org.jetbrains.annotations.NotNull() java.lang.String getPrivateInCompanion();//  getPrivateInCompanion()

  private final void setPrivateInCompanion(@org.jetbrains.annotations.NotNull() java.lang.String);//  setPrivateInCompanion(@org.jetbrains.annotations.NotNull() java.lang.String)

  public final void setInCompanion(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setInCompanion(@org.jetbrains.annotations.NotNull() java.lang.String)

  public final void setStaticInCompanion(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setStaticInCompanion(@org.jetbrains.annotations.NotNull() java.lang.String)
}

public final class Obj /* Obj*/ {
  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() Obj INSTANCE;

  private static java.lang.Object inObject;

  private static java.lang.Object staticInObject;

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getInObject();//  getInObject()

  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() java.lang.String getStaticInObject();//  getStaticInObject()

  private  Obj();//  .ctor()

  public final void setInObject(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setInObject(@org.jetbrains.annotations.NotNull() java.lang.String)

  public static final void setStaticInObject(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setStaticInObject(@org.jetbrains.annotations.NotNull() java.lang.String)
}

public abstract interface WithCompanion /* WithCompanion*/ {
  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() WithCompanion.Companion Companion;

  class Companion ...
}

public static final class Companion /* WithCompanion.Companion*/ {
  private static java.lang.Object inInterfaceCompanion;

  @org.jetbrains.annotations.NotNull()
  public final @org.jetbrains.annotations.NotNull() java.lang.String getInInterfaceCompanion();//  getInInterfaceCompanion()

  private  Companion();//  .ctor()

  public final void setInInterfaceCompanion(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() java.lang.String);//  setInInterfaceCompanion(@org.jetbrains.annotations.NotNull() java.lang.String)
}
