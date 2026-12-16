// rdsm/macros.h: argument counting, deferred expansion, map-style expanders, and RDSM_DEFER. Not part of
// `import RDSMCommon`; import RDSMCommon.Macros.

#ifndef RDSM_MACROS_H
#define RDSM_MACROS_H

#include "rdsm/defines.h"

// MARK: - Expansion control

#define RDSM_MACRO_EMPTY()
#define RDSM_MACRO_DEFER(id) id RDSM_MACRO_EMPTY()
#define RDSM_MACRO_OBSTRUCT(...) __VA_ARGS__ RDSM_MACRO_DEFER(RDSM_MACRO_EMPTY)()
#define RDSM_MACRO_EXPAND(...) __VA_ARGS__

#define RDSM_MACRO_STRINGIZE(arg) _RDSM_MACRO_STRINGIZE1(arg)
#define _RDSM_MACRO_STRINGIZE1(arg) _RDSM_MACRO_STRINGIZE2(arg)
#define _RDSM_MACRO_STRINGIZE2(arg) #arg

#define RDSM_MACRO_CONCATENATE(arg1, arg2) _RDSM_MACRO_CONCATENATE1(arg1, arg2)
#define _RDSM_MACRO_CONCATENATE1(arg1, arg2) _RDSM_MACRO_CONCATENATE2(arg1, arg2)
#define _RDSM_MACRO_CONCATENATE2(arg1, arg2) arg1##arg2

// MARK: - Argument counting (0…15)
// RDSM_MACRO_ARG_COUNT(a, b, c) expands to 3; it counts 10 through 15 as the hex digits A through F so
// they concatenate into macro names. RDSM_MACRO_ARG_COUNT_ZOM classifies instead: ZERO, ONE, or MANY.

#define RDSM_MACRO_ARG_COUNT(...) _RDSM_MACRO_ARG_COUNT_(, ##__VA_ARGS__, _RDSM_MACRO_RSEQ_N())
#define RDSM_MACRO_ARG_COUNT_ZOM(...) _RDSM_MACRO_ARG_COUNT_(, ##__VA_ARGS__, _RDSM_MACRO_2RSEQ_N())
#define _RDSM_MACRO_ARG_COUNT_(...) _RDSM_MACRO_ARG_N(__VA_ARGS__)
#define _RDSM_MACRO_ARG_N(_0, _1, _2, _3, _4, _5, _6, _7, _8, _9, _A, _B, _C, _D, _E, _F, N, ...) N
#define _RDSM_MACRO_RSEQ_N() F, E, D, C, B, A, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0, _
#define _RDSM_MACRO_2RSEQ_N() \
    MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, MANY, ONE, ZERO, _

// MARK: - Map-style expanders
// Each applies MACRO(index, element) to every argument, the index counting down from the last;
// ALL_OF joins the results with `&&`, CSL with commas, LIST with nothing. Up to 15 elements.

#define _RDSM_ALL_OF_0(MACRO, X, ...)
#define _RDSM_ALL_OF_1(MACRO, X, ...) MACRO(0, X)
#define _RDSM_ALL_OF_2(MACRO, X, ...) MACRO(1, X) && _RDSM_ALL_OF_1(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_3(MACRO, X, ...) MACRO(2, X) && _RDSM_ALL_OF_2(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_4(MACRO, X, ...) MACRO(3, X) && _RDSM_ALL_OF_3(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_5(MACRO, X, ...) MACRO(4, X) && _RDSM_ALL_OF_4(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_6(MACRO, X, ...) MACRO(5, X) && _RDSM_ALL_OF_5(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_7(MACRO, X, ...) MACRO(6, X) && _RDSM_ALL_OF_6(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_8(MACRO, X, ...) MACRO(7, X) && _RDSM_ALL_OF_7(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_9(MACRO, X, ...) MACRO(8, X) && _RDSM_ALL_OF_8(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_A(MACRO, X, ...) MACRO(9, X) && _RDSM_ALL_OF_9(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_B(MACRO, X, ...) MACRO(10, X) && _RDSM_ALL_OF_A(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_C(MACRO, X, ...) MACRO(11, X) && _RDSM_ALL_OF_B(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_D(MACRO, X, ...) MACRO(12, X) && _RDSM_ALL_OF_C(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_E(MACRO, X, ...) MACRO(13, X) && _RDSM_ALL_OF_D(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_F(MACRO, X, ...) MACRO(14, X) && _RDSM_ALL_OF_E(MACRO, __VA_ARGS__)
#define _RDSM_ALL_OF_(N, MACRO, ...) RDSM_MACRO_CONCATENATE(_RDSM_ALL_OF_, N)(MACRO, __VA_ARGS__)
#define RDSM_MACRO_ALL_OF(MACRO, ...) _RDSM_ALL_OF_(RDSM_MACRO_ARG_COUNT(__VA_ARGS__), MACRO, __VA_ARGS__)

#define _RDSM_CSL_0(MACRO, X, ...)
#define _RDSM_CSL_1(MACRO, X, ...) MACRO(0, X)
#define _RDSM_CSL_2(MACRO, X, ...) MACRO(1, X), _RDSM_CSL_1(MACRO, __VA_ARGS__)
#define _RDSM_CSL_3(MACRO, X, ...) MACRO(2, X), _RDSM_CSL_2(MACRO, __VA_ARGS__)
#define _RDSM_CSL_4(MACRO, X, ...) MACRO(3, X), _RDSM_CSL_3(MACRO, __VA_ARGS__)
#define _RDSM_CSL_5(MACRO, X, ...) MACRO(4, X), _RDSM_CSL_4(MACRO, __VA_ARGS__)
#define _RDSM_CSL_6(MACRO, X, ...) MACRO(5, X), _RDSM_CSL_5(MACRO, __VA_ARGS__)
#define _RDSM_CSL_7(MACRO, X, ...) MACRO(6, X), _RDSM_CSL_6(MACRO, __VA_ARGS__)
#define _RDSM_CSL_8(MACRO, X, ...) MACRO(7, X), _RDSM_CSL_7(MACRO, __VA_ARGS__)
#define _RDSM_CSL_9(MACRO, X, ...) MACRO(8, X), _RDSM_CSL_8(MACRO, __VA_ARGS__)
#define _RDSM_CSL_A(MACRO, X, ...) MACRO(9, X), _RDSM_CSL_9(MACRO, __VA_ARGS__)
#define _RDSM_CSL_B(MACRO, X, ...) MACRO(10, X), _RDSM_CSL_A(MACRO, __VA_ARGS__)
#define _RDSM_CSL_C(MACRO, X, ...) MACRO(11, X), _RDSM_CSL_B(MACRO, __VA_ARGS__)
#define _RDSM_CSL_D(MACRO, X, ...) MACRO(12, X), _RDSM_CSL_C(MACRO, __VA_ARGS__)
#define _RDSM_CSL_E(MACRO, X, ...) MACRO(13, X), _RDSM_CSL_D(MACRO, __VA_ARGS__)
#define _RDSM_CSL_F(MACRO, X, ...) MACRO(14, X), _RDSM_CSL_E(MACRO, __VA_ARGS__)
#define _RDSM_CSL_(N, MACRO, ...) RDSM_MACRO_CONCATENATE(_RDSM_CSL_, N)(MACRO, __VA_ARGS__)
#define RDSM_MACRO_CSL(MACRO, ...) _RDSM_CSL_(RDSM_MACRO_ARG_COUNT(__VA_ARGS__), MACRO, __VA_ARGS__)

#define _RDSM_LIST_0(MACRO, X, ...)
#define _RDSM_LIST_1(MACRO, X, ...) MACRO(0, X)
#define _RDSM_LIST_2(MACRO, X, ...) MACRO(1, X) _RDSM_LIST_1(MACRO, __VA_ARGS__)
#define _RDSM_LIST_3(MACRO, X, ...) MACRO(2, X) _RDSM_LIST_2(MACRO, __VA_ARGS__)
#define _RDSM_LIST_4(MACRO, X, ...) MACRO(3, X) _RDSM_LIST_3(MACRO, __VA_ARGS__)
#define _RDSM_LIST_5(MACRO, X, ...) MACRO(4, X) _RDSM_LIST_4(MACRO, __VA_ARGS__)
#define _RDSM_LIST_6(MACRO, X, ...) MACRO(5, X) _RDSM_LIST_5(MACRO, __VA_ARGS__)
#define _RDSM_LIST_7(MACRO, X, ...) MACRO(6, X) _RDSM_LIST_6(MACRO, __VA_ARGS__)
#define _RDSM_LIST_8(MACRO, X, ...) MACRO(7, X) _RDSM_LIST_7(MACRO, __VA_ARGS__)
#define _RDSM_LIST_9(MACRO, X, ...) MACRO(8, X) _RDSM_LIST_8(MACRO, __VA_ARGS__)
#define _RDSM_LIST_A(MACRO, X, ...) MACRO(9, X) _RDSM_LIST_9(MACRO, __VA_ARGS__)
#define _RDSM_LIST_B(MACRO, X, ...) MACRO(10, X) _RDSM_LIST_A(MACRO, __VA_ARGS__)
#define _RDSM_LIST_C(MACRO, X, ...) MACRO(11, X) _RDSM_LIST_B(MACRO, __VA_ARGS__)
#define _RDSM_LIST_D(MACRO, X, ...) MACRO(12, X) _RDSM_LIST_C(MACRO, __VA_ARGS__)
#define _RDSM_LIST_E(MACRO, X, ...) MACRO(13, X) _RDSM_LIST_D(MACRO, __VA_ARGS__)
#define _RDSM_LIST_F(MACRO, X, ...) MACRO(14, X) _RDSM_LIST_E(MACRO, __VA_ARGS__)
#define _RDSM_LIST_(N, MACRO, ...) RDSM_MACRO_CONCATENATE(_RDSM_LIST_, N)(MACRO, __VA_ARGS__)
#define RDSM_MACRO_LIST(MACRO, ...) _RDSM_LIST_(RDSM_MACRO_ARG_COUNT(__VA_ARGS__), MACRO, __VA_ARGS__)

// MARK: - Scope exit
//     RDSM_DEFER { free(buffer); };
//
// runs the block when the enclosing scope ends, however it ends. It needs clang blocks and is absent without them.

#if defined(__has_extension) && __has_extension(blocks)
static inline void _rdsm_run_cleanup_block(void (^_Nullable *_Nonnull block)(void)) {
    if (*block)
        (*block)();
}
// clang-format off
#define RDSM_DEFER                                                \
    __attribute__((cleanup(_rdsm_run_cleanup_block))) RDSM_UNUSED \
    void (^RDSM_MACRO_CONCATENATE(_rdsm_cleanup_, __COUNTER__))(void) = ^
// clang-format on
#endif

#endif  // RDSM_MACROS_H
