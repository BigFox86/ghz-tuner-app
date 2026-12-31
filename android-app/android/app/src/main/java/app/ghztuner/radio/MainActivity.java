package app.ghztuner.radio;

import android.os.Build;
import android.content.Intent;
import android.os.Bundle;
import android.content.res.Configuration;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import android.webkit.WebSettings;
import androidx.activity.EdgeToEdge;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    private long created;
    /** v683: set while the page is being rebuilt after Android closed it to free memory */
    static volatile boolean reviving, reviveOn;

    /** v683: Android closed the page (out of memory) - rebuild the activity and its page in place instead of letting the
     *  whole app end. The radio service keeps running; the new page skips its intros and turns the radio back on if it was. */
    static boolean revive(android.app.Activity a) {
        if (!(a instanceof MainActivity) || a.isFinishing() || a.isDestroyed()) return false;
        boolean on = RadioState.load(a).power && RadioService.instance != null;
        reviveOn = on; reviving = true;
        if (on) RadioPlugin.holdOn = System.currentTimeMillis();   // the new page's first "off" report mustn't stop the service
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { try { a.recreate(); } catch (Exception e) { reviving = false; } });
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(MediaScanPlugin.class);
        registerPlugin(TidyPlugin.class);
        registerPlugin(GhzFilesPlugin.class);
        registerPlugin(OrientationPlugin.class);
        registerPlugin(RadioPlugin.class);
        registerPlugin(CrashPlugin.class);
        registerPlugin(VisAudioPlugin.class);   // v697: Visualizer sound
        CrashPlugin.install(this);   // v609: native crashes kept for Basic options > Crash reports
        // v582 (Mike): a widget started the app - it starts behind the home screen and skips its intros.
        // v604: only for a fresh tap - not when Android rebuilds the app from Recents (that intent is the old one).
        Intent first = getIntent();
        boolean fresh = savedInstanceState == null && first != null && (first.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
        boolean bg = fresh && first.getBooleanExtra("ghz_bg", false);
        if (first != null) first.removeExtra("ghz_bg");
        RadioPlugin.bgStart = bg;
        if (fresh) takeRadioAction(first); else if (first != null) first.removeExtra("ghz_action");
        if (reviving) { reviving = false; RadioPlugin.bgStart = true; if (reviveOn) RadioPlugin.pending = "on"; }   // v683: back after Android freed memory
        created = System.currentTimeMillis();
        super.onCreate(savedInstanceState);
        if (bg) moveTaskToBack(true);
        // tracks play straight from where they are on the phone (see GhzWebViewClient)
        if (getBridge() != null) getBridge().setWebViewClient(new GhzWebViewClient(getBridge()));
        EdgeToEdge.enable(this);
        keepPhoneDarkModeOff();
        keepTextSizeFixed();
    }

    /** A widget or notification button opened the app: pass on what it asked for (turn on, tune left/right). */
    private void takeRadioAction(Intent i) {
        String a = i == null ? null : i.getStringExtra("ghz_action");
        if (a == null) return;
        i.removeExtra("ghz_action");
        if (RadioPlugin.alive()) RadioPlugin.fire(a); else RadioPlugin.pending = a;
    }

    /* v600 (Mike): the status bar and navigation buttons hide while the app is open (swipe from an edge brings them
       back for a moment). v603 (Mike): portrait too, not just landscape */
    private void applyBars() {
        try {
            WindowInsetsControllerCompat w = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            w.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            w.hide(WindowInsetsCompat.Type.systemBars());
        } catch (Exception e) { /* bars stay */ }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyBars();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) applyBars();
    }

    @Override
    public void onResume() {
        super.onResume();
        applyBars();
    }

    /** v596: the icon follows the menu theme; switched once the app is off screen. */
    @Override
    public void onStop() {
        super.onStop();
        IconSwitch.apply(getApplicationContext());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        /* v604 (Mike: about half the widget starts played the intro with the station, or didn't turn on): when Android
           had closed the app in the background, a widget tap rebuilds it from its old task and the tap arrives here,
           not in onCreate - so the background start (no intros, behind the home screen) is honoured here too */
        if (intent != null && intent.getBooleanExtra("ghz_bg", false)) {
            intent.removeExtra("ghz_bg");
            if (System.currentTimeMillis() - created < 15000 && !RadioPlugin.pageAsked) RadioPlugin.bgStart = true;
            moveTaskToBack(true);
        }
        takeRadioAction(intent);
    }

    /** The phone's font size setting must not enlarge the app's text: the radio faces are fixed layouts
     *  and bigger text pushes their labels and buttons out of place. */
    private void keepTextSizeFixed() {
        if (getBridge() == null || getBridge().getWebView() == null) return;
        getBridge().getWebView().getSettings().setTextZoom(100);
        // v675 (Mike: the phone buzzed while he held a preset, so he let go before it stored): no long-press buzz or
        // long-press handling from Android - the page gives its own buzz at the moment a hold actually does something
        getBridge().getWebView().setHapticFeedbackEnabled(false);
        // v683: keep the page's process as important as the app (it plays the radio) even when the app isn't on screen,
        // so Android is slower to close it when memory runs low
        if (Build.VERSION.SDK_INT >= 26) getBridge().getWebView().setRendererPriorityPolicy(android.webkit.WebView.RENDERER_PRIORITY_IMPORTANT, false);
        getBridge().getWebView().setOnLongClickListener(v -> true);
    }

    /** Phone dark mode must never grey out the radio faces: turn off every kind of WebView darkening. */
    @SuppressWarnings("deprecation")
    private void keepPhoneDarkModeOff() {
        if (getBridge() == null || getBridge().getWebView() == null) return;
        WebSettings s = getBridge().getWebView().getSettings();
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, false); // Android 13+
        }
        if (Build.VERSION.SDK_INT < 33 && WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            WebSettingsCompat.setForceDark(s, WebSettingsCompat.FORCE_DARK_OFF); // Android 10-12
        }
        if (Build.VERSION.SDK_INT >= 29) getBridge().getWebView().setForceDarkAllowed(false);
    }
}
