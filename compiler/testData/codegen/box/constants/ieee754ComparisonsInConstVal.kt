// IGNORE_BACKEND: ANY
// ^ KT-93139: constant evaluation compares Double and Float by total order instead of IEEE 754

const val ZERO_EQ = -0.0 == 0.0
const val ZERO_NE = -0.0 != 0.0
const val ZERO_LT = -0.0 < 0.0
const val ZERO_GT = 0.0 > -0.0
const val ZERO_LE = 0.0 <= -0.0
const val ZERO_GE = -0.0 >= 0.0
const val ZERO_LT_INT = -0.0 < 0
const val NAN_EQ = Double.NaN == Double.NaN
const val NAN_NE = Double.NaN != Double.NaN
const val NAN_LT = 1.0 < Double.NaN
const val NAN_GT = Double.NaN > 1.0
const val NAN_LE = Double.NaN <= Double.NaN
const val NAN_GE = Double.NaN >= Double.NaN
const val NAN_DIV_EQ = 0.0 / 0 == 0.0 / 0

const val ZERO_EQ_F = -0.0f == 0.0f
const val ZERO_LT_F = -0.0f < 0.0f
const val ZERO_LT_FD = -0.0f < 0.0
const val NAN_EQ_F = Float.NaN == Float.NaN
const val NAN_NE_F = Float.NaN != Float.NaN
const val NAN_GT_F = Float.NaN > 1.0f
const val NAN_GE_FD = Float.NaN >= 1.0

fun box(): String {
    if (!ZERO_EQ) return "Fail ZERO_EQ"
    if (ZERO_NE) return "Fail ZERO_NE"
    if (ZERO_LT) return "Fail ZERO_LT"
    if (ZERO_GT) return "Fail ZERO_GT"
    if (!ZERO_LE) return "Fail ZERO_LE"
    if (!ZERO_GE) return "Fail ZERO_GE"
    if (ZERO_LT_INT) return "Fail ZERO_LT_INT"
    if (NAN_EQ) return "Fail NAN_EQ"
    if (!NAN_NE) return "Fail NAN_NE"
    if (NAN_LT) return "Fail NAN_LT"
    if (NAN_GT) return "Fail NAN_GT"
    if (NAN_LE) return "Fail NAN_LE"
    if (NAN_GE) return "Fail NAN_GE"
    if (NAN_DIV_EQ) return "Fail NAN_DIV_EQ"

    if (!ZERO_EQ_F) return "Fail ZERO_EQ_F"
    if (ZERO_LT_F) return "Fail ZERO_LT_F"
    if (ZERO_LT_FD) return "Fail ZERO_LT_FD"
    if (NAN_EQ_F) return "Fail NAN_EQ_F"
    if (!NAN_NE_F) return "Fail NAN_NE_F"
    if (NAN_GT_F) return "Fail NAN_GT_F"
    if (NAN_GE_FD) return "Fail NAN_GE_FD"

    return "OK"
}
