package com.ltdat.ytcar.geckoviewpoc;

import android.app.Activity;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;

import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

/**
 * Minimal GeckoView host used to verify that the engine can load YouTube.
 * This is intentionally separate from the production YouTube Car app.
 */
public final class MainActivity extends Activity {
    private static final String START_URL = "https://m.youtube.com/";

    // GeckoRuntime must be created only once per app process.
    private static GeckoRuntime runtime;

    private GeckoSession session;
    private EditText addressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        GeckoView geckoView = findViewById(R.id.gecko_view);
        addressBar = findViewById(R.id.address_bar);
        Button openButton = findViewById(R.id.open_button);

        if (runtime == null) {
            runtime = GeckoRuntime.create(this);
        }

        session = new GeckoSession();

        // GeckoView's quick-start guide recommends an explicit content delegate.
        session.setContentDelegate(new GeckoSession.ContentDelegate() {});
        session.open(runtime);
        geckoView.setSession(session);

        addressBar.setText(START_URL);
        openButton.setOnClickListener(view -> loadAddress());

        addressBar.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_NULL) {
                loadAddress();
                return true;
            }
            return false;
        });

        session.loadUri(START_URL);
    }

    private void loadAddress() {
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
