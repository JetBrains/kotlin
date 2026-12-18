/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#import <Foundation/Foundation.h>
#include <pthread.h>
#include <stdatomic.h>

#include "FinalizerProbe.h"

static _Atomic int mainCount;
static _Atomic int workerCount;

@interface FinalizerProbe : NSObject
@end

@implementation FinalizerProbe
- (void)dealloc {
    if (pthread_main_np()) {
        ++mainCount;
    } else {
        ++workerCount;
    }
    [super dealloc];
}
@end

void *createProbe(void) {
    return [[FinalizerProbe alloc] init];
}

void releaseProbe(void *probe) {
    [(id)probe release];
}

int countOnMain(void) {
    return mainCount;
}

int countOnWorker(void) {
    return workerCount;
}

void pumpMainLoop(void) {
    @autoreleasepool {
        CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.003, true);
    }
}
