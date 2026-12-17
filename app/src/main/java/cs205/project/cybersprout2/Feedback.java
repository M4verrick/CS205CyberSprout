package cs205.project.cybersprout2;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import cs205.project.cybersprout2.logic.PlantGame.Event;

/**
 * Music, sound effects and vibration for one GameActivity. Call only on the UI thread.
 * Respects the Sound and Vibration settings and gives up the music when another
 * app takes audio focus (a call, a podcast).
 */
final class Feedback implements AudioManager.OnAudioFocusChangeListener {
    private final Context context;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
    private final SoundPool sounds = new SoundPool.Builder()
            .setMaxStreams(4).setAudioAttributes(attributes).build();
    private final int stageUp;
    private final int stageDown;
    private final int warning;
    private final int thunder;
    private final int win;
    private final int lose;
    private final AudioManager audioManager;
    private final AudioFocusRequest focusRequest;
    private final Vibrator vibrator;
    private MediaPlayer music;

    Feedback(Context context) {
        this.context = context;
        stageUp = sounds.load(context, R.raw.sfx_stage_up, 1);
        stageDown = sounds.load(context, R.raw.sfx_stage_down, 1);
        warning = sounds.load(context, R.raw.sfx_warning, 1);
        thunder = sounds.load(context, R.raw.sfx_thunder, 1);
        win = sounds.load(context, R.raw.sfx_win, 1);
        lose = sounds.load(context, R.raw.sfx_lose, 1);
        audioManager = context.getSystemService(AudioManager.class);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(this).build();
        VibratorManager vm = context.getSystemService(VibratorManager.class);
        vibrator = vm == null ? null : vm.getDefaultVibrator();
    }

    /** Start or continue the music if sound is on. */
    void startMusic() {
        if (!Prefs.sound(context)) return;
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        if (music == null) {
            music = MediaPlayer.create(context, R.raw.music, attributes,
                    audioManager.generateAudioSessionId());
            if (music == null) return; // the device could not open the file; play silently
            music.setLooping(true);
            music.setVolume(0.4f, 0.4f);
        }
        music.start();
    }

    void pauseMusic() {
        if (music != null && music.isPlaying()) music.pause();
        audioManager.abandonAudioFocusRequest(focusRequest);
    }

    void release() {
        pauseMusic();
        if (music != null) {
            music.release();
            music = null;
        }
        sounds.release();
    }

    @Override
    public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (music != null && music.isPlaying()) music.pause();
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && music != null && Prefs.sound(context)) {
            music.start();
        }
    }

    void onEvent(Event e) {
        switch (e) {
            case STAGE_UP:
                play(stageUp);
                vibrate(new long[]{0, 40});
                break;
            case STAGE_DOWN:
                play(stageDown);
                vibrate(new long[]{0, 120});
                break;
            case WEATHER_WARNING:
                play(warning);
                vibrate(new long[]{0, 60, 80, 60});
                break;
            case STORM_START:
                play(thunder);
                break;
            case WON:
                play(win);
                vibrate(new long[]{0, 50, 60, 50, 60, 150});
                break;
            case LOST:
                play(lose);
                vibrate(new long[]{0, 300});
                break;
            default:
                break;
        }
    }

    private void play(int id) {
        if (Prefs.sound(context)) sounds.play(id, 0.8f, 0.8f, 1, 0, 1f);
    }

    private void vibrate(long[] pattern) {
        if (vibrator != null && vibrator.hasVibrator() && Prefs.vibration(context)) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
        }
    }
}
