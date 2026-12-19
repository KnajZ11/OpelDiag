package com.opeldiag.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Порядок опроса для медленной K-линии.
 * Обороты и скорость читаются каждый такт, остальные датчики — по кругу,
 * чтобы не тратить 4 секунды на полный набор перед каждым обновлением.
 */
public final class PollScheduler {

    private PollScheduler() {
    }

    /** Список датчиков на такт. VOLTAGE опрашивается только на тактах 5, 11, ... */
    public static List<Sensor> due(int tick) {
        List<Sensor> list = new ArrayList<>();
        list.add(Sensor.RPM);
        list.add(Sensor.SPEED);
        int phase = Math.floorMod(tick, 6);
        switch (phase) {
            case 0:
            case 3:
                list.add(Sensor.MAP);
                list.add(Sensor.LOAD);
                break;
            case 1:
            case 4:
                list.add(Sensor.COOLANT);
                list.add(Sensor.INTAKE);
                break;
            case 2:
                list.add(Sensor.THROTTLE);
                break;
            case 5:
                list.add(Sensor.THROTTLE);
                list.add(Sensor.VOLTAGE);
                break;
            default:
                break;
        }
        return list;
    }
}
