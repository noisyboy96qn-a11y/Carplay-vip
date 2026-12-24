package com.ltdat.ytcar.geckoviewpoc.car;

import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.apps.auto.sdk.CarActivity;
import com.ltdat.ytcar.geckoviewpoc.MainActivity;

import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

/**
 * Android Auto audio-routing diagnostic based on the last lightweight
 * projection build. No extra MediaBrowserService or MediaSessionCompat is used.
 *
 * The test button plays a short, quiet PCM tone through Android AudioTrack
 * with the same MEDIA/MOVIE attributes expected for video playback. This
 * separates Android Auto's app audio route from GeckoView's web-media path.
 */
public final class GeckoCarActivity extends CarActivity {
    private static final String TAG = "GeckoCarActivity";
    private static final String START_URL = "https://m.youtube.com/";
    private static final String PREFS_NAME = "geckoview_poc";
    private static final String PREF_UBLOCK_VERSION = "ublock_installed_version";
    private static final String UBLOCK_VERSION = "1.78.2";

    private static final int TEST_TONE_SAMPLE_RATE = 48_000;
    private static final int TEST_TONE_DURATION_MS = 320;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private GeckoSession session;
    private AudioManager audioManager;
    private AudioFocusRequest testFocusRequest;
    private AudioTrack testAudioTrack;
    private TextView diagnosticView;
    private Button testAudioButton;
    private boolean hasTestAudioFocus;
    private boolean destroyed;

    private final AudioManager.OnAudioFocusChangeListener focusChangeListener =
            focusChange -> mainHandler.post(() -> handleFocusChange(focusChange));

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        GeckoRuntime runtime = MainActivity.getOrCreateRuntime(this);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        FrameLayout root = new FrameLayout(this);
        GeckoView geckoView = new GeckoView(this);
        root.addView(geckoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout diagnostics = new LinearLayout(this);
        diagnostics.setOrientation(LinearLayout.HORIZONTAL);
        diagnostics.setGravity(Gravity.CENTER_VERTICAL);
        diagnostics.setPadding(10, 8, 10, 8);
        diagnostics.setBackgroundColor(0xD0202020);

        diagnosticView = new TextView(this);
        diagnosticView.setText("Chưa kiểm tra âm thanh. Dừng xe an toàn rồi nhấn Test tiếng.");
        diagnosticView.setTextSize(11);
        diagnosticView.setTextColor(0xFFFFFFFF);
        diagnosticView.setMaxWidth(getResources().getDisplayMetrics().widthPixels * 2 / 3);
        diagnostics.addView(diagnosticView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        testAudioButton = new Button(this);
        testAudioButton.setText("Test tiếng");
        testAudioButton.setOnClickListener(view -> playTestTone());
        diagnostics.addView(testAudioButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams diagnosticsParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        root.addView(diagnostics, diagnosticsParams);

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

        session = new GeckoSession();
        session.setContentDelegate(new GeckoSession.ContentDelegate() {});
        session.open(runtime);
        geckoView.setSession(session);
        session.loadUri(START_URL);
    }

    private AudioAttributes mediaAudioAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build();
    }

    private void playTestTone() {
        if (destroyed || audioManager == null) return;

        if (testFocusRequest == null) {
            testFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(mediaAudioAttributes())
                    .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
                    .setAcceptsDelayedFocusGain(false)
                    .build();
        }

        int focusResult = audioManager.requestAudioFocus(testFocusRequest);
        hasTestAudioFocus = focusResult == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;

        String focusText;
        if (hasTestAudioFocus) {
            focusText = "AudioTrack focus: GRANTED";
        } else if (focusResult == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
            focusText = "AudioTrack focus: DELAYED";
        } else {
            focusText = "AudioTrack focus: DENIED (" + focusResult + ")";
        }

        String outputs = outputDeviceSummary();
        Log.i(TAG, focusText + "; " + outputs);

        if (diagnosticView != null) {
            diagnosticView.setText(focusText + "\nOutput: " + outputs);
        }

        if (!hasTestAudioFocus) {
            return;
        }

        releaseTestAudioTrack();
        try {
            short[] samples = createTestTone();
            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(TEST_TONE_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();

            testAudioTrack = new AudioTrack.Builder()
                    .setAudioAttributes(mediaAudioAttributes())
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(samples.length * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();

            if (testAudioTrack.getState() != AudioTrack.STATE_INITIALIZED) {
                throw new IllegalStateException("AudioTrack did not initialize");
            }

            int written = testAudioTrack.write(
                    samples, 0, samples.length, AudioTrack.WRITE_BLOCKING);
            if (written != samples.length) {
                throw new IllegalStateException("AudioTrack wrote " + written
                        + " of " + samples.length + " samples");
            }

            testAudioTrack.setVolume(0.35f);
            testAudioTrack.play();
            if (diagnosticView != null) {
                diagnosticView.setText(focusText + "\nĐã phát tone thử. Có nghe qua loa xe không?\n"
                        + "Output: " + outputs);
            }
            mainHandler.postDelayed(this::releaseTestAudioTrack, 700);
        } catch (RuntimeException error) {
            Log.e(TAG, "Unable to play AudioTrack test tone", error);
            if (diagnosticView != null) {
                diagnosticView.setText(focusText + "\nAudioTrack error: " + error.getMessage());
            }
            releaseTestAudioTrack();
        }
    }

    private short[] createTestTone() {
        int sampleCount = TEST_TONE_SAMPLE_RATE * TEST_TONE_DURATION_MS / 1000;
        short[] samples = new short[sampleCount];
        double phaseStep = 2.0 * Math.PI * 520.0 / TEST_TONE_SAMPLE_RATE;
        int rampSamples = TEST_TONE_SAMPLE_RATE / 100; // 10 ms fade at each edge.
        for (int i = 0; i < sampleCount; i++) {
            double envelope = 1.0;
            if (i < rampSamples) {
                envelope = (double) i / rampSamples;
            } else if (i >= sampleCount - rampSamples) {
                envelope = (double) (sampleCount - 1 - i) / rampSamples;
            }
            samples[i] = (short) (2600.0 * envelope * Math.sin(phaseStep * i));
        }
        return samples;
    }

    private String outputDeviceSummary() {
        if (audioManager == null) return "unavailable";
        android.media.AudioDeviceInfo[] devices =
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        if (devices == null || devices.length == 0) return "no output devices reported";

        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < devices.length; i++) {
            if (i > 0) summary.append(", ");
            summary.append(devices[i].getProductName())
                    .append(" (type ").append(devices[i].getType()).append(")");
        }
        return summary.toString();
    }

    private void handleFocusChange(int focusChange) {
        Log.i(TAG, "AudioTrack focus change: " + focusChange);
        if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            hasTestAudioFocus = true;
        } else {
            hasTestAudioFocus = false;
        }
        if (diagnosticView != null) {
            diagnosticView.setText("AudioTrack focus change: " + focusChange
                    + "\nOutput: " + outputDeviceSummary());
        }
    }

    private void releaseTestAudioTrack() {
        if (testAudioTrack != null) {
            try {
                testAudioTrack.stop();
            } catch (IllegalStateException ignored) {
                // The track may already have completed playback.
            }
            testAudioTrack.release();
            testAudioTrack = null;
        }
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        releaseTestAudioTrack();
        if (audioManager != null && testFocusRequest != null) {
            audioManager.abandonAudioFocusRequest(testFocusRequest);
        }
        testFocusRequest = null;
        if (session != null) {
            session.close();
            session = null;
        }
        super.onDestroy();
    }
}
