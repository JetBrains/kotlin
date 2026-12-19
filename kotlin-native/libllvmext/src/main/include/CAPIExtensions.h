// Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language
// contributors. Use of this source code is governed by the Apache 2.0 license
// that can be found in the license/LICENSE.txt file.

#ifndef LIBLLVMEXT_C_API_EXTENSIONS_H
#define LIBLLVMEXT_C_API_EXTENSIONS_H

#include "PassesProfile.h"

#include "llvm-c/Error.h"
#include "llvm-c/ExternC.h"
#include "llvm-c/TargetMachine.h"
#include "llvm-c/Types.h"

LLVM_C_EXTERN_C_BEGIN

/// Initialize all needed targets.
///
/// Thread-safe. And makes sure that they are initialized at most once.
void LLVMKotlinInitializeTargets(void);

void LLVMKotlinSetNoTailCall(LLVMValueRef Call);

/// Returns true if code built for the `Actual` triple can be linked into a
/// module built for the `Expected` triple. On top of
/// `llvm::Triple::isCompatibleWith`, the environments must match exactly,
/// because it ignores differences that matter for Apple platforms (device vs.
/// simulator, Mac Catalyst vs. macOS).
LLVMBool LLVMKotlinIsTargetTripleCompatible(const char *Expected,
                                            const char *Actual);

/// Run `Passes` on module `M`.
/// When `Profile` is not `NULL` also collect profiling data and store the
/// result in it.
///
/// NOTE: This function is not thread-safe, because it may write
///       into global variables by modifying CLI-defined options.
///       Currently these arguments affect the global environment:
///       - SaveIRAfterPasses
///       - SaveIRDirectory
LLVMErrorRef LLVMKotlinRunPasses(LLVMModuleRef M, const char *Passes,
                                 LLVMTargetMachineRef TM, int InlinerThreshold,
                                 LLVMKotlinPassesProfileRef *Profile,
                                 const char *SaveIRAfterPasses,
                                 const char *SaveIRDirectory);

/// Instruction selector used by a target machine created with
/// `LLVMKotlinCreateTargetMachine`:
/// - `Default`: defers to the target's own per-optimization-level policy.
/// - `SelectionDAG`: explicitly selects SelectionDAG, overriding the target's
///   default policy.
/// - `GlobalISel`: explicitly selects GlobalISel with silent fallback to
///   SelectionDAG for functions it cannot select. Treated as `SelectionDAG`
///   for non-AArch64 targets and for configurations GlobalISel doesn't support
///   (on AArch64: the ILP32 ABIs, such as `arm64_32`, and the large code model
///   on MachO).
typedef enum {
  LLVMKotlinInstructionSelectorDefault = 0,
  LLVMKotlinInstructionSelectorSelectionDAG = 1,
  LLVMKotlinInstructionSelectorGlobalISel = 2,
} LLVMKotlinInstructionSelector;

/// Create a target machine for `TargetTriple` (normalized first).
/// Returns `NULL` on failure and, if `ErrorMessage` is not `NULL`, stores the
/// reason in it; dispose it with `LLVMDisposeMessage`.
LLVMTargetMachineRef
LLVMKotlinCreateTargetMachine(const char *TargetTriple, const char *CPU,
                              const char *Features, LLVMRelocMode RM,
                              LLVMCodeModel CM, LLVMCodeGenOptLevel OL,
                              LLVMKotlinInstructionSelector Selector,
                              char **ErrorMessage);

/// Returns null if parallel object emission is considered sound for this module.
/// Both targets require a unique module id (for .kn.<id> rename of promoted
/// locals) and refuse non-empty module inline asm (.kn. rename does not rewrite
/// asm strings; caller → Count==1). Mach-O also requires a closed same-file
/// cluster (Keep / LocalStay / MetaTogether); refuses if a seed/closure
/// invariant fails (caller → Count==1). Mach-O may name unnamed local same-file
/// symbols; otherwise does not mutate the module.
LLVMErrorRef LLVMKotlinCheckParallelObjectEmission(LLVMModuleRef Module);

/// Consume the optimized module and emit Count objects with independent LLVM contexts.
/// Partitions use SplitModule with PreserveLocals=false. ELF: promote locals with
/// .kn.<id> + hidden (avoids clash with system libs after externalize), then
/// SplitModule; llvm.used is left alone. Mach-O: weld MetaTogether, keep source
/// files whole, keep/restore LocalStay linkage. OutputPaths has Count entries.
/// Callers should run LLVMKotlinCheckParallelObjectEmission first and fall back to
/// Count==1 when that check fails.
LLVMErrorRef LLVMKotlinEmitObjectFiles(LLVMModuleRef Module, LLVMTargetMachineRef Machine,
                                     unsigned Count, const char *const *OutputPaths);

LLVM_C_EXTERN_C_END

#endif
