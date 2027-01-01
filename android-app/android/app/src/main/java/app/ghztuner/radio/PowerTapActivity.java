package app.ghztuner.radio;

import android.app.Activity;
import android.os.Bundle;

/**
 * v660 (Mike: power from the notification or a widget sometimes did nothing, or only played static, until he turned the
 * radio on inside the app). Android doesn't let a broadcast from a notification tap open an activity (the "trampoline"
 * rule), and from the background it often blocks widget broadcasts from doing it too, so the app never woke up to play.
 * The power buttons now open this invisible activity instead: while it's on screen for a moment the app counts as in
 * front, so it may start the radio service and wake the app behind the home screen. It shows nothing and closes at once.
 */
public class PowerTapActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);   // v707: power works from the lock screen widget without unlocking
        overridePendingTransition(0, 0);
        try { RadioActionReceiver.handle(this, "power"); } catch (Exception e) { /* nothing to do */ }
        finish();
        overridePendingTransition(0, 0);
    }
}
