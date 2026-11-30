#ifndef KONAN_HIDDENFROMCFROMDEPENDENCY_H
#define KONAN_HIDDENFROMCFROMDEPENDENCY_H
#ifdef __cplusplus
extern "C" {
#endif
#ifdef __cplusplus
typedef bool            hiddenFromCFromDependency_KBoolean;
#else
typedef _Bool           hiddenFromCFromDependency_KBoolean;
#endif
typedef unsigned short     hiddenFromCFromDependency_KChar;
typedef signed char        hiddenFromCFromDependency_KByte;
typedef short              hiddenFromCFromDependency_KShort;
typedef int                hiddenFromCFromDependency_KInt;
typedef long long          hiddenFromCFromDependency_KLong;
typedef unsigned char      hiddenFromCFromDependency_KUByte;
typedef unsigned short     hiddenFromCFromDependency_KUShort;
typedef unsigned int       hiddenFromCFromDependency_KUInt;
typedef unsigned long long hiddenFromCFromDependency_KULong;
typedef float              hiddenFromCFromDependency_KFloat;
typedef double             hiddenFromCFromDependency_KDouble;
typedef float __attribute__ ((__vector_size__ (16))) hiddenFromCFromDependency_KVector128;
typedef void*              hiddenFromCFromDependency_KNativePtr;
struct hiddenFromCFromDependency_KType;
typedef struct hiddenFromCFromDependency_KType hiddenFromCFromDependency_KType;

typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Byte;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Short;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Int;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Long;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Float;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Double;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Char;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Boolean;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_Unit;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_UByte;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_UShort;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_UInt;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_kotlin_ULong;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_hiddenfromc_Choice;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_hiddenfromc_Choice_VISIBLE;
typedef struct {
  hiddenFromCFromDependency_KNativePtr pinned;
} hiddenFromCFromDependency_kref_hiddenfromc_Visible;


typedef struct {
  /* Service functions. */
  void (*DisposeStablePointer)(hiddenFromCFromDependency_KNativePtr ptr);
  void (*DisposeString)(const char* string);
  hiddenFromCFromDependency_KBoolean (*IsInstance)(hiddenFromCFromDependency_KNativePtr ref, const hiddenFromCFromDependency_KType* type);
  hiddenFromCFromDependency_kref_kotlin_Byte (*createNullableByte)(hiddenFromCFromDependency_KByte);
  hiddenFromCFromDependency_KByte (*getNonNullValueOfByte)(hiddenFromCFromDependency_kref_kotlin_Byte);
  hiddenFromCFromDependency_kref_kotlin_Short (*createNullableShort)(hiddenFromCFromDependency_KShort);
  hiddenFromCFromDependency_KShort (*getNonNullValueOfShort)(hiddenFromCFromDependency_kref_kotlin_Short);
  hiddenFromCFromDependency_kref_kotlin_Int (*createNullableInt)(hiddenFromCFromDependency_KInt);
  hiddenFromCFromDependency_KInt (*getNonNullValueOfInt)(hiddenFromCFromDependency_kref_kotlin_Int);
  hiddenFromCFromDependency_kref_kotlin_Long (*createNullableLong)(hiddenFromCFromDependency_KLong);
  hiddenFromCFromDependency_KLong (*getNonNullValueOfLong)(hiddenFromCFromDependency_kref_kotlin_Long);
  hiddenFromCFromDependency_kref_kotlin_Float (*createNullableFloat)(hiddenFromCFromDependency_KFloat);
  hiddenFromCFromDependency_KFloat (*getNonNullValueOfFloat)(hiddenFromCFromDependency_kref_kotlin_Float);
  hiddenFromCFromDependency_kref_kotlin_Double (*createNullableDouble)(hiddenFromCFromDependency_KDouble);
  hiddenFromCFromDependency_KDouble (*getNonNullValueOfDouble)(hiddenFromCFromDependency_kref_kotlin_Double);
  hiddenFromCFromDependency_kref_kotlin_Char (*createNullableChar)(hiddenFromCFromDependency_KChar);
  hiddenFromCFromDependency_KChar (*getNonNullValueOfChar)(hiddenFromCFromDependency_kref_kotlin_Char);
  hiddenFromCFromDependency_kref_kotlin_Boolean (*createNullableBoolean)(hiddenFromCFromDependency_KBoolean);
  hiddenFromCFromDependency_KBoolean (*getNonNullValueOfBoolean)(hiddenFromCFromDependency_kref_kotlin_Boolean);
  hiddenFromCFromDependency_kref_kotlin_Unit (*createNullableUnit)(void);
  hiddenFromCFromDependency_kref_kotlin_UByte (*createNullableUByte)(hiddenFromCFromDependency_KUByte);
  hiddenFromCFromDependency_KUByte (*getNonNullValueOfUByte)(hiddenFromCFromDependency_kref_kotlin_UByte);
  hiddenFromCFromDependency_kref_kotlin_UShort (*createNullableUShort)(hiddenFromCFromDependency_KUShort);
  hiddenFromCFromDependency_KUShort (*getNonNullValueOfUShort)(hiddenFromCFromDependency_kref_kotlin_UShort);
  hiddenFromCFromDependency_kref_kotlin_UInt (*createNullableUInt)(hiddenFromCFromDependency_KUInt);
  hiddenFromCFromDependency_KUInt (*getNonNullValueOfUInt)(hiddenFromCFromDependency_kref_kotlin_UInt);
  hiddenFromCFromDependency_kref_kotlin_ULong (*createNullableULong)(hiddenFromCFromDependency_KULong);
  hiddenFromCFromDependency_KULong (*getNonNullValueOfULong)(hiddenFromCFromDependency_kref_kotlin_ULong);

  /* User functions. */
  struct {
    struct {
      struct {
        struct {
          struct {
            hiddenFromCFromDependency_kref_hiddenfromc_Choice (*get)(); /* enum entry for VISIBLE. */
          } VISIBLE;
          hiddenFromCFromDependency_KType* (*_type)(void);
        } Choice;
        struct {
          hiddenFromCFromDependency_KType* (*_type)(void);
          hiddenFromCFromDependency_kref_hiddenfromc_Visible (*Visible)();
          hiddenFromCFromDependency_KInt (*value)(hiddenFromCFromDependency_kref_hiddenfromc_Visible thiz);
        } Visible;
        struct {
          hiddenFromCFromDependency_KInt (*useHiddenDeclarations)();
        } consumer;
        hiddenFromCFromDependency_KInt (*get_visibleProperty)();
        void (*set_visibleProperty)(hiddenFromCFromDependency_KInt set);
        hiddenFromCFromDependency_KInt (*visibleFunction)();
        hiddenFromCFromDependency_KInt (*visibleInC)();
      } hiddenfromc;
    } root;
  } kotlin;
} hiddenFromCFromDependency_ExportedSymbols;
extern hiddenFromCFromDependency_ExportedSymbols* hiddenFromCFromDependency_symbols(void);
#ifdef __cplusplus
}  /* extern "C" */
#endif
#endif  /* KONAN_HIDDENFROMCFROMDEPENDENCY_H */
