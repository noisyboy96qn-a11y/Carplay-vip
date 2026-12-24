package com.ltdat.ytcar.geckoviewpoc.car;

import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.google.android.apps.auto.sdk.CarActivity;
import com.ltdat.ytcar.geckoviewpoc.MainActivity;

import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.MediaSession;

/**
 * Minimal Android Auto projection smoke test. It intentionally exercises only
 * GeckoView + the existing uBlock Origin profile; it does not pretend to be a
 * port of the original PlayerScreen browser chrome.
 */
public final class GeckoCarActivity extends CarActivity {
    private static final String TAG = "GeckoCarActivity";
    private static final String START_URL = "https://m.youtube.com/";
    private static final String PREFS_NAME = "geckoview_poc";
    private static final String PREF_UBLOCK_VERSION = "ublock_installed_version";
    private static final String UBLOCK_VERSION = "1.78.2";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile GeckoCarActivity currentActivity;

    private GeckoSession session;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private MediaSession activeMediaSession;
    private TextView audioStatusView;
    private String audioSessionType = "auto";
    private int requestedFocusGain;
    private boolean hasAudioFocus;
    private boolean playbackActive;
    private boolean focusInterrupted;
    private boolean resumeAfterFocusGain;
    private boolean focusDucked;
    private boolean destroyed;

    private final AudioManager.OnAudioFocusChangeListener audioFocusChangeListener =
            focusChange -> mainHandler.post(() -> handleAudioFocusChange(focusChange));

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        currentActivity = this;

        GeckoRuntime runtime = MainActivity.getOrCreateRuntime(this);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        FrameLayout root = new FrameLayout(this);
        GeckoView geckoView = new GeckoView(this);
        root.addView(geckoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Small diagnostic label so an AA test can distinguish focus denial
        // from a decoder/output-route problem without attaching Logcat.
        audioStatusView = new TextView(this);
        audioStatusView.setText("Audio focus: waiting for YouTube");
        audioStatusView.setTextSize(11);
        audioStatusView.setPadding(10, 6, 10, 6);
        audioStatusView.setTextColor(0xFFFFFFFF);
        audioStatusView.setBackgroundColor(0xB0202020);
        FrameLayout.LayoutParams audioStatusParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(audioStatusView, audioStatusParams);

        String installedVersion = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(PREF_UBLOCK_VERSION, "");
        if (!UBLOCK_VERSION.equals(installedVersion)) {
            TextView notice = new TextView(this);
            notice.setText("Mở ứng dụng GeckoView POC trên điện thoại và cài uBlock Origin trước khi thử trên xe.");
            notice.setTextSize(12);
            notice.setPadding(12, 8, 12, 8);
            notice.setBackgroundColor(0xDD202020);
            notice.setTextColor(0xFFFFFFFF);
            FrameLayout.LayoutParams noticeParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP);
            root.addView(notice, noticeParams);
        }

        setContentView(root);

        // The audio-session preference must be applied before opening the
        // GeckoSession or GeckoView will keep its legacy focus behavior.
        MainActivity.enableAudioSessionFocusBridge().accept(
                ignored -> mainHandler.post(() -> openYouTubeSession(runtime, geckoView)),
                error -> {
                    Log.e(TAG, "Could not enable GeckoView audio-session preference", error);
                    // Continue with the explicit onPlay() focus request below.
                    mainHandler.post(() -> openYouTubeSession(runtime, geckoView));
                }
        );
    }

    private void openYouTubeSession(GeckoRuntime runtime, GeckoView geckoView) {
        if (destroyed || session != null) {
            return;
        }

        session = new GeckoSession();
        session.setContentDelegate(new GeckoSession.ContentDelegate() {});
        session.setMediaSessionDelegate(new MediaSession.Delegate() {
            @Override
            public void onActivated(GeckoSession geckoSession, MediaSession mediaSession) {
                activeMediaSession = mediaSession;
                Log.i(TAG, "Gecko media session activated");
            }

            @Override
            public void onAudioSessionTypeChanged(
                    GeckoSession geckoSession,
                    MediaSession mediaSession,
                    String type) {
                activeMediaSession = mediaSession;
                audioSessionType = type == null ? "auto" : type;
                Log.i(TAG, "Web audio-session type changed: " + audioSessionType);
                // GeckoView reports the W3C audio-session type before or as
                // playback starts. Request matching platform focus at this point.
                requestAudioFocus(audioSessionType);
            }

            @Override
            public void onPlay(GeckoSession geckoSession, MediaSession mediaSession) {
                activeMediaSession = mediaSession;
                playbackActive = true;
                Log.i(TAG, "Web media playback started; requesting focus and publishing system session");
                GeckoPlaybackService.publishPlaybackState(
                        GeckoCarActivity.this, GeckoPlaybackService.STATE_PLAYING);
                requestAudioFocus(audioSessionType);
            }

            @Override
            public void onPause(GeckoSession geckoSession, MediaSession mediaSession) {
                playbackActive = false;
                GeckoPlaybackService.publishPlaybackState(
                        GeckoCarActivity.this, GeckoPlaybackService.STATE_PAUSED);
                if (!focusInterrupted) {
                    resumeAfterFocusGain = false;
                    abandonAudioFocus();
                }
            }

            @Override
            public void onStop(GeckoSession geckoSession, MediaSession mediaSession) {
                playbackActive = false;
                focusInterrupted = false;
                resumeAfterFocusGain = false;
                focusDucked = false;
                GeckoPlaybackService.publishPlaybackState(
                        GeckoCarActivity.this, GeckoPlaybackService.STATE_STOPPED);
                abandonAudioFocus();
            }

            @Override
            public void onDeactivated(GeckoSession geckoSession, MediaSession mediaSession) {
                if (activeMediaSession == mediaSession && !playbackActive) {
                    activeMediaSession = null;
                    abandonAudioFocus();
                }
            }
        });
        session.open(runtime);
        geckoView.setSession(session);
        session.loadUri(START_URL);
    }

    private int focusGainForType(String type) {
        if ("ambient".equals(type)) {
            return 0; // Ambient audio is allowed to mix without taking focus.
        }
        if ("transient".equals(type)) {
            return AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK;
        }
        if ("transient-solo".equals(type)) {
            return AudioManager.AUDIOFOCUS_GAIN_TRANSIENT;
        }
        // YouTube video/audio playback should hold normal media focus.
        return AudioManager.AUDIOFOCUS_GAIN;
    }

    private void requestAudioFocus(String type) {
        if (audioManager == null) {
            Log.e(TAG, "AudioManager is unavailable");
            return;
        }

        int focusGain = focusGainForType(type);
        if (focusGain == 0) {
            abandonAudioFocus();
            return;
        }

        if (hasAudioFocus && audioFocusRequest != null && requestedFocusGain == focusGain) {
            return;
        }

        abandonAudioFocus();

        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build();

        audioFocusRequest = new AudioFocusRequest.Builder(focusGain)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .build();

        int result = audioManager.requestAudioFocus(audioFocusRequest);
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        requestedFocusGain = hasAudioFocus ? focusGain : 0;
        String focusLabel = hasAudioFocus
                ? "Audio focus: granted"
                : "Audio focus: DENIED (" + result + ")";
        Log.i(TAG, "requestAudioFocus(type=" + type + ") result=" + result
                + ", granted=" + hasAudioFocus + ", " + outputDeviceSummary());

        if (audioStatusView != null) {
            audioStatusView.setText(focusLabel);
        }
        if (hasAudioFocus && activeMediaSession != null) {
            // Explicitly release a previous focus-loss mute once Android grants focus.
            activeMediaSession.muteAudio(false);
        }
        if (!hasAudioFocus) {
            Log.w(TAG, "Android did not grant audio focus; video may remain silent");
        }
    }

    private String outputDeviceSummary() {
        if (audioManager == null || android.os.Build.VERSION.SDK_INT < 23) {
            return "audio-output=unknown";
        }
        StringBuilder summary = new StringBuilder("audio-output=[");
        android.media.AudioDeviceInfo[] devices =
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        for (int i = 0; i < devices.length; i++) {
            if (i > 0) summary.append(", ");
            summary.append(devices[i].getProductName())
                    .append(":type=").append(devices[i].getType());
        }
        return summary.append("]").toString();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (playbackActive) {
            requestAudioFocus(audioSessionType);
        }
    }

    private void handleAudioFocusChange(int focusChange) {
        MediaSession mediaSession = activeMediaSession;
        Log.i(TAG, "Android audio focus changed: " + focusChange);

        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                hasAudioFocus = true;
                if (audioStatusView != null) {
                    audioStatusView.setText("Audio focus: granted");
                }
                if (mediaSession != null) {
                    mediaSession.muteAudio(false);
                }
                focusDucked = false;

                if (focusInterrupted && resumeAfterFocusGain && mediaSession != null) {
                    focusInterrupted = false;
                    resumeAfterFocusGain = false;
                    playbackActive = true;
                    mediaSession.play();
                } else {
                    focusInterrupted = false;
                    resumeAfterFocusGain = false;
                }
                break;

            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (mediaSession != null) {
                    mediaSession.muteAudio(true);
                    focusDucked = true;
                }
                break;

            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (audioStatusView != null) {
                    audioStatusView.setText("Audio focus: temporarily lost");
                }
                resumeAfterFocusGain = playbackActive;
                focusInterrupted = true;
                playbackActive = false;
                if (resumeAfterFocusGain && mediaSession != null) {
                    mediaSession.pause();
                }
                break;

            case AudioManager.AUDIOFOCUS_LOSS:
                if (audioStatusView != null) {
                    audioStatusView.setText("Audio focus: lost");
                }
                focusInterrupted = false;
                resumeAfterFocusGain = false;
                playbackActive = false;
                if (mediaSession != null) {
                    mediaSession.pause();
                }
                GeckoPlaybackService.publishPlaybackState(
                        GeckoCarActivity.this, GeckoPlaybackService.STATE_PAUSED);
                abandonAudioFocus();
                break;

            default:
                Log.w(TAG, "Unhandled audio focus change: " + focusChange);
                break;
        }
    }

    private void abandonAudioFocus() {
        if (audioManager != null && audioFocusRequest != null) {
            audioManager.abandonAudioFocusRequest(audioFocusRequest);
        }
        audioFocusRequest = null;
        requestedFocusGain = 0;
        hasAudioFocus = false;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        playbackActive = false;
        focusInterrupted = false;
        resumeAfterFocusGain = false;
        focusDucked = false;
        abandonAudioFocus();

        if (session != null) {
            session.close();
            session = null;
        }
        activeMediaSession = null;
        if (currentActivity == this) currentActivity = null;
        GeckoPlaybackService.publishPlaybackState(this, GeckoPlaybackService.STATE_STOPPED);
        super.onDestroy();
    }

    // Android Auto/system media transport callbacks are routed back to GeckoView.
    public static void playFromMediaController() {
        GeckoCarActivity activity = currentActivity;
        if (activity != null) activity.mainHandler.post(() -> {
            if (activity.activeMediaSession != null) activity.activeMediaSession.play();
        });
    }

    public static void pauseFromMediaController() {
        GeckoCarActivity activity = currentActivity;
        if (activity != null) activity.mainHandler.post(() -> {
            if (activity.activeMediaSession != null) activity.activeMediaSession.pause();
        });
    }

    public static void stopFromMediaController() {
        GeckoCarActivity activity = currentActivity;
        if (activity != null) activity.mainHandler.post(() -> {
            if (activity.activeMediaSession != null) activity.activeMediaSession.stop();
        });
    }

    public static void seekFromMediaController(long positionMs) {
        GeckoCarActivity activity = currentActivity;
        if (activity != null) activity.mainHandler.post(() -> {
            if (activity.activeMediaSession != null) {
                activity.activeMediaSession.seekTo(positionMs / 1000.0, false);
            }
        });
    }

    public static void openYouTubeFromMediaController() {
        GeckoCarActivity activity = currentActivity;
        if (activity != null) activity.mainHandler.post(() -> {
            if (activity.session != null) activity.session.loadUri(START_URL);
        });
    }
}
