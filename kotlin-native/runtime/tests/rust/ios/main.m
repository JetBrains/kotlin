/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// Release-only iPhone driver. Keep the per-frame trace in a fixed C buffer.
// Serialize after the final frame, outside the interval under measurement.
#import <Mobile/Mobile.h>
#import <QuartzCore/QuartzCore.h>
#import <UIKit/UIKit.h>
#import <mach/mach.h>
#import <sys/resource.h>
#import <time.h>

enum { Warmup = 60, Scenes = 3, Frames = 240, Total = Warmup + Scenes * Frames, Drain = 12 };
static uint64_t mainStart;

static uint64_t now(void) {
    // Match Kotlin/Native's steady clock on Darwin. Display timestamps use
    // a separate time base and are only compared with each other.
    return clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW);
}

static uint64_t footprint(void) {
    task_vm_info_data_t vm;
    mach_msg_type_number_t count = TASK_VM_INFO_COUNT;
    if (task_info(mach_task_self(), TASK_VM_INFO, (task_info_t)&vm, &count) != KERN_SUCCESS) return 0;
    return vm.phys_footprint;
}

static uint64_t cpuMicros(void) {
    struct rusage usage;
    if (getrusage(RUSAGE_SELF, &usage)) return 0;
    return ((uint64_t)usage.ru_utime.tv_sec + usage.ru_stime.tv_sec) * 1000000 +
            usage.ru_utime.tv_usec + usage.ru_stime.tv_usec;
}

typedef struct {
    int scene, frame, drawn, checksum, thermal;
    uint64_t start, target, tick, render, sampled, footprint, cpu;
} Sample;

static Sample samples[Total + Drain + 1];

// Optional sustained mode. Sample once per 60 updates, without polling
// GC.lastGCInfo or logging individual frames during the measured loop.
enum { Cycle = Scenes * Frames, Interval = 60, MaxCycles = 60 };
typedef struct {
    uint64_t ns, cpu, footprint, energy, wakeups;
    int state, thermal, lowPower, checksum;
    float level, brightness;
} PowerSample;

static PowerSample powerSamples[MaxCycles * Cycle / Interval + 1];

static void samplePower(PowerSample *s, UIScreen *screen, int checksum) {
    s->ns = now();
    s->cpu = cpuMicros();
    task_power_info_v2_data_t power = {0};
    mach_msg_type_number_t count = TASK_POWER_INFO_V2_COUNT;
    if (task_info(mach_task_self(), TASK_POWER_INFO_V2, (task_info_t)&power, &count) == KERN_SUCCESS) {
#if defined(__arm64__)
        s->energy = power.task_energy;
#endif
        s->wakeups = power.cpu_energy.task_interrupt_wakeups;
    }
    s->footprint = footprint();
    s->level = UIDevice.currentDevice.batteryLevel;
    s->state = (int)UIDevice.currentDevice.batteryState;
    s->thermal = (int)NSProcessInfo.processInfo.thermalState;
    s->lowPower = NSProcessInfo.processInfo.lowPowerModeEnabled;
    s->brightness = screen.brightness;
    s->checksum = checksum;
}

@interface Run : UIResponder <UIWindowSceneDelegate>
@property(nonatomic, strong) UIWindow *window;
@end

@implementation Run {
    MobileFeed *_feed;
    MobileFeedScreen *_screen;
    MobileCollectionProbe *_gc;
    CADisplayLink *_link;
    int _index;
    int _primeRemaining;
    int _cycles;
    int _checksum;
    uint64_t _firstDraw;
    int _seed;
    int _maxFPS;
    int _rate;
    BOOL _finished;
    BOOL _powerSave;
    uint64_t _begin;
    uint64_t _ready;
}

- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session
        options:(UISceneConnectionOptions *)options {
    _seed = (int)[NSUserDefaults.standardUserDefaults integerForKey:@"seed"];
    if ([NSUserDefaults.standardUserDefaults boolForKey:@"prime"]) _primeRemaining = Scenes * Frames;
    NSInteger cycles = [NSUserDefaults.standardUserDefaults integerForKey:@"cycles"];
    if (cycles < 0 || cycles > MaxCycles || (cycles && _primeRemaining)) exit(2);
    _cycles = (int)cycles;
    if (_cycles) UIDevice.currentDevice.batteryMonitoringEnabled = YES;
    _maxFPS = ((UIWindowScene *)scene).screen.maximumFramesPerSecond;
    _rate = [NSUserDefaults.standardUserDefaults integerForKey:@"rate"] == 120 ? 120 : 60;
    _powerSave = NSProcessInfo.processInfo.lowPowerModeEnabled;
    _begin = now();
    _gc = [MobileCollectionProbe new];
    [_gc sampleScene:-1 frame:-1];
    _feed = [MobileFeed new];
    [_feed beginSeed:_seed];
    _screen = [[MobileFeedScreen alloc] initWithFeed:_feed];
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    self.window.rootViewController = [_screen controller];
    [self.window makeKeyAndVisible];
    _ready = now();
}

- (void)sceneDidBecomeActive:(UIScene *)scene {
    if (_link || _finished) return;
    UIApplication.sharedApplication.idleTimerDisabled = YES;
    _link = [CADisplayLink displayLinkWithTarget:self selector:@selector(step:)];
    _link.preferredFrameRateRange = CAFrameRateRangeMake(_rate, _rate, _rate);
    [_link addToRunLoop:NSRunLoop.mainRunLoop forMode:NSRunLoopCommonModes];
}

- (void)sceneWillResignActive:(UIScene *)scene {
    if (_link && !_finished) {
        fprintf(stderr, "Benchmark interrupted at tick %d\n", _index);
        exit(2);
    }
}

- (void)runSustained {
    // Prime the complete workload once. Leave the screen, model and
    // worker alive between cycles. Each cycle has the same 720 actions.
    int i = _index++ - Cycle;
    if (i >= 0 && i % Interval == 0) {
        samplePower(&powerSamples[i / Interval], self.window.windowScene.screen, _checksum);
    }
    if (i == _cycles * Cycle) {
        _finished = YES;
        [_link invalidate];
        UIApplication.sharedApplication.idleTimerDisabled = NO;
        UIDevice.currentDevice.batteryMonitoringEnabled = NO;
        int checksum = [_feed finish];
        printf("KNSUSTAIN %d %d %d %d %d\n", _seed, _rate, _cycles, checksum, [_screen peakRowCompositions]);
        for (int j = 0; j <= i / Interval; ++j) {
            PowerSample s = powerSamples[j];
            printf("KNPOWER %d %llu %llu %llu %llu %llu %d %d %d %.5f %.3f %d\n",
                   j * Interval, s.ns, s.cpu, s.footprint, s.energy, s.wakeups, s.state,
                   s.thermal, s.lowPower, s.level, s.brightness, s.checksum);
        }
        puts("KNEND");
        fflush(stdout);
        exit(0);
    }
    int phase = (i + Cycle) % Cycle;
    int scene = phase / Frames;
    int frame = phase % Frames;
    _checksum = [_feed tickScene:scene frame:frame];
    [_screen renderScene:scene frame:frame];
}

- (void)step:(CADisplayLink *)link {
    if (_cycles) {
        [self runSustained];
        return;
    }
    // Optional sensitivity check. Exercise all three scenes before the
    // regular warmup in the same process, keeping the model and UI alive.
    if (_primeRemaining > 0) {
        int ordinal = Scenes * Frames - _primeRemaining--;
        int scene = ordinal / Frames;
        int frame = ordinal % Frames;
        if (!_firstDraw && [_screen drawnFrame] >= 0) _firstDraw = now();
        [_feed tickScene:scene frame:frame];
        [_screen renderScene:scene frame:frame];
        if (ordinal % 4 == 0) [_gc sampleScene:-2 frame:ordinal];
        return;
    }
    int i = _index++;
    Sample *s = samples + i;
    s->start = now();
    s->target = (uint64_t)(link.targetTimestamp * 1e9 + 0.5);
    // This is the last state observed by the Compose draw pass. It is
    // independent of our display link, and does not imply GPU presentation.
    s->drawn = [_screen drawnFrame];
    int scene = i < Warmup ? -1 : (i - Warmup) / Frames;
    s->scene = scene;
    s->frame = i < Warmup ? i : (i - Warmup) % Frames;
    if (i < Total) {
        int workload = MAX(0, scene);
        s->checksum = [_feed tickScene:workload frame:s->frame];
        s->tick = now();
        [_screen renderScene:workload frame:s->frame];
        s->render = now();
    } else {
        s->tick = s->render = s->start;
    }
    if (i % 4 == 0) {
        [_gc sampleScene:scene frame:s->frame];
        s->footprint = footprint();
        s->thermal = (int)NSProcessInfo.processInfo.thermalState;
        s->cpu = cpuMicros();
    } else {
        s->thermal = -1;
    }
    s->sampled = now();
    if (i == Total + Drain) {
        _finished = YES;
        [_link invalidate];
        UIApplication.sharedApplication.idleTimerDisabled = NO;
        [self printResults];
    }
}

- (void)printResults {
    int checksum = [_feed finish];
    NSString *events = [_gc report];
    printf("KNBEGIN %d %d %d %llu %llu %llu %d %d %llu %d\n", _seed, _maxFPS,
           _powerSave || NSProcessInfo.processInfo.lowPowerModeEnabled, mainStart, _begin, _ready, checksum,
           _rate, _firstDraw, [_screen peakRowCompositions]);
    for (int i = 0; i < _index; ++i) {
        Sample s = samples[i];
        printf("KNFRAME %d %d %d %d %d %llu %llu %llu %llu %llu %llu %llu\n",
               s.scene, s.frame, s.drawn, s.checksum, s.thermal, s.start, s.target,
               s.tick, s.render, s.sampled, s.footprint, s.cpu);
    }
    printf("KNGC %s\nKNEND\n", events.UTF8String);
    fflush(stdout);
    exit(0);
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

int main(int argc, char **argv) {
    mainStart = now();
    @autoreleasepool {
        return UIApplicationMain(argc, argv, nil, NSStringFromClass(App.class));
    }
}
