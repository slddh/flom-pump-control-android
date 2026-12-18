package lab.flom.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static lab.flom.control.FlomProtocol.*;

/** JVM regression checks using the Windows pump captures and documented reply formats. */
public final class ProtocolCheck {
    private static final String STOPPED = "P1,Q2,0,00,00000,000";
    private static final String RUNNING = "P1,Q2,1,00,00450,000";
    private static final String SETPOINT = "P1,Q3,2,01000,00000,00000,000,000";

    public static void main(String[] args) throws IOException {
        framing();
        check(parse(STOPPED).mode == Mode.STOPPED, "stopped capture");
        check(parse(RUNNING).mode == Mode.RUNNING && parse(RUNNING).flow == 450, "running capture");
        check(parse("P1,Q2,D,00,00010,000").mode == Mode.STOPPING, "stopping");
        check(parse("P1,Q2,9,00,00000,000").mode == Mode.FAULT, "fault");
        check(parse(SETPOINT).flow == 1000 && parse(SETPOINT).detail.equals("2"), "setpoint capture");
        check(parse("P1,Q5,01234567").detail.equals("01234567"), "cycle count");
        check(parse("P1,E,35").kind == Kind.ERROR, "error capture");
        check(parse("P2,OK").kind == Kind.OTHER && parse("P1,OKjunk").kind == Kind.OTHER, "strict framing");
        check(flowCommand(10).equals("P1,S3,00010") && flowCommand(2000).equals("P1,S3,02000"), "flow limits");
        check(!validFlow(9) && !validFlow(2001), "reject out of range");

        FakeSerial start = new FakeSerial(STOPPED, SETPOINT, STOPPED, "P1,OK", RUNNING);
        try (PumpSession pump = session(start)) {
            PumpText result = pump.start(1000, () -> true);
            check(result.chinese().contains("运行中") && result.english().contains("Running"), "start verified by Q2 in both languages");
            start.expect(STATUS, SETTINGS, STATUS, START, STATUS);
        }

        FakeSerial changed = new FakeSerial(STOPPED, SETPOINT);
        try (PumpSession pump = session(changed)) {
            expectFailure(() -> pump.start(500, () -> true), "设定流量已变化");
            changed.expect(STATUS, SETTINGS);
        }

        FakeSerial cancelled = new FakeSerial(STOPPED);
        try (PumpSession pump = session(cancelled)) {
            expectFailure(() -> pump.start(1000, () -> cancelled.sent.isEmpty()), "操作已取消");
            cancelled.expect(STATUS);
        }

        FakeSerial stop = new FakeSerial("P1,E,35", STOPPED);
        try (PumpSession pump = session(stop)) {
            PumpText result = pump.stop(() -> true);
            check(result.chinese().contains("已停止") && result.english().contains("Stopped")
                    && result.english().contains("E,35") && result.warning(), "stop preserves rejection and status in both languages");
            stop.expect(STOP, STATUS);
        }

        FakeSerial stopTransition = new FakeSerial("P1,OK", "P1,Q2,D,00,00010,000", STOPPED);
        try (PumpSession pump = session(stopTransition)) {
            check(pump.stop(() -> true).chinese().contains("已停止"), "wait for stop transition");
            stopTransition.expect(STOP, STATUS, STATUS);
        }

        FakeSerial stillRunning = new FakeSerial("P1,OK", RUNNING, RUNNING, RUNNING);
        try (PumpSession pump = session(stillRunning)) {
            expectFailure(() -> pump.stop(() -> true), "未确认已停止");
            check(pump.status.mode == Mode.RUNNING, "ACK cannot override running state");
            stillRunning.expect(STOP, STATUS, STATUS, STATUS);
        }

        FakeSerial timeout = new FakeSerial(RUNNING, null, STOPPED);
        try (PumpSession pump = session(timeout)) {
            pump.queryStatus();
            expectFailure(pump::queryStatus, "超时");
            check(pump.status == null, "timeout invalidates stale status");
            check(pump.statusIssue.english().equals("Pump response timed out"), "timeout message in English");
            check(pump.queryStatus().mode == Mode.STOPPED, "read-only recovery");
            timeout.expect(STATUS, STATUS, STATUS);
        }

        FakeSerial flow = new FakeSerial(STOPPED, "P1,OK", SETPOINT, STOPPED);
        try (PumpSession pump = session(flow)) {
            check(pump.setFlow(1000, () -> true).chinese().contains("已回读"), "setpoint confirmed in Q3");
            flow.expect(STATUS, "P1,S3,01000", SETTINGS, STATUS);
        }

        FakeSerial rejectedFlow = new FakeSerial(STOPPED, "P1,OK", SETPOINT, STOPPED);
        try (PumpSession pump = session(rejectedFlow)) {
            expectFailure(() -> pump.setFlow(500, () -> true), "未改变到目标值");
            rejectedFlow.expect(STATUS, "P1,S3,00500", SETTINGS, STATUS);
        }

        FakeSerial blockedFlow = new FakeSerial(RUNNING);
        try (PumpSession pump = session(blockedFlow)) {
            expectFailure(() -> pump.setFlow(500, () -> true), "需先停泵");
            blockedFlow.expect(STATUS);
        }

        FakeSerial maintenance = new FakeSerial(STOPPED, "P1,OK", SETPOINT, STOPPED, "P1,OK",
                "P1,Q5,00000000", "P1,E,67", "P1,OK", STOPPED, STOPPED, "P1,OK");
        try (PumpSession pump = session(maintenance)) {
            check(pump.quickReturn(true, () -> true).chinese().contains("开启"), "quick return readback");
            check(pump.resetCycles(() -> true).chinese().contains("归零"), "cycle readback");
            check(pump.resetError(() -> true).chinese().contains("已停止"), "fault reset");
            check(pump.errorOutput(true, () -> true).chinese().contains("应答"), "error output acknowledgement");
            maintenance.expect(STATUS, "P1,S2,2", SETTINGS, STATUS, "P1,R,4", CYCLES,
                    STATUS, "P1,R,2", STATUS, STATUS, "P1,SE,1");
        }
        System.out.println("PASS: FLOM framing, captured replies, start/stop, readback, timeout and maintenance");
    }

    private static void framing() {
        Frames frames = new Frames();
        append(frames, "P1,Q2,1,00,");
        check(frames.next() == null, "incomplete packet");
        append(frames, "00450,000\r\nP1,OK\r\n");
        check(RUNNING.equals(frames.next()) && "P1,OK".equals(frames.next()), "split and coalesced frames");
        append(frames, "P1,OK\u0000\r\n" + "x".repeat(150) + "\rP1,E,35\n");
        check("P1,E,35".equals(frames.next()) && frames.next() == null, "discard corrupt frames");
    }

    private static void append(Frames frames, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        frames.append(bytes, bytes.length);
    }

    private static PumpSession session(FakeSerial fake) { return new PumpSession(fake, line -> {}); }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private interface Attempt { void run() throws IOException; }

    private static void expectFailure(Attempt action, String message) throws IOException {
        try {
            action.run();
            throw new AssertionError("Expected failure: " + message);
        } catch (IOException expected) {
            check(expected.getMessage().contains(message), "Unexpected failure: " + expected.getMessage());
        }
    }

    private static final class FakeSerial implements PumpSession.Serial {
        final List<String> sent = new ArrayList<>();
        final String[] replies;
        final ArrayDeque<byte[]> data = new ArrayDeque<>();

        FakeSerial(String... replies) { this.replies = replies; }

        @Override public int read(byte[] buffer, int timeoutMs) throws IOException {
            byte[] bytes = data.poll();
            if (bytes != null) {
                System.arraycopy(bytes, 0, buffer, 0, bytes.length);
                return bytes.length;
            }
            try { Thread.sleep(Math.min(10, timeoutMs)); }
            catch (InterruptedException e) { throw new IOException(e); }
            return 0;
        }

        @Override public void write(byte[] bytes, int timeoutMs) {
            String wire = new String(bytes, StandardCharsets.US_ASCII);
            check(wire.endsWith("\r\n"), "wire CRLF");
            check(sent.size() < replies.length, "unexpected extra command " + wire);
            String reply = replies[sent.size()];
            sent.add(wire.substring(0, wire.length() - 2));
            if (reply != null) {
                data.add(reply.substring(0, 4).getBytes(StandardCharsets.US_ASCII));
                data.add(encode(reply.substring(4)));
            }
        }

        void expect(String... commands) { check(sent.equals(List.of(commands)), "Unexpected command list: " + sent); }
        @Override public void close() {}
    }
}
