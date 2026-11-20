public final class Outer /* Outer*/<U, T extends U>  {
  public  Outer();//  .ctor()

  class Inner ...
}

public final class Inner /* Outer.Inner*/<U extends T>  {
  @org.jetbrains.annotations.Nullable()
  public final <V> @org.jetbrains.annotations.Nullable() T shadowedBoundAndReturnType(@org.jetbrains.annotations.NotNull() @org.jetbrains.annotations.NotNull() V);// <V>  shadowedBoundAndReturnType(@org.jetbrains.annotations.NotNull() V)

  public  Inner();//  .ctor()

  public final <V> int shadowedBoundAndReturnType(V);// <V>  shadowedBoundAndReturnType(V)
}
