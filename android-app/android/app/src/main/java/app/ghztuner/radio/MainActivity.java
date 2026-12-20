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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(MediaScanPlugin.class);
        registerPlugin(TidyPlugin.class);
        registerPlugin(GhzFilesPlugin.class);
        registerPlugin(OrientationPlugin.class);
        registerPlugin(RadioPlugin.class);
        // v582 (Mike): a widget started the app - it starts behind the home screen and skips its intros
        Intent first = getIntent();
        boolean bg = savedInstanceState == null && first != null && first.getBooleanExtra("ghz_bg", false);
        if (first != null) first.removeExtra("ghz_bg");
        RadioPlugin.bgStart = bg;
        takeRadioAction(first);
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

    /* v600 (Mike): in landscape the status bar and navigation buttons hide while the app is open (swipe from an edge
       brings them back for a moment); portrait keeps them */
    private void applyBars() {
        try {
            WindowInsetsControllerCompat w = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                w.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                w.hide(WindowInsetsCompat.Type.systemBars());
            } else w.show(WindowInsetsCompat.Type.systemBars());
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
        takeRadioAction(intent);
    }

    /** The phone's font size setting must not enlarge the app's text: the radio faces are fixed layouts
     *  and bigger text pushes their labels and buttons out of place. */
    private void keepTextSizeFixed() {
        if (getBridge() == null || getBridge().getWebView() == null) return;
        getBridge().getWebView().getSettings().setTextZoom(100);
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
