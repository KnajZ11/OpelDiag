package com.opeldiag;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Настройки → Пробег для калибровки: отдельный экран одометра. */
public class OdometerSettingsActivity extends BaseActivity {

    private OdometerCard card;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Пробег для калибровки");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 24));
        card = new OdometerCard(this);
        content.addView(card, Ui.matchWrap());

        TextView note = Ui.text(this,
                "Старт и текущий пробег хранятся в настройках и подставляются на экране «Поездка» "
                        + "при нажатии «Сбросить поездку» или «Начать поездку». Одометр через стандартный "
                        + "OBD не читается; PID 31 (счётчик с момента сброса кодов) и PID 21 проверяются "
                        + "кнопкой «Сканер».",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), 0);
        content.addView(note, Ui.matchWrap());

        scroll.addView(content, Ui.matchWrap());
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (card != null) {
            card.refresh();
        }
    }
}
