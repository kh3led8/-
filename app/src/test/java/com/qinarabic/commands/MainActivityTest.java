package com.qinarabic.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityService;
import org.robolectric.shadows.ShadowMediaPlayer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class MainActivityTest {
    private final Application app = RuntimeEnvironment.getApplication();

    @Test public void everyButtonSpeaksItsOwnCommand() {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo());
        MainActivity activity = open();
        Set<Integer> sounds = new HashSet<>(Assistant.WINDOWS.values());
        sounds.addAll(Assistant.CLIMATE.values());
        assertEquals(Assistant.WINDOWS.size() + Assistant.CLIMATE.size(), sounds.size());
        for (Map<String, Integer> group : Arrays.asList(Assistant.WINDOWS, Assistant.CLIMATE)) {
            for (Map.Entry<String, Integer> command : group.entrySet()) {
                tap(activity, command.getKey());
                assertTrue(command.getKey(), shows(activity, "أقولها للسيارة بالصينية: " + command.getKey()));
            }
        }
    }

    @Test public void climateSwipesUseThreeFingersInTheRightDirection() {
        ServiceController<Hands> service = Robolectric.buildService(Hands.class).create();
        Hands hands = service.get();
        hands.onServiceConnected();
        try {
            MainActivity activity = open();
            int count = 0;
            for (Map.Entry<String, int[]> swipe : Hands.SWIPES.entrySet()) {
                tap(activity, swipe.getKey());
                ShadowAccessibilityService.GestureDispatch sent =
                        shadowOf(hands).getGesturesDispatched().get(count++);
                assertEquals(3, sent.description().getStrokeCount());
                float[] path = sent.description().getStroke(0).getPath().approximate(1); // {0, x, y, … 1, x, y}
                int end = path.length - 2;
                assertEquals(swipe.getKey(), swipe.getValue()[0], Integer.signum(Math.round(path[end] - path[1])));
                assertEquals(swipe.getKey(), -swipe.getValue()[1], Integer.signum(Math.round(path[end + 1] - path[2])));

                // Until the swipe ends, this page ignores touches, or the swipe could close a window.
                MotionEvent touch = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 1, 1, 0);
                assertTrue(Hands.swiping && activity.dispatchTouchEvent(touch));
                sent.callback().onCompleted(sent.description());
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
                assertFalse(Hands.swiping);
            }
        } finally {
            hands.onUnbind(null);
        }
        assertNull(Hands.on);
    }

    @Test public void learningSkipsPrivateScreensAndNumbers() {
        assertTrue(Hands.isCar("com.byd.airconditioning") && Hands.isCar("com.android.systemui"));
        assertFalse(Hands.isCar("com.byd.phone") || Hands.isCar("com.whatsapp") || Hands.isCar(null));
        assertEquals("28 ####", Hands.mask("28 07701234567"));
    }

    @Test public void soundChannelIsKept() {
        tap(open(), "طريقة الصوت: 1 من 3");
        assertTrue(shows(open(), "طريقة الصوت: 2 من 3"));
    }

    @Test public void guideShowsEveryMessageWithItsMeaningAndAction() {
        GuideActivity guide = Robolectric.setupActivity(GuideActivity.class);
        for (Guide.Group group : Guide.GROUPS) {
            for (String[] message : group.messages) {
                assertEquals(message[0], 3, message.length);
                for (String text : message) assertTrue(text, shows(guide, text));
            }
        }
    }

    @Test public void everySpokenPhraseBelongsToAButton() throws Exception {
        MainActivity activity = open();
        for (String label : Voice.phrases(app.getAssets()).values()) assertTrue(label, shows(activity, label));
    }

    @Test public void onlyOneClearCommandIsObeyed() throws Exception {
        Map<String, String> phrases = Voice.phrases(app.getAssets());
        assertEquals("تشغيل المكيف", Voice.command(heard("شغل المكيف", 0.95), phrases));
        assertNull(Voice.command(heard("شغل المكيف", 0.5), phrases));
        assertNull(Voice.command(heard("[unk] شغل المكيف", 0.95), phrases));
        assertNull(Voice.command("{\"text\": \"\"}", phrases));
    }

    private static String heard(String text, double sure) {
        return "{\"result\": [{\"conf\": " + sure + "}], \"text\": \"" + text + "\"}";
    }

    private MainActivity open() {
        MainActivity activity = Robolectric.setupActivity(MainActivity.class);
        shadowOf(Looper.getMainLooper()).idle();
        return activity;
    }

    private static void tap(MainActivity activity, String label) {
        find(activity, label).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static boolean shows(Activity activity, String text) {
        return find(activity, text) != null;
    }

    private static View find(Activity activity, String text) {
        ArrayList<View> found = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT);
        return found.isEmpty() ? null : (TextView) found.get(0);
    }
}
