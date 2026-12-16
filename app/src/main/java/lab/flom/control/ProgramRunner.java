package lab.flom.control;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

import static lab.flom.control.FlomProtocol.*;
import static lab.flom.control.PumpText.*;

/** Runs exclusively on the USB worker. UI callbacks never schedule pump writes. */
final class ProgramRunner {
    enum Phase { PREPARING, RUNNING, STOPPING }
    record Progress(int index, Phase phase, long deadline) {}

    private final PumpSession pump;
    private final LongSupplier clock;
    private final LongConsumer wait;
    private final Consumer<Progress> update;
    private int index;
    private boolean mayBeRunning, stopAttempted;

    ProgramRunner(PumpSession pump, LongSupplier elapsedMillis, LongConsumer waitMillis, Consumer<Progress> update) {
        this.pump = pump;
        this.clock = elapsedMillis;
        this.wait = waitMillis;
        this.update = update;
    }

    private static void check(BooleanSupplier allowed) throws IOException {
        if (!allowed.getAsBoolean()) throw new Problem(msg("程序已取消", "Program cancelled"));
    }

    private static void verify(PumpText result) throws IOException {
        if (result.warning()) throw new Problem(result);
    }

    private void verifyRunning(BooleanSupplier allowed) throws IOException {
        check(allowed);
        Mode mode = pump.queryStatus().mode;
        if (mode != Mode.RUNNING) {
            if (mode == Mode.STOPPED) mayBeRunning = false;
            throw new Problem(msg("运行意外中断 · ", "Unexpected state · ").then(mode.label));
        }
    }

    private PumpText stop(BooleanSupplier connected) throws IOException {
        stopAttempted = true;
        update.accept(new Progress(index, Phase.STOPPING, 0));
        PumpText result = pump.stop(connected, true);
        mayBeRunning = false;
        return result;
    }

    private void startStep(int flow, BooleanSupplier allowed) throws IOException {
        update.accept(new Progress(index, Phase.PREPARING, 0));
        check(allowed);
        if (pump.queryStatus().mode != Mode.STOPPED)
            throw new Problem(msg("未确认停泵，无法执行", "Pump is not confirmed stopped"));
        check(allowed);
        if (pump.querySettings().flow != flow) verify(pump.setFlow(flow, allowed));
        check(allowed);
        stopAttempted = false;
        // Even if the START acknowledgement is lost, attempt a stop on failure.
        mayBeRunning = true;
        verify(pump.start(flow, allowed, true));
    }

    PumpText run(PumpProgram plan, BooleanSupplier connected, BooleanSupplier cancelled) {
        return run(plan, connected, cancelled, false);
    }

    PumpText run(PumpProgram plan, BooleanSupplier connected, BooleanSupplier cancelled, boolean alreadyRunning) {
        BooleanSupplier allowed = () -> connected.getAsBoolean() && !cancelled.getAsBoolean();
        long deadline = 0;
        try {
            if (alreadyRunning) {
                // A timer on an existing run must never start a stopped pump.
                mayBeRunning = true;
                verifyRunning(allowed);
                check(allowed);
                if (pump.querySettings().flow != plan.steps().get(0).flow())
                    throw new Problem(msg("当前设定流量已变化", "Current setpoint changed"));
                verifyRunning(allowed);
                deadline = clock.getAsLong();
            }
            for (index = 0; index < plan.steps().size(); index++) {
                PumpProgram.Step step = plan.steps().get(index);
                if (!mayBeRunning) {
                    startStep(step.flow(), allowed);
                    deadline = clock.getAsLong();
                }
                deadline += step.seconds() * 1000L;
                long nextStatus = clock.getAsLong() + 1000;
                long nextSettings = clock.getAsLong() + 10000;
                update.accept(new Progress(index, Phase.RUNNING, deadline));
                while (true) {
                    check(allowed);
                    long now = clock.getAsLong();
                    if (now >= deadline) break;
                    if (now < nextStatus) {
                        wait.accept(Math.min(deadline, nextStatus) - now);
                        continue;
                    }
                    verifyRunning(allowed);
                    now = clock.getAsLong();
                    if (now >= nextSettings && deadline - now > 1100) {
                        check(allowed);
                        if (pump.querySettings().flow != step.flow())
                            throw new Problem(msg("设定流量被更改", "Setpoint changed"));
                        nextSettings = clock.getAsLong() + 10000;
                    }
                    nextStatus = clock.getAsLong() + 1000;
                    update.accept(new Progress(index, Phase.RUNNING, deadline));
                }

                boolean last = index + 1 == plan.steps().size();
                if (!last) {
                    // Never restart after a panel stop, fault, missing response or long scheduling gap.
                    verifyRunning(allowed);
                    if (clock.getAsLong() - deadline > 2000)
                        throw new Problem(msg("切段超时，已取消后续步骤", "Transition late. Remaining steps cancelled."));
                    if (plan.steps().get(index + 1).flow() == step.flow()) continue;
                }
                verify(stop(connected));
                check(allowed);
            }
            return msg("程序完成 · 已确认停泵", "Program complete · Stop confirmed");
        } catch (IOException | RuntimeException error) {
            PumpText reason = cancelled.getAsBoolean() ? msg("程序已取消", "Program cancelled")
                    : msg("程序中止 · ", "Program aborted · ").then(failure(error));
            if (connected.getAsBoolean() && mayBeRunning && !stopAttempted) {
                try {
                    PumpText result = stop(connected);
                    if (result.warning()) reason = reason.then(raw("\n")).then(result);
                } catch (IOException | RuntimeException stopError) {
                    reason = reason.then(raw("\n")).then(failure(stopError));
                }
            }
            boolean stopped = connected.getAsBoolean() && pump.status != null && pump.status.mode == Mode.STOPPED;
            PumpText detail = stopped ? msg(" · 已确认停泵", " · Stop confirmed")
                    : msg("\n未确认停泵，请立即检查泵面板", "\nStop unconfirmed. Check the pump immediately.");
            if (cancelled.getAsBoolean() && !stopped) reason = reason.then(raw(" · ")).then(failure(error));
            PumpText result = reason.then(detail);
            return new PumpText(result.chinese(), result.english(), true);
        }
    }
}
