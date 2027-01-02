package com.mosaabai.fleetcommander.calibration

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.VerdictAccent

/** Where the reference samples live. Implemented by the encrypted file store. */
interface OfferCalibrationRepository {
    fun load(): List<OfferCalibrationSample>
    fun append(sample: OfferCalibrationSample): List<OfferCalibrationSample>
}

/** Everything the calibration screen draws, in one immutable value. */
data class OfferCalibrationState(
    val snapshot: OfferReadSnapshot? = null,
    val corrections: Map<OfferField, OfferFieldCorrection> = emptyMap(),
    val correctedOffer: RideOfferEvent? = null,
    val verdictBefore: String = OfferCalibrationPolicy.NO_VERDICT_LINE,
    val verdictAfter: String = OfferCalibrationPolicy.NO_VERDICT_LINE,
    val accentAfter: VerdictAccent? = null,
    val reasonAfter: String? = null,
    val problems: Map<OfferField, String> = emptyMap(),
    val messageArabic: String? = null,
    val savedSamples: List<OfferCalibrationSample> = emptyList(),
) {
    val savedCount: Int get() = savedSamples.size
    val hasCorrections: Boolean get() = corrections.isNotEmpty()
    val canSave: Boolean get() = snapshot != null && corrections.isNotEmpty() && problems.isEmpty()

    /** The value to show for a field: the driver's own correction when he made one. */
    fun valueText(field: OfferField): String =
        corrections[field]?.typedText ?: snapshot?.valueText(field) ?: OfferReadSnapshot.MISSING_TEXT

    fun isCorrected(field: OfferField): Boolean = corrections.containsKey(field)

    fun problemFor(field: OfferField): String? = problems[field]
}

/**
 * The screen's state holder.
 *
 * It owns no Android type and no parser call: the offer arrives already parsed,
 * the driver's edits are applied to a copy of it, and the verdict is the same
 * engine the live overlay uses. That keeps every rule here testable on a plain
 * JVM and keeps the parser untouched.
 */
class OfferCalibrationViewModel(
    private val repository: OfferCalibrationRepository,
    private val verdictContext: () -> LiveVerdictContext?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onStateChanged: (OfferCalibrationState) -> Unit = {},
) {
    var state: OfferCalibrationState = OfferCalibrationState()
        private set

    private var originalOffer: RideOfferEvent? = null

    fun refresh() {
        val samples = runCatching { repository.load() }.getOrDefault(emptyList())
        publish(state.copy(savedSamples = samples))
    }

    /** A new offer was read: the old corrections belong to the old offer and are dropped. */
    fun onOffer(offer: RideOfferEvent) {
        originalOffer = offer
        val snapshot = OfferReadSnapshotFactory.from(offer)
        val context = verdictContext()
        val card = context?.let { runCatching { OfferCalibrationPolicy.card(offer, it) }.getOrNull() }
        publish(
            state.copy(
                snapshot = snapshot,
                corrections = emptyMap(),
                correctedOffer = offer,
                verdictBefore = OfferCalibrationPolicy.verdictLine(card),
                verdictAfter = OfferCalibrationPolicy.verdictLine(card),
                accentAfter = card?.accent,
                reasonAfter = card?.reasonArabic,
                problems = emptyMap(),
                messageArabic = "ده العرض اللي التطبيق قارئه دلوقتي. صحّح أي حقل غلط والحكم هيتحسب تاني.",
            ),
        )
    }

    fun edit(field: OfferField, typedText: String) {
        val updated = state.corrections.toMutableMap()
        updated[field] = OfferFieldCorrection(field, typedText)
        recompute(updated, message = null)
    }

    fun clear(field: OfferField) {
        val updated = state.corrections.toMutableMap()
        updated.remove(field)
        recompute(updated, message = "رجعت القيمة اللي اتقرأت من الشاشة في ${field.arabicLabel}.")
    }

    fun clearAll() {
        recompute(emptyMap(), message = "اتشالت كل التصحيحات، والحكم رجع على القراءة الأصلية.")
    }

    /** Stores the corrections as one reference sample. Nothing is saved without a correction. */
    fun save(): Boolean {
        val offer = originalOffer ?: return false
        val snapshot = state.snapshot ?: return false
        if (!state.canSave) {
            publish(
                state.copy(
                    messageArabic = if (state.problems.isEmpty()) {
                        "مفيش تصحيح عشان يتخزن."
                    } else {
                        "فيه حقل مكتوب غلط. صلّحه الأول عشان العينة تتخزن صح."
                    },
                ),
            )
            return false
        }
        val outcome = OfferCalibrationPolicy.apply(offer, state.corrections)
        val sample = OfferCalibrationPolicy.sample(
            original = offer,
            snapshot = snapshot,
            outcome = outcome,
            verdictBeforeArabic = state.verdictBefore,
            verdictAfterArabic = state.verdictAfter,
            savedAtEpochMillis = clock(),
        )
        val samples = runCatching { repository.append(sample) }.getOrElse { state.savedSamples + sample }
        publish(
            state.copy(
                savedSamples = samples,
                messageArabic = "اتخزنت عينة مرجعية: ${sample.corrections.size} تصحيح على عرض ${sample.providerName}.",
            ),
        )
        return true
    }

    private fun recompute(corrections: Map<OfferField, OfferFieldCorrection>, message: String?) {
        val offer = originalOffer ?: return
        val outcome = OfferCalibrationPolicy.apply(offer, corrections)
        val context = verdictContext()
        val card = context?.let { runCatching { OfferCalibrationPolicy.card(outcome.offer, it) }.getOrNull() }
        publish(
            state.copy(
                corrections = corrections,
                correctedOffer = outcome.offer,
                verdictAfter = OfferCalibrationPolicy.verdictLine(card),
                accentAfter = card?.accent,
                reasonAfter = card?.reasonArabic,
                problems = outcome.problems,
                messageArabic = message,
            ),
        )
    }

    private fun publish(next: OfferCalibrationState) {
        state = next
        onStateChanged(next)
    }
}
