package lab.flom.control;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static lab.flom.control.PumpText.msg;
import static lab.flom.control.PumpText.raw;

final class FlomProtocol {
    static final String STATUS = "P1,Q2";
    static final String SETTINGS = "P1,Q3";
    static final String CYCLES = "P1,Q5";
    static final String START = "P1,G1,1";
    static final String STOP = "P1,G1,0";
    static final int MIN_FLOW = 10;
    static final int MAX_FLOW = 2000;

    enum Mode {
        STOPPED("已停止", "Stopped"), RUNNING("运行中", "Running"),
        STOPPING("停止中", "Stopping"), FAULT("泵故障", "Pump fault");
        final PumpText label;
        Mode(String chinese, String english) { this.label = msg(chinese, english); }
    }

    enum Kind { STATUS, SETTINGS, CYCLES, ACK, ERROR, OTHER }

    static final class Reply {
        final Kind kind;
        final Mode mode;
        final int flow;
        final String detail;

        Reply(Kind kind, Mode mode, int flow, String detail) {
            this.kind = kind;
            this.mode = mode;
            this.flow = flow;
            this.detail = detail;
        }
    }

    private static final Pattern Q2 = Pattern.compile("P1,Q2,([01D9]),00,([0-9]{5}),[0-9]{3}");
    private static final Pattern Q3 = Pattern.compile("P1,Q3,([0-9]+),([0-9]{5}),[0-9]{5},[0-9]{5},[0-9]{3},[0-9]{3}");
    private static final Pattern Q5 = Pattern.compile("P1,Q5,([0-9]{8})");
    private static final Pattern ERROR = Pattern.compile("P1,E,([0-9]{2})");

    static Reply parse(String line) {
        Matcher m = Q2.matcher(line);
        if (m.matches()) {
            Mode mode;
            switch (m.group(1)) {
                case "0": mode = Mode.STOPPED; break;
                case "1": mode = Mode.RUNNING; break;
                case "D": mode = Mode.STOPPING; break;
                default: mode = Mode.FAULT;
            }
            return new Reply(Kind.STATUS, mode, Integer.parseInt(m.group(2)), m.group(1));
        }
        m = Q3.matcher(line);
        if (m.matches()) return new Reply(Kind.SETTINGS, null, Integer.parseInt(m.group(2)), m.group(1));
        m = Q5.matcher(line);
        if (m.matches()) return new Reply(Kind.CYCLES, null, -1, m.group(1));
        m = ERROR.matcher(line);
        if (m.matches()) return new Reply(Kind.ERROR, null, -1, m.group(1));
        return new Reply(line.equals("P1,OK") ? Kind.ACK : Kind.OTHER, null, -1, line);
    }

    static PumpText error(String code) {
        PumpText detail = switch (code) {
            case "10" -> msg("未知命令", "Unknown command");
            case "20" -> msg("参数无效", "Invalid parameter");
            case "21" -> msg("参数超过上限", "Parameter above limit");
            case "22" -> msg("参数低于下限", "Parameter below limit");
            case "33" -> msg("泵暂时无法接收命令", "Pump temporarily unable to receive commands");
            case "35" -> msg("泵禁止该命令", "Command prohibited by the pump");
            case "61" -> msg("压力上限错误", "Upper pressure limit error");
            case "62" -> msg("压力下限错误", "Lower pressure limit error");
            case "66" -> msg("过热错误", "Overheating error");
            case "67" -> msg("电机旋转错误", "Motor rotation error");
            default -> msg("未识别的设备错误", "Unrecognized device error");
        };
        return raw("E," + code + " · ").then(detail);
    }

    static boolean validFlow(int flow) { return flow >= MIN_FLOW && flow <= MAX_FLOW; }

    static boolean deviceFault(String code) {
        return "61".equals(code) || "62".equals(code) || "66".equals(code) || "67".equals(code);
    }

    static String flowCommand(int flow) {
        if (!validFlow(flow)) throw new IllegalArgumentException("流量超出 0.010–2.000 mL/min");
        return String.format(Locale.ROOT, "P1,S3,%05d", flow);
    }

    static String flowText(int flow) {
        return flow < 0 ? "—" : String.format(Locale.ROOT, "%.3f", flow / 1000.0);
    }

    static byte[] encode(String command) { return (command + "\r\n").getBytes(StandardCharsets.US_ASCII); }

    static final class Frames {
        private final ByteArrayOutputStream partial = new ByteArrayOutputStream();
        private final ArrayDeque<String> complete = new ArrayDeque<>();
        private boolean invalid;

        void append(byte[] bytes, int length) {
            for (int i = 0; i < length; i++) {
                int b = bytes[i] & 255;
                if (b == '\r' || b == '\n') {
                    if (!invalid && partial.size() > 0) {
                        complete.add(new String(partial.toByteArray(), StandardCharsets.US_ASCII));
                    }
                    partial.reset();
                    invalid = false;
                } else if (b < 32 || b > 126 || partial.size() >= 128) {
                    invalid = true;
                } else if (!invalid) {
                    partial.write(b);
                }
            }
        }

        String next() { return complete.poll(); }
        void clear() { complete.clear(); partial.reset(); invalid = false; }
    }
}
