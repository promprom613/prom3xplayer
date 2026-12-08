package org.akanework.gramophone.logic

/** Current lyric line, handed from the player to the floating popup of the songs list. */
object P3xLyricBus {
    var line: String = ""
        private set
    var hostOn: Boolean = false
        private set
    var onChange: (() -> Unit)? = null

    fun publish(t: String) {
        if (t == line) return
        line = t
        onChange?.invoke()
    }

    fun host(on: Boolean) {
        if (hostOn == on) return
        hostOn = on
        onChange?.invoke()
    }
}
