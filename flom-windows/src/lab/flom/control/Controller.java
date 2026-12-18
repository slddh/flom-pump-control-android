package lab.flom.control;

import com.sun.jna.Native;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.function.*;
import javax.swing.SwingUtilities;
import static lab.flom.control.PumpText.*;
import static lab.flom.control.FlomProtocol.*;

/** UI owns the request gates. Only the serial worker ever touches a PumpSession. */
final class Controller {
    interface Power extends StdCallLibrary { int SetThreadExecutionState(int flags); }
    // Windows can take seconds to load a native library for the first time.
    // Keep it off the serial worker so a manual STOP can never queue behind that load.
    final CompletableFuture<Power> powerApi = CompletableFuture.supplyAsync(() -> {
        Power api = Native.load("kernel32", Power.class);
        api.SetThreadExecutionState(0x80000000);
        return api;
    });
    boolean ready() { return powerApi.isDone() && !powerApi.isCompletedExceptionally(); }
    interface Action { PumpText perform(PumpSession session, BooleanSupplier allowed) throws IOException; }
    interface Opener { PumpSession.Serial open() throws IOException; }
    record State(boolean open, Reply status, Reply settings, PumpText issue, long readAt,
                 ProgramRunner.Progress progress) {}
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "FLOM serial"); t.setDaemon(true); return t;
    });
    private final Runnable refresh;
    private final Consumer<String> log;
    private PumpSession pump;
    private volatile boolean stopRequested, busy;
    private boolean closing;
    boolean program;
    State state = new State(false, null, null, null, 0, null);
    PumpText notice = raw("");

    Controller(Runnable refresh, Consumer<String> log) {
        this.refresh = refresh;
        this.log = log;
        worker.scheduleWithFixedDelay(() -> {
            if (pump == null || busy) return;
            pump.poll(false, () -> !busy);
            publish(null);
        }, 1, 1, TimeUnit.SECONDS);
    }

    static long now() { return System.nanoTime() / 1_000_000; }
    boolean idle() { return !busy; }
    boolean canStop() { return state.open() && !closing && !stopRequested; }
    private void publish(ProgramRunner.Progress progress) {
        State snapshot = pump == null ? new State(false, null, null, null, 0, null)
                : new State(true, pump.status, pump.status == null ? null : pump.settings,
                pump.statusIssue != null ? pump.statusIssue : pump.settingsIssue, pump.statusAt, progress);
        SwingUtilities.invokeLater(() -> { state = snapshot; refresh.run(); });
    }
    private void finish(PumpText result, boolean stopTask) {
        publish(null);
        log.accept((result.warning() ? "!   " : "    ") + result.english());
        SwingUtilities.invokeLater(() -> {
            if (stopRequested && !program && !stopTask) return; // a manual stop is queued
            notice = result;
            stopRequested = false;
            busy = closing = program = false;
            refresh.run();
        });
    }
    private void begin(PumpText text) {
        busy = true;
        notice = text;
        log.accept("    " + text.english());
        refresh.run();
    }
    private static PumpText error(Throwable ex) {
        PumpText e = failure(ex);
        return new PumpText(e.chinese(), e.english(), true);
    }
    void connect(Opener opener) {
        if (busy || state.open()) return;
        begin(msg("正在读取泵状态…", "Reading pump status…"));
        worker.execute(() -> {
            try {
                pump = new PumpSession(opener.open(), log);
                pump.poll(true, () -> true);
                finish(msg("串口已打开", "Serial port open"), false);
            } catch (IOException | RuntimeException | LinkageError e) { finish(error(e), false); }
        });
    }
    void close(Runnable after) {
        if (busy) return;
        closing = true;
        begin(msg("正在断开…", "Disconnecting…"));
        worker.execute(() -> {
            PumpText result = msg("已断开串口", "Disconnected");
            try { if (pump != null) pump.close(); }
            catch (IOException | RuntimeException e) { result = error(e); }
            pump = null;
            finish(result, false);
            SwingUtilities.invokeLater(after);
        });
    }
    void command(PumpText label, Action action) {
        if (busy || !state.open()) return;
        begin(label);
        worker.execute(() -> {
            try { finish(action.perform(pump, () -> !stopRequested), false); }
            catch (IOException | RuntimeException e) { finish(error(e), false); }
        });
    }
    void stop() {
        if (!canStop()) return;
        stopRequested = true;
        begin(msg("正在请求停泵，请核对泵面板…", "Requesting stop. Check the pump…"));
        if (program) return; // ProgramRunner performs and verifies the stop itself
        worker.execute(() -> {
            try { finish(pump.stop(() -> true), true); }
            catch (IOException | RuntimeException e) {
                finish(error(new Problem(msg("停泵未确认，请立即检查泵面板 · ",
                        "Stop unconfirmed. Check pump immediately · ").then(failure(e)))), true);
            }
        });
    }
    void run(PumpProgram plan, boolean running) {
        if (busy || !state.open() || !ready()) return;
        program = true;
        begin(msg("准备执行自动化…", "Preparing automation…"));
        worker.execute(() -> {
            PumpText result;
            try {
                Power power = powerApi.join();
                if (power.SetThreadExecutionState(0x80000001) == 0)
                    throw new Problem(msg("无法阻止自动睡眠，未开始计时", "Could not prevent idle sleep. Timer not started."));
                try {
                    ProgramRunner runner = new ProgramRunner(pump, Controller::now, ms -> {
                        long until = now() + ms;
                        while (!stopRequested && now() < until)
                            java.util.concurrent.locks.LockSupport.parkNanos(Math.max(1, Math.min(50, until - now())) * 1_000_000);
                    }, this::publish);
                    result = runner.run(plan, () -> true, () -> stopRequested, running);
                } finally { power.SetThreadExecutionState(0x80000000); }
            } catch (RuntimeException | IOException | LinkageError ex) {
                result = error(ex);
                if (stopRequested) {
                    try { result = pump.stop(() -> true); }
                    catch (IOException | RuntimeException e) { result = error(e); }
                }
            }
            finish(result, true);
        });
    }
}
