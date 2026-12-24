package com.ltdat.ytcar.geckoviewpoc.car;

import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.google.android.apps.auto.sdk.CarActivity;
import com.ltdat.ytcar.geckoviewpoc.MainActivity;

import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

/**
 * Minimal Android Auto projection smoke test. It intentionally exercises only
 * GeckoView + the existing uBlock Origin profile; it does not pretend to be a
 * port of the original PlayerScreen browser chrome.
 */
public final class GeckoCarActivity extends CarActivity {
    private static final String START_URL = "https://m.youtube.com/";
    private static final String PREFS_NAME = "geckoview_poc";
    private static final String PREF_UBLOCK_VERSION = "ublock_installed_version";
    private static final String UBLOCK_VERSION = "1.78.2";

    private GeckoSession session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        GeckoRuntime runtime = MainActivity.getOrCreateRuntime(this);
        session = new GeckoSession();
        session.setContentDelegate(new GeckoSession.ContentDelegate() {});
        session.open(runtime);

        FrameLayout root = new FrameLayout(this);
        GeckoView geckoView = new GeckoView(this);
        geckoView.setSession(session);
        root.addView(geckoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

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
        session.loadUri(START_URL);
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
