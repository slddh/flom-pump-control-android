package lab.flom.control;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

/** Keeps the already-authorized USB session alive only during a user-started program. */
public final class ProgramService extends Service {
    private static final String CHANNEL = "pump_program";
    private static final String CANCEL = "cancelProgram";
    private static final int LIVE = 41, RESULT = 42;
    private PumpConnection owner;
    private PowerManager.WakeLock cpu;
    private NotificationManager notifications;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && CANCEL.equals(intent.getAction())) {
            if (owner != null) owner.cancelProgram();
            else stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (owner != null) return START_NOT_STICKY;
        owner = PumpConnection.running;
        if (owner == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        try {
            notifications = getSystemService(NotificationManager.class);
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                    getString(R.string.program_title), NotificationManager.IMPORTANCE_DEFAULT));
            notifications.cancel(RESULT);
            startForeground(LIVE, live(owner.progress, owner.program),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            cpu = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FLOM:Program");
            cpu.acquire(owner.program.totalSeconds() * 1000L + 600000L);
            owner.begin(this);
        } catch (RuntimeException e) {
            owner.serviceFailed(e);
            owner = null;
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    private Notification.Builder base(String message) {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_pump)
                .setContentTitle(getString(R.string.program_title))
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE));
    }

    private Notification live(ProgramRunner.Progress state, PumpProgram plan) {
        Intent stop = new Intent(this, ProgramService.class).setAction(CANCEL);
        String detail = getString(R.string.program_step, state.index() + 1, plan.steps().size(),
                FlomProtocol.flowText(plan.steps().get(state.index()).flow()));
        boolean timing = state.phase() == ProgramRunner.Phase.RUNNING;
        if (!timing) detail += " · " + getString(state.phase() == ProgramRunner.Phase.STOPPING
                ? R.string.program_stopping : R.string.program_preparing);
        Notification.Builder builder = base(detail).setOngoing(true).setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(new Notification.Action.Builder(null, getString(R.string.program_stop),
                        PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE)).build());
        if (timing) builder.setUsesChronometer(true).setChronometerCountDown(true)
                .setWhen(System.currentTimeMillis() + state.deadline() - SystemClock.elapsedRealtime());
        return builder.build();
    }

    @SuppressLint("MissingPermission")
    void update(ProgramRunner.Progress state, PumpProgram plan) {
        if (owner != null && notifications.areNotificationsEnabled())
            notifications.notify(LIVE, live(state, plan));
    }

    @SuppressLint("MissingPermission")
    void finish(String message, boolean warning) {
        if (owner == null) return;
        owner = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (cpu != null && cpu.isHeld()) cpu.release();
        if (notifications.areNotificationsEnabled())
            notifications.notify(RESULT, base(message).setAutoCancel(true)
                    .setCategory(warning ? Notification.CATEGORY_ERROR : Notification.CATEGORY_STATUS).build());
        stopSelf();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (owner != null) owner.cancelProgram();
    }

    @Override public void onDestroy() {
        if (owner != null) owner.cancelProgram();
        owner = null;
        if (cpu != null && cpu.isHeld()) cpu.release();
        super.onDestroy();
    }
}
