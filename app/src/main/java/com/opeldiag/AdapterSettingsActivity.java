package com.opeldiag;

import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Настройки → Адаптер ELM327: выбор и смена запомненного адаптера. */
public class AdapterSettingsActivity extends BaseActivity {

    private TextView adapterTitle;
    private TextView adapterDetail;
    private Button adapterButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Адаптер ELM327");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 24));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        card.setBackground(Ui.card(this, 18, Ui.SURFACE, Ui.STROKE));
        TextView caption = Ui.caption(this, "Адаптер ELM327");
        caption.setPadding(0, 0, 0, Ui.dp(this, 8));
        card.addView(caption, Ui.matchWrap());

        adapterTitle = Ui.text(this, "", 15, Ui.TEXT);
        adapterTitle.setTypeface(Ui.medium(this));
        card.addView(adapterTitle, Ui.matchWrap());

        adapterDetail = Ui.text(this, "", 11.5f, Ui.MUTED);
        adapterDetail.setLineSpacing(Ui.dp(this, 2), 1f);
        adapterDetail.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        card.addView(adapterDetail, Ui.matchWrap());

        adapterButton = Ui.button(this, "Выбрать адаптер",
                v -> pickAdapter(this::onAdapterChanged));
        card.addView(adapterButton, Ui.matchWrap());
        content.addView(card, Ui.matchWrap());

        TextView note = Ui.text(this,
                "Адаптер выбирается один раз и запоминается. При следующих запусках приложение "
                        + "его не спрашивает; сюда заходят только чтобы сменить адаптер. "
                        + "Список берётся из спаренных устройств Bluetooth телефона.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), 0);
        content.addView(note, Ui.matchWrap());

        scroll.addView(content, Ui.matchWrap());
        setContentView(scroll);
        updateCard();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateCard();
    }

    private void updateCard() {
        if (adapterTitle == null) {
            return;
        }
        String address = Settings.deviceAddress(this);
        if (address != null) {
            adapterTitle.setText(Settings.deviceName(this));
            adapterDetail.setText("Сохранён: " + address
                    + "\nПриложение помнит его и не спрашивает при каждом запуске.");
            adapterButton.setText("Сменить адаптер");
        } else {
            adapterTitle.setText("Адаптер не выбран");
            adapterDetail.setText("Выбери один раз — приложение запомнит его.");
            adapterButton.setText("Выбрать адаптер");
        }
    }

    private void onAdapterChanged() {
        updateCard();
        Toast.makeText(this, "Адаптер сохранён: " + Settings.deviceName(this),
                Toast.LENGTH_SHORT).show();
    }
}
