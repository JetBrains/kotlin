// LANGUAGE: +InlineClasses

inline value class IC1 public constructor(val i: Int)
inline value class IC11 internal constructor(val i: Int)
inline value class IC2 private constructor(val i: Int)
inline value class IC4 protected constructor(val i: Int)

private inline value class PIC1 public constructor(val i: Int)
private inline value class PIC11 internal constructor(val i: Int)
private inline value class PIC2 private constructor(val i: Int)
private inline value class PIC4 protected constructor(val i: Int)