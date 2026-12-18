/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.calls.candidate

import org.jetbrains.kotlin.fir.resolve.calls.*
import org.jetbrains.kotlin.utils.SmartSet

fun ConeResolutionAtom.processCandidatesAndPostponedAtoms(
    candidateProcessor: (Candidate) -> Unit,
    postponedAtomsProcessor: (ConePostponedResolvedAtom) -> Unit
) {
    if (this is ConeSimpleLeafResolutionAtom) return
    val context = Context(candidateProcessor, postponedAtomsProcessor)
    context.processCandidatesAndPostponedAtoms(this)
}

fun ConeResolutionAtom.processPostponedAtoms(postponedAtomsProcessor: (ConePostponedResolvedAtom) -> Unit) {
    processCandidatesAndPostponedAtoms(candidateProcessor = {}, postponedAtomsProcessor)
}

private class Context(
    val candidateProcessor: (Candidate) -> Unit,
    val postponedAtomsProcessor: (ConePostponedResolvedAtom) -> Unit
) {
    val visited = SmartSet.create<ConeResolutionAtom>()
}

private fun Context.processCandidatesAndPostponedAtoms(atom: ConeResolutionAtom?) {
    if (atom == null) return
    if (atom !is ConeSimpleLeafResolutionAtom && !visited.add(atom)) return
    when (atom) {
        is ConeSimpleLeafResolutionAtom -> {}

        // lambdas
        is ConeResolvedLambdaAtom -> {
            postponedAtomsProcessor(atom)
            if (atom.analyzed) {
                for (returnAtom in atom.returnStatements) {
                    processCandidatesAndPostponedAtoms(returnAtom)
                }
            }
        }
        is ConeLambdaWithTypeVariableAsExpectedTypeAtom -> {
            postponedAtomsProcessor(atom)
            processCandidatesAndPostponedAtoms(atom.subAtom)
        }

        // callable references
        is ConeResolvedCallableReferenceAtom -> {
            postponedAtomsProcessor(atom)
            processCandidatesAndPostponedAtoms(atom.subAtom)
        }

        is ConeSimpleNameForContextSensitiveResolution -> postponedAtomsProcessor(atom)
        is ConeContextSensitiveAlternativeForQualifierAtom -> postponedAtomsProcessor(atom)

        is ConeCollectionLiteralAtom -> {
            postponedAtomsProcessor(atom)
            processCandidatesAndPostponedAtoms(atom.subAtom)
        }

        // candidates
        is ConeAtomWithCandidate -> {
            val candidate = atom.candidate
            candidateProcessor(candidate)
            for (argumentAtom in candidate.arguments) {
                processCandidatesAndPostponedAtoms(argumentAtom)
            }
            for (postponedPCLAAtom in candidate.postponedPCLACalls) {
                processCandidatesAndPostponedAtoms(postponedPCLAAtom)
            }
        }

        is ConeResolutionAtomWithSingleChild -> processCandidatesAndPostponedAtoms(atom.subAtom)
        is ConeResolutionAtomWithPostponedChild -> processCandidatesAndPostponedAtoms(atom.subAtom)
    }
}

/**
 * For `call([subCall([]), [[]]])` processes all collection literals except the one in `subCall`, i.e.,
 * immediate subtree of collection literals.
 */
fun processCollectionLiteralsTree(
    atom: ConeAtomWithCandidate?,
    collectionLiteralProcessor: (ConeCollectionLiteralAtom) -> Unit
) {
    if (atom == null) return

    for (argumentAtom in atom.candidate.arguments) {
        if (argumentAtom !is ConeResolutionAtomWithPostponedChild) continue
        val clAtom = argumentAtom.subAtom as? ConeCollectionLiteralAtom ?: continue
        collectionLiteralProcessor(clAtom)
        processCollectionLiteralsTree(clAtom.subAtom, collectionLiteralProcessor)
    }
}
