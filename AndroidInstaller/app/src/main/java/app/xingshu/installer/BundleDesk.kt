package app.xingshu.installer

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** State of the “导出诊断包” dialog. Closing it does not stop an export, and its outcome is never lost. */
@Stable
internal class BundleDesk {
    enum class Step { ASK, PACKING, DONE }

    var open by mutableStateOf(false)
        private set
    var step by mutableStateOf(Step.ASK)
        private set
    var error by mutableStateOf("")
        private set
    var packed by mutableStateOf<DiagnosticBundle.Packed?>(null)
        private set
    /** Finished while the dialog was closed. */
    private var unseen = false

    /** False when a running export or an outcome nobody saw yet is shown instead of a new question. */
    fun open(): Boolean {
        val fresh = step != Step.PACKING && !unseen
        if (fresh) {
            step = Step.ASK
            error = ""
            packed = null
        }
        unseen = false
        open = true
        return fresh
    }

    fun close() {
        open = false
    }

    fun start(): Boolean {
        if (step == Step.PACKING) return false
        step = Step.PACKING
        error = ""
        packed = null
        return true
    }

    /** True when the dialog is closed, so the player has to be told in another way. */
    fun finish(result: DiagnosticBundle.Packed?): Boolean {
        packed = result
        if (result != null) step = Step.DONE else failed("没有导出成功，请检查手机存储空间后重试。")
        unseen = !open
        return unseen
    }

    /** Back to the question, saying why. */
    fun failed(why: String) {
        step = Step.ASK
        error = why
    }
}
