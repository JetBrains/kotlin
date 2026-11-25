// Read-only views of runtime metadata, context descriptors, protocols, and conformances.
//
// A function that reads `metadata` as one kind of type returns a struct whose `present` is false for any other kind.

#ifndef RDSM_REFLECT_H
#define RDSM_REFLECT_H

#if defined(__LP64__)

#include "rdsm/core.h"

RDSM_ASSUME_NONNULL_BEGIN

/// A mangled name as recorded in metadata.
/// It is not NUL-terminated, and its symbolic references are valid only in place, so never copy it.
typedef struct rdsm_mangled_name {
    const char *_Nullable name;
    size_t length;
} rdsm_mangled_name_t;

// MARK: - Class

/// True for a runtime-made subclass, such as one key-value observing installs, and for a pure Objective-C class.
RDSM_EXTERN bool rdsm_class_is_artificial(rdsm_metadata_t classMetadata);

RDSM_EXTERN bool rdsm_class_is_swift(rdsm_metadata_t classMetadata);

/// Returns a class's context descriptor, or NULL if the class is artificial.
/// For a fabricated class, the descriptor lies in its allocator's region; the metadata does not.
RDSM_EXTERN const void *_Nullable rdsm_class_descriptor(rdsm_metadata_t classMetadata);

RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_class_superclass(rdsm_metadata_t classMetadata);

RDSM_EXTERN size_t rdsm_class_instance_size(rdsm_metadata_t classMetadata);

/// The alignment mask for a class's instances: its alignment, minus one.
RDSM_EXTERN size_t rdsm_class_instance_align_mask(rdsm_metadata_t classMetadata);

/// Returns the destroyer in a class's metadata, for identification only, or NULL for a pure Objective-C class.
RDSM_EXTERN const void *_Nullable rdsm_class_destroyer(rdsm_metadata_t classMetadata);

typedef RDSM_ENUM(uint8_t, rdsm_metadata_initialization_kind_t){
    rdsm_metadata_initialization_kind_none = 0,
    rdsm_metadata_initialization_kind_singleton = 1,
    rdsm_metadata_initialization_kind_foreign = 2,
};

/// How a descriptor refers to a type, such as a resilient superclass or a conforming type.
typedef RDSM_ENUM(uint8_t, rdsm_type_reference_kind_t){
    rdsm_type_reference_kind_direct_type_descriptor = 0,
    rdsm_type_reference_kind_indirect_type_descriptor = 1,
    rdsm_type_reference_kind_direct_objc_class_name = 2,
    rdsm_type_reference_kind_indirect_objc_class = 3,
};

/// A class descriptor's flags, all false or zero for an artificial class.
typedef struct rdsm_class_flags {
    bool hasResilientSuperclass;
    bool hasVTable;
    bool hasOverrideTable;
    bool areImmediateMembersNegative;
    rdsm_metadata_initialization_kind_t metadataInitializationKind;
    bool hasDefaultOverrideTable;
    bool isActor;
    bool isDefaultActor;
    /// Meaningful only when `hasResilientSuperclass` is true.
    rdsm_type_reference_kind_t resilientSuperclassReferenceKind;
    bool hasObjCResilientClassStub;
    bool isGeneric;
} rdsm_class_flags_t;
RDSM_EXTERN rdsm_class_flags_t rdsm_class_flags(rdsm_metadata_t classMetadata);

/// The number of members a class introduces directly, not counting inherited ones.
RDSM_EXTERN uint32_t rdsm_class_num_immediate_members(rdsm_metadata_t classMetadata);

/// Returns, in `*outWords`, the metadata word index of a class's first immediate member.
/// The immediate members are its generic arguments, field offsets, and vtable, in that order. False for an
/// artificial class.
RDSM_EXTERN bool rdsm_class_immediate_members_offset(rdsm_metadata_t classMetadata, int32_t *outWords);

/// Returns the mangled superclass type a class's descriptor records, which may use its generic parameters.
RDSM_EXTERN rdsm_mangled_name_t rdsm_class_superclass_type_name(rdsm_metadata_t classMetadata);

/// Returns the mangled superclass type a class descriptor records, or an empty name for another descriptor.
RDSM_EXTERN rdsm_mangled_name_t rdsm_class_descriptor_superclass_type_name(const void *descriptor);

/// The invertible protocols a struct or enum suppresses: bit 0 is Copyable, bit 1 Escapable.
RDSM_EXTERN uint16_t rdsm_type_context_inverted_protocols(const void *descriptor);

/// A class's singleton metadata-initialization record. Its pointers are for identification only.
typedef struct rdsm_singleton_init {
    bool present;
    const void *_Nullable completionFunction;
    const void *_Nullable initializationCache;
    /// Set only when the class also has a resilient superclass.
    const void *_Nullable resilientPattern;
} rdsm_singleton_init_t;
RDSM_EXTERN rdsm_singleton_init_t rdsm_class_singleton_init(rdsm_metadata_t classMetadata);

// MARK: - Class vtable

// Mirrors swift::MethodDescriptorFlags::Kind value for value.
typedef RDSM_ENUM(uint8_t, rdsm_method_kind_t){
    rdsm_method_kind_method = 0,
    rdsm_method_kind_init = 1,
    rdsm_method_kind_getter = 2,
    rdsm_method_kind_setter = 3,
    rdsm_method_kind_modify_coroutine = 4,
    rdsm_method_kind_read_coroutine = 5,
};

RDSM_EXTERN uint32_t rdsm_class_num_vtable_entries(rdsm_metadata_t classMetadata);

/// The metadata word index of a class's first introduced vtable entry, or 0 when unknown.
RDSM_EXTERN uint32_t rdsm_class_vtable_offset(rdsm_metadata_t classMetadata);

typedef struct rdsm_method_info {
    bool present;
    rdsm_method_kind_t kind;
    bool isInstance;
    bool isDynamic;
    bool isAsync;
    /// A `yielding borrow` or `yielding mutate` accessor, whose `impl` is a data record.
    bool isCalleeAllocatedCoroutine;
    uint16_t extraDiscriminator;
    /// The compiled implementation, which takes `self` in the context register.
    const void *_Nullable impl;
    /// The method descriptor's address: the identity an override names.
    const void *_Nullable descriptor;
} rdsm_method_info_t;
RDSM_EXTERN rdsm_method_info_t rdsm_class_vtable_method(rdsm_metadata_t classMetadata, uint32_t index);

/// Returns the implementation now in a class's vtable slot `index`, which may be inherited or overriding.
RDSM_EXTERN const void *_Nullable rdsm_class_vtable_slot(rdsm_metadata_t classMetadata, uint32_t index);

// MARK: - Class override tables

RDSM_EXTERN uint32_t rdsm_class_num_overrides(rdsm_metadata_t classMetadata);

typedef struct rdsm_override_info {
    bool present;
    /// The context descriptor of the ancestor class that defines the overridden method.
    const void *_Nullable classDescriptor;
    const void *_Nullable methodDescriptor;
    const void *_Nullable impl;
} rdsm_override_info_t;
RDSM_EXTERN rdsm_override_info_t rdsm_class_override(rdsm_metadata_t classMetadata, uint32_t index);

RDSM_EXTERN uint32_t rdsm_class_num_default_overrides(rdsm_metadata_t classMetadata);

typedef struct rdsm_default_override_info {
    bool present;
    const void *_Nullable replacementMethodDescriptor;
    const void *_Nullable originalMethodDescriptor;
    const void *_Nullable impl;
} rdsm_default_override_info_t;
RDSM_EXTERN rdsm_default_override_info_t rdsm_class_default_override(rdsm_metadata_t classMetadata, uint32_t index);

// MARK: - Function type

typedef RDSM_ENUM(uint8_t, rdsm_function_convention_t){
    rdsm_function_convention_swift = 0, // thick: entry point + context
    rdsm_function_convention_block = 1,
    rdsm_function_convention_thin = 2, // one word, no context
    rdsm_function_convention_c = 3,
};

/// The complete formal signature of a function type.
typedef struct rdsm_function_type_info {
    bool present;
    rdsm_function_convention_t convention;
    uint32_t numParameters;
    bool isThrowing;
    bool isAsync;
    bool isSendable;
    bool isEscaping;
    rdsm_metadata_t _Nullable resultType;
    /// 0 not differentiable, 1 forward, 2 reverse, 3 normal, 4 linear.
    uint8_t differentiabilityKind;
    /// The metadata of a global actor such as `@MainActor () -> ()`'s, or NULL.
    rdsm_metadata_t _Nullable globalActor;
    rdsm_metadata_t _Nullable thrownError;
    /// `isolated(any)` parameter isolation, `nonisolated(nonsending)`, and a `sending` result.
    bool isIsolatedAny;
    bool isNonIsolatedCaller;
    bool hasSendingResult;
} rdsm_function_type_info_t;

/// It reports the formal signature, not the abstraction level a body was compiled at.
RDSM_EXTERN rdsm_function_type_info_t rdsm_function_type_info(rdsm_metadata_t metadata);

typedef struct rdsm_function_parameter {
    bool present;
    rdsm_metadata_t _Nullable type;
    /// 0 default, 1 inout, 2 shared, 3 owned.
    uint8_t ownership;
    bool isVariadic;
    bool isAutoClosure;
    bool isIsolated;
    bool isNoDerivative;
    bool isSending;
} rdsm_function_parameter_t;
RDSM_EXTERN rdsm_function_parameter_t rdsm_function_parameter(rdsm_metadata_t metadata, uint32_t index);

// MARK: - Tuple

typedef struct rdsm_tuple_info {
    bool present;
    uint32_t numElements;
    /// Space-terminated labels, one per element: `(a: Int, Int, c: Int)` stores `"a  c "`. NULL when none is
    /// labeled.
    const char *_Nullable labels;
} rdsm_tuple_info_t;
RDSM_EXTERN rdsm_tuple_info_t rdsm_tuple_info(rdsm_metadata_t metadata);

typedef struct rdsm_tuple_element {
    bool present;
    rdsm_metadata_t _Nullable type;
    size_t offset;
} rdsm_tuple_element_t;
RDSM_EXTERN rdsm_tuple_element_t rdsm_tuple_element(rdsm_metadata_t metadata, uint32_t index);

// MARK: - Metatypes

/// Returns `T` for `T.Type` metadata, or NULL if `metadata` is not metatype metadata.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_metatype_instance_type(rdsm_metadata_t metadata);

/// An existential metatype's contents, such as `(any P).Type`.
typedef struct rdsm_existential_metatype_info {
    bool present;
    /// The instance type: `any P` for `(any P).Type`.
    rdsm_metadata_t _Nullable instanceType;
    uint32_t numWitnessTables;
    bool isClassBounded;
} rdsm_existential_metatype_info_t;
RDSM_EXTERN rdsm_existential_metatype_info_t rdsm_existential_metatype_info(rdsm_metadata_t metadata);

// MARK: - Existentials
// A constrained existential such as `any P<Int>` is read by `rdsm_extended_existential_info` instead.

typedef struct rdsm_existential_info {
    bool present;
    uint32_t numWitnessTables;
    /// Whether the existential holds only class references. `AnyObject` is class-bounded with no protocols.
    bool isClassBounded;
    bool hasSuperclassConstraint;
    rdsm_metadata_t _Nullable superclass;
    /// 1 for the uncomposed `any Error`, else 0.
    uint8_t specialProtocol;
    uint32_t numProtocols;
} rdsm_existential_info_t;
RDSM_EXTERN rdsm_existential_info_t rdsm_existential_info(rdsm_metadata_t metadata);

/// A protocol reference: a Swift protocol descriptor or an Objective-C `Protocol *`, as `isObjC` says.
typedef struct rdsm_protocol_ref {
    bool present;
    bool isObjC;
    rdsm_protocol_t _Nullable swiftProtocol;
    const void *_Nullable objcProtocol;
} rdsm_protocol_ref_t;
RDSM_EXTERN rdsm_protocol_ref_t rdsm_existential_protocol(rdsm_metadata_t metadata, uint32_t index);

/// A constrained existential, such as `any Collection<Int>`.
typedef struct rdsm_extended_existential_info {
    bool present;
    /// 0 none (opaque storage), 1 class-constrained, 2 metatype-constrained, 3 explicit layout.
    uint8_t specialKind;
    bool hasGeneralizationSignature;
    bool hasTypeExpression;
    bool hasSuggestedValueWitnesses;
    /// The generalized existential type, mangled in terms of the generalization signature.
    rdsm_mangled_name_t existentialType;
    /// The type expression, when it is not simply the requirement parameter; empty otherwise.
    rdsm_mangled_name_t typeExpression;
    /// The number of generalization-argument words in the metadata.
    uint32_t numGeneralizationArguments;
    /// The shape record's own address, an identity two metadata can share.
    const void *_Nullable shape;
} rdsm_extended_existential_info_t;
RDSM_EXTERN rdsm_extended_existential_info_t rdsm_extended_existential_info(rdsm_metadata_t metadata);

// MARK: - ObjC class wrappers, foreign classes

/// Returns the Objective-C class that wrapper metadata, such as `NSObject.self`, wraps, or NULL.
RDSM_EXTERN const void *_Nullable rdsm_objc_class_wrapper_class(rdsm_metadata_t metadata);

/// A foreign class or foreign reference type, such as an imported `CFString`.
typedef struct rdsm_foreign_class_info {
    bool present;
    bool isReferenceType;
    const void *_Nullable descriptor;
    rdsm_metadata_t _Nullable superclass;
} rdsm_foreign_class_info_t;
RDSM_EXTERN rdsm_foreign_class_info_t rdsm_foreign_class_info(rdsm_metadata_t metadata);

// MARK: - Blocks

/// Returns the class pointer in the first word of `object`, with any signature removed without authentication.
/// Only that word is read, so any object may be passed; a block's is one of libclosure's block classes.
RDSM_EXTERN const void *_Nullable rdsm_block_isa(const void *object);

/// A block object's header, with signatures removed without authentication.
typedef struct rdsm_block_header {
    /// The class pointer, unsigned.
    const void *_Nullable isa;
    uint32_t flags;
    /// The invoke function, as a C function pointer.
    const void *_Nullable invoke;
    const void *_Nullable descriptor;
} rdsm_block_header_t;
RDSM_EXTERN rdsm_block_header_t rdsm_block_header(const void *block);

// MARK: - Fixed array

/// `Builtin.FixedArray<N, T>`, the storage behind `InlineArray`. A negative count means no values and zero size.
typedef struct rdsm_fixed_array_info {
    bool present;
    intptr_t count;
    rdsm_metadata_t _Nullable element;
} rdsm_fixed_array_info_t;
RDSM_EXTERN rdsm_fixed_array_info_t rdsm_fixed_array_info(rdsm_metadata_t metadata);

// MARK: - Stored fields, for structs and classes alike

typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_reference_storage_t){
    /// An ordinary reference, or not a reference at all.
    rdsm_reference_storage_strong = 0,
    /// `weak`, with an optional field type.
    rdsm_reference_storage_weak = 1,
    /// `unowned`.
    rdsm_reference_storage_unowned = 2,
    /// `unowned(unsafe)`, never retained or released.
    rdsm_reference_storage_unmanaged = 3,
};

typedef struct rdsm_field_info {
    bool present;
    /// The byte offset within the struct value or class instance, when `hasOffset` is true.
    size_t offset;
    /// False for a class with Objective-C heritage, whose offsets come from `ivar_getOffset`.
    bool hasOffset;
    /// Whether the type has a field descriptor; without one, only `offset` is known.
    bool hasReflectionMetadata;
    /// Immortal; never free it.
    const char *_Nullable name;
    /// The field's type, or NULL when its name does not resolve.
    rdsm_metadata_t _Nullable type;
    /// `var` rather than `let`. Meaningful only with reflection metadata.
    bool isVar;
    /// The field type's mangled name, read in place and not NUL-terminated; `type` is its resolution.
    const char *_Nullable typeName;
    size_t typeNameLength;
    /// How the field holds a reference. Read the slot as `type` only when this is strong.
    rdsm_reference_storage_t referenceStorage;
} rdsm_field_info_t;

/// Loads a reference from a slot under `storage`, at +1, or NULL for an empty slot or a dead weak referent.
/// A dead unowned referent stops the process, as in Swift.
RDSM_EXTERN void *_Nullable rdsm_reference_storage_load(rdsm_reference_storage_t storage, void *slot);

/// Stores `object`, or NULL, into a slot under `storage`, releasing what it held. `object` is borrowed.
RDSM_EXTERN void rdsm_reference_storage_store(rdsm_reference_storage_t storage, void *slot, void *_Nullable object);

/// The number of stored properties a struct or class introduces, not counting inherited ones.
RDSM_EXTERN uint32_t rdsm_type_num_fields(rdsm_metadata_t metadata);

RDSM_EXTERN rdsm_field_info_t rdsm_type_field(rdsm_metadata_t metadata, uint32_t index);

/// Value-witness-table properties, for any metadata kind.
typedef struct rdsm_value_witness_info {
    size_t size;
    size_t stride;
    size_t alignment;
    bool isPOD;
    bool isBitwiseTakable;
    /// Whether a value fits inline in an existential's three-word buffer.
    bool isInline;
} rdsm_value_witness_info_t;
RDSM_EXTERN rdsm_value_witness_info_t rdsm_type_value_witnesses(rdsm_metadata_t metadata);

// MARK: - Enum

RDSM_EXTERN uint32_t rdsm_enum_num_payload_cases(rdsm_metadata_t enumMetadata);

RDSM_EXTERN uint32_t rdsm_enum_num_empty_cases(rdsm_metadata_t enumMetadata);

RDSM_EXTERN uint32_t rdsm_enum_num_cases(rdsm_metadata_t enumMetadata);

/// One case of an enum, indexed by tag: payload cases first, then empty ones.
typedef struct rdsm_enum_case_info {
    bool present;
    /// Whether the enum has a field descriptor; without one, only the case count is known.
    bool hasReflectionMetadata;
    /// Immortal; never free it.
    const char *_Nullable name;
    bool isIndirect;
    /// The payload type, mangled, or empty for a case without one.
    rdsm_mangled_name_t payloadTypeName;
    /// The payload type, resolved with the enum's generic arguments, or NULL.
    rdsm_metadata_t _Nullable payloadType;
} rdsm_enum_case_info_t;
RDSM_EXTERN rdsm_enum_case_info_t rdsm_enum_case(rdsm_metadata_t enumMetadata, uint32_t index);

/// Returns, in `*outSize`, an enum's payload size, when its descriptor records one.
RDSM_EXTERN bool rdsm_enum_payload_size(rdsm_metadata_t enumMetadata, size_t *outSize);

/// Returns, in `*outTag`, the tag of the case the enum value at `value` inhabits.
RDSM_EXTERN bool rdsm_enum_tag(rdsm_metadata_t enumMetadata, const void *value, uint32_t *outTag);

/// Replaces the enum value at `value` with its payload in place, or with its box for an `indirect` case.
/// The storage is not a valid enum value until `rdsm_enum_inject` restores one.
RDSM_EXTERN bool rdsm_enum_project(rdsm_metadata_t enumMetadata, void *value);

/// Turns the payload at `value` into an enum value of case `tag`, in place. The inverse of `rdsm_enum_project`.
RDSM_EXTERN bool rdsm_enum_inject(rdsm_metadata_t enumMetadata, void *value, uint32_t tag);

// MARK: - Boxes
// The heap boxes behind `indirect` enum cases.

/// Returns the payload address inside a heap box. NULL for NULL.
RDSM_EXTERN void *_Nullable rdsm_box_project(void *_Nullable boxReference);

/// Releases one reference to a heap box. Use this, not `Unmanaged` or an Objective-C release.
RDSM_EXTERN void rdsm_box_release(void *_Nullable RDSM_CONSUMED boxReference);

/// Frees a uniquely owned box whose payload has been moved out, without destroying the payload.
RDSM_EXTERN void rdsm_box_dealloc(void *_Nullable RDSM_CONSUMED boxReference);

/// Allocates a box, returning the owning reference in `*outBox` and its uninitialized payload in `*outPayload`.
RDSM_EXTERN bool rdsm_box_alloc(
    rdsm_metadata_t payloadMetadata,
    void *_Nullable *_Nonnull outBox,
    void *_Nullable *_Nonnull outPayload
);

// MARK: - Any nominal metadata

RDSM_EXTERN const void *_Nullable rdsm_type_descriptor(rdsm_metadata_t metadata);

// MARK: - Protocol

// Mirrors swift::ProtocolRequirementFlags::Kind value for value.
typedef RDSM_ENUM(uint32_t, rdsm_protocol_requirement_kind_t){
    rdsm_protocol_requirement_kind_base_protocol = 0,
    rdsm_protocol_requirement_kind_method = 1,
    rdsm_protocol_requirement_kind_init = 2,
    rdsm_protocol_requirement_kind_getter = 3,
    rdsm_protocol_requirement_kind_setter = 4,
    rdsm_protocol_requirement_kind_read_coroutine = 5,
    rdsm_protocol_requirement_kind_modify_coroutine = 6,
    rdsm_protocol_requirement_kind_associated_type_access_function = 7,
    rdsm_protocol_requirement_kind_associated_conformance_access_function = 8,
};

/// Returns the protocol of a single-protocol existential's metadata, such as `(any P).self`.
/// NULL for a composition such as `any A & B`; `any A & AnyObject` resolves to `A`.
RDSM_EXTERN rdsm_protocol_t _Nullable rdsm_protocol_from_existential(rdsm_metadata_t existentialMetadata);

RDSM_EXTERN const char *_Nullable rdsm_protocol_name(rdsm_protocol_t protocol);

RDSM_EXTERN uint32_t rdsm_protocol_num_requirements(rdsm_protocol_t protocol);

/// The number of a protocol's requirements that also appear in its requirement signature.
RDSM_EXTERN uint32_t rdsm_protocol_num_requirements_in_signature(rdsm_protocol_t protocol);

RDSM_EXTERN rdsm_protocol_requirement_kind_t rdsm_protocol_requirement_kind(rdsm_protocol_t protocol, uint32_t index);

RDSM_EXTERN bool rdsm_protocol_requirement_is_instance(rdsm_protocol_t protocol, uint32_t index);

/// Returns true for a `yielding borrow` or `yielding mutate` accessor, whose witness is a data record.
RDSM_EXTERN bool rdsm_protocol_requirement_is_callee_allocated_coroutine(rdsm_protocol_t protocol, uint32_t index);

/// Returns a requirement's default implementation, for identification only, or NULL.
RDSM_EXTERN const void
    *_Nullable rdsm_protocol_requirement_default_implementation(rdsm_protocol_t protocol, uint32_t index);

/// Returns the address of a protocol's requirement record at `index`, which its descriptor symbol names.
RDSM_EXTERN const void *_Nullable rdsm_protocol_requirement_address(rdsm_protocol_t protocol, uint32_t index);

typedef struct rdsm_protocol_flags {
    /// `protocol P: AnyObject`.
    bool isClassConstrained;
    bool isResilient;
    /// 0 none, 1 Error.
    uint8_t specialProtocol;
} rdsm_protocol_flags_t;
RDSM_EXTERN rdsm_protocol_flags_t rdsm_protocol_flags(rdsm_protocol_t protocol);

RDSM_EXTERN uint32_t rdsm_protocol_num_associated_types(rdsm_protocol_t protocol);

/// Returns, in `*outName` and `*outLength`, the name of a protocol's associated type at `index`, not NUL-terminated.
RDSM_EXTERN bool rdsm_protocol_associated_type_name(
    rdsm_protocol_t protocol,
    uint32_t index,
    const char *_Nullable *_Nonnull outName,
    size_t *outLength
);

// MARK: - Conformance

/// Returns the witness table for `type`'s conformance to `protocol`, or NULL if it does not conform.
RDSM_EXTERN rdsm_witness_table_t _Nullable rdsm_conformance_lookup(rdsm_metadata_t type, rdsm_protocol_t protocol);

/// Returns the context descriptor in the cell an indirect relative reference points at, such as an indirect symbolic
/// reference in a mangled name.
RDSM_EXTERN const void *_Nullable rdsm_indirect_context_descriptor(const void *_Nullable cell);

/// Returns the conformance descriptor a witness table was instantiated from.
RDSM_EXTERN const void *_Nullable rdsm_witness_table_conformance_descriptor(rdsm_witness_table_t witnessTable);

/// Returns the witness at `requirementIndex` of a witness table for `protocol`, or NULL past the last requirement.
/// A code witness comes back as a C function pointer, and any other witness unsigned.
RDSM_EXTERN const void *_Nullable rdsm_witness_table_entry(
    rdsm_witness_table_t witnessTable,
    rdsm_protocol_t protocol,
    uint32_t requirementIndex
);

/// Stores `witness` at `requirementIndex` of a witness table for `protocol` that the runtime did not instantiate.
/// A code witness may be a C function pointer or a raw address, and any other witness must be unsigned. An index past
/// the last requirement is ignored.
RDSM_EXTERN void rdsm_witness_table_set_entry(
    void *witnessTable,
    rdsm_protocol_t protocol,
    uint32_t requirementIndex,
    const void *_Nullable witness
);

/// Returns the type a conformance binds to the associated type at `requirement_index`, or NULL.
/// `table` must be `conforming_type`'s witness table for `protocol`.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_conformance_associated_type(
    rdsm_witness_table_t table,
    rdsm_metadata_t conforming_type,
    rdsm_protocol_t protocol,
    uint32_t requirement_index
);

typedef struct rdsm_conformance_info {
    bool present;
    rdsm_protocol_t _Nullable protocol;
    rdsm_type_reference_kind_t typeReferenceKind;
    bool isRetroactive;
    uint32_t numConditionalRequirements;
    bool hasResilientWitnesses;
    bool hasGenericWitnessTable;
    /// The conforming type's descriptor, for the type-descriptor reference kinds.
    const void *_Nullable typeDescriptor;
    const char *_Nullable objcClassName;
    const void *_Nullable indirectObjCClass;
    /// The module or extension a retroactive conformance was declared in, or NULL.
    const void *_Nullable retroactiveContext;
    /// The static witness-table pattern: the table itself, when nothing is resilient or generic.
    const void *_Nullable witnessTablePattern;
    uint32_t numResilientWitnesses;
    uint32_t numConditionalPackShapeDescriptors;
    bool isSynthesizedNonUnique;
    bool hasGlobalActorIsolation;
    /// Words before an instantiated table that hold its conditional requirements' witness tables.
    uint32_t witnessTablePrivateSize;
} rdsm_conformance_info_t;
RDSM_EXTERN rdsm_conformance_info_t rdsm_conformance_info(const void *_Nullable conformanceDescriptor);

typedef struct rdsm_resilient_witness {
    bool present;
    /// The requirement record this witness satisfies.
    const void *_Nullable requirement;
    /// The requirement's index in the protocol, or -1.
    int32_t requirementIndex;
    const void *_Nullable impl;
} rdsm_resilient_witness_t;
RDSM_EXTERN rdsm_resilient_witness_t rdsm_conformance_resilient_witness(
    const void *conformanceDescriptor,
    uint32_t index
);

// MARK: - Generic signatures

/// A generic signature. Its pointers reach into immortal metadata, so it may be kept.
typedef struct rdsm_generic_signature {
    bool present;
    uint16_t numParams;
    uint16_t numRequirements;
    /// The size, in words, of the metadata's generic-argument area.
    uint16_t numKeyArguments;
    bool hasTypePacks;
    bool hasValues;
    bool hasConditionalInvertedProtocols;
    uint16_t numPacks;
    uint16_t numShapeClasses;
    uint32_t numValues;
    /// Opaque handles. `params` is NULL when every parameter is a plain type parameter with a key argument.
    const void *_Nullable params;
    const void *_Nullable requirements;
    const void *_Nullable packShapes;
    const void *_Nullable values;
} rdsm_generic_signature_t;

/// Returns nominal metadata's generic signature. `present` is false for a non-generic or non-nominal
/// type.
RDSM_EXTERN rdsm_generic_signature_t rdsm_type_generic_signature(rdsm_metadata_t metadata);

/// Returns the generic signature of a nominal, extension, anonymous, or opaque context descriptor.
RDSM_EXTERN rdsm_generic_signature_t rdsm_context_generic_signature(const void *contextDescriptor);

/// Returns a protocol's requirement signature, which has requirements but no parameters.
RDSM_EXTERN rdsm_generic_signature_t rdsm_protocol_requirement_signature(rdsm_protocol_t protocol);

/// Returns the requirement signature of an extended existential's shape.
RDSM_EXTERN rdsm_generic_signature_t rdsm_extended_existential_requirement_signature(rdsm_metadata_t metadata);

/// Returns the generalization signature of an extended existential's shape.
RDSM_EXTERN rdsm_generic_signature_t rdsm_extended_existential_generalization_signature(rdsm_metadata_t metadata);

/// Returns a conformance's conditional requirements, such as `where Element: P`, as a requirements-only
/// signature.
RDSM_EXTERN rdsm_generic_signature_t rdsm_conformance_conditional_requirements(const void *conformanceDescriptor);

typedef RDSM_ENUM(uint8_t, rdsm_generic_param_kind_t){
    rdsm_generic_param_kind_type = 0,
    rdsm_generic_param_kind_type_pack = 1,
    rdsm_generic_param_kind_value = 2,
};

typedef struct rdsm_generic_param {
    bool present;
    rdsm_generic_param_kind_t kind;
    /// Whether the parameter occupies a word of the generic-argument area.
    bool hasKeyArgument;
} rdsm_generic_param_t;
RDSM_EXTERN rdsm_generic_param_t rdsm_generic_param(rdsm_generic_signature_t signature, uint32_t index);

// Mirrors swift::GenericRequirementLayoutKind value for value.
typedef RDSM_ENUM(uint32_t, rdsm_generic_requirement_layout_kind_t){
    rdsm_generic_requirement_layout_kind_class = 0,
};

// Mirrors swift::GenericRequirementKind value for value.
typedef RDSM_ENUM(uint8_t, rdsm_generic_requirement_kind_t){
    rdsm_generic_requirement_kind_protocol = 0,
    rdsm_generic_requirement_kind_same_type = 1,
    rdsm_generic_requirement_kind_base_class = 2,
    rdsm_generic_requirement_kind_same_conformance = 3,
    rdsm_generic_requirement_kind_same_shape = 4,
    rdsm_generic_requirement_kind_inverted_protocols = 5,
    rdsm_generic_requirement_kind_layout = 0x1F,
};

typedef struct rdsm_generic_requirement {
    bool present;
    rdsm_generic_requirement_kind_t kind;
    bool hasKeyArgument;
    bool isPackRequirement;
    bool isValueRequirement;
    /// The constrained type, mangled; a generic parameter spells as `x`, `q_`, `qd__`, and so on.
    rdsm_mangled_name_t param;
    /// For a same-type, base-class, or same-shape requirement: the right-hand type, mangled.
    rdsm_mangled_name_t type;
    /// For a protocol requirement: the protocol reference.
    rdsm_protocol_ref_t protocol;
    /// For a same-conformance requirement: the conformance descriptor.
    const void *_Nullable conformance;
    /// For a layout requirement: the layout constraint.
    rdsm_generic_requirement_layout_kind_t layoutKind;
    /// For an inverted-protocols requirement: the suppressed protocols (bit 0 Copyable, bit 1 Escapable), and the
    /// parameter index they apply to, or 0xFFFF.
    uint16_t invertedProtocols;
    uint16_t invertedGenericParamIndex;
} rdsm_generic_requirement_t;
RDSM_EXTERN rdsm_generic_requirement_t rdsm_generic_requirement(rdsm_generic_signature_t signature, uint32_t index);

// MARK: - Generic arguments
// The generic-argument area holds one pack length per shape class, then one word per key parameter, then one per key
// conformance requirement.

typedef RDSM_ENUM(uint8_t, rdsm_generic_argument_kind_t){
    rdsm_generic_argument_kind_shape_class = 0,
    rdsm_generic_argument_kind_type = 1,
    rdsm_generic_argument_kind_type_pack = 2,
    rdsm_generic_argument_kind_witness_table = 3,
    rdsm_generic_argument_kind_witness_table_pack = 4,
    rdsm_generic_argument_kind_value = 5,
};

typedef struct rdsm_generic_argument {
    bool present;
    rdsm_generic_argument_kind_t kind;
    /// The word as stored. A pack pointer's low bit marks a heap pack, with `packCount` elements at `raw & ~1`.
    rdsm_uslot_t raw;
    /// The element count for the two pack kinds; 0 otherwise.
    uint32_t packCount;
} rdsm_generic_argument_t;

/// The number of generic-argument words `metadata` has. 0 for a non-generic or non-nominal type.
RDSM_EXTERN uint32_t rdsm_type_num_generic_arguments(rdsm_metadata_t metadata);

RDSM_EXTERN rdsm_generic_argument_t rdsm_type_generic_argument(rdsm_metadata_t metadata, uint32_t index);

/// Returns an extended existential's generalization argument at `index`, such as the `Int` in `any Collection<Int>`.
RDSM_EXTERN rdsm_generic_argument_t rdsm_extended_existential_generalization_argument(
    rdsm_metadata_t metadata,
    uint32_t index
);

// MARK: - Contexts

// Mirrors swift::ContextDescriptorKind value for value.
typedef RDSM_ENUM(uint8_t, rdsm_context_descriptor_kind_t){
    rdsm_context_descriptor_kind_module = 0,
    rdsm_context_descriptor_kind_extension = 1,
    rdsm_context_descriptor_kind_anonymous = 2,
    rdsm_context_descriptor_kind_protocol = 3,
    rdsm_context_descriptor_kind_opaque_type = 4,
    rdsm_context_descriptor_kind_class = 16,
    rdsm_context_descriptor_kind_struct = 17,
    rdsm_context_descriptor_kind_enum = 18,
};

typedef struct rdsm_context_detail {
    bool present;
    rdsm_context_descriptor_kind_t kind;
    bool isGeneric;
    bool isUnique;
    bool hasInvertibleProtocols;
    /// The name of a module, protocol, or type; NULL for an extension, anonymous, or opaque context.
    const char *_Nullable name;
    /// The enclosing context descriptor; NULL at a module.
    const void *_Nullable parent;
    /// For an extension: the mangled extended type. For an anonymous context: the mangled context name,
    /// when recorded. Empty otherwise.
    rdsm_mangled_name_t mangledName;
    /// The number of generic parameters in scope, including those of outer contexts.
    uint16_t numGenericParams;
    bool isReflectable;
    bool hasImportInfo;
    rdsm_metadata_initialization_kind_t metadataInitializationKind;
    /// The metadata access function, for identification only, or NULL.
    const void *_Nullable accessFunction;
} rdsm_context_detail_t;
RDSM_EXTERN rdsm_context_detail_t rdsm_context_detail(const void *descriptor);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_REFLECT_H
