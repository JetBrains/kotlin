// ISSUE: KT-91070

class C

abstract class Test {
    abstract fun arity21(): suspend (C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C) -> String

    abstract fun arity22(): suspend (C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C, C) -> String
}

// method: Test::arity21
// jvm signature:     ()Lkotlin/jvm/functions/Function22;
// generic signature: ()Lkotlin/jvm/functions/Function22<LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;LC;Lkotlin/coroutines/Continuation<-Ljava/lang/String;>;Ljava/lang/Object;>;

// The continuation raises the runtime arity to 23.
// method: Test::arity22
// jvm signature:     ()Lkotlin/jvm/functions/FunctionN;
// generic signature: ()Lkotlin/jvm/functions/FunctionN<Ljava/lang/Object;>;
