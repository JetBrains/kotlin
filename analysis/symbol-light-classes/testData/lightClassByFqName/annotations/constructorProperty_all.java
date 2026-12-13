public final class MyClass /* MyClass*/ {
  @Everything()
  @Field()
  @ParameterPropertyAndField()
  @PropertyAndField()
  /* deprecated */ private int prop;

  /* deprecated */ public final void setProp(@Everything() @Param() @ParameterPropertyAndField() int);//  setProp(int)

  @Everything()
  @Get()
  @kotlin.Deprecated(message = "Obsolete")
  public final int getProp();//  getProp()

  public  MyClass(@Everything() @Param() @ParameterPropertyAndField() int);//  .ctor(int)
}
