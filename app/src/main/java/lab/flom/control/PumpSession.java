package lab.flom.control;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static lab.flom.control.FlomProtocol.*;
import static lab.flom.control.PumpText.*;

/** Owned by the single serial worker. Only reads are repeated after an uncertain result. */
final class PumpSession implements Closeable {
    interface Serial extends Closeable {
        int read(byte[] buffer, int timeoutMs) throws IOException;
        void write(byte[] bytes, int timeoutMs) throws IOException;
    }

    private final Serial serial;
    private final Consumer<String> log;
    private final Frames frames = new Frames();
    private final byte[] buffer = new byte[256];
    private boolean drainBeforeSend = true;
    private long lastSettingsAttempt;
    Reply status;
    Reply settings;
    String cycles;
    PumpText statusIssue;
    PumpText settingsIssue;
    boolean statusFault;
    long statusAt;

    PumpSession(Serial serial, Consumer<String> log) {
        this.serial = serial;
        this.log = log;
    }

    private Reply exchange(String command, Kind expected, int timeoutMs) throws IOException {
        return exchange(command, expected, timeoutMs, () -> true);
    }

    private Reply exchange(String command, Kind expected, int timeoutMs, BooleanSupplier allowed) throws IOException {
        try {
            if (drainBeforeSend) {
                drainBeforeSend = false;
                frames.clear();
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(350);
                while (System.nanoTime() < deadline && serial.read(buffer, 80) > 0) {
                    // Discard late bytes from a previous timeout before sending a new request.
                }
            }
            requireAllowed(allowed);
            log.accept("TX  " + command + " [CR LF]");
            serial.write(encode(command), 500);
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            String unexpected = null;
            while (System.nanoTime() < deadline) {
                int remaining = (int) TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                int count = serial.read(buffer, Math.max(1, Math.min(remaining, 150)));
                frames.append(buffer, count);
                String line;
                while ((line = frames.next()) != null) {
                    log.accept("RX  " + line);
                    Reply reply = parse(line);
                    if (reply.kind == Kind.ERROR) throw new Rejected(reply.detail);
                    if (reply.kind == expected) {
                        // A request has a single reply. Ignore additional buffered frames.
                        frames.clear();
                        return reply;
                    }
                    unexpected = line;
                }
            }
            drainBeforeSend = true;
            throw new Problem(unexpected == null ? msg("泵响应超时", "Pump response timed out")
                    : msg("未收到预期回包 · ", "Unexpected reply · ").then(raw(unexpected)));
        } catch (Rejected e) {
            frames.clear();
            throw e;
        } catch (IOException e) {
            drainBeforeSend = true;
            throw e;
        }
    }

    Reply queryStatus() throws IOException {
        try {
            status = exchange(STATUS, Kind.STATUS, 1100);
            statusAt = System.currentTimeMillis();
            statusIssue = null;
            statusFault = false;
            return status;
        } catch (IOException e) {
            status = null;
            statusIssue = failure(e);
            statusFault = e instanceof Rejected r && deviceFault(r.code);
            log.accept("!   Q2 · " + statusIssue.english());
            throw e;
        }
    }

    Reply querySettings() throws IOException {
        lastSettingsAttempt = System.nanoTime();
        try {
            settings = exchange(SETTINGS, Kind.SETTINGS, 1100);
            settingsIssue = null;
            return settings;
        } catch (IOException e) {
            settings = null;
            settingsIssue = failure(e);
            log.accept("!   Q3 · " + settingsIssue.english());
            throw e;
        }
    }

    void poll(boolean refreshSettings, BooleanSupplier continuePolling) {
        try {
            queryStatus();
            if (continuePolling.getAsBoolean() && (refreshSettings
                    || System.nanoTime() - lastSettingsAttempt >= TimeUnit.SECONDS.toNanos(10))) {
                querySettings();
            }
        } catch (IOException ignored) {
            // Each query updates the displayed error and invalidates its value.
        }
    }

    private void requireStopped() throws IOException {
        Reply current = queryStatus();
        if (current.mode != Mode.STOPPED) {
            throw new Problem(msg("需先停泵 · ", "Stop the pump first · ").then(current.mode.label));
        }
    }

    private PumpText write(String command, BooleanSupplier allowed) throws IOException {
        requireAllowed(allowed);
        try {
            exchange(command, Kind.ACK, 1200, allowed);
            return null;
        } catch (IOException e) {
            PumpText problem = failure(e);
            log.accept("!   " + command + " · " + problem.english());
            return problem;
        }
    }

    private static void requireAllowed(BooleanSupplier allowed) throws IOException {
        if (!allowed.getAsBoolean()) throw new Problem(msg("操作已取消", "Operation cancelled"));
    }

    PumpText start(int displayedFlow, BooleanSupplier allowed) throws IOException {
        return start(displayedFlow, allowed, false);
    }

    PumpText start(int displayedFlow, BooleanSupplier allowed, boolean strict) throws IOException {
        requireAllowed(allowed);
        requireStopped();
        requireAllowed(allowed);
        int confirmedFlow = querySettings().flow;
        if (!validFlow(confirmedFlow) || displayedFlow != confirmedFlow) {
            throw new Problem(msg("设定流量已变化或超范围，请核对后再启动",
                    "The flow setpoint changed or is out of range. Verify it before starting."));
        }
        requireAllowed(allowed);
        requireStopped();
        PumpText warning = write(START, allowed);
        status = null;
        return confirmMode(Mode.RUNNING, warning, allowed, strict);
    }

    PumpText stop(BooleanSupplier allowed) throws IOException {
        return stop(allowed, false);
    }

    PumpText stop(BooleanSupplier allowed, boolean strict) throws IOException {
        PumpText warning = write(STOP, allowed);
        status = null;
        return confirmMode(Mode.STOPPED, warning, allowed, strict);
    }

    private PumpText confirmMode(Mode expected, PumpText warning, BooleanSupplier allowed, boolean strict) throws IOException {
        PumpText last = raw("");
        for (int attempt = 0; attempt < 3; attempt++) {
            requireAllowed(allowed);
            try {
                Reply current = queryStatus();
                if (current.mode == expected) {
                    return msg("状态回读 · ", "Confirmed · ").then(expected.label).withWarning(warning);
                }
                last = current.mode.label;
                if (current.mode == Mode.FAULT) break;
            } catch (IOException e) {
                last = failure(e);
                // A program must never advance past an interrupted readback.
                if (strict) break;
            }
            if (attempt < 2) pause();
        }
        throw new Problem(msg("未确认", "Could not confirm: ").then(expected.label).then(raw(" · "))
                .then(last).withWarning(warning));
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Problem(msg("操作已中断", "Operation interrupted"));
        }
    }

    PumpText setFlow(int flow, BooleanSupplier allowed) throws IOException {
        String command = flowCommand(flow);
        requireAllowed(allowed);
        requireStopped();
        PumpText warning = write(command, allowed);
        settings = null;
        requireAllowed(allowed);
        Reply readback = querySettings();
        requireAllowed(allowed);
        queryStatus();
        if (readback.flow != flow) {
            throw new Problem(msg("设定流量未改变到目标值", "Flow setpoint did not match the requested value")
                    .withWarning(warning));
        }
        return msg("已回读 ", "Confirmed ").then(raw(flowText(flow) + " mL/min")).withWarning(warning);
    }

    PumpText quickReturn(boolean enabled, BooleanSupplier allowed) throws IOException {
        requireAllowed(allowed);
        requireStopped();
        String requested = enabled ? "2" : "1";
        PumpText warning = write("P1,S2," + requested, allowed);
        settings = null;
        requireAllowed(allowed);
        if (!requested.equals(querySettings().detail)) {
            throw new Problem(msg("快速回程模式未确认", "Quick return mode not confirmed").withWarning(warning));
        }
        return (enabled ? msg("已回读快速回程开启", "Quick return on, confirmed")
                : msg("已回读快速回程关闭", "Quick return off, confirmed")).withWarning(warning);
    }

    PumpText errorOutput(boolean enabled, BooleanSupplier allowed) throws IOException {
        requireAllowed(allowed);
        requireStopped();
        PumpText warning = write("P1,SE," + (enabled ? "1" : "0"), allowed);
        if (warning != null) throw new Problem(warning);
        return msg("泵已应答错误信号设置 · 协议未提供回读", "Error output setting acknowledged · Readback unavailable");
    }

    PumpText readCycles() throws IOException {
        cycles = null;
        cycles = exchange(CYCLES, Kind.CYCLES, 1100).detail;
        return msg("泵缸累计循环 · " + Long.parseLong(cycles) + " 次", "Pump cycles · " + Long.parseLong(cycles));
    }

    PumpText resetCycles(BooleanSupplier allowed) throws IOException {
        requireAllowed(allowed);
        requireStopped();
        PumpText warning = write("P1,R,4", allowed);
        requireAllowed(allowed);
        readCycles();
        if (!"00000000".equals(cycles)) {
            throw new Problem(msg("循环计数未确认归零", "Cycle count reset not confirmed").withWarning(warning));
        }
        return msg("已回读循环计数归零", "Cycle count reset to zero, confirmed").withWarning(warning);
    }

    PumpText resetError(BooleanSupplier allowed) throws IOException {
        requireAllowed(allowed);
        Mode mode;
        try {
            mode = queryStatus().mode;
        } catch (Rejected e) {
            if (!deviceFault(e.code)) throw e;
            mode = Mode.FAULT;
        }
        if (mode != Mode.FAULT && mode != Mode.STOPPED) {
            throw new Problem(msg("待泵停止后再清除故障", "Wait for the pump to stop before clearing the fault"));
        }
        PumpText warning = write("P1,R,2", allowed);
        return confirmMode(Mode.STOPPED, warning, allowed, false);
    }

    @Override public void close() throws IOException { serial.close(); }

    private static final class Rejected extends Problem {
        final String code;
        Rejected(String code) { super(error(code)); this.code = code; }
    }
}
