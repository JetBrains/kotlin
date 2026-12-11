// Four one-page arrays of identical stubs, one per variant, signed at build time. Trampoline.cpp remaps these pages
// and never creates executable memory, so hardened runtime needs no entitlement.
//
// Stub i is at master + i * stride: 64 bytes for the adapting variants, 16 for the veneer. Its data entry is
// Lrdsm_stub_page below it: the target at +0, then, for the adapting variants, the context at +8. The distance is 16384
// on both architectures; it must be a multiple of the hardware page size, not equal to it.
//
// The stubs are module-level assembly, their symbols are private to the linked image.
//
// Register discipline on arm64:
//
// Beyond the registers a variant sets, only x16 and, in the self-first variant, x9 are clobbered; no caller relies on
// either across a call. x8, the indirect result, and x21, the error, are never touched. x20, the context register, is
// callee-saved, and an optimized caller reads `self` back from it, so the variants that install a context call the
// target and restore x20 and the return address from the stack. They serve synchronous entry points only: an async
// entry never returns through the link register.
//
// Register discipline on x86_64:
//
//   formals          rdi, rsi, rdx, rcx, r8, r9
//   context / self   r13
//   error            r12
//   indirect result  rax
//
// r11 is the scratch register: it is caller-saved and dyld's lazy-binding stub clobbers it, so no code holds a value
// there across a call. rax and r12 are never touched. r13 is callee-saved, so the variants that install a context
// push and restore it around the call; the one push keeps the stack 16-byte aligned. __TEXT's maximum alignment there
// is 0x1000, so the masters align to 4096; Trampoline.cpp checks them against vm_page_size.

#if defined(__LP64__)

#include "Fabricating/Allocator.h"

static_assert(rdsm::Allocator::kStubPageSize == 16384, "the stubs below encode a 16 KB distance to their data");

#if defined(__arm64__) || defined(__aarch64__)

// Replace self with context.
//
//   in:  formals x0.., self x20
//   at the target: formals x0.., context x20
//   out: the target's result, self x20 restored
//
// Pass-through veneer.
//
// Touches only x16. Its data entry is the target alone, so its stride is 16 bytes.
//
//   in:  anything
//   out: the same anything, at `target`
//
// Self becomes the first argument.
//
// x0..x6 shift into x1..x7, so seven incoming integer arguments survive. Floating-point arguments are untouched.
//
//   in:  formals x0..x6, self x20
//   at the target: self x0, formals x1..x7, context x20
//   out: the target's result, self x20 restored
//
// Replace the second argument with context.
//
// For C-convention targets, which treat x20 as callee-saved. Touches only x16 beyond x1.
//
//   in:  first argument x0, anything x1, the rest x2..
//   out: first argument x0, context x1, the rest x2.., at `target`
__asm__(R"(
.section __TEXT,__text,regular,pure_instructions
.set Lrdsm_stub_page, 16384

.p2align 14
.globl _rdsm_trampoline_master_replace_self
.private_extern _rdsm_trampoline_master_replace_self
_rdsm_trampoline_master_replace_self:
.rept 256
0:  ldr  x16, 0b - Lrdsm_stub_page          // target, via a PC-relative literal load
    stp  x20, x30, [sp, #-16]!              // the caller's self and return address
    ldr  x20, 0b - Lrdsm_stub_page + 8      // context
    blr  x16
    ldp  x20, x30, [sp], #16
    ret
    .p2align 6
.endr

.p2align 14
.globl _rdsm_trampoline_master_passthrough
.private_extern _rdsm_trampoline_master_passthrough
_rdsm_trampoline_master_passthrough:
.rept 1024
0:  ldr  x16, 0b - Lrdsm_stub_page          // target
    br   x16
    .p2align 4
.endr

.p2align 14
.globl _rdsm_trampoline_master_self_first
.private_extern _rdsm_trampoline_master_self_first
_rdsm_trampoline_master_self_first:
.rept 256
0:  ldr  x16, 0b - Lrdsm_stub_page          // target
    stp  x20, x30, [sp, #-16]!              // the caller's self and return address
    ldr  x9,  0b - Lrdsm_stub_page + 8      // context
    mov  x7, x6                             // descending, so no source is clobbered
    mov  x6, x5                             // before it has been read
    mov  x5, x4
    mov  x4, x3
    mov  x3, x2
    mov  x2, x1
    mov  x1, x0
    mov  x0, x20                            // self becomes the first formal
    mov  x20, x9                            // context takes the context register
    blr  x16
    ldp  x20, x30, [sp], #16
    ret
    .p2align 6
.endr

.p2align 14
.globl _rdsm_trampoline_master_replace_second_argument
.private_extern _rdsm_trampoline_master_replace_second_argument
_rdsm_trampoline_master_replace_second_argument:
.rept 256
0:  ldr  x16, 0b - Lrdsm_stub_page          // target
    ldr  x1,  0b - Lrdsm_stub_page + 8      // context into the second argument register
    br   x16
    .p2align 6
.endr
)");

#endif // arm64

#if defined(__x86_64__)

// Pass-through veneer.
//
// One indirect jump through the data page; it touches no register.
//
//   in:  anything
//   out: the same anything, at `target`
//
// Replace self with context.
//
//   in:  formals rdi.., self r13
//   at the target: formals rdi.., context r13
//   out: the target's result, self r13 restored
//
// Self becomes the first argument.
//
// rdi..r8 shift into rsi..r9, so five incoming integer arguments survive.
//
//   in:  formals rdi, rsi, rdx, rcx, r8; self r13
//   at the target: self rdi; formals rsi, rdx, rcx, r8, r9; context r13
//   out: the target's result, self r13 restored
//
// Replace the second argument with context.
//
//   in:  first argument rdi, anything rsi, the rest rdx..
//   out: first argument rdi, context rsi, the rest rdx.., at `target`
__asm__(R"(
.section __TEXT,__text,regular,pure_instructions
.set Lrdsm_stub_page, 16384

.p2align 12
.globl _rdsm_trampoline_master_passthrough
.private_extern _rdsm_trampoline_master_passthrough
_rdsm_trampoline_master_passthrough:
.rept 1024
0:  jmp  *(0b - Lrdsm_stub_page)(%rip)
    .p2align 4
.endr

.p2align 12
.globl _rdsm_trampoline_master_replace_self
.private_extern _rdsm_trampoline_master_replace_self
_rdsm_trampoline_master_replace_self:
.rept 256
0:  push %r13                                       # the caller's self
    mov  (0b - Lrdsm_stub_page + 8)(%rip), %r13     # context
    call *(0b - Lrdsm_stub_page)(%rip)              # target
    pop  %r13
    ret
    .p2align 6
.endr

.p2align 12
.globl _rdsm_trampoline_master_self_first
.private_extern _rdsm_trampoline_master_self_first
_rdsm_trampoline_master_self_first:
.rept 256
0:  push %r13                                       # the caller's self
    mov  (0b - Lrdsm_stub_page + 8)(%rip), %r11     # context into scratch
    mov  %r8,  %r9                                  # descending, so no source is
    mov  %rcx, %r8                                  # clobbered before it is read
    mov  %rdx, %rcx
    mov  %rsi, %rdx
    mov  %rdi, %rsi
    mov  %r13, %rdi                                 # self becomes the first formal
    mov  %r11, %r13                                 # context takes the context register
    call *(0b - Lrdsm_stub_page)(%rip)
    pop  %r13
    ret
    .p2align 6
.endr

.p2align 12
.globl _rdsm_trampoline_master_replace_second_argument
.private_extern _rdsm_trampoline_master_replace_second_argument
_rdsm_trampoline_master_replace_second_argument:
.rept 256
0:  mov  (0b - Lrdsm_stub_page + 8)(%rip), %rsi     # context into the second argument
    jmp  *(0b - Lrdsm_stub_page)(%rip)              # target
    .p2align 6
.endr
)");

#endif // x86_64

#endif // defined(__LP64__)
