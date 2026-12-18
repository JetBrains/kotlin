/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include <cstdint>
#include <cstdlib>
#if KONAN_RUST_RUNTIME
#include <cstddef>
#include <type_traits>
#else
#include <deque>
#include <set>
#endif
#include <string.h>
#include <stdio.h>
#include <unordered_map>
#include <vector>

#include <pthread.h>
#include "PthreadUtils.h"

#include "Exceptions.h"
#include "ExternalRCRef.hpp"
#include "KAssert.h"
#include "Memory.h"
#include "Natives.h"
#include "Runtime.h"
#include "Types.h"
#include "Worker.h"
#include "objc_support/AutoreleasePool.hpp"

using namespace kotlin;

using ExecuteJob = KRef (*)(KRef, ObjHeader**);

extern "C" {

RUNTIME_NORETURN void ThrowWorkerAlreadyTerminated();
RUNTIME_NORETURN void ThrowWrongWorkerOrAlreadyTerminated();
RUNTIME_NORETURN void ThrowFutureInvalidState();
mm::RawExternalRCRef* WorkerExecuteLaunchpad(ExecuteJob job, mm::RawExternalRCRef* jobArgument);
void WorkerExecuteAfterLaunchpad(mm::RawExternalRCRef* job);

}  // extern "C"

namespace {

enum class WorkerExceptionHandling {
    kDefault, // Perform the default processing of unhandled exception.
    kIgnore, // Do nothing on exception escaping job unit.
};

} // namespace

namespace {

#if KONAN_RUST_RUNTIME
// Queue entries carry IDs, so a table resize or a competing consume can
// never leave a worker holding a pointer to a reclaimed future.
using JobFuture = KInt;
extern "C" KInt Kotlin_RustFuture_Create() noexcept;
extern "C" void Kotlin_RustFuture_Complete(KInt id, mm::RawExternalRCRef* result, bool ok) noexcept;
extern "C" void Kotlin_RustFuture_Cancel(KInt id) noexcept;
#else
class Future;
using JobFuture = Future*;

enum {
  INVALID = 0,
  SCHEDULED = 1,
  COMPUTED = 2,
  CANCELLED = 3,
  THROWN = 4
};
#endif

enum JobKind {
  JOB_NONE = 0,
  JOB_TERMINATE = 1,
  // Order is important in sense that all job kinds after this one is considered
  // processed for APIs returning request process status.
  JOB_REGULAR = 2,
  JOB_EXECUTE_AFTER = 3,
};

enum class WorkerKind {
  kNative,  // Workers created using Worker.start public API.
  kOther,   // Any other kind of workers.
};

struct Job {
  enum JobKind kind;
  union {
    struct {
      ExecuteJob function;
      mm::RawExternalRCRef* argument;
      JobFuture future;
    } regularJob;

    struct {
      JobFuture future;
      bool waitDelayed;
    } terminationRequest;

    struct {
      mm::RawExternalRCRef* operation;
      uint64_t whenExecute;
    } executeAfter;
  };
};

#if KONAN_RUST_RUNTIME

// Match worker.rs. The Rust side copies Job as opaque storage and only
// reads whenExecute on jobs with a positive delay.
static_assert(std::is_trivially_copyable_v<Job> && sizeof(Job) == 32 && alignof(Job) == 8);
static_assert(offsetof(Job, executeAfter.whenExecute) == 16);

// Inline storage for the pinned Rust mutex, condition variable and queue.
// Worker initializes it in native state and drains it after unregistration.
struct alignas(8) WorkerJobs {
    unsigned char storage[216];
};
static_assert(sizeof(WorkerJobs) == 216 && alignof(WorkerJobs) == 8);
extern "C" void Kotlin_RustWorker_Init(WorkerJobs*) noexcept;
extern "C" void Kotlin_RustWorker_Push(WorkerJobs*, const Job*, bool front) noexcept;
extern "C" void Kotlin_RustWorker_Schedule(WorkerJobs*, const Job*) noexcept;
extern "C" bool Kotlin_RustWorker_Next(WorkerJobs*, KLong timeout, bool readyOnly, Job* result) noexcept;
extern "C" bool Kotlin_RustWorker_DeferTermination(WorkerJobs*, const Job*) noexcept;
extern "C" bool Kotlin_RustWorker_Drain(WorkerJobs*, Job*) noexcept;
extern "C" void Kotlin_RustWorker_Destroy(WorkerJobs*) noexcept;
extern "C" bool Kotlin_RustWorker_Run(void (*launch)(void*), void* context, void (*report)(KRef));

// Keep the autorelease pool inside the catch boundary so it drains on
// both success and unwind before the worker reports a Kotlin exception.
template <typename Launch>
bool runWorkerJob(Launch launch, void (*report)(KRef)) {
    return Kotlin_RustWorker_Run(
            [](void* context) {
                objc_support::AutoreleasePool autoreleasePool;
                (*static_cast<Launch*>(context))();
            },
            &launch, report);
}

#else

struct JobCompare {
    bool operator()(const Job& lhs, const Job& rhs) const {
        RuntimeAssert(lhs.kind == JOB_EXECUTE_AFTER && rhs.kind == JOB_EXECUTE_AFTER, "Must be delayed jobs");
        return lhs.executeAfter.whenExecute < rhs.executeAfter.whenExecute;
    }
};

class WorkerJobs {
public:
    bool hasReady() const noexcept { return !ready_.empty(); }
    bool hasDelayed() const noexcept { return !delayed_.empty(); }
    void push(const Job& job, bool front) {
        if (front)
            ready_.push_front(job);
        else
            ready_.push_back(job);
    }
    void schedule(const Job& job) { delayed_.insert(job); }
    KLong checkDelayed(uint64_t now) {
        auto deadline = delayed_.begin()->executeAfter.whenExecute;
        if (deadline > now) return deadline - now;
        ready_.push_back(popDelayed());
        return 0;
    }
    Job pop() {
        if (ready_.empty()) return popDelayed(); // Worker teardown.
        auto job = ready_.front();
        ready_.pop_front();
        return job;
    }

private:
    Job popDelayed() {
        auto it = delayed_.begin();
        auto job = *it;
        delayed_.erase(it); // Erasing by value would remove all jobs with the same deadline.
        return job;
    }

    std::deque<Job> ready_;
    std::multiset<Job, JobCompare> delayed_;
};

#endif

}  // namespace

class Worker {
 public:
  Worker(KInt id, WorkerExceptionHandling exceptionHandling, mm::OwningExternalRCRef name, WorkerKind kind)
      : id_(id),
        kind_(kind),
        name_(std::move(name)),
        exceptionHandling_(exceptionHandling) {
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
#if KONAN_RUST_RUNTIME
    Kotlin_RustWorker_Init(&jobs_);
#else
    pthread_mutex_init(&lock_, nullptr);
    pthread_cond_init(&cond_, nullptr);
#endif
  }

  ~Worker();

  void startEventLoop();

  void putJob(Job job, bool toFront);
  void putDelayedJob(Job job);

#if KONAN_RUST_RUNTIME
  RUNTIME_NODEBUG JobKind dispatch(Job job);
#else
  bool waitDelayed(bool blocking);

  Job getJob(bool blocking);

  KLong checkDelayedLocked();

  bool waitForQueueLocked(KLong timeoutMicroseconds, KLong* remaining);
#endif

  RUNTIME_NODEBUG JobKind processQueueElement(bool blocking);

  bool park(KLong timeoutMicroseconds, bool process);

  KInt id() const { return id_; }

  WorkerExceptionHandling exceptionHandling() const { return exceptionHandling_; }

  mm::RawExternalRCRef* name() const { return name_.get(); }

  WorkerKind kind() const { return kind_; }

  pthread_t thread() const { return thread_; }

  MemoryState* memoryState() { return memoryState_; }

 private:
  void setThread(pthread_t thread) {
    // For workers started using the Worker API, we set thread_ in startEventLoop when calling pthread_create.
    // But we also set thread_ in WorkerInit to handle the main thread and threads calling Kotlin from native code.
    // In this case, thread id will be set twice for workers started by the Worker API.
    // This assert takes this into account.
    RuntimeAssert(thread_ == 0 || pthread_equal(thread_, thread),
                  "Cannot overwrite thread id for worker with id=%d", id());
    thread_ = thread;
  }

  void setMemoryState(MemoryState* state) {
    RuntimeAssert(memoryState_ == nullptr, "MemoryState is already set for the worker with id=%d", id());
    memoryState_ = state;
  }

  friend Worker* WorkerInit(MemoryState* memoryState);

  KInt id_;
  WorkerKind kind_;
  WorkerJobs jobs_;
  mm::OwningExternalRCRef name_;
#if !KONAN_RUST_RUNTIME
  // Lock and condition for waiting on the queue.
  pthread_mutex_t lock_;
  pthread_cond_t cond_;
#endif
  WorkerExceptionHandling exceptionHandling_;
  bool terminated_ = false;
  pthread_t thread_ = 0;
  // MemoryState for worker's thread.
  // We set it in WorkerInit and use to correctly switch thread states in woker's destructor.
  MemoryState* memoryState_ = nullptr;
};

namespace {

THREAD_LOCAL_VARIABLE Worker* g_worker = nullptr;

#if !KONAN_RUST_RUNTIME
void waitInNativeState(pthread_cond_t* cond, pthread_mutex_t* mutex) {
    kotlin::compactObjectPoolInCurrentThread();
    CallWithThreadState<ThreadState::kNative>(pthread_cond_wait, cond, mutex);
}

void waitInNativeState(pthread_cond_t* cond,
          pthread_mutex_t* mutex,
          uint64_t timeoutNanoseconds,
          uint64_t* microsecondsPassed = nullptr) {
    kotlin::compactObjectPoolInCurrentThread();
    CallWithThreadState<ThreadState::kNative>(WaitOnCondVar, cond, mutex, timeoutNanoseconds, microsecondsPassed);
}
#endif

KULong pthreadToNumber(pthread_t thread) {
    static_assert(sizeof(pthread_t) <= sizeof(KULong), "Casting pthread_t to ULong will lose data");
    // That's almost std::bit_cast. The latter requires sizeof equality of types.
    KULong result = 0;
    memcpy(&result, &thread, sizeof(pthread_t));
    return result;
}

class Locker {
public:
    explicit Locker(pthread_mutex_t* lock, bool switchThreadState = true) : lock_(lock), switchThreadState_(switchThreadState) {
        if (switchThreadState) {
            kotlin::ThreadStateGuard guard(kotlin::ThreadState::kNative, true);
            pthread_mutex_lock(lock_);
        } else {
            // We may need to create a locker when the current thread is already unregistered in the memory subsystem.
            // For such cases we allow locking without switching or checking the thread state.
            pthread_mutex_lock(lock_);
        }
    }
    Locker(pthread_mutex_t* lock, MemoryState* memoryState) : lock_(lock), memoryState_(memoryState) {
        kotlin::ThreadStateGuard guard(memoryState, kotlin::ThreadState::kNative, true);
        pthread_mutex_lock(lock_);
    }

    ~Locker() {
        kotlin::ThreadStateGuard guard;
        if (switchThreadState_) {
            if (memoryState_ != nullptr) {
                guard = kotlin::ThreadStateGuard(memoryState_, ThreadState::kNative, true);
            } else {
                guard = kotlin::ThreadStateGuard(ThreadState::kNative, true);
            }
        }
        pthread_mutex_unlock(lock_);
    }

private:
    pthread_mutex_t* lock_;
    bool switchThreadState_ = true;
    MemoryState* memoryState_ = nullptr;
};

#if !KONAN_RUST_RUNTIME
class Future {
 public:
  Future(KInt id) : state_(SCHEDULED), id_(id) {
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    pthread_mutex_init(&lock_, nullptr);
    pthread_cond_init(&cond_, nullptr);
  }

  ~Future() {
    {
      Locker locker(&lock_);
      // No one cared to consume result - dispose it.
      result_.reset();
    }
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    pthread_mutex_destroy(&lock_);
    pthread_cond_destroy(&cond_);
  }

  mm::OwningExternalRCRef consumeResultUnlocked() {
    Locker locker(&lock_);
    while (state_ == SCHEDULED) {
      waitInNativeState(&cond_, &lock_);
    }
    // TODO: maybe use message from exception?
    if (state_ == THROWN)
        ThrowIllegalStateException();
    return std::move(result_);
  }

  void storeResultUnlocked(mm::OwningExternalRCRef result, bool ok);

  void cancelUnlocked(MemoryState* memoryState);

  KInt stateUnlocked() const {
      Locker locker(&lock_);
      return state_;
  }
  // Those are called with the lock taken.
  KInt id() const { return id_; }

 private:
  // State of future execution.
  KInt state_;
  // Integer id of the future.
  KInt id_;
  mm::OwningExternalRCRef result_;
  // Lock and condition for waiting on the future.
  mutable pthread_mutex_t lock_;
  mutable pthread_cond_t cond_;
};
#endif

class State {
 public:
  State() {
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    pthread_mutex_init(&lock_, nullptr);
    currentWorkerId_ = 1;
#if !KONAN_RUST_RUNTIME
    pthread_cond_init(&cond_, nullptr);
    currentFutureId_ = 1;
    currentVersion_ = 0;
#endif
  }

  ~State() {
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    // TODO: some sanity check here?
    pthread_mutex_destroy(&lock_);
#if !KONAN_RUST_RUNTIME
    pthread_cond_destroy(&cond_);
#endif
  }

  Worker* addWorkerUnlocked(WorkerExceptionHandling exceptionHandling, mm::OwningExternalRCRef name, WorkerKind kind) {
    Worker* worker = nullptr;
    {
      Locker locker(&lock_);
      worker = new Worker(nextWorkerId(), exceptionHandling, std::move(name), kind);
      if (worker == nullptr) return nullptr;
      workers_[worker->id()] = worker;
    }
    return worker;
  }

  void removeWorkerUnlocked(KInt id) {
    Locker locker(&lock_);
    auto it = workers_.find(id);
    if (it == workers_.end()) return;
    Worker* worker = it->second;
    if (worker->kind() == WorkerKind::kNative) {
      terminating_native_workers_[id] = worker->thread();
    }
    workers_.erase(it);
  }

  void destroyWorkerUnlocked(Worker* worker) {
    {
      // We call destroyWorkerUnlocked from runtimeDeinit when TLS may be already deallocated,
      // so we have to use the pointer to MemoryState saved in the worker instance.
      RuntimeAssert(pthread_equal(worker->thread(), pthread_self()),
                    "Worker destruction must be executed by the worker thread.");
      Locker locker(&lock_, worker->memoryState());
      auto id = worker->id();
      auto it = workers_.find(id);
      if (it != workers_.end()) {
        workers_.erase(it);
      }
    }
    delete worker;
  }

  JobFuture addJobToWorkerUnlocked(
      KInt id, ExecuteJob jobFunction, mm::OwningExternalRCRef jobArgument, bool toFront) {
    // Stay native from lookup through enqueue. Only the worker registry
    // protects the destination against concurrent termination.
#if KONAN_RUST_RUNTIME
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    Locker locker(&lock_, false);
#else
    Locker locker(&lock_);
#endif
    auto it = workers_.find(id);
    if (it == workers_.end()) return {};
    auto* worker = it->second;

#if KONAN_RUST_RUNTIME
    auto future = Kotlin_RustFuture_Create();
#else
    auto* future = new Future(nextFutureId());
    futures_[future->id()] = future;
#endif

    Job job;
    if (jobFunction == nullptr) {
      job.kind = JOB_TERMINATE;
      job.terminationRequest.future = future;
      job.terminationRequest.waitDelayed = !toFront;
    } else {
      job.kind = JOB_REGULAR;
      job.regularJob.function = jobFunction;
      job.regularJob.argument = jobArgument.detach();
      job.regularJob.future = future;
    }

    worker->putJob(job, toFront);

    return future;
  }

  bool executeJobAfterInWorkerUnlocked(KInt id, mm::OwningExternalRCRef operation, KLong afterMicroseconds) {
    Worker* worker = nullptr;
#if KONAN_RUST_RUNTIME
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    Locker locker(&lock_, false);
#else
    Locker locker(&lock_);
#endif

    RuntimeAssert(afterMicroseconds >= 0, "afterMicroseconds cannot be negative");

    auto it = workers_.find(id);
    if (it == workers_.end()) {
      return false;
    }
    worker = it->second;
    Job job;
    job.kind = JOB_EXECUTE_AFTER;
    job.executeAfter.operation = operation.detach();
    if (afterMicroseconds == 0) {
      worker->putJob(job, false);
    } else {
      job.executeAfter.whenExecute = konan::getTimeMicros() + afterMicroseconds;
      worker->putDelayedJob(job);
    }
    return true;
  }

  // Returns `true` if something was indeed processed.
  bool processQueueUnlocked(KInt id) {
    // Can only process queue of the current worker.
    if (::g_worker == nullptr || id != ::g_worker->id()) ThrowWrongWorkerOrAlreadyTerminated();
    JobKind kind = ::g_worker->processQueueElement(false);
    return kind != JOB_NONE && kind != JOB_TERMINATE;
  }

  bool parkUnlocked(KInt id, KLong timeoutMicroseconds, KBoolean process) {
      // Can only park current worker.
      if (::g_worker == nullptr || id != ::g_worker->id()) ThrowWrongWorkerOrAlreadyTerminated();
      return ::g_worker->park(timeoutMicroseconds, process);
  }

#if !KONAN_RUST_RUNTIME
  KInt stateOfFutureUnlocked(KInt id) {
    Locker locker(&lock_);
    auto it = futures_.find(id);
    if (it == futures_.end()) return INVALID;
    return it->second->stateUnlocked();
  }

  mm::OwningExternalRCRef consumeFutureUnlocked(KInt id) {
    Future* future = nullptr;
    mm::OwningExternalRCRef result;
    {
      Locker locker(&lock_);
      auto it = futures_.find(id);
      if (it == futures_.end()) {
        // Caller checks [stateOfFutureUnlocked] first, so this code is reachable
        // only when trying to consume future twice concurrently.
        ThrowFutureInvalidState();
      }
      future = it->second;
    }

    result = future->consumeResultUnlocked();

    {
       Locker locker(&lock_);
       auto it = futures_.find(id);
       if (it != futures_.end()) {
         futures_.erase(it);
         delete future;
       }
    }

    return result;
  }
#endif

  mm::RawExternalRCRef* getWorkerNameUnlocked(KInt id) {
      Locker locker(&lock_);
      auto it = workers_.find(id);
      if (it == workers_.end()) {
          ThrowWorkerAlreadyTerminated();
      }
      return it->second->name();
  }

#if !KONAN_RUST_RUNTIME
  KBoolean waitForAnyFuture(KInt version, KInt millis) {
    Locker locker(&lock_);
    if (version != currentVersion_) return false;

    if (millis < 0) {
      waitInNativeState(&cond_, &lock_);
      return true;
    }

    uint64_t nsDelta = millis * 1000000LL;
    waitInNativeState(&cond_, &lock_, nsDelta);
    return true;
  }

  void signalAnyFuture() {
    kotlin::AssertThreadState(ThreadState::kNative);
    {
      Locker locker(&lock_);
      currentVersion_++;
    }
    pthread_cond_broadcast(&cond_);
  }

  void signalAnyFuture(MemoryState* memoryState) {
    kotlin::AssertThreadState(memoryState, ThreadState::kNative);
    {
      Locker locker(&lock_, memoryState);
      currentVersion_++;
    }
    pthread_cond_broadcast(&cond_);
  }

  KInt versionToken() {
    Locker locker(&lock_);
    return currentVersion_;
  }
#endif

  // All those called with lock taken.
  KInt nextWorkerId() { return currentWorkerId_++; }
#if !KONAN_RUST_RUNTIME
  KInt nextFutureId() { return currentFutureId_++; }
#endif

  void destroyWorkerThreadDataUnlocked(KInt id) {
    // We destroy worker data when its thread is already unresigtered from the memory subsystem,
    // so there is no need to wrap the lock with a thread state switch.
    Locker locker(&lock_, false);
    auto it = terminating_native_workers_.find(id);
    if (it == terminating_native_workers_.end()) return;
    // If this worker was not joined, detach it to free resources.
    pthread_detach(it->second);
    terminating_native_workers_.erase(it);
  }

  void waitNativeWorkerTerminationUnlocked(KInt id) {
      std::vector<std::pair<KInt, pthread_t>> workersToWait;
      {
          Locker locker(&lock_);

          for (auto& kvp : terminating_native_workers_) {
              RuntimeAssert(!pthread_equal(kvp.second, pthread_self()), "Native worker is joining with itself");
              if (kvp.first == id) {
                  workersToWait.push_back(kvp);
              }
          }
          for (auto worker : workersToWait) {
              terminating_native_workers_.erase(worker.first);
          }
      }

      ThreadStateGuard guard(ThreadState::kNative);
      for (auto worker : workersToWait) {
          pthread_join(worker.second, nullptr);
      }
  }

  KULong getWorkerPlatformThreadIdUnlocked(KInt id) {
      Locker locker(&lock_);
      auto it = workers_.find(id);
      if (it == workers_.end()) {
          ThrowWorkerAlreadyTerminated();
      }
      return pthreadToNumber(it->second->thread());
  }

  OBJ_GETTER0(getActiveWorkers) {
      std::vector<KInt> workers;
      {
          Locker locker(&lock_);

          workers.reserve(workers_.size());
          for (auto [id, worker] : workers_) {
              workers.push_back(id);
          }
      }
      ObjHolder arrayHolder;
      AllocArrayInstance(theIntArrayTypeInfo, workers.size(), arrayHolder.slot());
      std::copy(workers.begin(), workers.end(), IntArrayAddressOfElementAt(arrayHolder.obj()->array(), 0));
      RETURN_OBJ(arrayHolder.obj());
  }

 private:
  pthread_mutex_t lock_;
#if !KONAN_RUST_RUNTIME
  pthread_cond_t cond_;
  std::unordered_map<KInt, Future*> futures_;
#endif
  std::unordered_map<KInt, Worker*> workers_;
  std::unordered_map<KInt, pthread_t> terminating_native_workers_;
  KInt currentWorkerId_;
#if !KONAN_RUST_RUNTIME
  KInt currentFutureId_;
  KInt currentVersion_;
#endif
};

State* theState() {
  static State* state = nullptr;

  if (state != nullptr) {
    return state;
  }

  State* result = new State();

  State* old = __sync_val_compare_and_swap(&state, nullptr, result);
  if (old != nullptr) {
    delete result;
    // Someone else inited this data.
    return old;
  }
  return state;
}

#if !KONAN_RUST_RUNTIME
void Future::storeResultUnlocked(mm::OwningExternalRCRef result, bool ok) {
  kotlin::ThreadStateGuard guard(ThreadState::kNative);
  {
    Locker locker(&lock_);
    state_ = ok ? COMPUTED : THROWN;
    result_ = std::move(result);
    // Beware here: although manual clearly says that pthread_cond_broadcast() could be called outside
    // of the taken lock, it's not on macOS (as of 10.13.1). If moved outside of the lock,
    // some notifications are missing.
    pthread_cond_broadcast(&cond_);
  }
  theState()->signalAnyFuture();
}

void Future::cancelUnlocked(MemoryState* memoryState) {
  kotlin::AssertThreadState(memoryState, ThreadState::kNative);
  {
    Locker locker(&lock_, memoryState);
    state_ = CANCELLED;
    result_ = nullptr;
    pthread_cond_broadcast(&cond_);
  }
  theState()->signalAnyFuture(memoryState);
}
#endif

KInt requireFutureId(JobFuture future) {
  if (!future) ThrowWorkerAlreadyTerminated();
#if KONAN_RUST_RUNTIME
  return future;
#else
  return future->id();
#endif
}

void completeFuture(JobFuture future, mm::OwningExternalRCRef result, bool ok) {
#if KONAN_RUST_RUNTIME
  kotlin::ThreadStateGuard guard(ThreadState::kNative);
  Kotlin_RustFuture_Complete(future, ok ? result.detach() : nullptr, ok);
#else
  future->storeResultUnlocked(std::move(result), ok);
#endif
}

void cancelFuture(JobFuture future, MemoryState* memoryState) {
#if KONAN_RUST_RUNTIME
  // The worker is already native and its TLS may have been destroyed.
  kotlin::AssertThreadState(memoryState, ThreadState::kNative);
  Kotlin_RustFuture_Cancel(future);
#else
  future->cancelUnlocked(memoryState);
#endif
}

// Defined in RuntimeUtils.kt.
extern "C" void ReportUnhandledException(KRef e);

KInt startWorker(WorkerExceptionHandling exceptionHandling, mm::OwningExternalRCRef name) {
  Worker* worker = theState()->addWorkerUnlocked(exceptionHandling, std::move(name), WorkerKind::kNative);
  if (worker == nullptr) return -1;
  worker->startEventLoop();
  return worker->id();
}

KInt currentWorker() {
  if (g_worker == nullptr) ThrowWorkerAlreadyTerminated();
  return ::g_worker->id();
}

KInt execute(KInt id, mm::OwningExternalRCRef jobArgument, ExecuteJob jobFunction) {
  return requireFutureId(theState()->addJobToWorkerUnlocked(id, jobFunction, std::move(jobArgument), false));
}

void executeAfter(KInt id, mm::OwningExternalRCRef job, KLong afterMicroseconds) {
  if (!theState()->executeJobAfterInWorkerUnlocked(id, std::move(job), afterMicroseconds))
    ThrowWorkerAlreadyTerminated();
}

KBoolean processQueue(KInt id) {
   return theState()->processQueueUnlocked(id);
}

KBoolean park(KInt id, KLong timeoutMicroseconds, KBoolean process) {
   return theState()->parkUnlocked(id, timeoutMicroseconds, process);
}

#if !KONAN_RUST_RUNTIME
KInt stateOfFuture(KInt id) {
  return theState()->stateOfFutureUnlocked(id);
}

mm::OwningExternalRCRef consumeFuture(KInt id) {
  return theState()->consumeFutureUnlocked(id);
}
#endif

mm::RawExternalRCRef* getWorkerName(KInt id) {
  return theState()->getWorkerNameUnlocked(id);
}

KInt requestTermination(KInt id, KBoolean processScheduledJobs) {
  return requireFutureId(theState()->addJobToWorkerUnlocked(
      id, nullptr, nullptr, /* toFront = */ !processScheduledJobs));
}

#if !KONAN_RUST_RUNTIME
KBoolean waitForAnyFuture(KInt version, KInt millis) {
  return theState()->waitForAnyFuture(version, millis);
}

KInt versionToken() {
  return theState()->versionToken();
}
#endif

KULong platformThreadId(KInt id) {
    return theState()->getWorkerPlatformThreadIdUnlocked(id);
}

OBJ_GETTER0(activeWorkers) {
    RETURN_RESULT_OF0(theState()->getActiveWorkers);
}

}  // namespace

KInt GetWorkerId(Worker* worker) {
  return worker->id();
}

Worker* WorkerInit(MemoryState* memoryState) {
  Worker* worker;
  if (::g_worker != nullptr) {
      worker = ::g_worker;
  } else {
      worker = theState()->addWorkerUnlocked(WorkerExceptionHandling::kDefault, nullptr, WorkerKind::kOther);
      ::g_worker = worker;
  }
  worker->setThread(pthread_self());
  worker->setMemoryState(memoryState);
  return worker;
}

void WorkerDeinit(Worker* worker) {
  ::g_worker = nullptr;
  theState()->destroyWorkerUnlocked(worker);
}

void WorkerDestroyThreadDataIfNeeded(KInt id) {
  theState()->destroyWorkerThreadDataUnlocked(id);
}

void WaitNativeWorkerTermination(KInt id) {
    theState()->waitNativeWorkerTerminationUnlocked(id);
}

Worker::~Worker() {
  RuntimeAssert(pthread_equal(thread(), pthread_self()),
                "Worker destruction must be executed by the worker thread.");
  // Cleanup jobs in the queue.
#if KONAN_RUST_RUNTIME
  Job job;
  while (Kotlin_RustWorker_Drain(&jobs_, &job)) {
#else
  while (jobs_.hasReady() || jobs_.hasDelayed()) {
      auto job = jobs_.pop();
#endif
      switch (job.kind) {
          case JOB_REGULAR:
              mm::releaseExternalRCRef(job.regularJob.argument);
              mm::disposeExternalRCRef(job.regularJob.argument);
              cancelFuture(job.regularJob.future, memoryState_);
              break;
          case JOB_EXECUTE_AFTER: {
              // TODO: what do we do here? Shall we execute them?
              mm::releaseExternalRCRef(job.executeAfter.operation);
              mm::disposeExternalRCRef(job.executeAfter.operation);
              break;
          }
          case JOB_TERMINATE: {
              // TODO: any more processing here?
              cancelFuture(job.terminationRequest.future, memoryState_);
              break;
          }
          case JOB_NONE: {
              RuntimeCheck(false, "Cannot be in queue");
              break;
          }
      }
  }

  name_.reset();

  kotlin::AssertThreadState(memoryState_, ThreadState::kNative);
#if KONAN_RUST_RUNTIME
  Kotlin_RustWorker_Destroy(&jobs_);
#else
  pthread_mutex_destroy(&lock_);
  pthread_cond_destroy(&cond_);
#endif
}

namespace {

void* workerRoutine(void* argument) {
  Worker* worker = reinterpret_cast<Worker*>(argument);

  // Kotlin_initRuntimeIfNeeded calls WorkerInit that needs
  // to see there's already a worker created for this thread.
  ::g_worker = worker;
  Kotlin_initRuntimeIfNeeded();

  // Only run this routine in the runnable state. The moment between this routine exiting and thread
  // destructors running will be spent in the native state. `Kotlin_deinitRuntimeCallback` ensures
  // that runtime deinitialization switches back to the runnable state.
  kotlin::ThreadStateGuard guard(worker->memoryState(), ThreadState::kRunnable);

  do {
    if (worker->processQueueElement(true) == JOB_TERMINATE) break;
  } while (true);

  return nullptr;
}

}  // namespace

void Worker::startEventLoop() {
  kotlin::ThreadStateGuard guard(ThreadState::kNative);
  pthread_create(&thread_, nullptr, workerRoutine, this);
}

#if KONAN_RUST_RUNTIME
// Both submission paths already hold the registry lock in native state.
void Worker::putJob(Job job, bool toFront) {
  Kotlin_RustWorker_Push(&jobs_, &job, toFront);
}

void Worker::putDelayedJob(Job job) {
  Kotlin_RustWorker_Schedule(&jobs_, &job);
}

bool Worker::park(KLong timeoutMicroseconds, bool process) {
  if (terminated_) return false;
  Job job;
  {
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    if (!Kotlin_RustWorker_Next(&jobs_, timeoutMicroseconds, false, process ? &job : nullptr)) return false;
  }
  return !process || dispatch(job) >= JOB_REGULAR;
}

#else
void Worker::putJob(Job job, bool toFront) {
  kotlin::ThreadStateGuard guard(ThreadState::kNative);
  Locker locker(&lock_);
  jobs_.push(job, toFront);
  pthread_cond_signal(&cond_);
}

void Worker::putDelayedJob(Job job) {
  kotlin::ThreadStateGuard guard(ThreadState::kNative);
  Locker locker(&lock_);
  jobs_.schedule(job);
  pthread_cond_signal(&cond_);
}

bool Worker::waitDelayed(bool blocking) {
  Locker locker(&lock_);
  if (!jobs_.hasDelayed()) return false;
  if (blocking) waitForQueueLocked(-1, nullptr);
  return true;
}

Job Worker::getJob(bool blocking) {
  Locker locker(&lock_);
  RuntimeAssert(!terminated_, "Must not be terminated");
  if (!jobs_.hasReady() && !blocking) return Job { .kind = JOB_NONE, .regularJob = {} };
  waitForQueueLocked(-1, nullptr);
  return jobs_.pop();
}

KLong Worker::checkDelayedLocked() {
  if (!jobs_.hasDelayed()) return -1;
  return jobs_.checkDelayed(konan::getTimeMicros());
}

bool Worker::waitForQueueLocked(KLong timeoutMicroseconds, KLong* remaining) {
  while (!jobs_.hasReady()) {
    KLong closestToRunMicroseconds = checkDelayedLocked();
    if (closestToRunMicroseconds == 0) {
        continue;
    }
    if (timeoutMicroseconds >= 0) {
        closestToRunMicroseconds = (timeoutMicroseconds < closestToRunMicroseconds || closestToRunMicroseconds < 0)
          ? timeoutMicroseconds
          : closestToRunMicroseconds;
    }
    if (closestToRunMicroseconds == 0) {
      // Just no wait at all here.
    } else if (closestToRunMicroseconds > 0) {
      // Protect from potential overflow, cutting at 10_000_000 seconds, aka 115 days.
      if (closestToRunMicroseconds > 10LL * 1000 * 1000 * 1000 * 1000)
        closestToRunMicroseconds = 10LL * 1000 * 1000 * 1000 * 1000;
      uint64_t nsDelta = closestToRunMicroseconds * 1000LL;
      uint64_t microsecondsPassed = 0;
      waitInNativeState(&cond_, &lock_, nsDelta, remaining ? &microsecondsPassed : nullptr);
      if (remaining) {
        *remaining = timeoutMicroseconds - microsecondsPassed;
      }
    } else {
      waitInNativeState(&cond_, &lock_);
      if (remaining) *remaining = 0;
    }
    if (timeoutMicroseconds >= 0) return jobs_.hasReady();
  }
  return true;
}

bool Worker::park(KLong timeoutMicroseconds, bool process) {
  {
    Locker locker(&lock_);
    if (terminated_) {
      return false;
    }
    auto arrived = false;
    KLong remaining = timeoutMicroseconds;
    do {
      arrived = waitForQueueLocked(remaining, &remaining);
    } while (remaining > 0 && !arrived);
    if (!process) {
      return arrived;
    }
    if (!arrived) {
      return false;
    }
  }
  return processQueueElement(false) >= JOB_REGULAR;
}

#endif

JobKind Worker::processQueueElement(bool blocking) {
  if (terminated_) return JOB_TERMINATE;
#if KONAN_RUST_RUNTIME
  Job job;
  {
    kotlin::ThreadStateGuard guard(ThreadState::kNative);
    if (!Kotlin_RustWorker_Next(&jobs_, blocking ? -1 : 0, !blocking, &job)) return JOB_NONE;
  }
  return dispatch(job);
}

JobKind Worker::dispatch(Job job) {
#else
  Job job = getJob(blocking);
#endif
  switch (job.kind) {
    case JOB_NONE: {
      break;
    }
    case JOB_TERMINATE: {
      if (job.terminationRequest.waitDelayed) {
#if KONAN_RUST_RUNTIME
        kotlin::ThreadStateGuard guard(ThreadState::kNative);
        if (Kotlin_RustWorker_DeferTermination(&jobs_, &job)) return JOB_NONE;
#else
        if (waitDelayed(blocking)) {
          putJob(job, false);
          return JOB_NONE;
        }
#endif
      }
      terminated_ = true;
      // Termination request, remove the worker and notify the future.
      theState()->removeWorkerUnlocked(id());
      completeFuture(job.terminationRequest.future, nullptr, true);
      break;
    }
    case JOB_EXECUTE_AFTER: {
#if KONAN_RUST_RUNTIME
      runWorkerJob(
              [&] { WorkerExecuteAfterLaunchpad(job.executeAfter.operation); },
              exceptionHandling() == WorkerExceptionHandling::kDefault ? kotlin::ProcessUnhandledException : nullptr);
#else
      try {
          objc_support::AutoreleasePool autoreleasePool;
          WorkerExecuteAfterLaunchpad(job.executeAfter.operation);
      } catch(ExceptionObjHolder& e) {
        switch (exceptionHandling()) {
          case WorkerExceptionHandling::kIgnore: break;
          case WorkerExceptionHandling::kDefault:
              kotlin::ProcessUnhandledException(e.GetExceptionObject());
              break;
        }
      }
#endif

      break;
    }
    case JOB_REGULAR: {
      mm::OwningExternalRCRef result;
#if KONAN_RUST_RUNTIME
      bool ok = runWorkerJob(
              [&] { result.reset(WorkerExecuteLaunchpad(job.regularJob.function, job.regularJob.argument)); },
              exceptionHandling() == WorkerExceptionHandling::kDefault ? ReportUnhandledException : nullptr);
#else
      bool ok = true;
      try {
          objc_support::AutoreleasePool autoreleasePool;
          result.reset(WorkerExecuteLaunchpad(job.regularJob.function, job.regularJob.argument));
      } catch (ExceptionObjHolder& e) {
        ok = false;
        switch (exceptionHandling()) {
            case WorkerExceptionHandling::kIgnore:
                break;
            case WorkerExceptionHandling::kDefault: // TODO: Pass exception object into the future and do nothing in the default case.
                ReportUnhandledException(e.GetExceptionObject());
                break;
        }
      }
#endif
      // Notify the future.
      completeFuture(job.regularJob.future, std::move(result), ok);
      break;
    }
    default: {
      RuntimeCheck(false, "Must be exhaustive");
    }
  }
  return job.kind;
}

extern "C" {

KInt Kotlin_Worker_startInternal(KBoolean errorReporting, mm::RawExternalRCRef* name) {
    return startWorker(errorReporting ? WorkerExceptionHandling::kDefault : WorkerExceptionHandling::kIgnore, mm::OwningExternalRCRef(name));
}

KInt Kotlin_Worker_currentInternal() {
  return currentWorker();
}

KInt Kotlin_Worker_requestTerminationWorkerInternal(KInt id, KBoolean processScheduledJobs) {
  return requestTermination(id, processScheduledJobs);
}

KInt Kotlin_Worker_executeInternal(KInt id, mm::RawExternalRCRef* jobArgument, ExecuteJob job) {
  return execute(id, mm::OwningExternalRCRef(jobArgument), job);
}

void Kotlin_Worker_executeAfterInternal(KInt id, mm::RawExternalRCRef* job, KLong afterMicroseconds) {
  executeAfter(id, mm::OwningExternalRCRef(job), afterMicroseconds);
}

KBoolean Kotlin_Worker_processQueueInternal(KInt id) {
  return processQueue(id);
}

KBoolean Kotlin_Worker_parkInternal(KInt id, KLong timeoutMicroseconds, KBoolean process) {
  return park(id, timeoutMicroseconds, process);
}

mm::RawExternalRCRef* Kotlin_Worker_getNameInternal(KInt id) {
    return getWorkerName(id);
}

#if !KONAN_RUST_RUNTIME
KInt Kotlin_Worker_stateOfFuture(KInt id) {
  return stateOfFuture(id);
}

mm::RawExternalRCRef* Kotlin_Worker_consumeFuture(KInt id) {
    return consumeFuture(id).detach();
}

KBoolean Kotlin_Worker_waitForAnyFuture(KInt versionToken, KInt millis) {
  return waitForAnyFuture(versionToken, millis);
}

KInt Kotlin_Worker_versionToken() {
  return versionToken();
}
#endif

void Kotlin_Worker_waitTermination(KInt id) {
    WaitNativeWorkerTermination(id);
}

KULong Kotlin_Worker_getPlatformThreadIdInternal(KInt id) {
    return platformThreadId(id);
}

OBJ_GETTER0(Kotlin_Worker_getActiveWorkersInternal) {
    RETURN_RESULT_OF0(activeWorkers);
}

OBJ_GETTER(Kotlin_Worker_invokeCFunction, ExecuteJob job, KRef jobArgument) {
    CurrentFrameGuard guard;
    RETURN_RESULT_OF(job, jobArgument);
}

}  // extern "C"
