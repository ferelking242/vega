package app.vega.browser.player

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.ImageView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.media3.ui.TrackSelectionDialogBuilder
import app.vega.browser.R
import app.vega.browser.data.JsonSettingsStore
import app.vega.browser.data.PlayerResize
import app.vega.browser.data.SettingsJson
import app.vega.browser.data.SettingsRepository
import app.vega.browser.data.SubtitleScale
import app.vega.browser.home.ActionDialog
import app.vega.browser.stream.MediaMimeType
import app.vega.browser.stream.PlaybackRequest
import java.io.File

@OptIn(UnstableApi::class)
class PlayerActivity : Activity() {

    private var player: ExoPlayer? = null
    private var subtitleController: SubtitleSyncController? = null
    private var playerView: PlayerView? = null

    /** Whether this stream brought side-loaded subtitles, so the delay rows have a target. */
    private var hasSubtitles = false
    private var streamUrl: String? = null

    /** The subtitle delay on screen, so a press on the label can put it back to zero. */
    private var subtitleOffsetMs = 0L

    // Shared with the browser's store. Read when a stream's tracks arrive, and written by the
    // player's own settings dialog, so a change there survives the next stream.
    private val settings: SettingsRepository by lazy { JsonSettingsStore(File(filesDir, "settings.json")) }

    // Display-mode matching. The matcher runs once per stream (this activity is one stream);
    // the window's own preference before that is what onStop puts back, and onStart re-asks.
    private var displayModeMatched = false
    private var originalModeId = 0
    private var requestedModeId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.player_activity)
        val playerView = findViewById<PlayerView>(R.id.playerView)
        this.playerView = playerView

        val json = intent.getStringExtra(EXTRA_REQUEST) ?: run { finish(); return }
        val request = PlaybackRequest.fromJson(json)
        hasSubtitles = request.subtitles.isNotEmpty()
        streamUrl = request.url

        val trackSelector = DefaultTrackSelector(this)
        // DefaultMediaSourceFactory builds the source the request's MIME type asks for — HLS for
        // an .m3u8, DASH for an .mpd, progressive for a plain file. The player carries
        // no text track — side-loaded subtitles are rendered by SubtitleSyncController, not merged here.
        // Cookie is re-resolved per request host (via CookieManager) instead of being sent
        // blanket on every request: a session cookie scoped to the stream host must never
        // ride along to a different CDN/key/redirect host (cross-host session-cookie leak).
        val baseHeaders = request.headers.filterKeys { !it.equals("Cookie", ignoreCase = true) }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(baseHeaders)
            .setAllowCrossProtocolRedirects(true)
        val cookieManager = CookieManager.getInstance()
        val dataSourceFactory = ResolvingDataSource.Factory(httpFactory) { dataSpec ->
            val cookie = cookieManager.getCookie(dataSpec.uri.toString())
            if (cookie.isNullOrEmpty()) dataSpec
            else dataSpec.withAdditionalHeaders(mapOf("Cookie" to cookie))
        }
        // A finished download plays from its content:// or file:// URI, which only DefaultDataSource
        // opens. A web stream keeps the http-only factory: DefaultDataSource would also follow a
        // file:, content: or asset: URI that a hostile manifest lists, and read local data.
        val scheme = Uri.parse(request.url).scheme?.lowercase()
        val sourceFactory: DataSource.Factory =
            if (scheme == "content" || scheme == "file") {
                DefaultDataSource.Factory(this, dataSourceFactory)
            } else {
                dataSourceFactory
            }
        val exo = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(sourceFactory))
            .build()
        player = exo
        playerView.player = exo

        // Replace the built-in control-bar gear's menu with ours, so video Quality sits
        // alongside Audio and Speed in the same gear. Re-applied whenever the controls
        // re-appear (the player can reset its own listeners).
        // Subtitle on/off and track choice are NOT done via media3's CC button: with no player
        // text track, media3 keeps re-disabling/greying it (its updateAll() wins the ordering),
        // so it stays hidden (show_subtitle_button=false) and both live in the gear's menu.
        val installControls = {
            playerView.findViewById<View?>(androidx.media3.ui.R.id.exo_settings)?.apply {
                (this as? ImageView)?.setImageResource(R.drawable.broken_setting_2)
                setOnClickListener { player?.let { showSettings(it) } }
            }
        }
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { installControls() }
        )
        playerView.post { installControls() }
        applyPlayerPreferences()

        // Pick up where this stream was left (BACK to the browser, then Play synced). With nothing
        // saved, no start position at all: an explicit 0 would pin a live stream to the start of
        // its window instead of the live edge.
        val startMs = resumePositions.startFor(request.url)
        if (startMs > 0) exo.setMediaItem(buildMediaItem(request), startMs)
        else exo.setMediaItem(buildMediaItem(request))
        originalModeId = window.attributes.preferredDisplayModeId
        exo.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                matchDisplayMode(settle = false)
            }

            // First decoded frame: the last chance for a frame rate, so settle with what we have.
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                matchDisplayMode(settle = true)
            }

            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@PlayerActivity, "Stream error — back to web player", Toast.LENGTH_LONG).show()
                finish()
            }

            // Played to the end: the next open starts over.
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) resumePositions.clear(request.url)
            }

            // TV ignores D-pad/touch during playback, so without this the system
            // sleep timeout fires mid-movie. Hold the wake lock only while actually
            // playing — a paused stream should still let the screen sleep.
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        })
        exo.prepare()
        val subtitleView = playerView.findViewById<SubtitleView>(androidx.media3.ui.R.id.exo_subtitles)
        // The delay lives in the gear's menu, not in a capsule over the picture: a strip in the
        // corner of the film was in the way of the film.
        val controller = SubtitleSyncController(exo, subtitleView, request.subtitles, request.headers) { off ->
            subtitleOffsetMs = off
        }
        subtitleController = controller
        controller.start(autoShow = settings.get().subtitlesEnabled)
        exo.playWhenReady = true
    }

    /**
     * Ask the display for the mode that fits the stream (DisplayModeMatcher decides), once its
     * video tracks are known. All the selected renditions are passed in, not just the one
     * playing: adaptive HLS starts on a small variant and climbs. A manifest without FRAME-RATE
     * leaves the tracks' rate unknown, so with rate matching on that waits for the decoder's
     * format at the first frame ([settle]) rather than giving up early. `preferredDisplayModeId` is
     * API 23 and switches resolution too, unlike media3's frame-rate strategy (seamless only,
     * API 30+). Most TVs blank for a moment on a switch, which is why both toggles are opt-in.
     */
    private fun matchDisplayMode(settle: Boolean) {
        if (displayModeMatched) return
        val p = player ?: return
        val formats = p.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) } }
        val renditions = (formats + listOfNotNull(p.videoFormat))
            .map { DisplayModeMatcher.Video(it.width, it.height, it.frameRate) }
        val video = DisplayModeMatcher.target(renditions) ?: return
        val s = settings.get()
        if (!settle && s.matchFrameRate && video.fps == null) return
        displayModeMatched = true
        if (!s.matchFrameRate && !s.matchResolution) return

        @Suppress("DEPRECATION") // Activity.display is API 30; minSdk is 23
        val display = windowManager.defaultDisplay
        val modes = display.supportedModes.map { it.toMatcherMode() }
        val current = display.mode.toMatcherMode()
        val id = DisplayModeMatcher.pick(
            modes, current, video.fps, video.width, video.height, s.matchFrameRate, s.matchResolution
        )
        Log.d(TAG, "display modes=$modes current=$current video=$video -> ${id ?: "keep"}")
        if (id == null) return
        requestedModeId = id
        setPreferredDisplayMode(id)
    }

    private fun android.view.Display.Mode.toMatcherMode() =
        DisplayModeMatcher.Mode(modeId, physicalWidth, physicalHeight, refreshRate)

    private fun setPreferredDisplayMode(id: Int) {
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId == id) return
        attrs.preferredDisplayModeId = id
        window.attributes = attrs
    }

    /**
     * The player's own settings: tracks first, then how the picture and the subtitles look.
     * Every row carries a Broken icon and its current value, and every change applies to the
     * stream on screen — no restart, and nothing to remember for the next one.
     */
    private fun showSettings(p: ExoPlayer) {
        val s = settings.get()
        ActionDialog.show(
            this,
            R.string.player_settings,
            listOf(
                ActionDialog.Action(R.string.track_video, R.drawable.broken_status_up) {
                    TrackSelectionDialogBuilder(this, getString(R.string.track_video), p, C.TRACK_TYPE_VIDEO)
                        .build().show()
                },
                ActionDialog.Action(R.string.track_audio, R.drawable.broken_volume_high) {
                    TrackSelectionDialogBuilder(this, getString(R.string.track_audio), p, C.TRACK_TYPE_AUDIO)
                        .build().show()
                },
                ActionDialog.Action(
                    R.string.subtitles,
                    R.drawable.broken_subtitle,
                    getString(if (s.subtitlesEnabled) R.string.on else R.string.off)
                ) {
                    settings.update(settings.get().copy(subtitlesEnabled = !s.subtitlesEnabled))
                    applySubtitles()
                    showSettings(p)
                },
                ActionDialog.Action(
                    R.string.track_subtitles,
                    R.drawable.broken_text,
                    subtitleSummary()
                ) {
                    showSubtitlePicker()
                },
                ActionDialog.Action(R.string.speed, R.drawable.broken_speedometer, "${p.playbackParameters.speed}x") {
                    showSpeed(p)
                },
                ActionDialog.Action(R.string.resize_mode, R.drawable.broken_maximize, resizeLabel(s.playerResize)) {
                    pickResize()
                },
                ActionDialog.Action(R.string.subtitle_size, R.drawable.broken_text, subtitleScaleLabel(s.subtitleScale)) {
                    pickSubtitleScale()
                },
                ActionDialog.Action(
                    R.string.subtitle_background,
                    R.drawable.broken_picture_frame,
                    getString(if (s.subtitleBackground) R.string.on else R.string.off)
                ) {
                    settings.update(settings.get().copy(subtitleBackground = !s.subtitleBackground))
                    applySubtitleStyle()
                    showSettings(p)
                },
                *delayActions(p),
                ActionDialog.Action(
                    R.string.seek_step,
                    R.drawable.broken_timer,
                    getString(R.string.seek_step_value, s.seekStepSeconds)
                ) {
                    cycleSeekStep()
                }
            )
        )
    }

    private fun subtitleSummary(): String {
        val c = subtitleController ?: return getString(R.string.subtitle_off)
        val selected = c.selected()
        return if (selected < 0) getString(R.string.subtitle_off) else c.trackLabels()[selected]
    }

    private fun pickResize() {
        val options = PlayerResize.values().toList()
        val labels = options.map { resizeLabel(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.resize_mode)
            .setSingleChoiceItems(labels, options.indexOf(settings.get().playerResize)) { dialog, which ->
                settings.update(settings.get().copy(playerResize = options[which]))
                applyResizeMode()
                dialog.dismiss()
            }
            .show()
    }

    private fun pickSubtitleScale() {
        val options = SubtitleScale.values().toList()
        val labels = options.map { subtitleScaleLabel(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.subtitle_size)
            .setSingleChoiceItems(labels, options.indexOf(settings.get().subtitleScale)) { dialog, which ->
                settings.update(settings.get().copy(subtitleScale = options[which]))
                applySubtitleStyle()
                dialog.dismiss()
            }
            .show()
    }

    /** One press each time, doubling: 30, then 60, then 120, then back to 30. */
    private fun cycleSeekStep() {
        val steps = SettingsJson.SEEK_STEPS
        val current = settings.get().seekStepSeconds
        val next = steps[(steps.indexOf(current).coerceAtLeast(0) + 1) % steps.size]
        settings.update(settings.get().copy(seekStepSeconds = next))
        applySeekStep()
        player?.let { showSettings(it) }
    }

    /** The Subtitles switch: no cue is rendered and the sync box goes away when it is off. */
    private fun applySubtitles() {
        val c = subtitleController ?: return
        val on = settings.get().subtitlesEnabled
        if (on) {
            if (c.selected() < 0 && c.trackLabels().isNotEmpty()) c.select(0)
        } else {
            c.select(-1)
        }
    }

    private fun resizeLabel(mode: PlayerResize): String = getString(
        when (mode) {
            PlayerResize.FIT -> R.string.resize_fit
            PlayerResize.FILL -> R.string.resize_fill
            PlayerResize.ZOOM -> R.string.resize_zoom
            PlayerResize.STRETCH -> R.string.resize_stretch
        }
    )

    private fun subtitleScaleLabel(scale: SubtitleScale): String = getString(
        when (scale) {
            SubtitleScale.SMALL -> R.string.subtitle_size_small
            SubtitleScale.NORMAL -> R.string.subtitle_size_normal
            SubtitleScale.LARGE -> R.string.subtitle_size_large
            SubtitleScale.HUGE -> R.string.subtitle_size_huge
        }
    )

    /** Everything the player remembers between streams: fit, subtitle look, skip step. */
    private fun applyPlayerPreferences() {
        applyResizeMode()
        applySubtitleStyle()
        applySeekStep()
    }

    private fun applyResizeMode() {
        playerView?.resizeMode = when (settings.get().playerResize) {
            PlayerResize.FIT -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            PlayerResize.FILL -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
            PlayerResize.ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PlayerResize.STRETCH -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
    }

    /**
     * Subtitles in the TV idiom: white text with a black outline, on a translucent plate when
     * the user wants one, at the size the setting asks for.
     */
    private fun applySubtitleStyle() {
        val view = playerView?.findViewById<SubtitleView>(androidx.media3.ui.R.id.exo_subtitles) ?: return
        val s = settings.get()
        val plate = if (s.subtitleBackground) Color.argb(0xB0, 0, 0, 0) else Color.TRANSPARENT
        view.setStyle(
            CaptionStyleCompat(
                Color.WHITE,
                plate,
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                null
            )
        )
        view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.subtitleScale.fraction)
        view.setBottomPaddingFraction(SUBTITLE_BOTTOM_PADDING)
    }

    /**
     * The controller's rewind/forward buttons skip what the setting says. media3 1.10 has no
     * setter for its increments, so the two buttons get our own click handlers and the Broken
     * glyph that matches the step (5s and 10s exist in the font; longer steps keep the 10s one).
     */
    private fun applySeekStep() {
        val view = playerView ?: return
        val seconds = settings.get().seekStepSeconds
        val ms = seconds * 1000L
        val backIcon = R.drawable.broken_backward_10_seconds
        val forwardIcon = R.drawable.broken_forward_10_seconds
        view.findViewById<View?>(androidx.media3.ui.R.id.exo_rew)?.apply {
            (this as? ImageView)?.setImageResource(backIcon)
            contentDescription = getString(R.string.seek_back_by, seconds)
            setOnClickListener { player?.let { p -> p.seekTo((p.currentPosition - ms).coerceAtLeast(0L)) } }
        }
        view.findViewById<View?>(androidx.media3.ui.R.id.exo_ffwd)?.apply {
            (this as? ImageView)?.setImageResource(forwardIcon)
            contentDescription = getString(R.string.seek_forward_by, seconds)
            setOnClickListener { player?.let { p -> p.seekTo(p.currentPosition + ms) } }
        }
    }

    private fun showSubtitlePicker() {
        val c = subtitleController ?: return
        val labels = (listOf(getString(R.string.subtitle_off)) + c.trackLabels()).toTypedArray()
        // Single-choice: the showing track (or Off) carries the checked dot and takes first focus.
        AlertDialog.Builder(this)
            .setTitle(R.string.track_subtitles)
            .setSingleChoiceItems(labels, c.selected() + 1) { dialog, which ->
                c.select(which - 1) // entry 0 = Off -> index -1
                // The picker is also the switch: choosing Off turns subtitles off, choosing a
                // track turns them on, so the next stream starts the way this one ended.
                settings.update(settings.get().copy(subtitlesEnabled = which > 0))
                dialog.dismiss()
            }
            .show()
    }

    /** Earlier, later, and the value itself as a reset; only when the stream has subtitles. */
    private fun delayActions(p: ExoPlayer): Array<ActionDialog.Action> {
        if (!hasSubtitles) return emptyArray()
        return arrayOf(
            ActionDialog.Action(R.string.sub_sync_earlier, R.drawable.broken_arrow_left_2) {
                subtitleController?.adjust(-STEP_MS)
                showSettings(p)
            },
            ActionDialog.Action(R.string.sub_sync_later, R.drawable.broken_arrow_right_2) {
                subtitleController?.adjust(STEP_MS)
                showSettings(p)
            },
            ActionDialog.Action(
                R.string.sub_sync_label,
                R.drawable.broken_timer,
                getString(R.string.sub_sync_value, subtitleOffsetMs / 1000.0)
            ) {
                subtitleController?.adjust(-subtitleOffsetMs)
                showSettings(p)
            }
        )
    }

    private fun showSpeed(p: ExoPlayer) {
        val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val labels = speeds.map { "${it}x" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.speed)
            .setSingleChoiceItems(labels, speeds.indexOfFirst { it == p.playbackParameters.speed }) { dialog, w ->
                p.setPlaybackSpeed(speeds[w])
                dialog.dismiss()
            }
            .show()
    }

    private fun buildMediaItem(request: PlaybackRequest): MediaItem =
        MediaItem.Builder()
            .setUri(request.url)
            // Null for a progressive file: the factory reads the container itself, and a query
            // string can hide the extension it would otherwise guess a manifest from.
            .setMimeType(MediaMimeType.of(request.url))
            .build()

    override fun onStart() {
        super.onStart()
        subtitleController?.resume()
        if (requestedModeId != 0) setPreferredDisplayMode(requestedModeId)
    }

    // media3's PlayerView does not consume BACK, so the press that was meant to dismiss the
    // controls would close the player. Hide them first; exit only when they are already hidden.
    // The settings and subtitle dialogs take BACK themselves and never get here.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        val view = playerView
        if (view != null && view.isControllerFullyVisible) {
            view.hideController()
            return
        }
        super.onBackPressed()
    }

    override fun onStop() {
        savePosition()
        super.onStop()
        setPreferredDisplayMode(originalModeId)
        player?.playWhenReady = false
        subtitleController?.stop()
    }

    private fun savePosition() {
        val p = player ?: return
        val url = streamUrl ?: return
        // No timeline yet (left while still loading, or failed before it loaded): nothing is
        // known about this stream, so keep whatever was saved rather than forget it.
        if (p.duration == C.TIME_UNSET) return
        resumePositions.record(url, p.currentPosition, p.duration, p.isCurrentMediaItemLive)
    }

    override fun onDestroy() {
        super.onDestroy()
        setPreferredDisplayMode(originalModeId)
        subtitleController?.stop()
        subtitleController = null
        player?.release()
        player = null
        playerView = null
    }

    companion object {
        const val EXTRA_REQUEST = "vega.request"
        private const val STEP_MS = 500L

        /** Keeps the subtitles clear of the control bar. */
        private const val SUBTITLE_BOTTOM_PADDING = 0.12f
        private const val TAG = "PlayerActivity"

        // Process-wide, so it outlives each PlayerActivity: BACK finishes the player, and the
        // next Play synced starts a new one.
        private val resumePositions = ResumePositions()
    }
}
