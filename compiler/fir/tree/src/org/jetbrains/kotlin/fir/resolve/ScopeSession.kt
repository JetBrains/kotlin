/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve

import org.jetbrains.kotlin.util.PrivateForInline

class ScopeSession {
    private val scopes: HashMap<Any, HashMap<ScopeSessionKey<*, *>, Any>> = hashMapOf()

    private var workerScopeSessions: List<ScopeSession> = listOf(this)

    /**
     * The scope session and the scopes it holds are not thread-safe, so each worker of the parallel frontend has its own scope session.
     * The sessions of the workers outlive a frontend stage to be reused by the next one.
     *
     * Returns [count] scope sessions, the first of which is this one. Has to be called from the thread which owns this scope session.
     */
    fun withWorkerScopeSessions(count: Int): List<ScopeSession> {
        if (workerScopeSessions.size < count) {
            workerScopeSessions = workerScopeSessions + List(count - workerScopeSessions.size) { ScopeSession() }
        }
        return workerScopeSessions.subList(0, count)
    }

    @PrivateForInline
    fun scopes(): HashMap<Any, HashMap<ScopeSessionKey<*, *>, Any>> = scopes

    @OptIn(PrivateForInline::class)
    inline fun <reified ID : Any, reified FS : Any> getOrBuild(id: ID, key: ScopeSessionKey<ID, FS>, build: () -> FS): FS {
        return scopes().getOrPut(id) {
            hashMapOf()
        }.getOrPut(key) {
            build()
        } as FS
    }
}

abstract class ScopeSessionKey<ID : Any, FS : Any>

