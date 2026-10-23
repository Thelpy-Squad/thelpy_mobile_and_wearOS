package pl.thelpy.wear.moment

/** [Haptics] that counts confirmations; [onConfirm] sees the state at the moment of the haptic. */
internal class FakeHaptics(
    private val onConfirm: () -> Unit = {},
) : Haptics {
    var confirmations: Int = 0
        private set

    override fun confirm() {
        confirmations++
        onConfirm()
    }
}
