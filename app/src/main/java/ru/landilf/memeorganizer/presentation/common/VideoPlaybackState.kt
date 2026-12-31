package ru.landilf.memeorganizer.presentation.common

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class VideoPlaybackState {
    var started by mutableStateOf(false)
        private set

    var playing by mutableStateOf(false)
        private set

    val seek = VideoSeekController()
    private var view: VideoView? = null
    private var player: MediaPlayer? = null

    fun attach(video: VideoView, uri: Uri, onCompletion: () -> Unit) {
        view = video
        video.setOnPreparedListener { prepared ->
            if (view !== video) return@setOnPreparedListener
            player = prepared
            seek.prepare(prepared.duration) {
                prepared.seekTo(it.toLong(), MediaPlayer.SEEK_CLOSEST)
            }
            prepared.setOnSeekCompleteListener { if (player === it) seek.complete() }
            video.start()
            playing = true
        }
        video.setOnCompletionListener {
            if (view === video && player === it) {
                playing = false
                seek.refresh { seek.duration }
                onCompletion()
            }
        }
        video.setVideoURI(uri)
    }

    fun release(video: VideoView) {
        if (view === video) {
            view = null
            player = null
            seek.reset()
            playing = false
        }
        video.stopPlayback()
    }

    fun deactivate() {
        started = false
        playing = false
        seek.reset()
    }

    fun togglePlayback() {
        if (!started) {
            started = true
            return
        }
        val video = view ?: return
        if (video.isPlaying) {
            video.pause()
            playing = false
        } else {
            video.start()
            playing = true
        }
    }

    fun refresh() {
        view?.let { video -> seek.refresh { video.currentPosition } }
    }

    fun skip(forward: Boolean) {
        view?.let { video -> seek.skip(forward) { video.currentPosition } }
    }
}
