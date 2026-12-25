package app.vega.browser.handoff

import android.content.Context
import android.content.Intent
import android.widget.Toast
import app.vega.browser.player.PlayerActivity
import app.vega.browser.stream.PlaybackRequest
import app.vega.browser.stream.StreamSniffer

/** Turns a chip activation, or a Play on a downloaded video, into a launched PlayerActivity. */
class HandoffController(
    private val context: Context,
    private val sniffer: StreamSniffer,
    /** Run just before the player opens: the page must stop playing its own copy. */
    private val onPlayStarted: () -> Unit = {}
) {
    fun play() {
        sniffer.bestRequest()?.let(::play)
            ?: Toast.makeText(context, "No stream detected yet", Toast.LENGTH_SHORT).show()
    }

    fun play(request: PlaybackRequest) {
        onPlayStarted()
        context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_REQUEST, request.toJson())
        )
    }
}
