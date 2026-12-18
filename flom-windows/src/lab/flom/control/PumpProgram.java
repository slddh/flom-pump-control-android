package lab.flom.control;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A saved recipe contains values only. It can never resume a running pump. */
record PumpProgram(List<Step> steps) {
    static final int MAX_STEPS = 20;

    record Step(int flow, int seconds) {
        Step {
            if (!FlomProtocol.validFlow(flow) || seconds < 1 || seconds > 359999)
                throw new IllegalArgumentException("Invalid step");
        }
    }

    PumpProgram {
        steps = List.copyOf(steps);
        if (steps.isEmpty() || steps.size() > MAX_STEPS) throw new IllegalArgumentException("Invalid step count");
    }

    static int parseFlow(String input) {
        String value = input.trim().replace(',', '.');
        if (!value.matches("(?:[0-9]+(?:\\.[0-9]{0,3})?|\\.[0-9]{1,3})"))
            throw new IllegalArgumentException("0.010–2.000 mL/min");
        try {
            int flow = new BigDecimal(value).movePointRight(3).intValueExact();
            if (FlomProtocol.validFlow(flow)) return flow;
        } catch (ArithmeticException ignored) { }
        throw new IllegalArgumentException("0.010–2.000 mL/min");
    }

    long totalSeconds() {
        long total = 0;
        for (Step step : steps) total += step.seconds;
        return total;
    }

    static String duration(long seconds) {
        if (seconds < 0) throw new IllegalArgumentException("Negative duration");
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    String encode() {
        StringBuilder data = new StringBuilder();
        for (Step step : steps) {
            if (data.length() != 0) data.append(',');
            data.append(step.flow).append(':').append(step.seconds);
        }
        return data.toString();
    }

    static PumpProgram decode(String data) {
        ArrayList<Step> result = new ArrayList<>();
        for (String item : data.split(",", -1)) {
            String[] pair = item.split(":", -1);
            if (pair.length != 2) throw new IllegalArgumentException("Invalid program");
            result.add(new Step(Integer.parseInt(pair[0]), Integer.parseInt(pair[1])));
        }
        return new PumpProgram(result);
    }
}
