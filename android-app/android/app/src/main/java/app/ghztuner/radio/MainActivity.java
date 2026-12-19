package app.ghztuner.radio;

import android.os.Build;
import android.os.Bundle;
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
        super.onCreate(savedInstanceState);
        // tracks play straight from where they are on the phone (see GhzWebViewClient)
        if (getBridge() != null) getBridge().setWebViewClient(new GhzWebViewClient(getBridge()));
        EdgeToEdge.enable(this);
        keepPhoneDarkModeOff();
        keepTextSizeFixed();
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
