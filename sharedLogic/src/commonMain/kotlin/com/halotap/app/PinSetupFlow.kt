package com.halotap.app

sealed interface PinSetupState {

    /** [afterMismatch] is true when the two entries disagreed and the user must start again. */
    data class ChoosePin(val afterMismatch: Boolean = false) : PinSetupState

    data object ConfirmPin : PinSetupState

    data object OfferDuress : PinSetupState

    /** [sameAsPin] is true when the last attempt matched the disarm PIN and was refused. */
    data class ChooseDuress(val sameAsPin: Boolean = false) : PinSetupState

    data class Complete(val secret: DisarmSecret, val duress: DisarmSecret?) : PinSetupState
}

/**
 * First-run PIN and duress-code setup. Holds no I/O: the caller saves the secrets when
 * [PinSetupState.Complete] arrives.
 */
class PinSetupFlow(
    private val pinLength: Int = DEFAULT_PIN_LENGTH,
    /** False when changing only the PIN, since the duress code is then edited separately. */
    private val askForDuress: Boolean = true,
    /**
     * The current secret when changing only the duress code: skips to the duress step so the new
     * code can be checked against the real PIN.
     */
    existingSecret: DisarmSecret? = null,
) {

    var state: PinSetupState =
        if (existingSecret != null) PinSetupState.ChooseDuress() else PinSetupState.ChoosePin()
        private set

    private var firstEntry: String? = null
    private var chosen: DisarmSecret? = existingSecret

    /**
     * Feed a completed entry. Entries of the wrong length are ignored: the UI only submits once
     * enough digits are typed, so a wrong length is a caller bug, not user input.
     */
    fun submit(entry: String): PinSetupState {
        if (entry.length != pinLength) return state

        when (state) {
            is PinSetupState.ChoosePin -> {
                firstEntry = entry
                state = PinSetupState.ConfirmPin
            }

            is PinSetupState.ConfirmPin -> {
                if (entry == firstEntry) {
                    chosen = DisarmSecret.ofPin(entry)
                    state = if (askForDuress) {
                        PinSetupState.OfferDuress
                    } else {
                        PinSetupState.Complete(secret = DisarmSecret.ofPin(entry), duress = null)
                    }
                } else {
                    // Start over: when the two differ, which one was the typo is unknowable.
                    firstEntry = null
                    state = PinSetupState.ChoosePin(afterMismatch = true)
                }
            }

            is PinSetupState.ChooseDuress -> {
                val secret = requireNotNull(chosen) { "a secret must be chosen before a duress code" }
                state = if (secret.matches(entry)) {
                    // The disarm check runs first, so an identical duress code could never fire.
                    PinSetupState.ChooseDuress(sameAsPin = true)
                } else {
                    PinSetupState.Complete(secret = secret, duress = DisarmSecret.ofPin(entry))
                }
            }

            is PinSetupState.OfferDuress, is PinSetupState.Complete -> Unit
        }
        return state
    }

    /** No-op outside [PinSetupState.OfferDuress]. */
    fun beginDuress(): PinSetupState {
        if (state is PinSetupState.OfferDuress) state = PinSetupState.ChooseDuress()
        return state
    }

    /** Finish without a duress code. No-op outside [PinSetupState.OfferDuress]. */
    fun skipDuress(): PinSetupState {
        if (state is PinSetupState.OfferDuress) {
            state = PinSetupState.Complete(secret = requireNotNull(chosen), duress = null)
        }
        return state
    }

    companion object {
        const val DEFAULT_PIN_LENGTH: Int = 4
    }
}
