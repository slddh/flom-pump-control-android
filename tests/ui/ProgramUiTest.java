package lab.flom.control;

import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class ProgramUiTest {
    private static void collect(View view, List<TextView> result) {
        if (view instanceof TextView t) result.add(t);
        if (view instanceof ViewGroup g)
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), result);
    }

    private static List<TextView> fields(View view) {
        List<TextView> list = new ArrayList<>();
        collect(view, list);
        return list;
    }

    private static void tap(View view, String text) {
        for (TextView field : fields(view)) {
            if (text.contentEquals(field.getText()) && field.getVisibility() == View.VISIBLE) {
                assertTrue(field.isEnabled());
                View target = field;
                while (!target.isClickable() && target.getParent() instanceof View parent) target = parent;
                assertTrue(target.performClick());
                return;
            }
        }
        fail("Button missing: " + text);
    }

    @Test @Config(qualifiers = "zh-rCN-w360dp-h720dp")
    public void offlineEdit() { exercise(); }

    @Test @Config(qualifiers = "en-rUS-w1024dp-h768dp-land")
    public void tabletEdit() { exercise(); }

    @Test public void backgroundCancellation() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = screen.get();
            PumpConnection connection = (PumpConnection) a.onRetainNonConfigurationInstance();
            // Supply a scripted USB session without a physical device. Simulate the handoff
            // after Android's USB permissions and the user's final confirmation.
            var serial = new ScriptedPump();
            var session = PumpConnection.class.getDeclaredField("session");
            session.setAccessible(true);
            session.set(connection, new PumpSession(serial, line -> {}));
            var cancel = PumpConnection.class.getDeclaredField("cancellation");
            cancel.setAccessible(true);
            cancel.set(connection, new java.util.concurrent.CountDownLatch(1));
            connection.connected = connection.busy = true;
            connection.program = PumpProgram.decode("500:60,600:300");
            connection.progress = new ProgramRunner.Progress(0, ProgramRunner.Phase.PREPARING, 0);
            PumpConnection.running = connection;
            var controller = Robolectric.buildService(ProgramService.class).create();
            ProgramService service = controller.get();
            service.onStartCommand(new android.content.Intent(), 0, 1);
            await(() -> connection.progress != null && connection.progress.phase() == ProgramRunner.Phase.RUNNING);
            assertEquals(1, serial.starts);
            assertTrue(fields(a.getWindow().getDecorView()).stream().anyMatch(t ->
                    a.getString(R.string.program_stop).contentEquals(t.getText()) && t.isEnabled()));
            screen.pause().stop();
            assertNotNull(PumpConnection.running);
            service.onStartCommand(new android.content.Intent("cancelProgram"), 0, 2);
            await(() -> PumpConnection.running == null);
            assertEquals(1, serial.stops);
            assertEquals(1, serial.starts);
            assertEquals(FlomProtocol.Mode.STOPPED, connection.reading.status.mode);
            assertFalse(a.getSharedPreferences("automation", 0).getBoolean("pendingStopVerification", false));
            controller.destroy();
        }
    }

    private static void await(java.util.function.BooleanSupplier ready) throws InterruptedException {
        for (int i = 0; i < 250 && !ready.getAsBoolean(); i++) {
            Thread.sleep(10);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
        assertTrue(ready.getAsBoolean());
    }

    private static final class ScriptedPump implements PumpSession.Serial {
        int starts, stops;
        byte[] response;
        public void write(byte[] bytes, int timeout) {
            String command = new String(bytes, java.nio.charset.StandardCharsets.US_ASCII).trim();
            String reply = switch (command) {
                case FlomProtocol.START -> { starts++; yield "P1,OK"; }
                case FlomProtocol.STOP -> { stops++; yield "P1,OK"; }
                case FlomProtocol.STATUS -> "P1,Q2," + (starts > stops ? "1" : "0") + ",00,00500,000";
                case FlomProtocol.SETTINGS -> "P1,Q3,2,00500,00000,00000,000,000";
                default -> throw new AssertionError(command);
            };
            response = FlomProtocol.encode(reply);
        }
        public int read(byte[] buffer, int timeout) {
            if (response == null) return 0;
            int length = response.length;
            System.arraycopy(response, 0, buffer, 0, length);
            response = null;
            return length;
        }
        public void close() {}
    }

    private static List<TextView> inputs(View root) {
        return fields(root).stream().filter(t -> t instanceof EditText).toList();
    }

    private static View dialogView() {
        return ShadowDialog.getLatestDialog().getWindow().getDecorView();
    }

    private static boolean includes(View root, String value) {
        return fields(root).stream().anyMatch(t -> value.contentEquals(t.getText()));
    }

    private static void tapOptions(View page, String description) {
        View option = fields(page).stream().filter(t -> description.equals(t.getContentDescription()))
                .findFirst().orElseThrow();
        assertTrue(option.performClick());
    }

    @Test public void migrateAndSaveMultiple() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            a.getPreferences(0).edit().clear().putString("recipe", "500:180,1000:240")
                    .putString("runningRecipe", "200:600").commit();
            AutomationStore store = new AutomationStore(a);
            assertEquals(2, store.all().size());
            var first = store.all().get(0);
            assertFalse(first.attach());
            assertEquals("500:180,1000:240", first.plan().encode());
            assertTrue(store.all().get(1).attach());
            store.delete(first.id());
            var added = store.save(null," Trial ",false,PumpProgram.decode("400:180"));
            assertEquals("Trial", added.name());
            store.save(added.id(),"Trial 2",true,PumpProgram.decode("400:240"));
            assertEquals("Trial 2", new AutomationStore(a).all().get(0).name());
            assertEquals(2, store.all().size());
            store.delete(added.id());
            store.delete(store.all().get(0).id());
            assertTrue(new AutomationStore(a).all().isEmpty());
            assertEquals("500:180,1000:240",a.getPreferences(0).getString("recipe",null));
            a.getPreferences(0).edit().putString("automationRules","invalid").commit();
            assertThrows(IllegalStateException.class, store::all);
            assertEquals("invalid",a.getPreferences(0).getString("automationRules",null));
        }
    }

    @Test public void reviewUsesLiveFlowAndRequiresConfirmation() {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = screen.get();
            a.getPreferences(0).edit().putBoolean("askedNotifications", true).apply();
            new AutomationStore(a).save(null,"Timed run",true,PumpProgram.decode("100:60,600:300"));
            PumpConnection connection = (PumpConnection) a.onRetainNonConfigurationInstance();
            PumpSession simulated = new PumpSession(new ScriptedPump(),line -> {});
            simulated.status = FlomProtocol.parse("P1,Q2,1,00,00400,000");
            simulated.settings = FlomProtocol.parse("P1,Q3,2,00500,00000,00000,000,000");
            connection.reading = new PumpConnection.Reading(simulated);
            connection.connected = true;
            tap(a.getWindow().getDecorView(),a.getString(R.string.program_open));
            tap(dialogView(),a.getString(R.string.auto_review));
            AlertDialog review = (AlertDialog) ShadowDialog.getLatestDialog();
            TextView body = review.findViewById(android.R.id.message);
            assertTrue(body.getText().toString().contains("0.500 mL/min"));
            assertTrue(body.getText().toString().contains("0.600 mL/min"));
            assertFalse(body.getText().toString().contains("0.100 mL/min"));
            assertNull(PumpConnection.running);
            review.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            assertNull(PumpConnection.running);
            connection.connected = false;
        }
    }

    @Test public void runningTriggerKeepsFirstFlow() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            tap(a.getWindow().getDecorView(),a.getString(R.string.program_open));
            View page = dialogView();
            tap(page,a.getString(R.string.auto_add_action));
            tap(dialogView(),a.getString(R.string.auto_trigger_running));
            assertEquals(3,inputs(dialogView()).size());
            tap(dialogView(),a.getString(R.string.ss_add));
            assertTrue(includes(page,a.getString(R.string.auto_keep)));
            tap(page,a.getString(R.string.auto_add_action));
            assertEquals(4,inputs(dialogView()).size());
            tap(dialogView(),a.getString(R.string.ss_add));
            tapOptions(page,a.getString(R.string.auto_action_options,1));
            AlertDialog options = (AlertDialog) ShadowDialog.getLatestDialog();
            assertEquals(1,options.getListView().getAdapter().getCount());
            options.dismiss();
            tap(page,a.getString(R.string.auto_new_short));
            tap(dialogView(),a.getString(R.string.auto_save));
            assertTrue(new AutomationStore(a).all().get(0).attach());
            assertNull(PumpConnection.running);
        }
    }

    private void exercise() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            tap(a.getWindow().getDecorView(),a.getString(R.string.program_open));
            View page = dialogView();
            TextView create = fields(page).stream().filter(t ->
                    a.getString(R.string.auto_new_short).contentEquals(t.getText())).findFirst().orElseThrow();
            assertFalse(create.isEnabled());
            tap(page,a.getString(R.string.auto_add_trigger));
            tap(dialogView(),a.getString(R.string.auto_trigger_stopped));
            assertFalse(create.isEnabled());
            tap(page,a.getString(R.string.auto_add_action));
            View sheet = dialogView();
            var input = inputs(sheet);
            assertEquals(4,input.size());
            input.get(0).setText("3.000");
            tap(sheet,a.getString(R.string.ss_add));
            assertFalse(create.isEnabled());
            input.get(0).setText("0.500");
            input.get(2).setText("0");
            tap(sheet,a.getString(R.string.ss_add));
            assertFalse(create.isEnabled());
            input.get(2).setText("5");
            tap(sheet,a.getString(R.string.ss_add));
            assertTrue(create.isEnabled());
            tap(page,a.getString(R.string.auto_add_action));
            inputs(dialogView()).get(0).setText("1.000");
            inputs(dialogView()).get(2).setText("10");
            tap(dialogView(),a.getString(R.string.ss_add));
            assertTrue(includes(page,a.getString(R.string.auto_end)));
            assertTrue(includes(page,a.getString(R.string.auto_total,"00:15:00")));
            tap(page,a.getString(R.string.auto_new_short));
            inputs(dialogView()).get(0).setText("Trial");
            tap(dialogView(),a.getString(R.string.auto_save));
            AutomationStore store = new AutomationStore(a);
            assertEquals("500:300,1000:600",store.all().get(0).plan().encode());
            assertTrue(includes(page,"Trial"));
            tap(page,a.getString(R.string.auto_review));
            assertNull(PumpConnection.running);
            tap(page,a.getString(R.string.auto_rename_edit));
            tapOptions(page,a.getString(R.string.auto_action_options,2));
            AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
            d.getListView().performItemClick(null,1,1);
            tap(page,a.getString(R.string.auto_save));
            tap(dialogView(),a.getString(R.string.auto_save));
            assertEquals("1000:600,500:300",store.all().get(0).plan().encode());
            assertEquals(1,store.all().size());
        }
    }
}
