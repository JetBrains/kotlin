//===----------------------------------------------------------------------===//
//
// Ad-hoc umbrella header for imagined ABI module
//
//===----------------------------------------------------------------------===//

#ifndef SWIFT_ABI_H
#define SWIFT_ABI_H

namespace swift {
    class AsyncLet;
}

#ifdef __swift__
#undef __swift__
#include "swift/shims/HeapObject.h"
#include "swift/shims/RefCount.h"
#define __swift__ 1
#endif

#include "swift/ABI/Actor.h"
#include "swift/ABI/AsyncLet.h"
#include "swift/ABI/Class.h"
#include "swift/ABI/CompactFunctionPointer.h"
#include "swift/ABI/Coro.h"
#include "swift/ABI/Enum.h"
#include "swift/ABI/Executor.h"
#include "swift/ABI/GenericContext.h"
#include "swift/ABI/HeapObject.h"
#include "swift/ABI/InvertibleProtocols.h"
#include "swift/ABI/KeyPath.h"
#include "swift/ABI/Metadata.h"
#include "swift/ABI/MetadataRef.h"
#include "swift/ABI/MetadataValues.h"
#include "swift/ABI/ObjectFile.h"
#include "swift/ABI/ProtocolDispatchStrategy.h"
#include "swift/ABI/System.h"
#include "swift/ABI/TargetLayout.h"
#include "swift/ABI/Task.h"
#include "swift/ABI/TaskGroup.h"
#include "swift/ABI/TaskOptions.h"
#include "swift/ABI/TaskStatus.h"
#include "swift/ABI/TrailingObjects.h"
#include "swift/ABI/TypeIdentity.h"
#include "swift/ABI/ValueWitnessTable.h"

#endif
