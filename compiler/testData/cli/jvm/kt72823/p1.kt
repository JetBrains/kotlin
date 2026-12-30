// ISSUE: KT-72823
// The backend threads generate these files at the same time. Each suspend function type below is mapped to
// FunctionN (with one more parameter for the continuation), which nothing references before codegen, so the threads
// are the first to create the lazy IR classes of FunctionN, and they do it at once.
package p1

class S0 : suspend () -> Unit {
    override suspend fun invoke() {}
}

class S1 : suspend (Int) -> Unit {
    override suspend fun invoke(p1: Int) {}
}

class S2 : suspend (Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int) {}
}

class S3 : suspend (Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int) {}
}

class S4 : suspend (Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int) {}
}

class S5 : suspend (Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int) {}
}

class S6 : suspend (Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int) {}
}

class S7 : suspend (Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int) {}
}

class S8 : suspend (Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int) {}
}

class S9 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int) {}
}

class S10 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int) {}
}

class S11 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int) {}
}

class S12 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int) {}
}

class S13 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int) {}
}

class S14 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int) {}
}

class S15 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int) {}
}

class S16 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int, p16: Int) {}
}

class S17 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int, p16: Int, p17: Int) {}
}

class S18 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int, p16: Int, p17: Int, p18: Int) {}
}

class S19 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int, p16: Int, p17: Int, p18: Int, p19: Int) {}
}

class S20 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int, p16: Int, p17: Int, p18: Int, p19: Int, p20: Int) {}
}

class S21 : suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit {
    override suspend fun invoke(p1: Int, p2: Int, p3: Int, p4: Int, p5: Int, p6: Int, p7: Int, p8: Int, p9: Int, p10: Int, p11: Int, p12: Int, p13: Int, p14: Int, p15: Int, p16: Int, p17: Int, p18: Int, p19: Int, p20: Int, p21: Int) {}
}
