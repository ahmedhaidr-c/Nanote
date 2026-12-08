package com.nanote.app.learning

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Quality test suite of the NaNote Learning Engine — runs the full offline
 * pipeline over the bundled sample corpus (structured / table-like /
 * bilingual / unstructured / duplicated / incomplete documents) and asserts
 * the acceptance criteria:
 *  1. information extraction per fact type,
 *  2. question validity (4 distinct options, one supported answer, quality floor),
 *  3. duplicate prevention,
 *  4. junk skipping on incomplete sources,
 *  5. source traceability of every generated item.
 */
class LearningEngineSelfTest {

    @Test
    fun fullCorpusPasses() {
        val report = SelfTest().run()

        // Print the full report for the build log.
        println("==== NaNote Learning Engine self-test ====")
        report.results.forEach { case ->
            println("--- ${case.caseId} (${case.factsFound} facts, ${case.questionsGenerated} questions, ${case.cardsGenerated} cards, ${case.milliseconds} ms)")
            case.checks.forEach { c ->
                println("  [${if (c.passed) "PASS" else "FAIL"}] ${c.id}: ${c.detail}")
            }
        }
        println("==== summary: ${report.passedCount}/${report.results.size} cases, " +
            "${report.passedChecks}/${report.totalChecks} checks, " +
            "${report.totalMillis} ms, ${report.usedHeapMb} MB ====")

        // Hard assertions — every check of every case must pass.
        report.results.forEach { case ->
            case.checks.filter { !it.passed }.forEach { c ->
                assertTrue("${case.caseId}/${c.id} failed: ${c.detail}", false)
            }
        }
        assertTrue("no cases executed", report.results.isNotEmpty())
    }
}
