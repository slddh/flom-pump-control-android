package lab.flom.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.swing.SwingUtilities;

/** Headless, fake-serial end-to-end check for the Windows controller. */
public final class DesktopCheck {
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static void waitFor(String what, Callable<Boolean> condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
        while (System.nanoTime() < end) {
            if (condition.call()) return;
            Thread.sleep(10);
        }
        throw new AssertionError("Timed out: " + what);
    }
    private static final class Fake implements PumpSession.Serial {
        final List<String> commands = new CopyOnWriteArrayList<>();
        final BlockingQueue<byte[]> replies = new LinkedBlockingQueue<>();
        volatile int flow = 500; volatile char mode = '0'; volatile boolean closed;
        volatile String nextError;
        public void write(byte[] bytes, int timeout) throws IOException {
            String s = new String(bytes, StandardCharsets.US_ASCII).trim(); commands.add(s);
            String out;
            if (nextError != null) { out = "P1,E," + nextError + "\r\n"; nextError = null; }
            else if (s.equals("P1,Q2")) out = "P1,Q2,"+mode+",00,"+String.format(Locale.ROOT,"%05d",flow)+",000\r\n";
            else if (s.equals("P1,Q3")) out = "P1,Q3,0,"+String.format(Locale.ROOT,"%05d",flow)+",00000,00000,000,000\r\n";
            else if (s.equals("P1,G1,1")) { mode='1'; out="P1,OK\r\n"; }
            else if (s.equals("P1,G1,0")) { mode='0'; out="P1,OK\r\n"; }
            else if (s.startsWith("P1,S3,")) { flow=Integer.parseInt(s.substring(6)); out="P1,OK\r\n"; }
            else out="P1,OK\r\n";
            replies.offer(out.getBytes(StandardCharsets.US_ASCII));
        }
        public int read(byte[] b, int timeout) throws IOException {
            try { byte[] a=replies.poll(Math.min(timeout, 10), TimeUnit.MILLISECONDS); if(a==null)return 0; System.arraycopy(a,0,b,0,a.length); return a.length; }
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
        }
        public void close(){closed=true;}
    }
    public static void main(String[] args) throws Exception {
        AtomicInteger edtRefresh = new AtomicInteger();
        Controller c = new Controller(() -> { if (SwingUtilities.isEventDispatchThread()) edtRefresh.incrementAndGet(); }, s -> {});
        Fake f = new Fake();
        try {
            c.powerApi.get(120, TimeUnit.SECONDS);
            check(c.ready(), "Windows idle sleep control is ready");
            c.connect(() -> f);
            waitFor("read-only connect", () -> c.idle() && c.state.open());
            check(f.commands.contains("P1,Q2") && f.commands.contains("P1,Q3"), "connect queries status/settings");
            check(f.commands.stream().noneMatch(s -> s.startsWith("P1,G1,")), "connect is read-only");
            c.command(PumpText.raw("set"), (p,a)->p.setFlow(750,a));
            waitFor("manual set", () -> c.idle() && f.flow==750);
            c.command(PumpText.raw("start"), (p,a)->p.start(750,a));
            waitFor("manual start", () -> c.idle() && f.mode=='1');
            c.command(PumpText.raw("stop"), (p,a)->p.stop(a));
            waitFor("manual stop", () -> c.idle() && f.mode=='0');

            // Add a timer to an already-running pump: it must verify RUNNING and stop at the end.
            c.command(PumpText.raw("restart"), (p,a)->p.start(750,a));
            waitFor("restart", () -> c.idle() && f.mode=='1');
            c.run(new PumpProgram(List.of(new PumpProgram.Step(750,1))), true);
            waitFor("attached timer", () -> c.idle() && !c.program);
            check(f.mode=='0', "attached timer stopped pump");

            // Automated flow change while stopped, then final stop.
            c.run(new PumpProgram(List.of(new PumpProgram.Step(500,1),new PumpProgram.Step(900,1))), false);
            waitFor("automated speed change", () -> c.idle() && !c.program);
            check(f.flow==900 && f.mode=='0', "automation changed speed and stopped");

            // Cancel a long automated run through the user stop request.
            c.run(new PumpProgram(List.of(new PumpProgram.Step(900,30))), false);
            waitFor("program running", () -> f.mode=='1' && c.program);
            c.stop();
            waitFor("cancel and stop", () -> c.idle() && !c.program);
            check(f.mode=='0', "cancel left pump stopped");

            // Device rejection is surfaced as an operation failure, without changing state.
            f.nextError="20";
            c.command(PumpText.raw("rejected"), (p,a)->p.setFlow(800,a));
            waitFor("rejected command", c::idle);
            check(f.flow==900, "rejected command did not mutate fake pump");
            AtomicBoolean after = new AtomicBoolean();
            c.close(() -> after.set(SwingUtilities.isEventDispatchThread()));
            waitFor("disconnect", () -> c.idle() && !c.state.open() && after.get());
            check(f.closed, "serial closed");
            check(edtRefresh.get()>0, "state/finish refresh reached Swing EDT");
            System.out.println("DesktopCheck PASS; fake commands="+f.commands.size()+", EDT refreshes="+edtRefresh.get());
        } finally { c.close(()->{}); }
    }
}
