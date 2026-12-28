package com.qinarabic.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import com.byd.autovoice.automata.AutomatedExecuteAidlInterface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class MainActivityTest {
    private final Application app = RuntimeEnvironment.getApplication();

    @Test public void tapSendsTheChinesePhraseAfterArmingTheAssistant() throws Exception {
        CountDownLatch called = new CountDownLatch(1);
        List<String> received = new ArrayList<>();
        installAssistant(new AutomatedExecuteAidlInterface.Stub() {
            @Override public void c3(int state, String text) {
                received.add(state + text);
                called.countDown();
            }
        });

        MainActivity activity = open();
        tap(activity, "إغلاق كل النوافذ");

        assertTrue(called.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("0关闭全部车窗"), received);
        Intent arm = shadowOf(app).getBroadcastIntents().get(0);
        assertEquals(MainActivity.ARM, arm.getAction());
        assertEquals(MainActivity.ASSISTANT, arm.getPackage());
        assertEquals("1", arm.getStringExtra("TEST_TASKS"));
    }

    @Test public void saysSoWhenTheAssistantIsMissing() {
        MainActivity activity = open();
        tap(activity, "تشغيل المكيف");
        assertTrue(shows(activity, "لم أجد مساعد BYD"));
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

    private void installAssistant(AutomatedExecuteAidlInterface.Stub stub) {
        PackageInfo info = new PackageInfo();
        info.packageName = MainActivity.ASSISTANT;
        info.versionName = "test";
        shadowOf(app.getPackageManager()).installPackage(info);
        shadowOf(app).setComponentNameAndServiceForBindService(
                new ComponentName(MainActivity.ASSISTANT, MainActivity.SERVICE), stub);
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
