package com.nanote.app.learning

/**
 * Flashcard Generation engine. Turns every extracted fact into one (or more)
 * atomic, editable flashcards using type-aware templates in English and
 * Arabic: term→definition, question→answer, disease→features/causes/
 * complications, drug→mechanism, classification→types, comparison→
 * differences, number→clinical value, process→steps, concept→explanation.
 */
class FlashcardGenerator {

    fun generate(facts: List<Fact>, options: GenerationOptions): List<GeneratedCard> {
        val accepted = ArrayList<GeneratedCard>()
        for (fact in ordered(facts, options)) {
            val cards = cardsFor(fact)
            for (card in cards) {
                if (accepted.size >= options.maxFlashcards) return accepted
                if (QualityEngine.isDuplicateCard(card.front, fact, accepted)) continue
                accepted.add(card)
            }
        }
        return accepted
    }

    private fun ordered(facts: List<Fact>, options: GenerationOptions): List<Fact> {
        var out: List<Fact> = facts
        if (options.selectedPages.isNotEmpty()) out = out.filter { it.source.page in options.selectedPages }
        when (options.language) {
            LanguageMode.EN -> out = out.filter { it.conceptLang == "en" }
            LanguageMode.AR -> out = out.filter { it.conceptLang == "ar" }
            else -> {}
        }
        if (options.focus == FocusMode.UNREVIEWED) {
            out = out.sortedByDescending { if (it.hash in options.avoidDuplicatesOf) 0 else 1 }
        }
        return out
    }

    /** A single fact can yield several atomic cards (one per member). */
    private fun cardsFor(fact: Fact): List<GeneratedCard> {
        val arabic = fact.conceptLang == "ar"
        val c = fact.concept.ifBlank { return emptyList() }
        val out = ArrayList<GeneratedCard>()

        fun add(front: String, back: String) {
            if (front.isBlank() || back.isBlank() || back.length > 400) return
            val q = QualityEngine.scoreCard(front, back, fact)
            out.add(GeneratedCard(front.trim(), back.trim(), fact, q, q < QualityEngine.AUTO_ACCEPT))
        }

        when (fact.type) {
            FactType.DEFINITION ->
                add(if (arabic) "ما هو $c؟" else "What is $c?", fact.statement)
            FactType.CAUSE ->
                add(if (arabic) "ما سبب $c؟" else "What causes $c?", fact.statement)
            FactType.RISK_FACTOR -> {
                // Whole list as one card + each member as its own card.
                add(
                    if (arabic) "ما عوامل الخطر لـ $c؟" else "What are the risk factors for $c?",
                    joinList(fact, arabic)
                )
                if (fact.items.size >= 4) {
                    val one = fact.items.first()
                    add(
                        if (arabic) "هل $one من عوامل الخطر لـ $c؟" else "Is $one a risk factor for $c?",
                        if (arabic) "نعم — مذكور ضمن عوامل الخطر في المصدر." else "Yes — listed among the risk factors in the source."
                    )
                }
            }
            FactType.SYMPTOM -> {
                add(
                    if (arabic) "ما أعراض $c؟" else "What are the symptoms of $c?",
                    joinList(fact, arabic)
                )
                if (fact.items.isNotEmpty()) {
                    val s = fact.items.first()
                    add(
                        if (arabic) "ما العرض المذكور لـ $c الذي يبدأ بـ «${s.take(8)}»؟" else "Which symptom of $c is \"${s.take(24)}…\"?",
                        s
                    )
                }
            }
            FactType.SIGN ->
                add(if (arabic) "ما علامات $c؟" else "What are the signs of $c?", joinList(fact, arabic))
            FactType.COMPLICATION -> {
                add(if (arabic) "ما مضاعفات $c؟" else "What are the complications of $c?", joinList(fact, arabic))
                if (fact.items.size >= 2) {
                    val k = fact.items[1]
                    add(
                        if (arabic) "هل $k من مضاعفات $c؟" else "Is $k a complication of $c?",
                        if (arabic) "نعم — مذكور ضمن المضاعفات في المصدر." else "Yes — listed among the complications in the source."
                    )
                }
            }
            FactType.DIAGNOSIS ->
                add(if (arabic) "كيف يُشخَّص $c؟" else "How is $c diagnosed?", fact.statement)
            FactType.INVESTIGATION ->
                add(if (arabic) "ما الفحوصات الخاصة بـ $c؟" else "Which investigations are mentioned for $c?", fact.statement)
            FactType.TREATMENT ->
                add(if (arabic) "ما علاج $c؟" else "What is the treatment for $c?", fact.statement)
            FactType.MECHANISM ->
                add(
                    if (arabic) "ما آلية عمل $c؟" else "What is the mechanism of action of $c?",
                    fact.statement
                )
            FactType.CLASSIFICATION, FactType.TYPE, FactType.STAGE -> {
                add(
                    if (arabic) "ما ${typeWordAr(fact.type)} $c؟" else "What are the ${typeWordEn(fact.type)} of $c?",
                    joinList(fact, arabic)
                )
                // One card per member — classification members are prime exam material.
                for (m in fact.items.take(4)) {
                    add(
                        if (arabic) "هل $m من ${typeWordAr(fact.type)} $c؟" else "Is $m one of the ${typeWordEn(fact.type)} of $c?",
                        if (arabic) "نعم." else "Yes."
                    )
                }
            }
            FactType.COMPARISON -> {
                val a = fact.items.getOrNull(0) ?: c
                val b = fact.items.getOrNull(1) ?: return emptyList()
                add(
                    if (arabic) "ما الفرق بين $a و$b؟" else "What differentiates $a from $b?",
                    fact.statement
                )
            }
            FactType.CHARACTERISTIC ->
                add(
                    if (arabic) "ما خصائص $c؟" else "What are the characteristics of $c?",
                    if (fact.items.isEmpty()) fact.statement else joinList(fact, arabic)
                )
            FactType.NUMERIC ->
                add(
                    if (arabic) "ما القيمة المذكورة لـ $c؟" else "What is the stated value of $c?",
                    fact.statement
                )
            FactType.STEP ->
                add(
                    if (arabic) "ما خطوات $c؟" else "What are the steps of $c?",
                    fact.items.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
                )
            FactType.EXCEPTION ->
                add(
                    if (arabic) "ما الاستثناء المتعلق بـ $c؟" else "What is the exception regarding $c?",
                    fact.statement
                )
            FactType.CONTRAINDICATION ->
                add(
                    if (arabic) "ما موانع استعمال $c؟" else "What are the contraindications of $c?",
                    if (fact.items.isEmpty()) fact.statement else joinList(fact, arabic)
                )
        }
        return out
    }

    private fun joinList(fact: Fact, arabic: Boolean): String {
        if (fact.items.isNotEmpty()) {
            val sep = if (arabic) "، " else ", "
            val last = if (arabic) " و" else " and "
            return if (fact.items.size >= 2) {
                fact.items.dropLast(1).joinToString(sep) + last + fact.items.last()
            } else fact.items.joinToString(sep)
        }
        return fact.statement
    }

    private fun typeWordEn(t: FactType): String = when (t) {
        FactType.CLASSIFICATION -> "classifications"
        FactType.TYPE -> "types"
        FactType.STAGE -> "stages"
        else -> "types"
    }

    private fun typeWordAr(t: FactType): String = when (t) {
        FactType.CLASSIFICATION -> "تصنيف"
        FactType.TYPE -> "أنواع"
        FactType.STAGE -> "مراحل"
        else -> "أنواع"
    }
}
