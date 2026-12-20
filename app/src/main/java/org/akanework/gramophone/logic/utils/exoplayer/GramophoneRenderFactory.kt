package org.akanework.gramophone.logic.utils.exoplayer

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import org.akanework.gramophone.logic.utils.MediaRoutes
import org.akanework.gramophone.logic.utils.MonoAudioProcessor
import org.akanework.gramophone.logic.utils.PostAmpAudioSink
import org.akanework.gramophone.logic.utils.ReplayGainAudioProcessor
import org.nift4.alacdecoder.AlacRenderer

class GramophoneRenderFactory(
    context: Context,
    private val rgAp: ReplayGainAudioProcessor,
    private val monoAp: MonoAudioProcessor,
    private val configurationListener: (Format?) -> Unit,
    private val audioSinkListener: (DefaultAudioSink) -> Unit,
    private val disableGaplessOffload: Boolean
) :
    DefaultRenderersFactory(context) {
    private val sonicAp = SonicAudioProcessor()
    private val silenceAp = SilenceSkippingAudioProcessor()
    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>
    ) {
        // empty
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: @ExtensionRendererMode Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: java.util.ArrayList<Renderer>
    ) {
        out.add(AlacRenderer(eventHandler, eventListener, audioSink))
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out
        )
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: java.util.ArrayList<Renderer>
    ) {
        // empty
    }

    override fun buildImageRenderers(context: Context, out: java.util.ArrayList<Renderer>) {
        // empty
    }

    override fun buildCameraMotionRenderers(
        context: Context,
        extensionRendererMode: Int,
        out: java.util.ArrayList<Renderer>
    ) {
        // empty
    }

    override fun buildAudioSink(
        context: Context,
        pcmEncodingRestrictionLifted: Boolean,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val builder = DefaultAudioSink.Builder(context)
        builder.setPcmEncodingRestrictionLifted(true)
        @Suppress("deprecation")
        builder.setEnableFloatOutput(true)
        builder.setAudioTrackBufferSizeProvider(
            DefaultAudioTrackBufferSizeProvider.Builder()
                .setPcmBufferMultiplicationFactor(4)
                .build()
        )
        builder.setAudioProcessorChain(object : AudioProcessorChain {
            override fun getAudioProcessors(inputFormat: Format): Array<out AudioProcessor> {
                rgAp.setRootFormat(inputFormat)
                return arrayOf(silenceAp, sonicAp, monoAp, rgAp)
            }

            override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
                sonicAp.setSpeed(playbackParameters.speed)
                sonicAp.setPitch(playbackParameters.pitch)
                return playbackParameters
            }

            override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
                silenceAp.setEnabled(skipSilenceEnabled)
                return skipSilenceEnabled
            }

            override fun getMediaDuration(playoutDuration: Long): Long {
                return if (sonicAp.isActive) sonicAp.getMediaDuration(playoutDuration) else playoutDuration
            }

            override fun getSkippedOutputFrameCount(): Long {
                return silenceAp.skippedFrames
            }
        })

        builder.setAudioOffloadSupportProvider(
            MyAudioOffloadSupportProvider(context, DefaultAudioOffloadSupportProvider(context), rgAp, monoAp, sonicAp, silenceAp, disableGaplessOffload)
        )

        var postAmpAudioSink: PostAmpAudioSink? = null
        val root = builder.setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setCanReuse { postAmpAudioSink!!.canReuse() }.build()
        audioSinkListener(root)
        postAmpAudioSink = PostAmpAudioSink(root, rgAp, context)
        return MyForwardingAudioSink(postAmpAudioSink)
    }

    inner class MyForwardingAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
        override fun configure(
            inputFormat: Format,
            specifiedBufferSize: Int,
            outputChannels: IntArray?
        ) {
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            configurationListener(inputFormat)
        }

        override fun reset() {
            super.reset()
            configurationListener(null)
        }

        override fun release() {
            super.release()
            configurationListener(null)
        }
    }

    class MyAudioOffloadSupportProvider(
        private val context: Context,
        private val default: DefaultAudioOffloadSupportProvider,
        private val rgAp: ReplayGainAudioProcessor,
        private val monoAp: MonoAudioProcessor,
        private val sonicAp: SonicAudioProcessor,
        private val silenceAp: SilenceSkippingAudioProcessor,
        private val disableGaplessOffload: Boolean
    ) : DefaultAudioSink.AudioOffloadSupportProvider by default {

        private fun isBluetoothDeviceType(type: Int): Boolean {
            return when (type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    } else false
                }
            }
        }

        private fun isBluetoothActive(): Boolean {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            try {
                val selectedDevice = MediaRoutes.getSelectedAudioDevice(context)
                if (selectedDevice != null && isBluetoothDeviceType(selectedDevice.type)) {
                    return true
                }
            } catch (t: Throwable) {
                // Ignore and fall back to audioManager checks
            }

            @Suppress("DEPRECATION")
            if (audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn) {
                return true
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevice = audioManager.communicationDevice
                if (commDevice != null && isBluetoothDeviceType(commDevice.type)) {
                    return true
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                for (device in devices) {
                    if (isBluetoothDeviceType(device.type)) {
                        return true
                    }
                }
            }

            return false
        }

        private fun isSoftwareAudioProcessorActive(): Boolean {
            return monoAp.isMonoEnabled ||
                rgAp.mode != org.akanework.gramophone.logic.utils.ReplayGainUtil.Mode.None ||
                sonicAp.isActive ||
                silenceAp.isActive
        }

        override fun getAudioOffloadSupport(
            format: Format,
            audioAttributes: AudioAttributes
        ): AudioOffloadSupport {
            if (!org.akanework.gramophone.logic.utils.Flags.OFFLOAD) {
                return AudioOffloadSupport.DEFAULT_UNSUPPORTED
            }

            if (isBluetoothActive()) {
                android.util.Log.i(
                    "GramophoneOffload",
                    "Bluetooth route active, disabling compressed offload (falling back to hardware MediaCodec + PCM mixer)"
                )
                return AudioOffloadSupport.DEFAULT_UNSUPPORTED
            }

            if (isSoftwareAudioProcessorActive()) {
                android.util.Log.i(
                    "GramophoneOffload",
                    "Software AudioProcessor active (mono=${monoAp.isMonoEnabled}, rgMode=${rgAp.mode}), disabling offload"
                )
                return AudioOffloadSupport.DEFAULT_UNSUPPORTED
            }

            val defaultResult = default.getAudioOffloadSupport(format, audioAttributes)
            android.util.Log.i(
                "GramophoneOffload",
                "getAudioOffloadSupport: mime=${format.sampleMimeType}, rate=${format.sampleRate}, channels=${format.channelCount}, supported=${defaultResult.isFormatSupported}, gapless=${defaultResult.isGaplessSupported}"
            )
            val audioOffloadSupport = AudioOffloadSupport.Builder()
            return audioOffloadSupport
                .setIsFormatSupported(defaultResult.isFormatSupported)
                .setIsGaplessSupported(defaultResult.isGaplessSupported && !disableGaplessOffload)
                .setIsSpeedChangeSupported(defaultResult.isSpeedChangeSupported)
                .build()
        }
    }
}
