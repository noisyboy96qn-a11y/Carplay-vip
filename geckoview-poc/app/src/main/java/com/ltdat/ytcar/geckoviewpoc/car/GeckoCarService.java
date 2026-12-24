package com.ltdat.ytcar.geckoviewpoc.car;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.util.Log;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

/**
 * Legacy Android Auto OEM projection entry point. It eagerly binds the
 * playback service just like the original YouTube Car service, ensuring that
 * a system MediaSession is published for the projected player.
 */
public final class GeckoCarService extends CarActivityService {
    private static final String TAG = "GeckoCarService";

    private boolean playbackBound;
    private final ServiceConnection playbackConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            Log.i(TAG, "GeckoPlaybackService connected");
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.w(TAG, "GeckoPlaybackService disconnected");
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        Intent intent = new Intent(this, GeckoPlaybackService.class)
                .setAction(GeckoPlaybackService.ACTION_BIND);
        playbackBound = bindService(intent, playbackConnection, BIND_AUTO_CREATE);
        Log.i(TAG, "Playback service bind requested: " + playbackBound);
    }

    @Override
    public Class<? extends CarActivity> getCarActivity() {
        return GeckoCarActivity.class;
    }

    @Override
    public void onDestroy() {
        if (playbackBound) {
            try {
                unbindService(playbackConnection);
            } catch (IllegalArgumentException error) {
                Log.w(TAG, "Playback service was already unbound", error);
            }
            playbackBound = false;
        }
        super.onDestroy();
    }
}
