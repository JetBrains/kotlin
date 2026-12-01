import Main
import Testing
import Foundation

@Test
func testAlreadyCancelledTaskWithSuspensionThrowsCancellationError() async throws {
    let task = Task<Int32, any Error>.detached {
        do {
            try await Task.sleep(nanoseconds: 1_000_000_000)
            Issue.record("Task should get cancelled before invoking Kotlin code")
        } catch is CancellationError {
            // Ignore as we want to test an already cancelled task
        }
        // Use a 1 second delay to create a Kotlin suspend call
        return try await callAfter(delay: 1) {
            Issue.record("Callback shouldn't be invoked")
            return 1
        }
    }
    task.cancel()

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "function should fail with cancellation error")
}

@Test
func testAlreadyCancelledTaskWithoutSuspensionSucceeds() async throws {
    let task = Task<Int32, any Error>.detached {
        do {
            try await Task.sleep(nanoseconds: 1_000_000_000)
            Issue.record("Task should get cancelled before invoking Kotlin code")
        } catch is CancellationError {
            // Ignore as we want to test an already cancelled task
        }
        // Use a 0 second delay so we don't have a Kotlin suspend call
        return try await callAfter(delay: 0) {
            return 1
        }
    }
    task.cancel()

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .success(1), "function should succeed")
}

@Test
func testCatchKotlinCancellationContinues() async throws {
    let task = Task<Int32, any Error>.detached {
        do {
            let _ = try await timeout(timeMillis: 10)
            Issue.record("Kotlin function should timeout")
        } catch is CancellationError {
            // Ignoring as we want to continue
        }
        #expect(!Task.isCancelled)
        try await Task.sleep(nanoseconds: 100_000_000)
        return 5
    }
    let result = await task.result

    #expect(!task.isCancelled)
    #expect(result == .success(5), "task should succeed")
}

@Test
func testCancelTaskFromKotlinWithoutSuspensions() async throws {
    let task = Task<Int32, any Error>.detached {
        let value = try await cancelSilentlyAfter(delay: 3_000) {
            return 42
        }
        #expect(Task.isCancelled)
        return value
    }
    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .success(42), "task should succeed")
}

@Test
func testCancelTaskFromKotlinWithSwiftSuspension() async throws {
    let task = Task<Int32, any Error>.detached {
        try await confirmation("cancelled silently", expectedCount: 1) { confirm in
            let value = try await cancelSilentlyAfter(delay: 3_000) {
                return 42
            }
            confirm()
            #expect(Task.isCancelled)
            try await Task.sleep(nanoseconds: 100_000_000)
            return value
        }
    }
    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "task should fail with a cancellation error")
}

@Test
func testCancelTaskFromKotlinWithKotlinSuspension() async throws {
    let task = Task<Int64, any Error>.detached {
        do {
            return try await cancelAfterAndSuspend(delay: 3_000)
        } catch let error as CancellationError {
            #expect(Task.isCancelled)
            throw error
        }
    }
    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "task should fail with a cancellation error")
}

// TODO: Test cancellation shields KT-87060


@Test
func testCallingKotlinThatUsesCoroutines() async throws {
    try #expect(await testPrimitive() == 42)
    try #expect(await testAny() as? Foo == Foo.shared)
    try #expect(await testObject() == Foo.shared)
    try #expect(await testCustom() == "Hello, World!")
}

@Test
func testNoCancellation() async {
    let task = Task<Int32, any Error>.detached {
        try await confirmation("called back after cancellation", expectedCount: 1) { confirm in
            return try await callAfter(delay: 300) {
                confirm()
                return 42
            }
        }
    }

    let result = await task.result

    #expect(!task.isCancelled)
    #expect(result == .success(42), "function should complete successfully with result of 42")
}

@Test
func testImmediateCancellation() async {
    let task = Task<Int32, any Error>.detached {
        return try await cancelImmediately()
    }

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "function should fail with cancellation error")
}

@Test
func testPrecedingCancellation() async {
    let task = Task<Int32, any Error>.detached {
        try await Task.sleep(nanoseconds: 1_000_000)
        return try await callAfter(delay: 0) {
            Issue.record("Callback shouldn't be invoked")
            return 1
        }
    }
    task.cancel()

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "function should fail with cancellation error")
}

@Test
func testInwardCancellation() async {
    let task = Task<Int32, any Error>.detached {
        return try await callAfter(delay: 3000) {
            Issue.record("Callback shouldn't be invoked")
            return 1
        }
    }

    DispatchQueue.global().asyncAfter(deadline: .now() + 1) {
        task.cancel()
    }

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "function should fail with cancellation error")
}

@Test
func testOutwardCancellation() async {
    let task = Task<Int32, any Error>.detached {
        return try await cancelAfter(delay: 3000)
    }

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()), "function should fail with cancellation error")
}

@Test
func testSilentOutwardCancellation() async {
    let task = Task<Int32, any Error>.detached {
        try await confirmation("called back after cancellation", expectedCount: 1) { confirm in
            return try await cancelSilentlyAfter(delay: 3000) {
                confirm()
                return 42
            }
        }
    }

    let result = await task.result

    #expect(task.isCancelled)
    #expect(result == .success(42), "function should complete successfully with result of 42")
}

@Test
func testThrowing() async {
    let task = Task<Int32, any Error>.detached {
        return try await throwAfter(delay: 1000, message: "Foo")
    }

    let result = await task.result

    if case let .failure(e) = result {
        #expect(String(describing: e).contains("Foo"), "function should fail with specific exception")
    } else {
        Issue.record("function should fail with non-cancellation error")
    }
}

@Test
func testImmediateThrowing() async {
    let task = Task<Int32, any Error>.detached {
        return try await throwImmediately(message: "Foo")
    }

    let result = await task.result

    if case let .failure(e) = result {
        #expect(String(describing: e).contains("Foo"), "function should fail with specific exception")
    } else {
        Issue.record("function should fail with non-cancellation error")
    }
}

@Test
func testNonExceptionThrowing() async {
    let task = Task<Int32, any Error>.detached {
        return try await throwNonException(message: "Foo")
    }

    let result = await task.result

    if case let .failure(e) = result {
        #expect(String(describing: e).contains("Foo"), "function should fail with specific exception")
    } else {
        Issue.record("function should fail with non-cancellation error")
    }
}

@Test
func testNeverCompletesIsCancellable() async throws {
    let task = Task<Int32, any Error>.detached {
        return try await neverCompletes()
    }

    try await Task.sleep(nanoseconds: 50_000_000)
    task.cancel()

    let result = await task.result
    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()))
}

@Test
func testMultipleCancelsAreIdempotent() async throws {
    let task = Task<Int32, any Error>.detached {
        return try await neverCompletes()
    }

    try await Task.sleep(nanoseconds: 50_000_000)
    task.cancel()
    task.cancel()
    task.cancel()
    task.cancel()

    let result = await task.result
    #expect(task.isCancelled)
    #expect(result == .failure(CancellationError()))
}

@Test
func testParentCancellationPropagatesToStructuredChild() async throws {
    let parent = Task<Int32, any Error>.detached {
        async let child: Int32 = try await neverCompletes()
        return try await child
    }

    try await Task.sleep(nanoseconds: 50_000_000)
    parent.cancel()

    let result = await parent.result
    #expect(parent.isCancelled)
    #expect(result == .failure(CancellationError()))
}

@Test
func testCancellationRaceLoop() async throws {
    let cancelDelayMs: UInt64 = 50

    try await withThrowingTaskGroup(of: Void.self) { group in
        for i in 1...100 {
            group.addTask {
                let task = Task<Int32, any Error>.detached {
                    return try await callAfter(delay: Int64(cancelDelayMs)) {
                        return 42
                    }
                }

                if cancelDelayMs > 0 {
                    try await Task.sleep(nanoseconds: cancelDelayMs * 1_000_000)
                }
                task.cancel()

                let result = await task.result

                switch result {
                case .success(let v):
                    #expect(v == 42)
                case .failure(let e):
                    #expect(e is CancellationError, "Iteration \(i) failed with non-cancellation error: \(e)")
                }
            }
        }

        for try await _ in group {}
    }
}

@Test
func testFinallyCancelBeforeEnd() async throws {
    let task = Task<Int32, any Error>.detached {
        try await confirmation("Kotlin finally hook called", expectedCount: 1) { confirm in
            // Long delay so we can reliably cancel while suspended.
            return try await finallyDelayInt(delay: 3_000) {
                confirm() // must be called from Kotlin `finally`
            }
        }
    }

    try await Task.sleep(nanoseconds: 50_000_000)
    task.cancel()

    let result = await task.result
    #expect(result == .failure(CancellationError()))
}

@Test
func testFinallyCancelAfterEnd() async throws {
    let task = Task<Int32, any Error>.detached {
        try await confirmation("Kotlin finally hook called", expectedCount: 1) { confirm in
            return try await finallyDelayInt(delay: 20) {
                confirm()
            }
        }
    }

    try await Task.sleep(nanoseconds: 1_000_000_000)
    task.cancel()

    let result = await task.result
    #expect(result == .success(67))
}

@Test
func testCallingKotlinLambdaThatUsesCoroutines() async throws {
    let block = testPrimitiveProducedLambda()
    try #expect(await block() == 42)
}

@Test
func testReturnAfterThreadSwitch() async throws {
    try #expect(await testOnAnotherThread() == 42)
}

@Test
func testFinallyThrows() async {
    let task = Task<Int32, any Error>.detached {
        return try await throwInFinally(message: "finally-error")
    }

    let result = await task.result

    if case let .failure(e) = result {
        #expect(!(e is CancellationError))
        #expect(String(describing: e).contains("finally-error"), "finally exception should propagate")
    } else {
        Issue.record("function should fail with exception from finally block")
    }
}

@Test
func testCancelledFinallyThrows() async {
    let task = Task<Int32, any Error>.detached {
        return try await cancelledWithThrowInFinally(delay: 3000, message: "finally-error")
    }

    try? await Task.sleep(nanoseconds: 20_000_000)
    task.cancel()
    let result = await task.result

    if case let .failure(e) = result {
        #expect(!(e is CancellationError), "finally exception should win over cancellation")
        #expect(String(describing: e).contains("finally-error"), "finally exception should propagate")
    } else {
        Issue.record("function should fail with exception from finally block")
    }
}

func ==<T>(_ lhs: Result<T, any Error>, _ rhs: Result<T, any Error>) -> Bool where T: Equatable {
    switch (lhs, rhs) {
    case (.success(let l), .success(let r)): l == r
    case (.failure(let l), .failure(let r)): (l as any Equatable).equals(r)
    default: false
    }
}

extension Equatable {
    func equals(_ other: Any) -> Bool {
        (other as? Self).map { self == $0 } ?? false
    }
}

@Test
func testNothingReturningSuspendFunctionThrows() async throws {
    do {
        try await throwNothingImmediately(message: "Immediately")
    } catch {
        #expect(String(describing: error).contains("Immediately"))
    }
    do {
        try await throwNothingAfter(delay: 33, message: "After")
    } catch {
        #expect(String(describing: error).contains("After"))
    }
}
