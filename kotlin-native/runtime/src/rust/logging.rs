/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Allocation-free log entries shared by Rust services and legacy printf callers.
//! A disabled call evaluates neither its arguments nor the clock. Each enabled
//! entry fits in one stack buffer and is written with a single trailing newline.

use crate::platform;
use core::ffi::{c_char, c_void};
use core::mem::MaybeUninit;
use core::slice;
use core::sync::atomic::{AtomicI64, Ordering::Relaxed};

// Logging.hpp and RuntimeLogging.kt define the ABI of the compiler-emitted table.
pub(crate) const WARNING: i32 = 2;
pub(crate) const INFO: i32 = 3;
pub(crate) const DEBUG: i32 = 4;
const LOGGING: i32 = 0;
pub(crate) const GC: i32 = 2;
pub(crate) const TLS: i32 = 4;
pub(crate) const PAUSE: i32 = 5;
pub(crate) const GC_SCHEDULER: i32 = 10;
const LEVELS: [&[u8]; 5] = [b"NONE", b"ERROR", b"WARNING", b"INFO", b"DEBUG"];
const TAGS: [&[u8]; 12] = [
    b"logging",
    b"rt",
    b"gc",
    b"mm",
    b"tls",
    b"pause",
    b"alloc",
    b"balancing",
    b"barriers",
    b"gcMark",
    b"gcScheduler",
    b"memoryDump",
];
const CAPACITY: usize = 1024;
type Settings = [i32; TAGS.len()];

#[cfg(not(test))]
extern "C" {
    static Kotlin_runtimeLogsEnabled: i32;
    static Kotlin_runtimeLogs: Settings;
}

#[inline]
fn settings() -> &'static Settings {
    #[cfg(not(test))]
    unsafe {
        &Kotlin_runtimeLogs
    }
    #[cfg(test)]
    {
        &[0; TAGS.len()]
    }
}

#[inline]
fn matches(settings: &Settings, level: i32, tags: &[i32]) -> bool {
    tags.iter()
        .any(|&tag| settings.get(tag as usize).is_some_and(|&max| level <= max))
}

#[inline]
pub(crate) fn enabled(level: i32, tags: &[i32]) -> bool {
    #[cfg(not(test))]
    if unsafe { Kotlin_runtimeLogsEnabled } == 0 {
        return false;
    }
    matches(settings(), level, tags)
}

// Rust services pass %lld, %llu and %p fields as words. Build the array
// inside the enabled branch so even expensive arguments remain lazy.
macro_rules! log {
    ($level:expr, [$($tag:expr),+ $(,)?], $format:expr $(, $arg:expr)* $(,)?) => {{
        if $crate::logging::enabled($level, &[$($tag),+]) {
            $crate::logging::emit($level, &[$($tag),+], $format.as_bytes(), &[$($arg as u64),*]);
        }
    }};
}
pub(crate) use log;

struct Line<'a> {
    buf: &'a mut [MaybeUninit<u8>],
    used: usize,
}

impl<'a> Line<'a> {
    fn new(buf: &'a mut [MaybeUninit<u8>]) -> Self {
        Self { buf, used: 0 }
    }

    fn append(&mut self, bytes: &[u8]) {
        let count = bytes.len().min(self.buf.len() - 1 - self.used);
        // Both ranges are bounded by count, and a mutable destination cannot
        // overlap an input slice.
        unsafe {
            core::ptr::copy_nonoverlapping(
                bytes.as_ptr(),
                self.buf.as_mut_ptr().add(self.used).cast(),
                count,
            );
        }
        self.used += count;
    }

    // The byte reserved for the newline doubles as the temporary NUL
    // terminator. The caller lends a fresh va_list for exactly this call.
    unsafe fn printf(&mut self, format: *const c_char, args: *mut c_void) {
        self.used += Kotlin_RustFormat_toSpan(
            self.buf.as_mut_ptr().add(self.used).cast(),
            self.buf.len() - self.used,
            format,
            args,
        );
    }

    fn unsigned(&mut self, mut value: u64, min_digits: usize) {
        let mut digits = [b'0'; 20];
        let mut pos = digits.len();
        for digit in digits.iter_mut().rev() {
            pos -= 1;
            *digit += (value % 10) as u8;
            value /= 10;
            if value == 0 && 20 - pos >= min_digits {
                break;
            }
        }
        self.append(digits.get(pos..).unwrap_or_default());
    }

    fn signed(&mut self, value: i64) {
        if value < 0 {
            self.append(b"-");
        }
        self.unsigned(value.unsigned_abs(), 1);
    }

    fn pointer(&mut self, mut value: u64) {
        // Match the native printf spelling of a null pointer on glibc.
        if cfg!(all(target_os = "linux", target_env = "gnu")) && value == 0 {
            self.append(b"(nil)");
            return;
        }
        let mut digits = [0; 16];
        let mut pos = digits.len();
        for digit in digits.iter_mut().rev() {
            pos -= 1;
            *digit = b"0123456789abcdef"[(value & 15) as usize];
            value >>= 4;
            if value == 0 {
                break;
            }
        }
        self.append(b"0x");
        self.append(digits.get(pos..).unwrap_or_default());
    }

    fn prefix(&mut self, level: i32, tags: &[i32], thread: i32, nanos: i64) {
        self.append(b"[");
        self.append(LEVELS.get(level as usize).copied().unwrap_or(b"?"));
        self.append(b"][");
        for (i, &tag) in tags.iter().enumerate() {
            if i != 0 {
                self.append(b",");
            }
            self.append(TAGS.get(tag as usize).copied().unwrap_or(b"?"));
        }
        self.append(b"][tid#");
        self.signed(thread as i64);
        self.append(b"][");
        if nanos < 0 {
            self.append(b"-");
        }
        let absolute = nanos.unsigned_abs();
        let whole = absolute / 1_000_000;
        let fraction = absolute % 1_000_000;
        // The original %.3f timestamp rounds to the nearest millisecond.
        let millis =
            whole + u64::from(fraction > 500_000 || (fraction == 500_000 && whole & 1 != 0));
        self.unsigned(millis / 1000, 1);
        self.append(b".");
        self.unsigned(millis % 1000, 3);
        self.append(b"s] ");
    }

    fn integers(&mut self, mut format: &[u8], args: &[u64]) {
        for &arg in args {
            let mut cursor = format;
            while let [_, rest @ ..] = cursor {
                if let [b'%', b'l', b'l', kind @ (b'd' | b'u'), tail @ ..]
                | [b'%', kind @ b'p', tail @ ..] = cursor
                {
                    let prefix = format.len() - cursor.len();
                    self.append(format.get(..prefix).unwrap_or_default());
                    match *kind {
                        b'p' => self.pointer(arg),
                        b'd' => self.signed(arg as i64),
                        _ => self.unsigned(arg, 1),
                    }
                    format = tail;
                    break;
                }
                cursor = rest;
            }
        }
        self.append(format);
    }

    fn configuration(&mut self, settings: &Settings) {
        self.append(b"Logging enabled for: ");
        let mut first = true;
        for (tag, &max) in TAGS.iter().zip(settings) {
            if max <= 0 {
                continue;
            }
            if !first {
                self.append(b", ");
            }
            first = false;
            self.append(tag);
            self.append(b" = ");
            self.append(LEVELS.get(max as usize).copied().unwrap_or(b"?"));
        }
    }
}

fn elapsed_ns() -> i64 {
    static START: AtomicI64 = AtomicI64::new(-1);
    let mut start = START.load(Relaxed);
    let now = platform::now_ns();
    if start == -1 {
        start = START
            .compare_exchange(-1, now, Relaxed, Relaxed)
            .err()
            .unwrap_or(now);
    }
    (now - start).max(0)
}

fn render<'a>(
    bytes: &'a mut [MaybeUninit<u8>],
    level: i32,
    tags: &[i32],
    thread: i32,
    nanos: i64,
    body: impl FnOnce(&mut Line<'_>),
) -> &'a [u8] {
    // Match FormatLogEntry's reserved newline and NUL, including truncation.
    let Some((_, space)) = bytes.split_last_mut() else {
        return &[];
    };
    if space.is_empty() {
        return &[];
    }
    let mut line = Line::new(space);
    line.prefix(level, tags, thread, nanos);
    body(&mut line);
    let used = line.used;
    if let Some(last) = bytes.get_mut(used) {
        last.write(b'\n');
        // The line initialized the prefix and body; the remaining stack bytes
        // are never read and need not be zero-filled on every message.
        unsafe { slice::from_raw_parts(bytes.as_ptr().cast(), used + 1) }
    } else {
        &[]
    }
}

fn entry(level: i32, tags: &[i32], body: impl FnOnce(&mut Line<'_>)) {
    let mut bytes = [MaybeUninit::uninit(); CAPACITY];
    let line = render(
        &mut bytes,
        level,
        tags,
        platform::thread_id() as i32,
        elapsed_ns(),
        body,
    );
    platform::write_stderr(line);
}

#[cold]
#[inline(never)]
pub(crate) fn emit(level: i32, tags: &[i32], format: &[u8], args: &[u64]) {
    entry(level, tags, |line| line.integers(format, args));
}

#[export_name = "Kotlin_RustLog_init"]
pub(crate) extern "C" fn init() {
    if enabled(INFO, &[LOGGING]) {
        entry(INFO, &[LOGGING], |line| line.configuration(settings()));
    }
}

// Format.h enforces the supported va_list ABIs. Darwin arm64 and SysV
// x86-64 pass a pointer. On AAPCS64 clang must pass a struct by value,
// so use its typed shim for that one libc call. Never copy or retain args.
extern "C" {
    #[cfg_attr(
        all(target_arch = "aarch64", not(target_vendor = "apple")),
        link_name = "Kotlin_RustFormat_vsnprintf"
    )]
    fn vsnprintf(buffer: *mut u8, capacity: usize, format: *const c_char, args: *mut c_void)
        -> i32;
}

/// Return the consumed length, excluding the NUL. Keep VFormatToSpan's
/// no-op behavior for an empty buffer or a failed conversion.
#[no_mangle]
unsafe extern "C" fn Kotlin_RustFormat_toSpan(
    buffer: *mut u8,
    capacity: usize,
    format: *const c_char,
    args: *mut c_void,
) -> usize {
    if capacity == 0 {
        return 0;
    }
    if capacity == 1 {
        buffer.write(0);
        return 0;
    }
    let written = vsnprintf(buffer, capacity, format, args);
    (written.max(0) as usize).min(capacity - 1)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustLog_vlog(
    level: i32,
    tags: *const i32,
    count: usize,
    format: *const c_char,
    args: *mut c_void,
) {
    if count == 0 {
        return;
    }
    entry(level, slice::from_raw_parts(tags, count), |line| {
        line.printf(format, args)
    });
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustLog_format(
    buffer: *mut u8,
    capacity: usize,
    level: i32,
    tags: *const i32,
    count: usize,
    thread: i32,
    nanos: i64,
    format: *const c_char,
    args: *mut c_void,
) -> usize {
    if capacity == 0 {
        return 0;
    }
    if count == 0 {
        buffer.write(0);
        return 0;
    }
    let used = render(
        slice::from_raw_parts_mut(buffer.cast(), capacity),
        level,
        slice::from_raw_parts(tags, count),
        thread,
        nanos,
        |line| line.printf(format, args),
    )
    .len();
    buffer.add(used).write(0);
    used
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn disabled_logs_never_evaluate_arguments() {
        let called = core::cell::Cell::new(false);
        log!(DEBUG, [GC, GC_SCHEDULER], "epoch %lld", {
            called.set(true);
            1
        });
        assert!(!called.get());
    }

    #[test]
    fn any_matching_tag_enables_the_entry_and_configuration_preserves_order() {
        let mut settings = [0; TAGS.len()];
        settings[LOGGING as usize] = INFO;
        settings[GC as usize] = WARNING;
        settings[GC_SCHEDULER as usize] = DEBUG;
        assert!(matches(&settings, DEBUG, &[GC, GC_SCHEDULER]));
        assert!(!matches(&settings, INFO, &[PAUSE, GC]));
        let mut buf = [MaybeUninit::uninit(); CAPACITY];
        let line = render(&mut buf, INFO, &[LOGGING], 123, 42_500_000_000, |out| {
            out.configuration(&settings)
        });
        assert_eq!(line, b"[INFO][logging][tid#123][42.500s] Logging enabled for: logging = INFO, gc = WARNING, gcScheduler = DEBUG\n");
    }

    #[test]
    fn signed_and_unsigned_fields_round_trip_without_formatting_allocations() {
        let mut buf = [MaybeUninit::uninit(); CAPACITY];
        let line = render(&mut buf, DEBUG, &[GC, PAUSE], -7, 999_500_001, |out| {
            out.integers(
                b"Epoch #%lld: %lld %llu %lld!",
                &[0, i64::MIN as u64, u64::MAX, i64::MAX as u64],
            );
        });
        assert_eq!(line, b"[DEBUG][gc,pause][tid#-7][1.000s] Epoch #0: -9223372036854775808 18446744073709551615 9223372036854775807!\n");
    }

    #[test]
    fn tls_pointers_and_integer_fields_share_the_argument_order() {
        let mut buf = [MaybeUninit::uninit(); CAPACITY];
        let line = render(&mut buf, DEBUG, &[TLS], 1, 0, |out| {
            out.integers(
                b"Lookup key = %p, index = %lld, end = %p, size = %llu",
                &[0xabcd, -3i64 as u64, u64::MAX, 42],
            );
        });
        assert_eq!(line, b"[DEBUG][tls][tid#1][0.000s] Lookup key = 0xabcd, index = -3, end = 0xffffffffffffffff, size = 42\n");
    }

    #[test]
    fn null_pointer_matches_libc() {
        extern "C" {
            fn snprintf(dst: *mut u8, size: usize, format: *const c_char, ...) -> i32;
        }
        let mut expected = [0; 32];
        let count = unsafe {
            snprintf(
                expected.as_mut_ptr(),
                expected.len(),
                c"%p\n".as_ptr(),
                core::ptr::null::<c_void>(),
            )
        };
        assert!(count > 0);
        let mut buf = [MaybeUninit::uninit(); CAPACITY];
        let line = render(&mut buf, DEBUG, &[TLS], 1, 0, |out| {
            out.integers(b"%p", &[0])
        });
        let body = line.strip_prefix(b"[DEBUG][tls][tid#1][0.000s] ").unwrap();
        assert_eq!(body, &expected[..count as usize]);
    }

    #[test]
    fn small_buffers_preserve_the_newline_and_terminator_slots() {
        let mut buf = [MaybeUninit::new(0x55); 4];
        for size in 0..=buf.len() {
            let line = render(&mut buf[..size], INFO, &[GC], 42, 0, |out| {
                out.append(b"body")
            });
            assert_eq!(line, [b"".as_slice(), b"", b"\n", b"[\n", b"[I\n"][size]);
            assert_eq!(unsafe { buf[size.saturating_sub(1)].assume_init() }, 0x55);
        }
    }

    #[test]
    fn truncation_reserves_newline_and_does_not_read_the_rest_of_the_stack_buffer() {
        let mut buf = [MaybeUninit::new(0x55); CAPACITY];
        let line = render(&mut buf, WARNING, &[GC], 17, 3_000_000, |out| {
            out.append(&[b'x'; CAPACITY])
        });
        assert_eq!(line.len(), CAPACITY - 1);
        assert!(line.starts_with(b"[WARNING][gc][tid#17][0.003s] "));
        assert!(line.ends_with(b"x\n"));
        assert_eq!(unsafe { buf[CAPACITY - 1].assume_init() }, 0x55);
    }
}
