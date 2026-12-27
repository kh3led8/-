package com.qinarabic.commands;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The look shared by the three screens. */
final class Ui {
    static final int BLUE = 0xFF1F5FA8, GREEN = 0xFF1B6E5A, GREY = 0xFF37474F, MUTED = 0xFFB0BEC5;

    /** Sets a scrolling right-to-left page as the activity's content and returns it. */
    static LinearLayout page(Activity activity) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page.setPadding(dp(activity, 24), dp(activity, 16), dp(activity, 24), dp(activity, 16));
        ScrollView scroll = new ScrollView(activity);
        scroll.setBackgroundColor(0xFF0F1419);
        scroll.addView(page);
        activity.setContentView(scroll);
        return page;
    }

    static TextView text(Context context, int sp, int color, String text) {
        TextView view = new TextView(context);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setText(text);
        // Otherwise a line that starts with Chinese or "ABS" flips to left-to-right.
        view.setTextDirection(View.TEXT_DIRECTION_RTL);
        return view;
    }

    static Button button(Context context, String label, int color, Runnable action) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(22);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.setMinimumHeight(dp(context, 92));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
