package com.opeldiag;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Подпись автора внизу главного экрана: название и версия, затем
 * «A. Radivilko · @andreiradivilko»; ник открывает Instagram автора.
 */
public class AuthorCredit extends LinearLayout {

    public static final String AUTHOR = "A. Radivilko";
    public static final String HANDLE = "@andreiradivilko";
    public static final String INSTAGRAM_URL = "https://www.instagram.com/andreiradivilko/";
    private static final int LINK_ORANGE = android.graphics.Color.rgb(255, 159, 10);

    public AuthorCredit(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(Ui.dp(context, 8), Ui.dp(context, 18), Ui.dp(context, 8), Ui.dp(context, 4));

        TextView caption = Ui.caption(context, "OPELDIAG " + AppLog.version(context));
        caption.setGravity(Gravity.CENTER);
        addView(caption, Ui.matchWrap());

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, Ui.dp(context, 8), 0, 0);

        TextView author = Ui.text(context, AUTHOR, 17, Ui.TEXT);
        author.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        row.addView(author);

        TextView dot = Ui.text(context, " · ", 17, Ui.MUTED);
        row.addView(dot);

        TextView handle = Ui.text(context, HANDLE, 17, LINK_ORANGE);
        handle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        handle.setPadding(Ui.dp(context, 4), Ui.dp(context, 6),
                Ui.dp(context, 4), Ui.dp(context, 6));
        handle.setContentDescription("Instagram " + HANDLE);
        handle.setOnClickListener(v -> openInstagram());
        row.addView(handle);

        addView(row, Ui.matchWrap());
    }

    private void openInstagram() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(INSTAGRAM_URL));
        Context context = getContext();
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(intent);
            AppLog.i("about", "открыт Instagram " + HANDLE);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, "Не найдено приложение для ссылки " + INSTAGRAM_URL,
                    Toast.LENGTH_LONG).show();
            AppLog.w("about", "Instagram не открылся: " + e.getMessage());
        }
    }
}
