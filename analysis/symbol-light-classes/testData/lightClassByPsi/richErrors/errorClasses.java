public final class AccessDenied /* test.AccessDenied*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() test.AccessDenied INSTANCE;

  private  AccessDenied();//  .ctor()
}

public final class NotFound /* test.NotFound*/ extends kotlin.RichError {
  private final int id;

  public  NotFound(int);//  .ctor(int)

  public final int getId();//  getId()
}

public final class Outer /* test.Outer*/ {
  public  Outer();//  .ctor()

  class Nested ...

  class NestedObject ...
}

public static final class Nested /* test.Outer.Nested*/ extends kotlin.RichError {
  public  Nested();//  .ctor()
}

private static final class NestedObject /* test.Outer.NestedObject*/ extends kotlin.RichError {
  @org.jetbrains.annotations.NotNull()
  public static final @org.jetbrains.annotations.NotNull() test.Outer.NestedObject INSTANCE;

  private  NestedObject();//  .ctor()
}

public final class WithExplicitMembers /* test.WithExplicitMembers*/ extends kotlin.RichError {
  @java.lang.Override()
  @org.jetbrains.annotations.NotNull()
  public @org.jetbrains.annotations.NotNull() java.lang.String toString();//  toString()

  public  WithExplicitMembers();//  .ctor()
}
