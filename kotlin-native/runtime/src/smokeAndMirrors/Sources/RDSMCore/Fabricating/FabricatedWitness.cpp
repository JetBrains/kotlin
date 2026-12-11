// The witness of `Fabricated.init(fields:)` that every fabricated conformance installs, and the hook holding its Swift
// body. Swift binds both by symbol name, so no header declares them.

#if defined(__LP64__)

#include <atomic>

// The constructor's body, in Swift: builds a value of the type `selfMetadata` describes at `result` from the
// dictionary stored at `fields`, which it consumes. Returns true, or false with the thrown error stored at
// `failure`.
typedef bool (*rdsm_swift_fabricated_constructor)(void *result, void *fields, const void *selfMetadata, void *failure);

static std::atomic<rdsm_swift_fabricated_constructor> constructor{nullptr};

// The witness convention for `init(fields: [String: Any]) throws`: the dictionary arrives owned, as its one
// word, in the first argument register; `Self`'s metadata and witness table follow; the metatype is in the
// context register; `Self` is returned indirectly and the error in the error register.
static __attribute__((swiftcall)) void fabricatedInit(
    __attribute__((swift_indirect_result)) void *result,
    void *fields,
    const void *selfMetadata,
    const void *selfWitnessTable,
    __attribute__((swift_context)) void *selfMetatype,
    __attribute__((swift_error_result)) void **error
) {
    (void)selfWitnessTable;
    (void)selfMetatype;
    void *failure = nullptr;
    if (!constructor.load(std::memory_order_acquire)(result, &fields, selfMetadata, &failure))
        *error = failure;
}

extern "C" __attribute__((swiftcall)) const void *rdsm_swift_fabricated_init_witness(void);
extern "C" __attribute__((swiftcall)) void rdsm_swift_fabricated_set_constructor(
    rdsm_swift_fabricated_constructor body
);

extern "C" __attribute__((swiftcall)) const void *rdsm_swift_fabricated_init_witness(void) {
    return reinterpret_cast<const void *>(&fabricatedInit);
}

extern "C" __attribute__((swiftcall)) void rdsm_swift_fabricated_set_constructor(
    rdsm_swift_fabricated_constructor body
) {
    constructor.store(body, std::memory_order_release);
}

#endif  // defined(__LP64__)
