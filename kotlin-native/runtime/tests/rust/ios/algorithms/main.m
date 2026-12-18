/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#import <Foundation/Foundation.h>
#import <Mobile/Mobile.h>
#import <TargetConditionals.h>
#import <sys/resource.h>
#import <time.h>
#if TARGET_OS_IOS
#import <UIKit/UIKit.h>
#endif

static const char *names[] = {"sieve", "sort", "bfs", "words", "matrix", "transfer", "allocation"};
enum { Cases = sizeof(names) / sizeof(*names), Warmup = 2, Samples = 21 };

typedef struct {
    int kind;
    uint32_t checksum;
    uint64_t ns[Samples], elapsed, cpu;
    int64_t epochs;
} Result;

static uint64_t now(void) {
    return clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW);
}

static uint64_t cpuMicros(void) {
    struct rusage usage;
    if (getrusage(RUSAGE_SELF, &usage)) abort();
    return ((uint64_t)usage.ru_utime.tv_sec + usage.ru_stime.tv_sec) * 1000000 +
            usage.ru_utime.tv_usec + usage.ru_stime.tv_usec;
}

static int compare(const void *a, const void *b) {
    uint64_t x = *(const uint64_t *)a;
    uint64_t y = *(const uint64_t *)b;
    return (x > y) - (x < y);
}

static void benchmark(void) {
    int seed = (int)[NSUserDefaults.standardUserDefaults integerForKey:@"seed"];
    MobileAlgorithms *suite = [[MobileAlgorithms alloc] initWithSeed:seed];
    NSProcessInfo *info = NSProcessInfo.processInfo;
    int lowPower = info.lowPowerModeEnabled;
    int thermal = (int)info.thermalState;
    int first = (seed % Cases + Cases) % Cases;
    Result results[Cases] = {};
    uint64_t start = now();
    for (int i = 0; i < Cases; i++) {
        Result *r = results + i;
        r->kind = (first + i) % Cases;
        for (int j = -Warmup; j < 0; j++) [suite measureKind:r->kind ordinal:j];

        int64_t epoch = [suite epoch];
        uint64_t cpu = cpuMicros();
        for (int j = 0; j < Samples; j++) {
            uint64_t before = now();
            int32_t digest = [suite measureKind:r->kind ordinal:j];
            r->ns[j] = now() - before;
            r->elapsed += r->ns[j];
            r->checksum = 31u * r->checksum + (uint32_t)digest;
        }
        r->cpu = cpuMicros() - cpu;
        r->epochs = [suite epoch] - epoch;
        lowPower |= info.lowPowerModeEnabled;
        thermal = MAX(thermal, (int)info.thermalState);
    }
    uint64_t elapsed = now() - start;
    [suite finish];

    printf("KNBEGIN %d %d %d %llu\n", seed, lowPower, thermal, elapsed);
    for (int i = 0; i < Cases; i++) {
        Result *r = results + i;
        uint64_t sorted[Samples];
        memcpy(sorted, r->ns, sizeof(sorted));
        qsort(sorted, Samples, sizeof(*sorted), compare);
        printf("KNCASE %s %d %llu %llu %llu %llu %lld", names[r->kind], (int32_t)r->checksum,
               r->elapsed, sorted[Samples / 2], sorted[(95 * Samples - 1) / 100], r->cpu, r->epochs);
        for (int j = 0; j < Samples; j++) printf(" %llu", r->ns[j]);
        putchar('\n');
    }
    printf("KNEND\n");
    fflush(stdout);
}

#if TARGET_OS_IOS
@interface Run : UIResponder <UIWindowSceneDelegate>
@property(nonatomic, strong) UIWindow *window;
@end

@implementation Run {
    BOOL _started;
}

- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session
        options:(UISceneConnectionOptions *)options {
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    self.window.rootViewController = [UIViewController new];
    [self.window makeKeyAndVisible];
}

- (void)sceneDidBecomeActive:(UIScene *)scene {
    if (_started) return;
    _started = YES;
    UIApplication.sharedApplication.idleTimerDisabled = YES;
    // Keep UIKit responsive and allow initial screen setup to settle.
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 250 * NSEC_PER_MSEC),
                   dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        @autoreleasepool {
            benchmark();
        }
        exit(0);
    });
}

- (void)sceneWillResignActive:(UIScene *)scene {
    if (_started) {
        fprintf(stderr, "Benchmark interrupted\n");
        exit(2);
    }
}
@end

@interface App : UIResponder <UIApplicationDelegate>
@end

@implementation App
- (UISceneConfiguration *)application:(UIApplication *)application
        configurationForConnectingSceneSession:(UISceneSession *)session
        options:(UISceneConnectionOptions *)options {
    UISceneConfiguration *config = [[UISceneConfiguration alloc] initWithName:nil sessionRole:session.role];
    config.delegateClass = Run.class;
    return config;
}
@end
#endif

int main(int argc, char **argv) {
    @autoreleasepool {
#if TARGET_OS_IOS
        return UIApplicationMain(argc, argv, nil, NSStringFromClass(App.class));
#else
        benchmark();
        return 0;
#endif
    }
}
