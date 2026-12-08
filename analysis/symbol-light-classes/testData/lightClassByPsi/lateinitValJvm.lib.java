public final class Foo /* Foo*/ {
  @org.jetbrains.annotations.NotNull()
  public static final Foo.Companion Companion;

  private static final java.lang.String privateInCompanion;

  public final java.lang.String renamed;

  public final java.lang.String synchronized;

  public static final java.lang.String inCompanion;

  public static final java.lang.String staticInCompanion;

  @kotlin.jvm.JvmName(name = "renamedGetter")
  @org.jetbrains.annotations.NotNull()
  public final java.lang.String renamedGetter();//  renamedGetter()

  @org.jetbrains.annotations.NotNull()
  public final synchronized java.lang.String getSynchronized();//  getSynchronized()

  @org.jetbrains.annotations.NotNull()
  public static final java.lang.String getStaticInCompanion();//  getStaticInCompanion()

  public  Foo();//  .ctor()

  class Companion ...
}

public static final class Companion /* Foo.Companion*/ {
  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getInCompanion();//  getInCompanion()

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getStaticInCompanion();//  getStaticInCompanion()

  private  Companion();//  .ctor()
}

public final class Obj /* Obj*/ {
  @org.jetbrains.annotations.NotNull()
  public static final Obj INSTANCE;

  public static final java.lang.String inObject;

  public static final java.lang.String staticInObject;

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getInObject();//  getInObject()

  @org.jetbrains.annotations.NotNull()
  public static final java.lang.String getStaticInObject();//  getStaticInObject()

  private  Obj();//  .ctor()
}

public abstract interface WithCompanion /* WithCompanion*/ {
  @org.jetbrains.annotations.NotNull()
  public static final WithCompanion.Companion Companion;

  class Companion ...
}

public static final class Companion /* WithCompanion.Companion*/ {
  public static final java.lang.String inInterfaceCompanion;

  @org.jetbrains.annotations.NotNull()
  public final java.lang.String getInInterfaceCompanion();//  getInInterfaceCompanion()

  private  Companion();//  .ctor()
}
