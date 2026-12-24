package com.ltdat.ytcar.geckoviewpoc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.mozilla.geckoview.GeckoPreferenceController;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

/**
 * GeckoView proof-of-concept with an opt-in installation of the official,
 * Mozilla-signed uBlock Origin Firefox XPI.
 *
 * This remains a standalone test app; it does not modify the production app.
 */
public final class MainActivity extends Activity {
    private static final String TAG = "GeckoViewPOC";
    private static final String START_URL = "https://m.youtube.com/";
    private static final String UBLOCK_VERSION = "1.78.2";
    private static final String UBLOCK_ID = "uBlock0@raymondhill.net";
    private static final String UBLOCK_XPI_URI =
            "resource://android/assets/extensions/ublock-origin-" + UBLOCK_VERSION + ".xpi";
    private static final String PREFS_NAME = "geckoview_poc";
    private static final String PREF_UBLOCK_VERSION = "ublock_installed_version";

    // GeckoRuntime is process-wide and must only be created once per process.
    private static GeckoRuntime runtime;

    public static synchronized GeckoRuntime getOrCreateRuntime(android.content.Context context) {
        if (runtime == null) {
            runtime = GeckoRuntime.create(context.getApplicationContext());
        }
        return runtime;
    }

    private GeckoSession session;
    private EditText addressBar;
    private TextView statusView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        GeckoView geckoView = findViewById(R.id.gecko_view);
        addressBar = findViewById(R.id.address_bar);
        statusView = findViewById(R.id.status_view);
        Button openButton = findViewById(R.id.open_button);

        runtime = getOrCreateRuntime(this);

        addressBar.setText(START_URL);
        openButton.setOnClickListener(view -> loadAddress());
        addressBar.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_NULL) {
                loadAddress();
                return true;
            }
            return false;
        });

        // Select the OpenSL ES backend as an AA compatibility fallback, then
        // enable GeckoView's audio-session bridge before opening the session.
        configureAudioPreferences(
                () -> runOnUiThread(() -> openBrowserSession(geckoView)),
                error -> {
                    Log.e(TAG, "Unable to enable GeckoView audio-session focus bridge", error);
                    runOnUiThread(() -> openBrowserSession(geckoView));
                }
        );
    }

    public static void configureAudioPreferences(
            Runnable onConfigured,
            java.util.function.Consumer<Throwable> onFocusPreferenceError) {
        GeckoPreferenceController.setGeckoPref(
                "media.cubeb.backend",
                "opensl",
                GeckoPreferenceController.PREF_BRANCH_USER
        ).accept(
                ignored -> {
                    Log.i(TAG, "Selected OpenSL ES audio backend for Android Auto compatibility test");
                    enableAudioSessionFocusBridge().accept(
                            value -> {
                                Log.i(TAG, "Enabled GeckoView audio-session focus bridge");
                                onConfigured.run();
                            },
                            onFocusPreferenceError
                    );
                },
                backendError -> {
                    // Keep the default backend if this GeckoView build does not accept the override.
                    Log.w(TAG, "Could not select OpenSL ES; keeping GeckoView default audio backend",
                            backendError);
                    enableAudioSessionFocusBridge().accept(
                            value -> onConfigured.run(),
                            onFocusPreferenceError
                    );
                }
        );
    }

    public static GeckoResult<Void> enableAudioSessionFocusBridge() {
        return GeckoPreferenceController.setGeckoPref(
                "media.geckoview.audio_session_type.enabled",
                true,
                GeckoPreferenceController.PREF_BRANCH_USER
        );
    }

    private void openBrowserSession(GeckoView geckoView) {
        if (isFinishing() || isDestroyed() || session != null) {
            return;
        }

        session = new GeckoSession();
        session.setContentDelegate(new GeckoSession.ContentDelegate() {});
        session.open(runtime);
        geckoView.setSession(session);
        installUBlockThenOpenYouTube();
    }

    private void installUBlockThenOpenYouTube() {
        SharedPreferences preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String installedVersion = preferences.getString(PREF_UBLOCK_VERSION, "");

        if (UBLOCK_VERSION.equals(installedVersion)) {
            openYouTube("uBlock Origin " + UBLOCK_VERSION + " đã được cài ở lần chạy trước.");
            return;
        }

        statusView.setText("Đang chuẩn bị cài uBlock Origin " + UBLOCK_VERSION + "…");
        WebExtensionController controller = runtime.getWebExtensionController();

        // Do not silently grant access to every website. Ask before installing.
        controller.setPromptDelegate(new WebExtensionController.PromptDelegate() {
            @Override
            public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(
                    WebExtension extension,
                    String[] permissions,
                    String[] origins,
                    String[] dataCollectionPermissions) {

                GeckoResult<WebExtension.PermissionPromptResponse> decision = new GeckoResult<>();
                String message = buildPermissionMessage(permissions, origins, dataCollectionPermissions);

                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Cài uBlock Origin?")
                        .setMessage(message)
                        .setPositiveButton("Cho phép", (dialog, which) ->
                                decision.complete(new WebExtension.PermissionPromptResponse(
                                        true,  // Grant requested permissions.
                                        false, // Do not grant private-browsing access.
                                        false  // Do not grant technical/interaction data collection.
                                )))
                        .setNegativeButton("Từ chối", (dialog, which) ->
                                decision.complete(new WebExtension.PermissionPromptResponse(
                                        false, false, false)))
                        .setOnCancelListener(dialog ->
                                decision.complete(new WebExtension.PermissionPromptResponse(
                                        false, false, false)))
                        .show();

                return decision;
            }
        });

        try {
            controller.install(UBLOCK_XPI_URI).accept(
                    extension -> {
                        preferences.edit().putString(PREF_UBLOCK_VERSION, UBLOCK_VERSION).apply();
                        Log.i(TAG, "Installed extension: " + UBLOCK_ID);
                        runOnUiThread(() -> openYouTube(
                                "uBlock Origin " + UBLOCK_VERSION + " đã cài. "
                                        + "Cần kiểm tra chặn quảng cáo thực tế trên thiết bị."));
                    },
                    error -> {
                        Log.e(TAG, "Unable to install uBlock Origin", error);
                        runOnUiThread(() -> openYouTube(
                                "Không cài được uBlock Origin: " + error.getMessage()
                                        + ". YouTube sẽ mở ở chế độ không có bộ chặn."));
                    }
            );
        } catch (RuntimeException error) {
            Log.e(TAG, "Unable to start uBlock Origin installation", error);
            openYouTube("Không khởi chạy được trình cài uBlock Origin: " + error.getMessage());
        }
    }

    private String buildPermissionMessage(
            String[] permissions, String[] origins, String[] dataCollectionPermissions) {
        StringBuilder message = new StringBuilder();
        message.append("uBlock Origin cần quyền đọc và lọc yêu cầu mạng trên các trang bạn truy cập ")
                .append("để chặn quảng cáo và trình theo dõi. Chỉ tiếp tục khi bạn đồng ý.\n\n")
                .append("Quyền tiện ích yêu cầu:\n")
                .append(TextUtils.join(", ", permissions))
                .append("\n\nPhạm vi trang web:\n")
                .append(TextUtils.join("\n", origins));

        if (dataCollectionPermissions != null && dataCollectionPermissions.length > 0) {
            message.append("\n\nQuyền dữ liệu:\n")
                    .append(TextUtils.join(", ", dataCollectionPermissions));
        }
        return message.toString();
    }

    private void openYouTube(String status) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        statusView.setText(status);
        session.loadUri(START_URL);
    }

    private void loadAddress() {
        if (session == null) {
            return;
        }

        String target = addressBar.getText().toString().trim();
        if (target.isEmpty()) {
            return;
        }

        if (!target.startsWith("https://") && !target.startsWith("http://")) {
            target = "https://" + target;
        }

        addressBar.setText(target);
        session.loadUri(target);
    }

    @Override
    protected void onDestroy() {
        if (session != null) {
            session.close();
            session = null;
        }
        super.onDestroy();
    }
}
