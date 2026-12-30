package lab.flom.control;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Local flow preferences. Values are in thousandths of mL/min. */
final class FlowHistory {
    private static final int LIMIT = 8;
    private static final List<Integer> DEFAULTS = List.of(100, 500, 1000, 2000);

    private FlowHistory() {}

    private static Path file() {
        String local = System.getenv("LOCALAPPDATA");
        Path base = local == null || local.isBlank()
                ? Path.of(System.getProperty("user.home"), "AppData", "Local") : Path.of(local);
        return base.resolve("FlomPump").resolve("flow-history.txt");
    }

    static synchronized void initialize(List<Recipe> items) {
        if (Files.exists(file())) return;
        for (int i=items.size()-1;i>=0;i--) recordPlan(items.get(i));
    }

    static synchronized List<Integer> recent() { return read(file()); }

    static synchronized void record(int flow) { record(file(), List.of(flow)); }

    static synchronized void recordPlan(Recipe recipe) {
        recordPlan(file(), recipe);
    }

    static void recordPlan(Path file, Recipe recipe) {
        if (recipe == null) return;
        List<PumpProgram.Step> steps = recipe.plan().steps();
        ArrayList<Integer> values = new ArrayList<>();
        for (int i = recipe.running() ? 1 : 0; i < steps.size(); i++)
            values.add(steps.get(i).flow());
        record(file, values);
    }

    static List<Integer> read(Path file) {
        ArrayList<Integer> result = new ArrayList<>(readStored(file));
        for (int value : DEFAULTS) {
            if (result.size() == LIMIT) break;
            if (!result.contains(value)) result.add(value);
        }
        return List.copyOf(result);
    }

    private static List<Integer> readStored(Path file) {
        ArrayList<Integer> result = new ArrayList<>();
        try {
            if (Files.exists(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    try {
                        int value = Integer.parseInt(line.trim());
                        if (FlomProtocol.validFlow(value) && !result.contains(value)) result.add(value);
                        if (result.size() == LIMIT) break;
                    } catch (NumberFormatException ignored) {}
                }
            }
        } catch (IOException | SecurityException ignored) {}
        return List.copyOf(result);
    }

    /** Values are supplied least-recent first. Failure to persist must not affect pump operation. */
    static void record(Path file, List<Integer> values) {
        if (values == null || values.stream().noneMatch(v -> v != null && FlomProtocol.validFlow(v))) return;
        ArrayList<Integer> result = new ArrayList<>(readStored(file));
        for (Integer value : values) {
            if (value == null || !FlomProtocol.validFlow(value)) continue;
            result.remove(value);
            result.add(0, value);
        }
        if (result.size() > LIMIT) result.subList(LIMIT, result.size()).clear();
        Path temp = null;
        try {
            Path absolute = file.toAbsolutePath();
            Files.createDirectories(absolute.getParent());
            temp = Files.createTempFile(absolute.getParent(), "flow-history-", ".tmp");
            Files.write(temp, result.stream().map(String::valueOf).toList(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | SecurityException ignored) {
            // History is optional. The caller's successful operation remains successful.
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException | SecurityException ignored) {}
        }
    }

    /** The menu only fills the existing field. It never sends a command. */
    static JComponent field(JTextField input) {
        JPanel panel = new JPanel(new BorderLayout(4, 0));
        panel.setOpaque(false);
        JButton menu = new JButton(new Icon() {
            public int getIconWidth(){return 15;}
            public int getIconHeight(){return 12;}
            public void paintIcon(java.awt.Component c,java.awt.Graphics g,int x,int y) {
                java.awt.Graphics2D d=(java.awt.Graphics2D)g.create();
                d.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                d.setColor(c.isEnabled()?new java.awt.Color(0x087E75):java.awt.Color.GRAY);
                d.setStroke(new java.awt.BasicStroke(2,1,1));
                d.drawPolyline(new int[]{x+2,x+7,x+12},new int[]{y+4,y+9,y+4},3); d.dispose();
            }
        });
        menu.setMargin(new java.awt.Insets(2, 5, 2, 5));
        menu.setEnabled(input.isEnabled());
        java.beans.PropertyChangeListener previous=(java.beans.PropertyChangeListener)input.getClientProperty("flow.menu");
        if (previous!=null) input.removePropertyChangeListener("enabled",previous);
        java.beans.PropertyChangeListener listener=e -> menu.setEnabled(input.isEnabled());
        input.putClientProperty("flow.menu",listener);
        input.addPropertyChangeListener("enabled", listener);
        menu.setToolTipText("最近流量 / Recent flows");
        menu.getAccessibleContext().setAccessibleName("最近流量 / Recent flows");
        menu.addActionListener(e -> {
            if (!input.isEnabled()) return;
            JPopupMenu popup = new JPopupMenu();
            for (int value : recent()) {
                JMenuItem item = new JMenuItem(FlomProtocol.flowText(value) + " mL/min");
                item.addActionListener(ev -> {
                    if (!input.isEnabled()) return;
                    input.setText(FlomProtocol.flowText(value));
                    input.requestFocusInWindow();
                });
                popup.add(item);
            }
            popup.show(menu, 0, menu.getHeight());
        });
        input.setMinimumSize(new Dimension(48, input.getMinimumSize().height));
        panel.add(input, BorderLayout.CENTER);
        panel.add(menu, BorderLayout.EAST);
        panel.setMinimumSize(new Dimension(95, panel.getPreferredSize().height));
        return panel;
    }
}
