public abstract sealed class SealedValueClass /* pack.SealedValueClass*/ permits pack.Empty, pack.Success {
  private  SealedValueClass();//  .ctor()

  public abstract int getCode();//  getCode()

  public final boolean isSuccess();//  isSuccess()
}
