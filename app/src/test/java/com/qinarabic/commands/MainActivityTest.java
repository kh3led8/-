package com.qinarabic.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class MainActivityTest {
    private final Application app = RuntimeEnvironment.getApplication();

    @Test public void everyButtonReachesTheCar() throws Exception {
        MainActivity activity = open();
        activity.car = fakeCar();
        for (String[] group : new String[][]{Car.WINDOWS, Car.CLIMATE}) {
            for (String label : group) {
                bydauto.Log.calls.clear();
                tap(activity, label);
                for (int i = 0; i < 100 && !shows(activity, "قبلت السيارة الأمر: " + label); i++) {
                    Thread.sleep(20);
                    shadowOf(Looper.getMainLooper()).idle();
                }
                assertTrue(label, shows(activity, "قبلت السيارة الأمر: " + label));
                assertEquals(label, 1, bydauto.Log.calls.size());
            }
        }
    }

    @Test public void buttonsMoveOnlyWhatTheyName() throws Exception {
        assertEquals("window[2, 0, 0, 0]", done("إغلاق نافذة السائق"));
        assertEquals("window[0, 1, 0, 0]", done("فتح نافذة الراكب"));
        assertEquals("window[2, 2, 2, 2]", done("إغلاق كل النوافذ"));
        assertEquals("temperature[0, 23, 0, 1]", done("أبرد"));
        assertEquals("temperature[0, 22, 0, 1]", done("حرارة 22"));
        assertEquals("fan[0, 7]", done("هواء أقوى")); // already at the top
    }

    @Test public void saysSoWhenThisIsNotACar() throws Exception {
        MainActivity activity = open();
        tap(activity, "تشغيل المكيف");
        Thread.sleep(300);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(shows(activity, "ليست شاشة BYD"));
    }

    private Car fakeCar() {
        return new Car(app, "bydauto.");
    }

    private String done(String label) throws Exception {
        bydauto.Log.calls.clear();
        assertEquals(0, fakeCar().run(label));
        return bydauto.Log.calls.get(0);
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
