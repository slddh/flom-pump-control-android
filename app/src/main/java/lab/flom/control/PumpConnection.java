package lab.flom.control;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static lab.flom.control.FlomProtocol.Reply;
import static lab.flom.control.PumpText.*;

/** Owns the USB handle and the serial worker across Activity recreation. */
final class PumpConnection {
    // Only the current program has process lifetime. Never recreate it from disk.
    static PumpConnection running;
    private static final String INTERRUPTED = "pendingStopVerification";
    private static final PumpText LOST = msg("程序中断，未确认停泵。请立即检查泵面板。",
            "Program interrupted. Stop unconfirmed. Check the pump immediately.");
    private CountDownLatch cancellation;
    private ProgramService service;
    private boolean disposed;
    private boolean attachToRun;
    PumpProgram program;
    ProgramRunner.Progress progress;
    private static final String USB_PERMISSION = "lab.flom.control.USB_PERMISSION";
    private static final PumpText DETACHED = msg("USB 已拔出，泵状态未知", "USB disconnected. Pump status unknown.");
    private final Context app;
    private final UsbManager usb;
    final CommandLog log;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable pollTask = () -> poll(false);
    private Runnable observer;
    private PumpUsb.Port pendingPort;
    private PendingIntent pendingPermission;
    private volatile boolean visible, englishLog;
    private volatile int generation, operationVersion, foregroundEpoch;
    private boolean polling, refreshPending;
    private PumpSession session; // Serial worker only.

    // UI-thread state. The Activity only reads these fields.
    int stopBits;
    PumpUsb.Port activePort;
    boolean connected, opening, busy, stopping;
    Reading reading = new Reading(null);
    PumpText pendingOperation, notice;
    boolean noticeError;

    static final class Reading {
        final Reply status, settings;
        final PumpText statusIssue, settingsIssue;
        final boolean statusFault;
        final String cycles;
        final long statusAt;

        Reading(PumpSession session) {
            status = session == null ? null : session.status;
            settings = session == null ? null : session.settings;
            statusIssue = session == null ? null : session.statusIssue;
            settingsIssue = session == null ? null : session.settingsIssue;
            statusFault = session != null && session.statusFault;
            cycles = session == null ? null : session.cycles;
            statusAt = session == null ? 0 : session.statusAt;
        }
    }

    private final BroadcastReceiver usbEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (USB_PERMISSION.equals(intent.getAction())) {
                PumpUsb.Port port = pendingPort;
                clearPermission();
                if (port != null && usb.hasPermission(port.device)) open(port);
                else if (port != null) connectionFailed(msg("未获得 USB 访问权限", "USB permission denied"));
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())) {
                UsbDevice removed = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice.class);
                if (removed != null && ((activePort != null && removed.equals(activePort.device))
                        || (pendingPort != null && removed.equals(pendingPort.device)))) {
                    disconnect(DETACHED, true);
                }
            }
        }
    };

    PumpConnection(Context context, int stopBits) {
        app = context.getApplicationContext();
        usb = app.getSystemService(UsbManager.class);
        log = new CommandLog(app.getFilesDir());
        this.stopBits = stopBits;
        if (app.getSharedPreferences("automation", 0).getBoolean(INTERRUPTED, false)) {
            notice = LOST;
            noticeError = true;
        }
        IntentFilter filter = new IntentFilter(USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        app.registerReceiver(usbEvents, filter, Context.RECEIVER_NOT_EXPORTED);
    }

    void observe(Runnable callback, boolean english) {
        observer = callback;
        englishLog = english;
        publish();
    }

    void clearObserver(Runnable callback) {
        if (observer == callback) observer = null;
    }

    void setVisible(boolean value) {
        if (visible == value) return;
        visible = value;
        if (!visible) {
            foregroundEpoch++;
            ui.removeCallbacks(pollTask);
        } else if (connected) {
            if (!usb.getDeviceList().containsKey(activePort.device.getDeviceName())) {
                disconnect(DETACHED, true);
            } else {
                if (System.currentTimeMillis() - reading.statusAt > 3500) reading = new Reading(null);
                poll(true);
                publish();
            }
        }
    }

    List<PumpUsb.Port> ports() { return PumpUsb.ports(usb); }
    boolean hasUsbDevice() { return !usb.getDeviceList().isEmpty(); }

    void close() {
        if (disposed || program != null || observer != null) return;
        disposed = true;
        generation++;
        setVisible(false);
        clearPermission();
        app.unregisterReceiver(usbEvents);
        ui.removeCallbacksAndMessages(null);
        worker.execute(this::closeSession);
        worker.shutdown();
    }

    void connect(PumpUsb.Port port) {
        if (opening || connected) return;
        opening = true;
        notice = null;
        publish();
        if (usb.hasPermission(port.device)) {
            open(port);
            return;
        }
        pendingPort = port;
        Intent callback = new Intent(USB_PERMISSION).setPackage(app.getPackageName());
        pendingPermission = PendingIntent.getBroadcast(app, 0, callback,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            usb.requestPermission(port.device, pendingPermission);
        } catch (RuntimeException e) {
            clearPermission();
            connectionFailed(msg("无法请求 USB 权限", "Unable to request USB permission"));
        }
    }

    private void clearPermission() {
        pendingPort = null;
        if (pendingPermission != null) pendingPermission.cancel();
        pendingPermission = null;
    }

    private void open(PumpUsb.Port port) {
        activePort = port;
        int id = ++generation;
        int bits = stopBits;
        publish();
        worker.execute(() -> {
            if (id != generation) return;
            try {
                session = new PumpSession(PumpUsb.open(usb, port, bits), log::add);
                log.add(msg("USB 已打开 · ", "USB opened · ").in(englishLog) + port.label + " · 9600 8N" + bits);
                ui.post(() -> {
                    if (id != generation) return;
                    opening = false;
                    connected = true;
                    poll(true);
                    publish();
                });
            } catch (IOException | RuntimeException e) {
                PumpText message = msg("串口打开失败 · ", "Could not open serial port · ").then(failure(e));
                ui.post(() -> {
                    if (id == generation) connectionFailed(message);
                });
            }
        });
    }

    private void connectionFailed(PumpText message) {
        opening = false;
        activePort = null;
        notice = message;
        noticeError = true;
        worker.execute(() -> log.add("!   " + message.in(englishLog)));
        publish();
    }

    void disconnect(PumpText message, boolean failed) {
        if (program != null && !failed) return;
        boolean interrupted = program != null;
        if (interrupted) cancellation.countDown();
        generation++;
        clearPermission();
        ui.removeCallbacks(pollTask);
        activePort = null;
        reading = new Reading(null);
        connected = opening = polling = busy = stopping = refreshPending = false;
        pendingOperation = null;
        notice = interrupted ? LOST : message;
        noticeError = failed;
        PumpText report = notice;
        worker.execute(() -> {
            closeSession();
            log.add(report.in(englishLog));
        });
        if (interrupted) releaseProgram();
        publish();
    }

    private void closeSession() {
        if (session == null) return;
        try { session.close(); }
        catch (IOException e) { log.add(msg("!   USB 关闭 · ", "!   Closing USB · ").in(englishLog) + e.getMessage()); }
        session = null;
    }

    void refresh() {
        notice = null;
        poll(true);
        publish();
    }

    private void poll(boolean refreshSettings) {
        ui.removeCallbacks(pollTask);
        refreshPending |= refreshSettings;
        if (!visible || !connected || busy || polling) return;
        boolean forceSettings = refreshPending;
        refreshPending = false;
        polling = true;
        int id = generation;
        int version = operationVersion;
        worker.execute(() -> {
            if (id != generation || session == null) return;
            session.poll(forceSettings, () -> id == generation && version == operationVersion && visible);
            Reading result = new Reading(session);
            ui.post(() -> {
                if (id != generation) return;
                polling = false;
                if (!busy) {
                    reading = result;
                    if (reading.status != null && reading.status.mode == FlomProtocol.Mode.STOPPED) {
                        var preferences = app.getSharedPreferences("automation", 0);
                        if (preferences.contains(INTERRUPTED)) preferences.edit().remove(INTERRUPTED).apply();
                    }
                    publish();
                    schedulePoll();
                }
            });
        });
    }

    private void schedulePoll() {
        ui.removeCallbacks(pollTask);
        if (visible && connected && !busy) ui.postDelayed(pollTask, refreshPending ? 0 : 1000);
    }

    interface Operation {
        PumpText run(PumpSession pump, BooleanSupplier allowed) throws IOException;
    }

    void act(PumpText label, boolean stop, Operation operation) {
        if (program != null) {
            if (stop) cancelProgram();
            return;
        }
        if (!connected || !visible || (busy && (!stop || stopping))) return;
        busy = true;
        stopping = stop;
        notice = null;
        pendingOperation = label.then(msg(" · 等待回读", " · Awaiting readback"));
        int id = generation;
        int version = ++operationVersion;
        int foreground = foregroundEpoch;
        ui.removeCallbacks(pollTask);
        publish();
        worker.execute(() -> {
            if (id != generation || version != operationVersion || session == null) return;
            log.add(msg("操作  ", "Action  ").in(englishLog) + label.in(englishLog));
            PumpText result;
            boolean failed;
            try {
                result = operation.run(session, () -> id == generation && version == operationVersion
                        && (stop || (visible && foreground == foregroundEpoch)));
                failed = false;
            } catch (IOException | RuntimeException e) {
                result = label.then(raw(" · ")).then(failure(e));
                failed = true;
            }
            log.add((failed ? "!   " : msg("结果  ", "Result  ").in(englishLog)) + result.in(englishLog));
            Reading snapshot = new Reading(session);
            PumpText message = result;
            boolean error = failed || result.warning();
            ui.post(() -> {
                if (id != generation || version != operationVersion) return;
                reading = snapshot;
                busy = false;
                stopping = false;
                pendingOperation = null;
                notice = message;
                noticeError = error;
                publish();
                schedulePoll();
            });
        });
    }

    boolean canRun(boolean attach) {
        return !disposed && connected && visible && !busy && running == null && reading.status != null
                && reading.status.mode == (attach ? FlomProtocol.Mode.RUNNING : FlomProtocol.Mode.STOPPED)
                && reading.settings != null && (!attach || FlomProtocol.validFlow(reading.settings.flow));
    }

    void launch(PumpProgram plan, boolean attach) {
        if (!canRun(attach) || !usb.hasPermission(activePort.device)
                || (attach && plan.steps().get(0).flow() != reading.settings.flow)) {
            notice = msg("连接、状态或流量有变化，程序未执行。请检查泵面板。",
                    "Connection, state or setpoint changed. Program not run. Check the pump.");
            noticeError = true;
            publish();
            return;
        }
        running = this;
        attachToRun = attach;
        program = plan;
        progress = new ProgramRunner.Progress(0, ProgramRunner.Phase.PREPARING, 0);
        cancellation = new CountDownLatch(1);
        busy = true;
        operationVersion++;
        notice = null;
        ui.removeCallbacks(pollTask);
        publish();
        try {
            app.startForegroundService(new Intent(app, ProgramService.class));
        } catch (RuntimeException e) {
            serviceFailed(e);
        }
    }

    void serviceFailed(RuntimeException error) {
        if (program == null) return;
        if (service != null) {
            cancelProgram();
            return;
        }
        finishProgram(msg("无法启动计时服务，程序未执行", "Could not start timer service. Program not run.")
                .withWarning(failure(error)), reading);
    }

    void cancelProgram() {
        if (program == null) return;
        stopping = true;
        cancellation.countDown();
        publish();
    }

    void begin(ProgramService owner) {
        if (service != null || program == null) return;
        service = owner;
        int id = generation;
        CountDownLatch signal = cancellation;
        PumpProgram plan = program;
        boolean attach = attachToRun;
        worker.execute(() -> {
            if (id != generation || session == null) return;
            var preferences = app.getSharedPreferences("automation", 0);
            PumpText outcome;
            if (!preferences.edit().putBoolean(INTERRUPTED, true).commit()) {
                outcome = new PumpText("无法保存中断标记，程序未执行", "Could not save recovery flag. Program not run.", true);
            } else {
                log.add("Program  " + plan.encode() + " [µL/min:s]");
                ProgramRunner engine = new ProgramRunner(session, SystemClock::elapsedRealtime, millis -> {
                    try {
                        signal.await(millis, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        signal.countDown();
                    }
                }, state -> {
                    Reading snapshot = new Reading(session);
                    ui.post(() -> {
                        if (id != generation || signal != cancellation) return;
                        if (state.index() != progress.index() || state.phase() != progress.phase()) {
                            if (state.phase() == ProgramRunner.Phase.RUNNING)
                                FlowHistory.record(app, plan.steps().get(state.index()).flow());
                            owner.update(state, plan);
                        }
                        reading = snapshot;
                        progress = state;
                        publish();
                    });
                });
                outcome = engine.run(plan, () -> id == generation, () -> signal.getCount() == 0, attach);
                if (id == generation && session.status != null && session.status.mode == FlomProtocol.Mode.STOPPED)
                    preferences.edit().remove(INTERRUPTED).apply();
            }
            log.add(outcome.in(englishLog));
            Reading snapshot = new Reading(session);
            ui.post(() -> {
                if (id == generation && signal == cancellation) finishProgram(outcome, snapshot);
            });
        });
    }

    private void finishProgram(PumpText result, Reading snapshot) {
        busy = stopping = false;
        notice = result;
        noticeError = result.warning();
        reading = snapshot;
        releaseProgram();
        publish();
        schedulePoll();
    }

    private void releaseProgram() {
        running = null;
        program = null;
        progress = null;
        cancellation = null;
        if (service != null) service.finish(notice.in(englishLog), noticeError);
        service = null;
        if (observer == null && !visible) close();
    }

    private void publish() {
        if (observer != null) observer.run();
    }
}
