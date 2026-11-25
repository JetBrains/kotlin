// intern.c: the interned, payload-free leaf nodes, primitives, plain object/block/function-pointer, and the
// two unencoded singletons.

#include "encoding_internal.h"

// Every payload-free leaf exists once, in constant storage. Arena nodes may point at it, and nothing writes to it
// after initialization, so it is valid on every thread, forever.
#define RDSM_ENCODING_LEAF(ident, kind_, code_) \
    static const rdsm_encoding_node_s ident =   \
        {.kind = (uint8_t)(kind_), .flags = RDSM_ENCODING_F_STATIC, .code = (code_)}

RDSM_ENCODING_LEAF(rdsm_encoding__p_char, rdsm_encoding_kind_primitive, 'c');
RDSM_ENCODING_LEAF(rdsm_encoding__p_uchar, rdsm_encoding_kind_primitive, 'C');
RDSM_ENCODING_LEAF(rdsm_encoding__p_short, rdsm_encoding_kind_primitive, 's');
RDSM_ENCODING_LEAF(rdsm_encoding__p_ushort, rdsm_encoding_kind_primitive, 'S');
RDSM_ENCODING_LEAF(rdsm_encoding__p_int, rdsm_encoding_kind_primitive, 'i');
RDSM_ENCODING_LEAF(rdsm_encoding__p_uint, rdsm_encoding_kind_primitive, 'I');
RDSM_ENCODING_LEAF(rdsm_encoding__p_long, rdsm_encoding_kind_primitive, 'l');
RDSM_ENCODING_LEAF(rdsm_encoding__p_ulong, rdsm_encoding_kind_primitive, 'L');
RDSM_ENCODING_LEAF(rdsm_encoding__p_longlong, rdsm_encoding_kind_primitive, 'q');
RDSM_ENCODING_LEAF(rdsm_encoding__p_ulonglong, rdsm_encoding_kind_primitive, 'Q');
RDSM_ENCODING_LEAF(rdsm_encoding__p_int128, rdsm_encoding_kind_primitive, 't');
RDSM_ENCODING_LEAF(rdsm_encoding__p_uint128, rdsm_encoding_kind_primitive, 'T');
RDSM_ENCODING_LEAF(rdsm_encoding__p_float, rdsm_encoding_kind_primitive, 'f');
RDSM_ENCODING_LEAF(rdsm_encoding__p_double, rdsm_encoding_kind_primitive, 'd');
RDSM_ENCODING_LEAF(rdsm_encoding__p_longdouble, rdsm_encoding_kind_primitive, 'D');
RDSM_ENCODING_LEAF(rdsm_encoding__p_bool, rdsm_encoding_kind_primitive, 'B');
RDSM_ENCODING_LEAF(rdsm_encoding__p_void, rdsm_encoding_kind_primitive, 'v');
RDSM_ENCODING_LEAF(rdsm_encoding__p_unknown, rdsm_encoding_kind_primitive, '?');
RDSM_ENCODING_LEAF(rdsm_encoding__p_charptr, rdsm_encoding_kind_primitive, '*');
RDSM_ENCODING_LEAF(rdsm_encoding__p_selector, rdsm_encoding_kind_primitive, ':');
RDSM_ENCODING_LEAF(rdsm_encoding__p_class, rdsm_encoding_kind_primitive, '#');

RDSM_ENCODING_LEAF(rdsm_encoding__object, rdsm_encoding_kind_object, 0);
RDSM_ENCODING_LEAF(rdsm_encoding__block, rdsm_encoding_kind_block, 0);
RDSM_ENCODING_LEAF(rdsm_encoding__function_pointer, rdsm_encoding_kind_functionPointer, 0);
RDSM_ENCODING_LEAF(rdsm_encoding__unencoded_space, rdsm_encoding_kind_unencoded, ' ');
RDSM_ENCODING_LEAF(rdsm_encoding__unencoded_dropped, rdsm_encoding_kind_unencoded, 0);

const rdsm_encoding_node_s *rdsm_encoding_intern_lookup(rdsm_encoding_kind_t kind, char code) {
    switch (kind) {
    case rdsm_encoding_kind_primitive:
        switch (code) {
        case 'c': return &rdsm_encoding__p_char;
        case 'C': return &rdsm_encoding__p_uchar;
        case 's': return &rdsm_encoding__p_short;
        case 'S': return &rdsm_encoding__p_ushort;
        case 'i': return &rdsm_encoding__p_int;
        case 'I': return &rdsm_encoding__p_uint;
        case 'l': return &rdsm_encoding__p_long;
        case 'L': return &rdsm_encoding__p_ulong;
        case 'q': return &rdsm_encoding__p_longlong;
        case 'Q': return &rdsm_encoding__p_ulonglong;
        case 't': return &rdsm_encoding__p_int128;
        case 'T': return &rdsm_encoding__p_uint128;
        case 'f': return &rdsm_encoding__p_float;
        case 'd': return &rdsm_encoding__p_double;
        case 'D': return &rdsm_encoding__p_longdouble;
        case 'B': return &rdsm_encoding__p_bool;
        case 'v': return &rdsm_encoding__p_void;
        case '?': return &rdsm_encoding__p_unknown;
        case '*': return &rdsm_encoding__p_charptr;
        case ':': return &rdsm_encoding__p_selector;
        case '#': return &rdsm_encoding__p_class;
        default: return NULL;
        }
    case rdsm_encoding_kind_object: return code == 0 ? &rdsm_encoding__object : NULL;
    case rdsm_encoding_kind_block: return code == 0 ? &rdsm_encoding__block : NULL;
    case rdsm_encoding_kind_functionPointer: return code == 0 ? &rdsm_encoding__function_pointer : NULL;
    case rdsm_encoding_kind_unencoded:
        return code == ' ' ? &rdsm_encoding__unencoded_space : code == 0 ? &rdsm_encoding__unencoded_dropped : NULL;
    default: return NULL;
    }
}

rdsm_encoding_node_t rdsm_encoding_interned(rdsm_encoding_kind_t kind, char code) {
    return rdsm_encoding_intern_lookup(kind, code);
}

const char *rdsm_encoding_kind_name(rdsm_encoding_kind_t kind) {
    switch (kind) {
    case rdsm_encoding_kind_primitive: return "primitive";
    case rdsm_encoding_kind_object: return "object";
    case rdsm_encoding_kind_block: return "block";
    case rdsm_encoding_kind_functionPointer: return "functionPointer";
    case rdsm_encoding_kind_pointer: return "pointer";
    case rdsm_encoding_kind_array: return "array";
    case rdsm_encoding_kind_struct: return "struct";
    case rdsm_encoding_kind_union: return "union";
    case rdsm_encoding_kind_field: return "field";
    case rdsm_encoding_kind_bitfield: return "bitfield";
    case rdsm_encoding_kind_qualified: return "qualified";
    case rdsm_encoding_kind_atomic: return "atomic";
    case rdsm_encoding_kind_complex: return "complex";
    case rdsm_encoding_kind_unencoded: return "unencoded";
    case rdsm_encoding_kind_method: return "method";
    case rdsm_encoding_kind_argument: return "argument";
    case rdsm_encoding_kind_property: return "property";
    case rdsm_encoding_kind_attribute: return "attribute";
    }
    return NULL;
}
