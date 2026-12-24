package com.ltdat.ytcar.geckoviewpoc.car;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.media.MediaBrowserServiceCompat;

import android.support.v4.media.MediaBrowserCompat;
import android.support.v4.media.MediaDescriptionCompat;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import com.ltdat.ytcar.geckoviewpoc.MainActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Publishes the system media session for GeckoView playback. This mirrors the
 * original app's MediaBrowserServiceCompat/MediaSessionCompat arrangement.
 */
public final class GeckoPlaybackService extends MediaBrowserServiceCompat {
    private static final String TAG = "GeckoPlaybackService";
    public static final String ACTION_BIND = "com.ltdat.ytcar.geckoviewpoc.CONNECT_PLAYER";
    private static final String ACTION_PUBLISH = "com.ltdat.ytcar.geckoviewpoc.PUBLISH_STATE";
    private static final String EXTRA_STATE = "playback_state";
    private static final String ROOT_ID = "geckoview-youtube";
    private static final int NOTIFICATION_ID = 41;
    private static final String CHANNEL_ID = "geckoview-playback";

    public static final int STATE_PLAYING = PlaybackStateCompat.STATE_PLAYING;
    public static final int STATE_PAUSED = PlaybackStateCompat.STATE_PAUSED;
    public static final int STATE_STOPPED = PlaybackStateCompat.STATE_STOPPED;

    private static volatile GeckoPlaybackService instance;

    private final Binder localBinder = new Binder();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private MediaSessionCompat mediaSession;
    private boolean foreground;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();

        mediaSession = new MediaSessionCompat(this, "GeckoView-YouTube");
        mediaSession.setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
        // Bind the session to the local music stream for Android Auto volume routing.
        mediaSession.setPlaybackToLocal(AudioManager.STREAM_MUSIC);
        mediaSession.setSessionActivity(android.app.PendingIntent.getActivity(
                this,
                42,
                new Intent(this, MainActivity.class),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                        | android.app.PendingIntent.FLAG_IMMUTABLE));
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                Log.i(TAG, "MediaController requested play");
                GeckoCarActivity.playFromMediaController();
            }

            @Override
            public void onPause() {
                Log.i(TAG, "MediaController requested pause");
                GeckoCarActivity.pauseFromMediaController();
            }

            @Override
            public void onStop() {
                Log.i(TAG, "MediaController requested stop");
                GeckoCarActivity.stopFromMediaController();
            }

            @Override
            public void onSeekTo(long position) {
                GeckoCarActivity.seekFromMediaController(position);
            }

            @Override
            public void onPlayFromMediaId(String mediaId, Bundle extras) {
                if ("youtube".equals(mediaId)) {
                    GeckoCarActivity.openYouTubeFromMediaController();
                }
            }
        }, mainHandler);

        mediaSession.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, "youtube")
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "YouTube")
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "YouTube Car")
                .build());
        mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_PAUSED));
        setSessionToken(mediaSession.getSessionToken());
        mediaSession.setActive(true);
        Log.i(TAG, "Active MediaSessionCompat published");
    }

    @Override
    public IBinder onBind(Intent intent) {
        if (intent != null && ACTION_BIND.equals(intent.getAction())) {
            return localBinder;
        }
        return super.onBind(intent);
    }

    @Override
    public BrowserRoot onGetRoot(String clientPackageName, int clientUid, Bundle rootHints) {
        Bundle extras = new Bundle();
        extras.putBoolean("android.media.browse.SEARCH_SUPPORTED", true);
        return new BrowserRoot(ROOT_ID, extras);
    }

    @Override
    public void onLoadChildren(String parentId, Result<List<MediaBrowserCompat.MediaItem>> result) {
        List<MediaBrowserCompat.MediaItem> items = new ArrayList<>();
        if (ROOT_ID.equals(parentId)) {
            MediaDescriptionCompat description = new MediaDescriptionCompat.Builder()
                    .setMediaId("youtube")
                    .setTitle("YouTube")
                    .setSubtitle("Mở YouTube trong GeckoView")
                    .build();
            items.add(new MediaBrowserCompat.MediaItem(
                    description, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE));
        }
        result.sendResult(items);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_PUBLISH.equals(intent.getAction())) {
            publishStateOnMainThread(intent.getIntExtra(EXTRA_STATE, STATE_PAUSED));
        }
        return START_STICKY;
    }

    public static void publishPlaybackState(android.content.Context context, int state) {
        if (context == null) return;

        if (state == STATE_PLAYING) {
            Intent intent = new Intent(context, GeckoPlaybackService.class)
                    .setAction(ACTION_PUBLISH)
                    .putExtra(EXTRA_STATE, state);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent);
                } else {
                    context.startService(intent);
                }
            } catch (RuntimeException error) {
                Log.e(TAG, "Unable to start media-playback foreground service", error);
                GeckoPlaybackService service = instance;
                if (service != null) service.publishStateOnMainThread(state);
            }
            return;
        }

        GeckoPlaybackService service = instance;
        if (service != null) service.publishStateOnMainThread(state);
    }

    private void publishStateOnMainThread(int state) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyPlaybackState(state);
        } else {
            mainHandler.post(() -> applyPlaybackState(state));
        }
    }

    private void applyPlaybackState(int state) {
        if (mediaSession == null) return;
        mediaSession.setPlaybackState(buildPlaybackState(state));

        if (state == STATE_PLAYING) {
            enterForeground();
        } else if (state == STATE_STOPPED) {
            leaveForeground(true);
        } else if (state == STATE_PAUSED) {
            leaveForeground(false);
        }
    }

    private PlaybackStateCompat buildPlaybackState(int state) {
        long actions = PlaybackStateCompat.ACTION_PLAY
                | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE
                | PlaybackStateCompat.ACTION_STOP
                | PlaybackStateCompat.ACTION_SEEK_TO;
        return new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                .build();
    }

    private void enterForeground() {
        if (foreground) return;
        Notification notification = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            foreground = true;
            Log.i(TAG, "Media playback foreground service started");
        } catch (RuntimeException error) {
            Log.e(TAG, "Could not promote media service to foreground", error);
        }
    }

    private void leaveForeground(boolean removeNotification) {
        if (!foreground) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(removeNotification
                    ? STOP_FOREGROUND_REMOVE
                    : STOP_FOREGROUND_DETACH);
        } else {
            stopForeground(removeNotification);
        }
        foreground = false;
    }

    private Notification buildNotification() {
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("YouTube")
                .setContentText("Đang phát video qua GeckoView")
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "YouTube playback",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Trạng thái phát YouTube trên Android Auto");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Override
    public void onDestroy() {
        leaveForeground(true);
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        if (instance == this) instance = null;
        super.onDestroy();
    }
}
