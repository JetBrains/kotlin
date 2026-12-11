// Entry points the Swift side binds by symbol name and C never calls, so no header declares them.

#if defined(__LP64__)

// A C function: on arm64e a Swift closure's function is signed with a discriminator from its type, which C can't
// compute.
typedef void (*rdsm_swift_address_body)(void *address, void *context);

// Runs `body` with the address of a Swift `inout` argument of generic type, while the caller's access to
// that argument is still open. Under the Swift calling convention such an argument arrives as the value's
// address, then `body` and its context, and the type's metadata last. The standard library's
// own address-of entry points reject a nonescapable value; nothing here constrains the type.
extern "C" __attribute__((swiftcall)) void rdsm_swift_with_address_of_inout(
    void *value,
    rdsm_swift_address_body body,
    void *bodyContext,
    const void *metadata
);

extern "C" __attribute__((swiftcall)) void rdsm_swift_with_address_of_inout(
    void *value,
    rdsm_swift_address_body body,
    void *bodyContext,
    const void *metadata
) {
    (void)metadata;
    body(value, bodyContext);
}

#endif  // defined(__LP64__)
