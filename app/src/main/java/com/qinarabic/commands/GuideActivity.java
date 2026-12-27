package com.qinarabic.commands;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Offline list of the car's Chinese dashboard messages, most urgent first. */
public class GuideActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.page(this);
        page.addView(Ui.text(this, 20, Color.WHITE,
                "قارن شكل الضوء ولونه، أو الكلمات الصينية، بالقائمة. إذا كان الضوء أحمر فتوقف في مكان آمن أولًا.\n"
                        + "المصدر: دليل BYD لسيارة Qin PLUS DM-i موديل 2025. ما عليه * نصيحة عامة لا يشرحها الدليل."));
        for (Guide.Group group : Guide.GROUPS) {
            TextView heading = Ui.text(this, 24, group.color, group.title);
            heading.setPadding(0, Ui.dp(this, 24), 0, 0);
            page.addView(heading);
            for (String[] message : group.messages) {
                TextView chinese = Ui.text(this, 26, Color.WHITE, message[0]);
                chinese.setPadding(0, Ui.dp(this, 14), 0, 0);
                page.addView(chinese);
                page.addView(Ui.text(this, 20, Color.WHITE, message[1]));
                page.addView(Ui.text(this, 18, Ui.MUTED, message[2]));
            }
        }
    }
}
