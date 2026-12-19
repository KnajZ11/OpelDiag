package com.opeldiag.core;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * Транспорт до адаптера ELM327: Bluetooth SPP, текстовые AT-команды.
 * Один экземпляр обслуживает одно соединение.
 */
public class Elm327Client {

    private static final UUID SPP_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private static final int DEFAULT_TIMEOUT_MS = 4000;
    private static final int POLL_INTERVAL_MS = 10;

    private volatile BluetoothSocket socket;
    private volatile InputStream input;
    private volatile OutputStream output;
    private volatile int totalTimeoutMs = DEFAULT_TIMEOUT_MS;

    /** Сколько ждать ответа на одну команду. Для автопоиска протокола нужно больше. */
    public void setTimeout(int millis) {
        totalTimeoutMs = millis;
    }

    /**
     * Разрешение BLUETOOTH_CONNECT проверяет MainActivity до выбора адаптера;
     * если его отозвали, SecurityException перехватывается в ObdLink.connect().
     */
    @SuppressLint("MissingPermission")
    public void connect(BluetoothDevice device) throws IOException {
        BluetoothSocket candidate = device.createRfcommSocketToServiceRecord(SPP_UUID);
        try {
            candidate.connect();
        } catch (IOException e) {
            try {
                candidate.close();
            } catch (IOException closeError) {
                android.util.Log.w("Elm327Client",
                        "не удалось закрыть сокет после ошибки: " + closeError.getMessage());
            }
            throw e;
        }
        InputStream in = candidate.getInputStream();
        OutputStream out = candidate.getOutputStream();
        socket = candidate;
        input = in;
        output = out;
    }

    public boolean isConnected() {
        return socket != null && socket.isConnected();
    }

    /** Отправляет AT-команду без завершающего CR и возвращает ответ без символа '>'. */
    public String sendCommand(String command) throws IOException {
        return sendRaw(command + "\r");
    }

    /** Отправляет строку как есть, CR нужно добавить самому. */
    public String sendRaw(String data) throws IOException {
        OutputStream out = output;
        if (out == null) {
            throw new IOException("нет соединения");
        }
        out.write(data.getBytes());
        out.flush();
        return readUntilPrompt();
    }

    private String readUntilPrompt() throws IOException {
        InputStream in = input;
        if (in == null) {
            throw new IOException("нет соединения");
        }
        StringBuilder buffer = new StringBuilder();
        long deadline = System.currentTimeMillis() + totalTimeoutMs;

        while (System.currentTimeMillis() < deadline) {
            int available = in.available();
            if (available > 0) {
                int symbol = in.read();
                if (symbol < 0) {
                    break;
                }
                if (symbol == '>') {
                    break;
                }
                buffer.append((char) symbol);
            } else {
                sleep(POLL_INTERVAL_MS);
            }
        }

        return buffer.toString().trim();
    }

    private void sleep(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void close() {
        BluetoothSocket current = socket;
        socket = null;
        input = null;
        output = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
                // закрытие в фоне: повторять нечего
            }
        }
    }
}
