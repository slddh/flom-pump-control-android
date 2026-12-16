package lab.flom.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static lab.flom.control.FlomProtocol.*;

/** JVM-only regression checks for program validation and execution. */
public final class ProgramCheck {
    public static void main(String[] args) throws IOException {
        programValues();
        singleAndTiming();
        segmentedAndSameFlow();
        setupFailure();
        cancellationAndDisconnect();
        noRestartOnStopOrFault();
        attachedTimer();
        transitionChecks();
        System.out.println("PASS: pump program validation, timing, transitions and abort handling");
    }

    private static void programValues() {
        check(PumpProgram.parseFlow(" 0.450 ") == 450, "parse decimal flow");
        check(PumpProgram.parseFlow("1") == 1000, "integer mL/min");
        expectIllegal(() -> PumpProgram.parseFlow("450"));
        PumpProgram p = new PumpProgram(List.of(new PumpProgram.Step(450, 65)));
        check(p.totalSeconds() == 65, "duration total");
        check(PumpProgram.duration(3661).equals("01:01:01"), "duration formatting");
        check(PumpProgram.decode(p.encode()).equals(p), "program round trip");
        expectIllegal(() -> new PumpProgram(List.of(new PumpProgram.Step(9, 1))));
        expectIllegal(() -> PumpProgram.parseFlow("not a flow"));
        expectIllegal(() -> PumpProgram.duration(-1));
        expectIllegal(() -> PumpProgram.parseFlow("0.0101"));
        expectIllegal(() -> PumpProgram.decode("500:60,"));
        expectIllegal(() -> new PumpProgram(List.of()));
        expectIllegal(() -> new PumpProgram(java.util.Collections.nCopies(21, new PumpProgram.Step(500, 10))));
        expectIllegal(() -> new PumpProgram.Step(100, 0));
        expectIllegal(() -> new PumpProgram.Step(100, 360000));
        check(new PumpProgram(java.util.Collections.nCopies(20, new PumpProgram.Step(2000, 359999)))
                .totalSeconds() == 7199980L, "long program");
    }

    private static void singleAndTiming() throws IOException {
        FakeSerial serial = new FakeSerial();
        try (PumpSession pump = session(serial)) {
            AtomicLong clock = new AtomicLong();
            List<ProgramRunner.Progress> progress = new ArrayList<>();
            ProgramRunner runner = new ProgramRunner(pump, clock::get, ms -> clock.addAndGet(ms), progress::add);
            PumpText result = runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 3))), () -> true, () -> false);
            check(!result.warning(), "normal run has no warning");
            check(serial.commands.contains(START) && serial.commands.contains(STOP), "single segment starts and stops");
            check(clock.get() == 3000, "segment runs for requested duration");
            check(!progress.isEmpty(), "progress reported");
        }
    }

    private static void segmentedAndSameFlow() throws IOException {
        FakeSerial serial = new FakeSerial();
        try (PumpSession pump = session(serial)) {
            AtomicLong clock = new AtomicLong();
            ProgramRunner runner = new ProgramRunner(pump, clock::get, ms -> clock.addAndGet(ms), p -> {});
            runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 2), new PumpProgram.Step(450, 2),
                    new PumpProgram.Step(600, 1))), () -> true, () -> false);
            check(count(serial.commands, START) == 2, "same-flow adjacent segments do not restart");
            check(count(serial.commands, STOP) == 2, "stop at segment boundary and final completion");
            check(serial.commands.contains("P1,S3,00600"), "next distinct flow applied");
        }
    }

    private static void setupFailure() throws IOException {
        FakeSerial serial = new FakeSerial();
        serial.rejectFlow = true;
        try (PumpSession pump = session(serial)) {
            AtomicLong clock = new AtomicLong();
            ProgramRunner runner = new ProgramRunner(pump, clock::get, ms -> clock.addAndGet(ms), p -> {});
            PumpText result = runner.run(new PumpProgram(List.of(new PumpProgram.Step(600, 1))), () -> true, () -> false);
            check(result.warning(), "set failure produces warning");
            check(!serial.commands.contains(START), "failed setpoint does not start");
        }
    }

    private static void cancellationAndDisconnect() throws IOException {
        FakeSerial cancelSerial = new FakeSerial();
        try (PumpSession pump = session(cancelSerial)) {
            AtomicLong clock = new AtomicLong();
            ProgramRunner runner = new ProgramRunner(pump, clock::get, ms -> clock.addAndGet(ms), p -> {});
            runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 10))), () -> true, () -> clock.get() >= 1000);
            check(cancelSerial.commands.contains(STOP), "manual cancellation stops pump");
        }
        FakeSerial disconnect = new FakeSerial();
        try (PumpSession pump = session(disconnect)) {
            AtomicLong clock = new AtomicLong();
            ProgramRunner runner = new ProgramRunner(pump, clock::get, ms -> clock.addAndGet(ms), p -> {});
            runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 5), new PumpProgram.Step(600, 2))),
                    () -> clock.get() < 1000, () -> false);
            check(!disconnect.commands.contains(STOP), "disconnect does not send stop command");
            check(!disconnect.commands.contains("P1,S3,00600"), "disconnect sends no later segment");
        }
    }

    private static void noRestartOnStopOrFault() throws IOException {
        FakeSerial serial = new FakeSerial();
        serial.failStop = true;
        try (PumpSession pump = session(serial)) {
            AtomicLong clock = new AtomicLong();
            ProgramRunner runner = new ProgramRunner(pump, clock::get, ms -> clock.addAndGet(ms), p -> {});
            PumpText result = runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 5), new PumpProgram.Step(600, 2))),
                    () -> true, () -> false);
            check(result.warning(), "stop refusal reported");
            check(!serial.commands.contains("P1,S3,00600"), "no next segment after stop refusal");
        }
        FakeSerial external = new FakeSerial();
        AtomicLong ec = new AtomicLong();
        try (PumpSession pump = session(external)) {
            ProgramRunner runner = new ProgramRunner(pump, ec::get, ms -> { ec.addAndGet(ms); if (ec.get() >= 1000) external.externalStop = true; }, p -> {});
            runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 5), new PumpProgram.Step(600, 2))), () -> true, () -> false);
            check(!external.commands.contains("P1,S3,00600"), "external stop does not advance program");
        }
        FakeSerial fault = new FakeSerial();
        AtomicLong fc = new AtomicLong();
        try (PumpSession pump = session(fault)) {
            ProgramRunner runner = new ProgramRunner(pump, fc::get, ms -> { fc.addAndGet(ms); if (fc.get() >= 1000) fault.fault = true; }, p -> {});
            runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 5), new PumpProgram.Step(600, 2))), () -> true, () -> false);
            check(!fault.commands.contains("P1,S3,00600"), "fault does not start later segment");
        }
        FakeSerial mismatch = new FakeSerial(); mismatch.mismatchReadback = true;
        try (PumpSession pump = session(mismatch)) {
            AtomicLong mc = new AtomicLong();
            ProgramRunner runner = new ProgramRunner(pump, mc::get, ms -> mc.addAndGet(ms), p -> {});
            PumpText result = runner.run(new PumpProgram(List.of(new PumpProgram.Step(600, 2))), () -> true, () -> false);
            check(result.warning() && !mismatch.commands.contains(START), "mismatched setup readback prevents start");
        }
        FakeSerial boundaryCancel = new FakeSerial();
        AtomicLong bc = new AtomicLong();
        try (PumpSession pump = session(boundaryCancel)) {
            ProgramRunner runner = new ProgramRunner(pump, bc::get, bc::addAndGet, p -> {});
            runner.run(new PumpProgram(List.of(new PumpProgram.Step(450, 2), new PumpProgram.Step(600, 2))),
                    () -> true, () -> boundaryCancel.commands.contains(STOP));
            check(count(boundaryCancel.commands, STOP) == 1, "one stop at cancellation boundary");
            check(!boundaryCancel.commands.contains("P1,S3,00600"), "cancel after boundary stop prevents next segment");
        }
    }

    private static void attachedTimer() throws IOException {
        PumpProgram timer = new PumpProgram(List.of(new PumpProgram.Step(450, 8)));
        for (boolean active : new boolean[]{true, false}) {
            FakeSerial serial = new FakeSerial();
            serial.running = active;
            AtomicLong clock = new AtomicLong();
            try (PumpSession pump = session(serial)) {
                var runner = new ProgramRunner(pump, clock::get, clock::addAndGet, p -> {});
                PumpText result = runner.run(timer, () -> true, () -> false, true);
                check(!serial.commands.contains(START), "attaching never sends a start");
                check(!serial.commands.contains("P1,S3,00450"), "attached pump keeps its flow");
                check(result.warning() != active, "unexpected state blocks attachment");
                check(clock.get() == (active ? 8000 : 0), "timer begins at attachment");
                check(count(serial.commands, STOP) == (active ? 1 : 0), "stop only on an active run");
            }
        }
    }

    private static void transitionChecks() throws IOException {
        PumpProgram plan = PumpProgram.decode("450:5,600:2");
        for (int scenario = 0; scenario < 4; scenario++) {
            FakeSerial serial = new FakeSerial();
            serial.warnStop = scenario == 0;
            serial.rejectStart = scenario == 1;
            int extra = scenario == 2 ? 8000 : 0;
            boolean drop = scenario == 3;
            AtomicLong clock = new AtomicLong();
            try (PumpSession pump = session(serial)) {
                var runner = new ProgramRunner(pump, clock::get, ms -> {
                    clock.addAndGet(ms + extra);
                    serial.dropOne = drop;
                }, p -> {});
                PumpText result = runner.run(plan, () -> true, () -> false);
                check(result.warning(), "unsafe transition must abort: " + scenario);
                check(!serial.commands.contains("P1,S3,00600"), "no next step on warning");
                check(count(serial.commands, STOP) == 1, "one stop attempt, no retry");
                check(count(serial.commands, START) == 1, "no repeated start");
            }
        }
    }

    private static PumpSession session(FakeSerial fake) { return new PumpSession(fake, line -> {}); }
    private static int count(List<String> values, String target) { return (int) values.stream().filter(target::equals).count(); }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static void expectIllegal(Runnable r) { try { r.run(); throw new AssertionError("expected invalid argument"); } catch (IllegalArgumentException expected) {} }

    private static final class FakeSerial implements PumpSession.Serial {
        final List<String> commands = new ArrayList<>();
        int flow = 450;
        boolean running;
        boolean rejectFlow;
        boolean failStop;
        boolean warnStop, rejectStart, dropOne;
        boolean mismatchReadback;
        boolean externalStop;
        boolean fault;
        @Override public void write(byte[] bytes, int timeout) throws IOException {
            String command = new String(bytes, StandardCharsets.US_ASCII).trim();
            commands.add(command);
            if (dropOne) {
                dropOne = false;
                throw new IOException("simulated communication failure");
            }
            switch (command) {
                case STATUS -> reply("P1,Q2," + (fault ? "9" : (externalStop ? "0" : (running ? "1" : "0"))) + ",00,00450,000");
                case SETTINGS -> reply(String.format(java.util.Locale.ROOT, "P1,Q3,2,%05d,00000,00000,000,000", mismatchReadback ? 450 : flow));
                case START -> { running = true; reply(rejectStart ? "P1,E,35" : "P1,OK"); }
                case STOP -> { if (!failStop) running = false; reply(failStop || warnStop ? "P1,E,35" : "P1,OK"); }
                default -> {
                    if (command.startsWith("P1,S3,")) { if (rejectFlow) reply("P1,E,35"); else { flow = Integer.parseInt(command.substring(6)); reply("P1,OK"); } }
                    else reply("P1,OK");
                }
            }
        }
        private void reply(String s) { incoming = (s + "\r\n").getBytes(StandardCharsets.US_ASCII); }
        byte[] incoming;
        @Override public int read(byte[] buffer, int timeout) { if (incoming == null) return 0; int n = Math.min(incoming.length, buffer.length); System.arraycopy(incoming, 0, buffer, 0, n); incoming = null; return n; }
        @Override public void close() {}
    }
}
