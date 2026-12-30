package lab.flom.control;

import javax.swing.*;
import java.awt.Component;
import java.nio.file.*;
import java.util.List;

/** Isolated checks. No application preferences or device connections are accessed. */
public final class FlowHistoryCheck {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("flom-history-check-");
        Path file = dir.resolve("flows.txt");
        try {
            check(FlowHistory.read(file).equals(List.of(100, 500, 1000, 2000)), "default menu");
            FlowHistory.record(file, List.of(11, 12, 13, 14, 15, 16, 17, 18, 19, 12, 0, 2001));
            check(FlowHistory.read(file).equals(List.of(12, 19, 18, 17, 16, 15, 14, 13)), "unique bounded MRU");
            Files.writeString(file, "bad\n-1\n500\n500\n2001\n123\n");
            check(FlowHistory.read(file).equals(List.of(500, 123, 100, 1000, 2000)), "invalid data and defaults");
            Recipe running = new Recipe("运行", true, PumpProgram.decode("777:10,321:20,654:30"));
            FlowHistory.recordPlan(file, running);
            check(FlowHistory.read(file).subList(0, 3).equals(List.of(654, 321, 500)), "running recipe order");
            check(!FlowHistory.read(file).contains(777), "running first flow excluded");
            FlowHistory.recordPlan(file, new Recipe("停止", false, PumpProgram.decode("777:10")));
            check(FlowHistory.read(file).get(0) == 777, "stopped recipe included");
            SwingUtilities.invokeAndWait(() -> {
                JTextField input = new JTextField("0.500", 12);
                JComponent panel = FlowHistory.field(input);
                panel.setSize(160, 32);
                panel.doLayout();
                check(input.getWidth() > 50 && input.getParent() == panel, "narrow field layout");
                JButton button = null;
                for (Component c : panel.getComponents()) if (c instanceof JButton b) button = b;
                check(button != null && button.isEnabled(), "menu enabled");
                input.setEnabled(false);
                check(!button.isEnabled() && input.getText().equals("0.500"), "disabled field protected");
                input.setEnabled(true);
                check(button.isEnabled(), "menu re-enabled");
            });
            System.out.println("PASS: flow history, recipe order, narrow field and disabled input");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }
}
