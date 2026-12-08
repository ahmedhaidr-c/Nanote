package com.nanote.app.learning

/**
 * Sentence Analysis & Concept Recognition engine.
 *
 * Extracts structured facts (definitions, causes, risk factors, symptoms,
 * signs, complications, diagnosis, investigations, treatment, mechanisms,
 * classifications, comparisons, numeric values, stages, steps, exceptions,
 * contraindications) from English and Arabic sentences using grammatical
 * patterns, the embedded medical dictionary and local context — never
 * inventing information that is not in the source.
 *
 * Arabic matching runs on a diacritics-stripped copy of the sentence;
 * extracted text keeps everything else verbatim.
 */
class SentenceAnalyzer(private val dictionary: MedicalDictionary) {

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    fun analyze(sentences: List<TextPipeline.Sentence>, sourceName: String): List<Fact> {
        val facts = ArrayList<Fact>()
        var stepBuffer = ArrayList<TextPipeline.Sentence>()

        fun flushSteps() {
            if (stepBuffer.size >= 2) {
                val first = stepBuffer.first()
                facts.add(
                    fact(
                        FactType.STEP, headingConcept(first.heading, first), first.text,
                        stepBuffer.map { it.text }, first, 0.8f, sourceName
                    )
                )
            }
            stepBuffer = ArrayList()
        }

        for (s in sentences) {
            val before = facts.size
            val sentenceIsStep = isStepMarker(s.text)
            if (sentenceIsStep) {
                stepBuffer.add(s)
            } else {
                flushSteps()
            }
            analyzeSentence(s, sourceName, facts)
            // A "step" sentence that also produced a real fact is not a step.
            if (sentenceIsStep && facts.size > before) stepBuffer.removeAt(stepBuffer.size - 1)
        }
        flushSteps()
        return dedupe(facts)
    }

    // ------------------------------------------------------------------
    // Shared numeric helpers
    // ------------------------------------------------------------------

    object NumericPatterns {
        val NUM_UNIT = Regex(
            """\d+(?:[.,]\d+)?(?:\s*(?:/|to|or|and|-|–|و)\s*\d+(?:[.,]\d+)?)?\s*(?:%|percent|mmHg|mg/dL|mg/dl|mmol/L|mmol/l|g/dL|g/dl|mEq/L|bpm|beats per minute|mmol|mg|ml|kg|g|L|IU|U|hours?|days?|weeks?|months?|years?)?"""
        )

        /** All number(+unit) occurrences in a piece of text. */
        fun find(text: String): List<MatchResult> = NUM_UNIT.findAll(text).toList()

        /** Scales every leading number in [text] by [factor], keeping the unit and format. */
        fun perturb(text: String, factor: Double): String {
            var out = text
            var count = 0
            for (m in find(text)) {
                if (count >= 2) break
                count++
                val scaled = m.value.map { ch ->
                    if (ch.isDigit()) ch else ch
                }
                // Replace each digit-run inside the match with the scaled value.
                out = out.replaceRange(
                    m.range,
                    scaleNumbersIn(m.value, factor)
                )
                // ranges must be re-scanned positionally; use a fresh regex pass
                break
            }
            // Handle multi-number ranges ("60 to 100") in one pass:
            if (count >= 1) {
                out = scaleAllNumbers(text, factor)
            }
            return out
        }

        private fun scaleAllNumbers(text: String, factor: Double): String {
            val numRe = Regex("""\d+(?:[.,]\d+)?""")
            return numRe.replace(text) { mr ->
                val raw = mr.value.replace(',', '.')
                val v = raw.toDoubleOrNull() ?: return@replace mr.value
                val decimals = if (raw.contains('.')) raw.substringAfter('.').length else 0
                val scaled = (v * factor).let { if (decimals == 0) Math.round(it).toDouble() else Math.round(it * Math.pow(10.0, decimals.toDouble())) / Math.pow(10.0, decimals.toDouble()) }
                if (scaled <= 0.0) return@replace mr.value
                if (decimals == 0) scaled.toLong().toString() else scaled.toString()
            }
        }

        private fun scaleNumbersIn(match: String, factor: Double): String =
            scaleAllNumbers(match, factor)
    }

    // ------------------------------------------------------------------
    // Pattern tables
    // ------------------------------------------------------------------

    private data class Pat(
        val re: Regex,
        val type: FactType,
        val conf: Float,
        /** extractor: (sentence, match, heading, sourceName) -> facts */
        val extract: (TextPipeline.Sentence, MatchResult, String, String, MutableList<Fact>) -> Unit
    )

    private fun stripDiacritics(s: String): String =
        Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]").replace(s, "")

    private fun ar(text: String) = stripDiacritics(text)
        .replace('إ', 'ا').replace('أ', 'ا').replace('آ', 'ا')

    // -- ENGLISH --

    private val enPatterns = listOf(
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+defined\s+as\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.95f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+(?:referred\s+to\s+as|known\s+as)\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""definition\s+of\s+([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+refers\s+to\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        // Weak but very common: "X is a chronic metabolic disorder ..."
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+(?:a|an|the)\s+((?:chronic|persistent|permanent|common|rare|progressive|inflammatory|metabolic|infectious|malignant|benign|autoimmune|genetic|deficiency|medical|surgical|group|cluster|condition|disorder|disease|syndrome|tumor|drug|class|hormone|vitamin|procedure|test)[\w\s'’(),/-]{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.65f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+(?:\w+\s+){0,2}caused\s+by\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+(?:\w+\s+){0,2}(?:due\s+to|secondary\s+to)\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+results\s+from\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.8f, src))
        },
        pat("""risk\s+factors?\s+(?:of|for)\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:include|are|comprise)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.RISK_FACTOR, cleanConcept(m.groupValues[1]), m.groupValues[2], splitList(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""(?:risk\s+factors?|predisposing\s+factors?)\s+(?:include|are|comprise)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.RISK_FACTOR, headingConcept(h, s), m.groupValues[1], splitList(m.groupValues[1]), s, 0.8f, src))
        },
        pat("""symptoms?\s+(?:of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+)?(?:include|are|consist\s+of|comprise)\s*(.+)""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.SYMPTOM, concept, m.groupValues[2], splitList(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""clinical\s+(?:features|manifestations)\s+(?:of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+)?(?:include|are)\s*(.+)""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.CHARACTERISTIC, concept, m.groupValues[2], splitList(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,60}?)\s+presents?\s+with\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.SYMPTOM, cleanConcept(m.groupValues[1]), m.groupValues[2], splitList(m.groupValues[2]), s, 0.8f, src))
        },
        pat("""signs?\s+(?:of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+)?(?:include|are)\s*(.+)""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.SIGN, concept, m.groupValues[2], splitList(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,60}?)\s+is\s+characterized\s+by\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CHARACTERISTIC, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""complications?\s+(?:of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+)?(?:include|are)\s*(.+)""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.COMPLICATION, concept, m.groupValues[2], splitList(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""gold\s+standard\s+(?:investigation|test|diagnostic)\s+(?:for|of)\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:is|would\s+be)\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.INVESTIGATION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""investigations?\s+(?:of\s+choice\s+)?(?:for\s+([A-Za-z][\w\s'’(),/-]{1,60}?))?\s+is\s+(.{4,})""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.INVESTIGATION, concept, trimEnd(m.groupValues[2]), emptyList(), s, 0.8f, src))
        },
        pat("""investigations?\s+(?:include|are)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.INVESTIGATION, headingConcept(h, s), m.groupValues[1], splitList(m.groupValues[1]), s, 0.8f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,60}?)\s+is\s+diagnosed\s+(?:by|with|using|as)\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DIAGNOSIS, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""treatment\s+(?:of\s+([A-Za-z][\w\s'’(),/-]{1,60}?))?\s*(?:consists\s+of|includes?|comprises?)\s*(.+)""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.TREATMENT, concept, m.groupValues[2], splitList(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,60}?)\s+is\s+(?:treated|managed)\s+with\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""(?:first[- ]line|drug\s+of\s+choice)[\w\s-]{0,12}(?:for|in)\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:is|are)\s+(.{3,})""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""(.{3,60}?)\s+(?:are|is)\s+considered\s+first[- ]line\s+(?:agents?|drugs?|treatment|therapy)\s+for\s+([A-Za-z][\w\s'’(),/-]{1,60}?)""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, cleanConcept(m.groupValues[2]), trimEnd(m.groupValues[1]), emptyList(), s, 0.8f, src))
        },
        pat("""most\s+common\s+causes?\s+of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:is|are)\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""causes?\s+of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:is|are)\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""another\s+(?:\w+\s+){0,2}causes?\s+(?:is|are)\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, headingConcept(h, s), trimEnd(m.groupValues[1]), emptyList(), s, 0.75f, src))
        },
        pat("""mechanism\s+of\s+action\s+of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+is\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""mechanism\s+of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+is\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:works?|acts?)\s+by\s+(.{8,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+classified\s+into\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CLASSIFICATION, cleanConcept(m.groupValues[1]), m.groupValues[2], splitList(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,70}?)\s+(?:is|are)\s+divided\s+into\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CLASSIFICATION, cleanConcept(m.groupValues[1]), m.groupValues[2], splitList(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""types\s+of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:are|include|is)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.TYPE, cleanConcept(m.groupValues[1]), m.groupValues[2], splitList(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""stages?\s+of\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:are|include)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.STAGE, cleanConcept(m.groupValues[1]), m.groupValues[2], splitList(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""unlike\s+([A-Za-z][\w\s'’(),/-]{1,60}?)[,]\s*(.+)""") { s, m, h, src, out ->
            val b = conceptFromTail(m.groupValues[2])
            out.add(fact(FactType.COMPARISON, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), listOf(m.groupValues[1], b), s, 0.9f, src))
        },
        pat("""in\s+contrast\s+to\s+([A-Za-z][\w\s'’(),/-]{1,60}?)[,]\s*(.+)""") { s, m, h, src, out ->
            val b = conceptFromTail(m.groupValues[2])
            out.add(fact(FactType.COMPARISON, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), listOf(m.groupValues[1], b), s, 0.85f, src))
        },
        pat("""difference\s+between\s+([A-Za-z][\w\s'’(),/-]{1,60}?)\s+and\s+([A-Za-z][\w\s'’(),/-]{1,60})""") { s, m, h, src, out ->
            out.add(fact(FactType.COMPARISON, cleanConcept(m.groupValues[1]), trimEnd(s.text), listOf(m.groupValues[1], m.groupValues[2]), s, 0.85f, src))
        },
        pat("""normal\s+(?:range|value|level)s?\s+(?:of|for)?\s*([A-Za-z][\w\s'’(),/-]{0,60}?)\s+(?:is|are|:)\s*([\d][\d.,\s/%\w-]*)""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.NUMERIC, concept, trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""contraindications?\s+(?:include|are)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, headingConcept(h, s), m.groupValues[1], splitList(m.groupValues[1]), s, 0.85f, src))
        },
        pat("""([A-Za-z][\w\s'’(),/-]{1,60}?)\s+(?:are|is)\s+contraindicated\s+in\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""should\s+be\s+avoided\s+in\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, headingConcept(h, s), trimEnd(m.groupValues[1]), emptyList(), s, 0.8f, src))
        },
        pat("""all\s+of\s+the\s+following\s+(?:are\s+)?(.+?)\s+except\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.EXCEPTION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), splitList(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""(?:may|can)\s+(?:lead\s+to|result\s+in)\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.COMPLICATION, headingConcept(h, s), m.groupValues[1], splitList(m.groupValues[1]), s, 0.7f, src))
        }
    )

    // -- ARABIC (matched on the diacritics-stripped sentence) --

    private val arPatterns = listOf(
        pat("""يعرف\s+(.{2,80}?)\s+بان[هت]\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.95f, src))
        },
        pat("""المقصود\s+ب\s*(.{2,60}?)\s+هو\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""تعريف\s+(.{2,60}?)\s+هو\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""(.{2,60}?)\s+يعني\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.8f, src))
        },
        // weak: "X هو Y"
        pat("""^([\u0600-\u06FF][\u0600-\u06FF\s]{1,50}?)\s+هو\s+([\u0600-\u06FF].{4,})$""") { s, m, h, src, out ->
            if (m.groupValues[1].split(' ').size <= 6)
                out.add(fact(FactType.DEFINITION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.65f, src))
        },
        pat("""ينجم\s+(.{2,80}?)\s+عن\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""ينتج\s+(.{2,80}?)\s+عن\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""ينشا\s+(.{2,80}?)\s+(?:عن|من)\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""سبب\s+(.{2,60}?)\s+هو\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CAUSE, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""(?:تشمل|تشم|تشمل)\s*عوامل\s+الخطر\s*(?:كل\s*من)?\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.RISK_FACTOR, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.9f, src))
        },
        pat("""عوامل\s+الخطر\s+(?:هي|تشمل|تشتمل\s+على)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.RISK_FACTOR, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.85f, src))
        },
        pat("""(?:تشمل|تشم)\s+الاعراض\s*(?:كل\s*من)?\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.SYMPTOM, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.9f, src))
        },
        pat("""الاعراض\s+(?:هي|تشمل)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.SYMPTOM, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.85f, src))
        },
        pat("""من\s+اعراض\s+(.{2,60}?)\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.SYMPTOM, cleanConcept(m.groupValues[1]), m.groupValues[2], splitListAr(m.groupValues[2]), s, 0.8f, src))
        },
        pat("""(?:تشمل|تشم)\s+العلامات\s*(?:كل\s*من)?\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.SIGN, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.85f, src))
        },
        pat("""من\s+مضاعفات\s+(.{2,60}?)\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.COMPLICATION, cleanConcept(m.groupValues[1]), m.groupValues[2], splitListAr(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""(?:تشمل|تشم)\s+المضاعفات\s*(?:كل\s*من)?\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.COMPLICATION, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.85f, src))
        },
        pat("""قد\s+يؤدي\s+ا?ل?ى\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.COMPLICATION, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.7f, src))
        },
        pat("""يشخص\s+(.{2,80}?)\s+(?:بواسطة|عبر|من\s+خلال|بم)\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.DIAGNOSIS, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""افضل\s+(?:فحص|طريقة|وسيلة)\s+(?:ل?تشخيص|في\s+تشخيص)\s+(.{2,60}?)\s+(?:هو|هي|عبر|بواسطة)\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.INVESTIGATION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""الفحص\s+الانسب\s+(?:ل|في)?\s*(.{2,60}?)\s+(?:هو|هي)\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.INVESTIGATION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""الفحوصات\s+(?:هي|تشمل)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.INVESTIGATION, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.8f, src))
        },
        pat("""يتكون\s+العلاج\s+(?:من|في)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.9f, src))
        },
        pat("""يعالج\s+(.{2,60}?)\s+(?:بواسطة|بم|عبر)\s*(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""العلاج\s+(?:هو|يشمل|يتضمن|يتم\s+بواسطة)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.8f, src))
        },
        pat("""الدواء\s+المختار\s+(?:ل|في)\s*(.{2,60}?)\s+هو\s+(.{3,})""") { s, m, h, src, out ->
            out.add(fact(FactType.TREATMENT, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""الية\s+عمل\s+(.{2,60}?)\s+(?:هي|:)?\s*(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""الية\s+(?:العمل|الحدوث)\s*(?:ل?ه?م?)?\s*(?:هي|:)?\s*(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, headingConcept(h, s), trimEnd(m.groupValues[1]), emptyList(), s, 0.8f, src))
        },
        pat("""ت?عمل\s+(.{2,60}?)\s+على\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""يعمل\s+(.{2,60}?)\s+عن\s+طريق\s+(.{5,})""") { s, m, h, src, out ->
            out.add(fact(FactType.MECHANISM, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""يصنف\s+(.{2,80}?)\s+(?:الى|إلى)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CLASSIFICATION, cleanConcept(m.groupValues[1]), m.groupValues[2], splitListAr(m.groupValues[2]), s, 0.9f, src))
        },
        pat("""ينقسم\s+(.{2,80}?)\s+(?:الى|إلى)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CLASSIFICATION, cleanConcept(m.groupValues[1]), m.groupValues[2], splitListAr(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""انواع\s+(.{2,60}?)\s*(?:هي|تشمل)?\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.TYPE, cleanConcept(m.groupValues[1]), m.groupValues[2], splitListAr(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""(?:المراحل|مراحل)\s+(.{2,60}?)\s+(?:هي|تشمل)\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.STAGE, cleanConcept(m.groupValues[1]), m.groupValues[2], splitListAr(m.groupValues[2]), s, 0.85f, src))
        },
        pat("""على\s+عكس\s+(.{2,60}?)[،,]?\s*(.+)""") { s, m, h, src, out ->
            val b = conceptFromTail(m.groupValues[2])
            out.add(fact(FactType.COMPARISON, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), listOf(m.groupValues[1], b), s, 0.9f, src))
        },
        pat("""الفرق\s+بين\s+(.{2,60}?)\s+و\s+(.{2,60})""") { s, m, h, src, out ->
            out.add(fact(FactType.COMPARISON, cleanConcept(m.groupValues[1]), trimEnd(s.text), listOf(m.groupValues[1], m.groupValues[2]), s, 0.85f, src))
        },
        pat("""تتراوح\s+(?:القيمة\s+الطبيعية\s+)?ل?\s*(.{2,60}?)?\s*(?:هي)?\s*(?:بين|من)\s*(.{3,60})""") { s, m, h, src, out ->
            val concept = if (m.groupValues[1].isNotBlank()) cleanConcept(m.groupValues[1]) else headingConcept(h, s)
            out.add(fact(FactType.NUMERIC, concept, trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""القيمة\s+الطبيعية\s+(?:ل|في)\s+(.{2,60}?)\s+(?:هي|:)\s*(.{3,60})""") { s, m, h, src, out ->
            out.add(fact(FactType.NUMERIC, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.9f, src))
        },
        pat("""موانع\s+الاستعمال\s*(?:تشمل|هي)?\s*(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.85f, src))
        },
        pat("""يمنع\s+اعطاء\s+(.{2,60}?)\s+في\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, cleanConcept(m.groupValues[1]), trimEnd(m.groupValues[2]), emptyList(), s, 0.85f, src))
        },
        pat("""يجب\s+تجنب\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, headingConcept(h, s), trimEnd(m.groupValues[1]), emptyList(), s, 0.8f, src))
        },
        pat("""لا\s+يعطى\s+في\s+(.{4,})""") { s, m, h, src, out ->
            out.add(fact(FactType.CONTRAINDICATION, headingConcept(h, s), trimEnd(m.groupValues[1]), emptyList(), s, 0.8f, src))
        },
        pat("""باستثناء\s+(.+)""") { s, m, h, src, out ->
            out.add(fact(FactType.EXCEPTION, headingConcept(h, s), m.groupValues[1], splitListAr(m.groupValues[1]), s, 0.8f, src))
        }
    )

    // ------------------------------------------------------------------
    // Sentence analysis
    // ------------------------------------------------------------------

    private fun analyzeSentence(s: TextPipeline.Sentence, sourceName: String, out: MutableList<Fact>) {
        // Table rows: interpret by their key.
        if (s.kind == TextPipeline.BlockKind.TABLE_ROW) {
            analyzeTableRow(s, sourceName, out)
            return
        }
        val lang = TextPipeline.sentenceLanguage(s.text)
        val targets = if (lang == "ar") listOf(arPatterns) else if (lang == "en") listOf(enPatterns) else listOf(enPatterns, arPatterns)
        val text = if (lang == "ar") ar(s.text) else s.text
        val arText = ar(s.text)
        for (table in targets) {
            for (p in table) {
                val subject = if (table === arPatterns) arText else text
                val m = p.re.find(subject) ?: continue
                p.extract(s, m, s.heading, sourceName, out)
                break // first matching pattern of a table wins
            }
        }
        // Numeric detection runs on every sentence (numbers with units are
        // exam gold) — already-extracted numeric facts of the same sentence
        // are skipped via the fact dedup.
        detectNumeric(s, sourceName, out)
    }

    private fun analyzeTableRow(s: TextPipeline.Sentence, sourceName: String, out: MutableList<Fact>) {
        val idx = s.text.indexOf(':')
        if (idx <= 2) return
        val key = s.text.substring(0, idx).trim()
        val value = s.text.substring(idx + 1).trim()
        if (key.isEmpty() || value.isEmpty()) return
        // Full-sentence rows (Arabic verb-first structure, “X is defined as…”
        // definitions etc.) are first parsed by the regular pattern engine;
        // the key-based branches below handle true key: value pairs.
        val nested = analyzeNested(s.text, s, sourceName)
        if (nested.isNotEmpty()) {
            out.addAll(nested)
            return
        }
        val k = TextPipeline.normalizeKey(key)
        val when1 = { t: FactType, c: String, st: String, items: List<String>, cf: Float ->
            out.add(fact(t, c, st, items, s, cf, sourceName))
        }
        when {
            k.startsWith("risk factor") || k.contains("عامل خطر") ->
                when1(FactType.RISK_FACTOR, headingConcept(s.heading, s), value, listOf(value), 0.85f)
            k.startsWith("normal") || k.contains("قيمة طبيعية") || k.contains("القيمة الطبيعية") ->
                when1(FactType.NUMERIC, key.removePrefix("normal").trim().ifBlank { headingConcept(s.heading, s) }, value, emptyList(), 0.9f)
            k.startsWith("definition") || k.startsWith("تعريف") -> {
                // "Definition: Cardiogenic shock is defined as ..."
                val nested = analyzeNested(value, s, sourceName)
                if (nested.isEmpty()) when1(FactType.DEFINITION, headingConcept(s.heading, s), value, emptyList(), 0.7f)
                else out.addAll(nested)
            }
            k.startsWith("types of") || k.startsWith("تصنيف") || k.startsWith("انواع") || k.startsWith("أنواع") -> {
                val concept = cleanConcept(k.removePrefix("types of").trim())
                when1(FactType.TYPE, concept, value, splitListAny(value), 0.85f)
            }
            k.startsWith("stage") || k.contains("المرحلة") || k.contains("مراحل") ->
                when1(FactType.STAGE, headingConcept(s.heading, s), value, splitListAny(value), 0.8f)
            k.startsWith("treatment") || k.contains("العلاج") ->
                when1(FactType.TREATMENT, headingConcept(s.heading, s), value, splitListAny(value), 0.8f)
            k.startsWith("investigation") || k.contains("فحص") ->
                when1(FactType.INVESTIGATION, headingConcept(s.heading, s), value, splitListAny(value), 0.8f)
            else -> {
                // Generic key: value → characteristic of the key.
                if (value.length in 2..120 && key.length in 2..60) {
                    when1(FactType.CHARACTERISTIC, cleanConcept(key), value, listOf(value), 0.6f)
                }
            }
        }
    }

    /** Runs the full pattern set on a value fragment (used by table rows). */
    private fun analyzeNested(value: String, origin: TextPipeline.Sentence, sourceName: String): List<Fact> {
        val tmp = ArrayList<Fact>()
        val fake = TextPipeline.Sentence(value, origin.page, origin.heading, TextPipeline.BlockKind.PARAGRAPH)
        analyzeSentence(fake, sourceName, tmp)
        return tmp
    }

    private fun detectNumeric(s: TextPipeline.Sentence, sourceName: String, out: MutableList<Fact>) {
        val matches = NumericPatterns.find(s.text)
        if (matches.isEmpty()) return
        val withUnit = matches.firstOrNull { m -> m.value.any { !it.isDigit() && !it.isWhitespace() } } ?: return
        // A number only becomes a fact when it has a recognizable unit/range
        // shape or sits in a "value/range" sentence — bare numbers are skipped
        // (protects against junk like a stray "3.5").
        val hasUnit = Regex("""(%|mmHg|mg/dL|mg/dl|mmol/L|mmol/l|g/dL|g/dl|bpm|beats per minute|percent|mmol|mg|ml|kg|IU|غ|ملغم|ملغ|غرام)""").containsMatchIn(withUnit.value) ||
            s.text.contains(Regex("""(range|value|level|القيمة|النسبة|الجرعة|المعدل)""", RegexOption.IGNORE_CASE))
        if (!hasUnit) return
        val concept = dictionaryTermIn(s.text) ?: headingConcept(s.heading, s)
        out.add(fact(FactType.NUMERIC, concept, withUnit.value.trim(), emptyList(), s, 0.75f, sourceName))
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun pat(pattern: String, extract: (TextPipeline.Sentence, MatchResult, String, String, MutableList<Fact>) -> Unit): Pat =
        Pat(Regex(pattern, RegexOption.IGNORE_CASE), FactType.DEFINITION, 1f, extract)

    private fun fact(
        type: FactType, concept: String, statement: String, items: List<String>,
        s: TextPipeline.Sentence, conf: Float, sourceName: String
    ): Fact {
        val cleanConcept = concept.ifBlank { headingConcept(s.heading, s) }
        val cleanStatement = statement.trim()
        val cleanItems = items.map { it.trim() }.filter { it.length in 2..90 }
        val key = cleanItems.ifEmpty { listOf(cleanStatement) }.joinToString("|") { TextPipeline.normalizeKey(it).take(70) }
        return Fact(
            type = type,
            concept = cleanConcept.take(70),
            conceptLang = TextPipeline.sentenceLanguage(cleanConcept),
            statement = cleanStatement.take(300),
            items = cleanItems,
            source = SourceRef(sourceName, s.page, s.text.take(400), s.heading.take(80)),
            confidence = conf,
            hash = type.name + "|" + TextPipeline.normalizeKey(cleanConcept).take(40) + "|" + key
        )
    }

    /** "The/A/An ..." stripped, punctuation trimmed, length bounded. */
    private fun cleanConcept(raw: String): String {
        var c = raw.trim()
            .replace(Regex("^(?:the|a|an)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[\\s:;,،؛.]+$"), "")
            .replace(Regex("\\s{2,}"), " ")
        c = c.trimStart('-', '–', '—', '*')
        if (c.length > 70) c = c.split(' ').takeWhile { t -> cTake(t) }.let { list -> join(list, 60) }
        return c.trim()
    }

    private fun cTake(@Suppress("UNUSED_PARAMETER") t: String) = true

    private fun join(list: List<String>, max: Int): String {
        val sb = StringBuilder()
        for (w in list) {
            if (sb.length + w.length + 1 > max) break
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(w)
        }
        return sb.toString()
    }

    private fun trimEnd(s: String): String =
        s.trim().trimEnd('.', ',', '،', '؛', ';', ':').trim()

    /** Concept fallback: the nearest heading (before any dash/colon). */
    private fun headingConcept(heading: String, s: TextPipeline.Sentence): String {
        if (heading.isNotBlank()) {
            val main = heading.split('—', '-', ':', '–').first().trim()
            if (main.length in 2..50) return cleanConcept(main)
        }
        return dictionaryTermIn(s.text) ?: ""
    }

    /** Longest dictionary term in the sentence, else "". */
    private fun dictionaryTermIn(text: String): String {
        val terms = dictionary.termsIn(text)
        return terms.maxByOrNull { it.canonical.length }?.canonical ?: ""
    }

    /** First dictionary term / capitalized phrase at the start of a clause. */
    private fun conceptFromTail(text: String): String {
        val dict = dictionaryTermIn(text)
        if (dict.isNotEmpty()) return dict
        val m = Regex("""^([A-Za-z][\w\s'’(),/-]{1,50}?)\s+(?:does|do|is|are|has|have|can|will|should)""").find(text)
        return if (m != null) cleanConcept(m.groupValues[1]) else text.take(40)
    }

    private fun isStepMarker(text: String): Boolean {
        val t = text.trim()
        return Regex("^(First|Second|Third|Fourth|Then|Next|Finally|Lastly)[, ]", RegexOption.IGNORE_CASE).containsMatchIn(t) ||
            Regex("^(اولا|ثانيا|ثالثا|رابعا|ثم|بعد\\s+ذلك|اخيرا|أخيرا)[،,\\s]").containsMatchIn(stripDiacritics(t))
    }

    // ---- list splitting ----

    /** English list: "A, B, and C" → [A, B, C]. */
    fun splitList(raw: String): List<String> {
        var s = raw.replace(Regex("\\s+and\\s+$", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex(",\\s*(?:and|or)\\s+", RegexOption.IGNORE_CASE), ", ")
        val parts = s.split(',', ';')
        return parts.map { it.trim().replace(Regex("^and\\s+", RegexOption.IGNORE_CASE), "") }
            .filter { it.length in 2..90 && it.split(' ').size <= 10 }
    }

    /** Arabic list: "،"-separated, else و-attached enumeration. */
    fun splitListAr(raw: String): List<String> {
        val commas = raw.split('،', ',', ';').map { it.trim() }
            .filter { it.length >= 2 }
        if (commas.size >= 2) {
            return commas.map { it.trim() }.filter { it.length in 2..90 && it.split(' ').size <= 10 }
        }
        // و-attached enumeration: token starting with و begins a new item.
        val tokens = raw.trim().split(Regex("\\s+"))
        if (tokens.size < 3) return emptyList()
        val items = ArrayList<String>()
        val current = StringBuilder()
        for (tok in tokens) {
            val startsNew = tok.length > 1 && tok.startsWith("و") && tok.length > 2 &&
                !Regex("و[^\u0600-\u06FF]").containsMatchIn(tok.take(2)) &&
                tok != "و"
            if (startsNew && current.isNotEmpty()) {
                items.add(current.toString().trim())
                current.setLength(0)
            }
            val piece = if (startsNew) tok.substring(1) else tok
            if (current.isNotEmpty()) current.append(' ')
            current.append(piece)
        }
        if (current.isNotEmpty()) items.add(current.toString().trim())
        val cleaned = items.map { it.trim() }.filter { it.length in 2..90 && it.split(' ').size <= 10 }
        return if (cleaned.size >= 3) cleaned else emptyList()
    }

    private fun splitListAny(raw: String): List<String> {
        val en = splitList(raw)
        if (en.size >= 2) return en
        val arb = splitListAr(raw)
        return arb.ifEmpty { en }
    }

    // ---- dedup ----

    private fun dedupe(facts: List<Fact>): List<Fact> {
        val byHash = LinkedHashMap<String, Fact>()
        val accepted = ArrayList<Fact>()
        for (f in facts) {
            val existing = byHash[f.hash]
            if (existing == null) {
                byHash[f.hash] = f
                accepted.add(f)
            } else if (f.confidence > existing.confidence) {
                byHash[f.hash] = f
                accepted[accepted.indexOf(existing)] = f
            }
            continue
        }
        // Near-duplicates: same type + same concept + very similar statement.
        val out = ArrayList<Fact>()
        outer@ for (f in accepted) {
            for (g in out) {
                if (g.type == f.type && g.concept.equals(f.concept, ignoreCase = true)) {
                    val a = if (f.items.isEmpty()) f.statement else f.items.joinToString("|")
                    val b = if (g.items.isEmpty()) g.statement else g.items.joinToString("|")
                    if (TextPipeline.similarity(a, b) >= 0.82) continue@outer
                }
            }
            out.add(f)
        }
        return out
    }
}
