//===--- ReflectionABI.h - Slim module umbrella for the Reflection project ===//
//
// REFLECTION-PATCH: replaces swift/ABI/ABI.h as the module umbrella.
// Mirrors ABI.h's structure (shims preamble, include order) but drops the
// concurrency ABI (Actor/AsyncLet/Task*/Executor/Coro) — whose transitive
// swift/Runtime/VoucherShims.h is not ARC-clean and cannot be imported into
// Swift via C++ interop (ClangImporter compiles in ObjC++ ARC mode) — plus
// ObjectFile.h/KeyPath.h, which this project does not need.
// swift/Runtime/Debug.h is added explicitly: Metadata.h:5416 uses
// swift::fatalError but relies on transitive inclusion in the original.
//
//===----------------------------------------------------------------------===//

#ifndef REFLECTION_ABI_UMBRELLA_H
#define REFLECTION_ABI_UMBRELLA_H

#ifdef __swift__
#undef __swift__
#include "swift/shims/HeapObject.h"
#include "swift/shims/RefCount.h"
#define __swift__ 1
#else
#include "swift/shims/HeapObject.h"
#include "swift/shims/RefCount.h"
#endif

#include "swift/Runtime/Debug.h"

#include "swift/ABI/Class.h"
#include "swift/ABI/CompactFunctionPointer.h"
#include "swift/ABI/Enum.h"
#include "swift/ABI/GenericContext.h"
#include "swift/ABI/HeapObject.h"
#include "swift/ABI/InvertibleProtocols.h"
#include "swift/ABI/Metadata.h"
#include "swift/ABI/MetadataRef.h"
#include "swift/ABI/MetadataValues.h"
#include "swift/ABI/ProtocolDispatchStrategy.h"
#include "swift/ABI/System.h"
#include "swift/ABI/TargetLayout.h"
#include "swift/ABI/TrailingObjects.h"
#include "swift/ABI/TypeIdentity.h"
#include "swift/ABI/ValueWitnessTable.h"

#endif // REFLECTION_ABI_UMBRELLA_H
