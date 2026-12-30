package lab.flom.control;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.lang.reflect.InvocationTargetException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** A local Swing editor for named, timed pump recipes. It never communicates with a pump. */
final class RuleEditor {
    private RuleEditor() { }

    private static final Color ACCENT = new Color(0x087E75);
    private static final Color BACKGROUND = new Color(0xF2F6F7);
    private static final Color WHITE = Color.WHITE;
    private static final Color INK = new Color(0x162D39);
    private static final Color MUTED = new Color(0x657983);
    private static final Color LINE = new Color(0xE2EAEC);
    private static final Color RED = new Color(0xB54747);
    private static final Font FONT = new Font("Microsoft YaHei UI", Font.PLAIN, 14);

    static Recipe edit(Window owner, boolean english, Recipe existing) {
        if (SwingUtilities.isEventDispatchThread()) return new Editor(owner, english, existing).show();
        AtomicReference<Recipe> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(new Editor(owner, english, existing).show()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException(cause);
        }
        return result.get();
    }

    private static final class Editor {
        private final boolean en;
        private final JDialog dialog;
        private final JTextField name = new JTextField();
        private JPanel triggerManual;
        private JPanel triggerRunning;
        private final JPanel stepsPanel = new JPanel();
        private final JLabel total = new JLabel();
        private final JLabel error = new JLabel(" ");
        private final ArrayList<PumpProgram.Step> steps = new ArrayList<>();
        private boolean running;
        private final boolean creating;
        private final java.awt.Rectangle screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        private boolean compact = screen.width < 660 || screen.height < 540;
        private Recipe result;

        Editor(Window owner, boolean english, Recipe existing) {
            en = english;
            creating = existing == null;
            running = existing != null && existing.running();
            if (existing == null) {
                steps.add(new PumpProgram.Step(500, 60));
                name.setText(english ? "New recipe" : "新自动化");
            } else {
                name.setText(existing.name());
                steps.addAll(existing.plan().steps());
            }
            dialog = new JDialog(owner, text("编辑自动化", "Edit automation"), JDialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            dialog.getRootPane().setDefaultButton(null);
            dialog.getContentPane().setBackground(BACKGROUND);
            dialog.setMinimumSize(new Dimension(330, 380));
            dialog.setSize(Math.min(owner.getWidth(),Math.min(740,screen.width-12)),
                    Math.min(owner.getWidth()<660?owner.getHeight():800,screen.height-12));
            compact=dialog.getWidth()<660 || dialog.getHeight()<540;
            dialog.setLocationRelativeTo(owner);
            if (compact) {
                int x = Math.max(screen.x, Math.min(dialog.getX(), screen.x + screen.width - dialog.getWidth()));
                int y = Math.max(screen.y, Math.min(dialog.getY(), screen.y + screen.height - dialog.getHeight()));
                dialog.setLocation(x, y);
            }
            build();
            dialog.addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override public void componentResized(java.awt.event.ComponentEvent event) {
                    boolean narrow = dialog.getWidth() < 660 || dialog.getHeight() < 540;
                    if (compact != narrow) {
                        compact = narrow;
                        build();
                        dialog.revalidate();
                        dialog.repaint();
                    }
                }
            });
        }

        Recipe show() {
            dialog.setVisible(true);
            return result;
        }

        private void build() {
            triggerManual = triggerCard("01", text("泵已停止 · 手动确认启动", "Pump stopped · Start after confirmation"),
                    text("适用于从停止状态开始的流程", "For recipes started from a stopped pump"), false);
            triggerRunning = triggerCard("02", text("泵已在运行 · 沿用当前流量", "Pump is running · Keep current flow"),
                    text("确认后开始计时，首段流量不变", "Timing starts after confirmation; first flow stays unchanged"), true);
            JPanel root = new JPanel(new BorderLayout(0, 0));
            root.setBackground(BACKGROUND);
            root.add(header(), BorderLayout.NORTH);

            JPanel content = new JPanel();
            content.setOpaque(false);
            content.setBorder(compact ? new EmptyBorder(4, 12, 12, 12) : new EmptyBorder(4, 28, 24, 28));
            content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
            content.add(sectionLabel(text("自动化名称", "Automation name")));
            name.setFont(FONT);
            name.setForeground(INK);
            name.setCaretColor(ACCENT);
            name.setMargin(new Insets(8, 12, 8, 12));
            name.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
            name.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(name);
            content.add(Box.createVerticalStrut(compact ? 10 : 22));
            content.add(sectionHeading(text("当以下情况发生", "When"), null));
            triggerManual.setAlignmentX(Component.LEFT_ALIGNMENT);
            triggerRunning.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(triggerManual);
            content.add(Box.createVerticalStrut(8));
            content.add(triggerRunning);
            content.add(Box.createVerticalStrut(compact ? 10 : 22));
            content.add(sectionHeading(text("就执行", "Then"), total));
            stepsPanel.setOpaque(false);
            stepsPanel.setLayout(new BoxLayout(stepsPanel, BoxLayout.Y_AXIS));
            stepsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(stepsPanel);
            content.add(Box.createVerticalStrut(8));
            JButton add = secondaryButton(text("＋  添加执行动作", "＋  Add action"));
            add.setAlignmentX(Component.LEFT_ALIGNMENT);
            add.addActionListener(e -> addStep());
            content.add(add);
            content.add(Box.createVerticalStrut(10));
            JLabel stop = new JLabel("■  " + text("流程结束后自动停泵", "Stop pump when the recipe ends"));
            stop.setFont(FONT.deriveFont(Font.BOLD));
            stop.setForeground(INK);
            stop.setBorder((compact ? new EmptyBorder(6, 8, 6, 8) : new EmptyBorder(12, 14, 12, 14)));
            stop.setOpaque(true);
            stop.setBackground(new Color(0xEAF2F1));
            stop.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(stop);
            error.setFont(FONT.deriveFont(12f));
            error.setForeground(RED);
            error.setAlignmentX(Component.LEFT_ALIGNMENT);
            error.setBorder(new EmptyBorder(8, 2, 0, 0));
            content.add(error);

            JScrollPane scroll = new JScrollPane(content);
            scroll.setBorder(null);
            scroll.setBackground(BACKGROUND);
            scroll.getViewport().setBackground(BACKGROUND);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            root.add(scroll, BorderLayout.CENTER);
            root.add(footer(), BorderLayout.SOUTH);
            dialog.setContentPane(root);
            render();
        }

        private JPanel header() {
            JPanel panel = new JPanel(new BorderLayout());
            panel.setOpaque(false);
            panel.setBorder(compact ? new EmptyBorder(8, 14, 5, 14) : new EmptyBorder(22, 30, 10, 30));
            JPanel copy = new JPanel();
            copy.setOpaque(false);
            copy.setLayout(new BoxLayout(copy, BoxLayout.Y_AXIS));
            JLabel eyebrow = new JLabel(text("自动化规则", "AUTOMATION"));
            eyebrow.setFont(FONT.deriveFont(Font.BOLD, 11f));
            eyebrow.setForeground(ACCENT);
            JLabel title = new JLabel(creating ? text("创建自动化", "Create automation") : text("编辑自动化", "Edit automation"));
            title.setFont(FONT.deriveFont(Font.BOLD, compact ? 19f : 25f));
            title.setForeground(INK);
            JLabel sub = new JLabel(text("设置触发条件与分段运行计划", "Choose a trigger and build a timed pump plan"));
            sub.setFont(FONT.deriveFont(13f));
            sub.setForeground(MUTED);
            if (!compact) { copy.add(eyebrow); copy.add(Box.createVerticalStrut(5)); }
            copy.add(title);
            if (!compact) { copy.add(Box.createVerticalStrut(3)); copy.add(sub); }
            panel.add(copy, BorderLayout.CENTER);
            JButton close = smallButton("×", false);
            close.setPreferredSize(new Dimension(36, 36));
            close.addActionListener(e -> dialog.dispose());
            
            return panel;
        }

        private JPanel footer() {
            JPanel panel = new JPanel(new BorderLayout(10, 0));
            panel.setOpaque(true);
            panel.setBackground(WHITE);
            panel.setBorder(compact ? new EmptyBorder(6, 12, 8, 12) : new EmptyBorder(14, 28, 16, 28));
            JButton cancel = secondaryButton(text("取消", "Cancel"));
            cancel.addActionListener(e -> dialog.dispose());
            JButton save = primaryButton(text("保存自动化", "Save automation"));
            save.addActionListener(e -> save());
            panel.add(cancel, BorderLayout.WEST);
            panel.add(save, BorderLayout.CENTER);
            return panel;
        }

        private JPanel triggerCard(String icon, String title, String note, boolean isRunning) {
            JPanel card = new JPanel(new BorderLayout(13, 0));
            card.setBackground(WHITE);
            card.setBorder(new RoundedBorder(WHITE, LINE, 16));
            JLabel badge = new JLabel(icon, SwingConstants.CENTER);
            badge.setFont(FONT.deriveFont(Font.BOLD, 19f));
            badge.setForeground(ACCENT);
            badge.setOpaque(true);
            badge.setBackground(new Color(0xE8F4F2));
            badge.setPreferredSize(new Dimension(42, 42));
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            JLabel heading = new JLabel(compact ? wrap(title) : title);
            heading.setFont(FONT.deriveFont(Font.BOLD, 14f));
            heading.setForeground(INK);
            JLabel description = new JLabel(compact ? wrap(note) : note);
            description.setFont(FONT.deriveFont(12f));
            description.setForeground(MUTED);
            text.add(heading); text.add(Box.createVerticalStrut(4)); text.add(description);
            JLabel check = new JLabel("●", SwingConstants.CENTER);
            check.setFont(FONT.deriveFont(14f));
            check.setForeground(ACCENT);
            if (!compact) card.add(badge, BorderLayout.WEST); card.add(text, BorderLayout.CENTER); card.add(check, BorderLayout.EAST);
            card.setBorder(BorderFactory.createCompoundBorder(new RoundedBorder(WHITE, LINE, 16), (compact ? new EmptyBorder(6, 8, 6, 8) : new EmptyBorder(12, 14, 12, 14))));
            card.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            card.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) { running = isRunning; render(); }
            });
            java.awt.event.MouseAdapter select = new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) { running = isRunning; render(); }
            };
            badge.addMouseListener(select);
            heading.addMouseListener(select);
            description.addMouseListener(select);
            check.addMouseListener(select);
            text.addMouseListener(select);
            card.putClientProperty("flom.running", isRunning);
            return card;
        }

        private JPanel sectionHeading(String title, JLabel trailing) {
            JPanel row = new JPanel(new BorderLayout());
            row.setOpaque(false);
            row.setBorder(new EmptyBorder(0, 0, 10, 0));
            JLabel label = new JLabel(title);
            label.setFont(FONT.deriveFont(Font.BOLD, 16f));
            label.setForeground(INK);
            row.add(label, BorderLayout.WEST);
            if (trailing != null) {
                trailing.setFont(FONT.deriveFont(12f)); trailing.setForeground(MUTED);
                row.add(trailing, BorderLayout.EAST);
            }
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            return row;
        }

        private JLabel sectionLabel(String value) {
            JLabel label = new JLabel(value);
            label.setFont(FONT.deriveFont(Font.BOLD, 13f));
            label.setForeground(MUTED);
            label.setBorder(new EmptyBorder(0, 1, 8, 0));
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            return label;
        }

        private void render() {
            styleTrigger(triggerManual, !running);
            styleTrigger(triggerRunning, running);
            stepsPanel.removeAll();
            long duration = 0;
            for (PumpProgram.Step step : steps) duration += step.seconds();
            total.setText(text("共 " + steps.size() + " 段 · " + PumpProgram.duration(duration),
                    steps.size() + " steps · " + PumpProgram.duration(duration)));
            for (int i = 0; i < steps.size(); i++) {
                int index = i;
                PumpProgram.Step step = steps.get(i);
                JPanel row = new JPanel(new BorderLayout(12, 0));
                row.setBackground(WHITE);
                row.setBorder(new RoundedBorder(WHITE, LINE, 14));
                row.setBorder(BorderFactory.createCompoundBorder(new RoundedBorder(WHITE, LINE, 14), new EmptyBorder(10, 12, 10, 10)));
                JLabel order = new JLabel(String.format("%02d", i + 1), SwingConstants.CENTER);
                order.setFont(FONT.deriveFont(Font.BOLD, 13f)); order.setForeground(ACCENT);
                order.setOpaque(true); order.setBackground(new Color(0xE8F4F2)); order.setPreferredSize(new Dimension(38, 38));
                JPanel details = new JPanel(); details.setOpaque(false); details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
                String flow = running && i == 0 ? text("沿用当前流量", "Keep current flow")
                        : text("设为 " + FlomProtocol.flowText(step.flow()) + " mL/min", "Set " + FlomProtocol.flowText(step.flow()) + " mL/min");
                JLabel flowLine = new JLabel(flow); flowLine.setFont(FONT.deriveFont(Font.BOLD, 14f)); flowLine.setForeground(INK);
                JLabel durationLine = new JLabel(text("运行 " + PumpProgram.duration(step.seconds()), "Run " + PumpProgram.duration(step.seconds())));
                durationLine.setFont(FONT.deriveFont(12f)); durationLine.setForeground(MUTED);
                details.add(flowLine); details.add(Box.createVerticalStrut(4)); details.add(durationLine);
                JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0)); actions.setOpaque(false);
                JButton edit = smallButton(text("修改","Edit"), false); edit.setToolTipText(text("修改", "Edit")); edit.addActionListener(e -> editStep(index)); actions.add(edit);
                JButton up = smallButton(text("上移","Up"), false); up.setToolTipText(text("上移", "Move up")); up.setEnabled(index > (running ? 1 : 0)); up.addActionListener(e -> move(index, -1)); actions.add(up);
                JButton down = smallButton(text("下移","Down"), false); down.setToolTipText(text("下移", "Move down")); down.setEnabled(index < steps.size() - 1 && !(running && index==0)); down.addActionListener(e -> move(index, 1)); actions.add(down);
                JButton delete = smallButton(text("删除","Delete"), true); delete.setToolTipText(text("删除", "Remove")); delete.setEnabled(steps.size() > 1 && !(running && index == 0)); delete.addActionListener(e -> remove(index)); actions.add(delete);
                if (compact) {
                    JPanel summary = new JPanel(new BorderLayout(7, 0));
                    summary.setOpaque(false);
                    summary.add(order, BorderLayout.WEST); summary.add(details, BorderLayout.CENTER);
                    row.add(summary, BorderLayout.NORTH); row.add(actions, BorderLayout.SOUTH);
                } else {
                    row.add(order, BorderLayout.WEST); row.add(details, BorderLayout.CENTER); row.add(actions, BorderLayout.EAST);
                }
                row.setAlignmentX(Component.LEFT_ALIGNMENT);
                stepsPanel.add(row);
                if (i + 1 < steps.size()) stepsPanel.add(Box.createVerticalStrut(7));
            }
            stepsPanel.revalidate(); stepsPanel.repaint();
        }

        private void styleTrigger(JPanel card, boolean selected) {
            card.setBorder(BorderFactory.createCompoundBorder(new RoundedBorder(selected ? new Color(0xF2FAF9) : WHITE,
                    selected ? ACCENT : LINE, 16), (compact ? new EmptyBorder(6, 8, 6, 8) : new EmptyBorder(12, 14, 12, 14))));
            JLabel check = (JLabel) ((BorderLayout) card.getLayout()).getLayoutComponent(BorderLayout.EAST);
            check.setText(selected ? "●" : "○");
            check.setForeground(selected ? ACCENT : MUTED);
        }

        private void addStep() {
            if (steps.size() >= PumpProgram.MAX_STEPS) {
                JOptionPane.showMessageDialog(dialog,text("每条自动化最多 20 段。","Maximum of 20 steps per rule.")); return;
            }
            PumpProgram.Step initial = steps.isEmpty() ? new PumpProgram.Step(500, 60) : steps.get(steps.size() - 1);
            editStepDialog(initial, false, null);
        }

        private void editStep(int index) { editStepDialog(steps.get(index), true, index); }

        private void editStepDialog(PumpProgram.Step initial, boolean editing, Integer index) {
            JDialog sheet = new JDialog(dialog, text("执行动作", "Action"), JDialog.ModalityType.APPLICATION_MODAL);
            JPanel body = new JPanel(new GridBagLayout());
            body.setBackground(WHITE);
            body.setBorder(compact ? new EmptyBorder(8, 10, 8, 10) : new EmptyBorder(22, 24, 18, 24));
            GridBagConstraints gc = new GridBagConstraints(); gc.insets = new Insets(5, 4, 5, 4); gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
            int row = 0;
            JTextField flow = new JTextField(FlomProtocol.flowText(initial.flow()), 12);
            boolean keep = running && index != null && index == 0;
            addField(body, gc, row++, text("流量 (mL/min)", "Flow (mL/min)"), keep ? flow : FlowHistory.field(flow));
            flow.setEnabled(!keep);
            if (keep) {
                flow.setText(text("沿用当前流量","Current setpoint"));
                JLabel kept = new JLabel(text("首段将沿用启动确认时的当前流量", "The first step uses the flow confirmed at start"));
                kept.setFont(FONT.deriveFont(12f)); kept.setForeground(MUTED);
                gc.gridx = compact ? 0 : 1; gc.gridy = compact ? row++ * 2 : row++; body.add(kept, gc);
            }
            int h = initial.seconds() / 3600, m = initial.seconds() / 60 % 60, s = initial.seconds() % 60;
            JFormattedTextField hours = numberField(h), minutes = numberField(m), seconds = numberField(s);
            JPanel time = new JPanel(new GridBagLayout()); time.setOpaque(false);
            GridBagConstraints tc = new GridBagConstraints(); tc.insets = new Insets(0, 0, 0, 8); tc.fill = GridBagConstraints.HORIZONTAL; tc.weightx = 1;
            JTextField[] fields = {hours, minutes, seconds};
            String[] labels = {text("小时", "Hours"), text("分钟", "Minutes"), text("秒", "Seconds")};
            for (int i = 0; i < fields.length; i++) { tc.gridx = i; tc.gridy = 0; time.add(fields[i], tc); tc.gridy = 1; time.add(new JLabel(labels[i], SwingConstants.CENTER), tc); }
            addField(body, gc, row, text("持续时间", "Duration"), time);
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); buttons.setOpaque(false);
            JButton cancel = secondaryButton(text("取消", "Cancel")); cancel.addActionListener(e -> sheet.dispose());
            JButton done = primaryButton(text("完成", "Done"));
            done.addActionListener(e -> {
                try {
                    int f = keep ? initial.flow() : PumpProgram.parseFlow(flow.getText());
                    int hv = parseInt(hours), mv = parseInt(minutes), sv = parseInt(seconds);
                    if (hv < 0 || hv > 99 || mv < 0 || mv > 59 || sv < 0 || sv > 59)
                        throw new IllegalArgumentException(text("时间范围无效", "Time values are out of range"));
                    int secs = hv * 3600 + mv * 60 + sv;
                    PumpProgram.Step updated = new PumpProgram.Step(f, secs);
                    if (index == null) steps.add(updated); else steps.set(index, updated);
                    render(); sheet.dispose();
                } catch (RuntimeException ex) {
                    JOptionPane.showMessageDialog(sheet, text("请检查流量（0.010–2.000）和时间（1 秒至 99:59:59）。", "Check flow (0.010–2.000) and duration (1 second to 99:59:59)."),
                            text("输入无效", "Invalid input"), JOptionPane.WARNING_MESSAGE);
                }
            });
            buttons.add(cancel); buttons.add(done);
            JPanel page = new JPanel(new BorderLayout(0, 14)); page.setBackground(WHITE); page.add(body, BorderLayout.CENTER); page.add(buttons, BorderLayout.SOUTH);
            sheet.setContentPane(page); sheet.getRootPane().setDefaultButton(null); sheet.pack();
            if (compact) {
                sheet.setSize(Math.min(screen.width - 12, 360), Math.min(screen.height - 12, sheet.getHeight()));
                sheet.setLocationRelativeTo(dialog);
            } else {
                sheet.setMinimumSize(new Dimension(440, sheet.getHeight())); sheet.setLocationRelativeTo(dialog);
            }
            sheet.setVisible(true);
        }

        private void addField(JPanel panel, GridBagConstraints gc, int row, String label, Component component) {
            JLabel title = new JLabel(label);
            title.setFont(FONT.deriveFont(Font.BOLD, 13f)); title.setForeground(INK);
            gc.gridx = 0; gc.gridy = compact ? row * 2 : row; gc.weightx = 0;
            panel.add(title, gc);
            gc.gridx = compact ? 0 : 1;
            gc.gridy = compact ? row * 2 + 1 : row;
            gc.weightx = 1; panel.add(component, gc);
        }

        private JFormattedTextField numberField(int value) {
            JFormattedTextField field = new JFormattedTextField();
            field.setFocusLostBehavior(JFormattedTextField.PERSIST);
            field.setText(Integer.toString(value)); field.setColumns(4); field.setHorizontalAlignment(SwingConstants.CENTER); field.setFont(FONT);
            return field;
        }

        private int parseInt(JFormattedTextField field) {
            String v=field.getText().trim();
            if(!v.matches("[0-9]{1,2}")) throw new IllegalArgumentException("Invalid time");
            return Integer.parseInt(v);
        }

        private void move(int index, int delta) {
            int target = index + delta;
            if ((running && index==0) || target < (running ? 1 : 0) || target >= steps.size()) return;
            java.util.Collections.swap(steps, index, target); render();
        }

        private void remove(int index) { if (steps.size() > 1) { steps.remove(index); render(); } }

        private void save() {
            String clean = name.getText().trim();
            if (clean.isEmpty() || clean.length() > 40 || clean.startsWith("<")) {
                error.setText(text("请输入 1–40 个字符的名称。", "Enter a name of 1–40 characters."));
                name.requestFocusInWindow(); return;
            }
            if (steps.isEmpty()) {
                error.setText(text("请至少添加一个执行动作。", "Add at least one action.")); return;
            }
            try {
                result = new Recipe(clean, running, new PumpProgram(steps));
                dialog.dispose();
            } catch (IllegalArgumentException e) {
                error.setText(text("自动化内容无效，请检查执行动作。", "The recipe is invalid. Check its actions."));
            }
        }

        private JButton primaryButton(String label) { return button(label, ACCENT, WHITE, true); }
        private JButton secondaryButton(String label) { return button(label, WHITE, INK, false); }
        private JButton smallButton(String label, boolean danger) { return button(label, danger ? WHITE : new Color(0xF4F7F8), danger ? RED : MUTED, false); }
        private JButton button(String label, Color bg, Color fg, boolean primary) {
            JButton b = new JButton(label);
            b.setFont(FONT.deriveFont(primary ? Font.BOLD : Font.PLAIN, 13f)); b.setForeground(fg); b.setBackground(bg);
            b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            b.setMargin(new Insets(6, 10, 6, 10));
            
            return b;
        }

        private static String wrap(String value) {
            return "<html><div style='width:210px'>" + value + "</div></html>";
        }

        private String text(String zh, String english) { return en ? english : zh; }
    }

    private static final class RoundedBorder extends EmptyBorder {
        private final Color fill, outline;
        private final int radius;
        RoundedBorder(Color fill, Color outline, int radius) {
            super(1, 1, 1, 1); this.fill = fill; this.outline = outline; this.radius = radius;
        }
        @Override public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill); g2.fillRoundRect(x, y, width - 1, height - 1, radius, radius);
            g2.setColor(outline); g2.drawRoundRect(x, y, width - 1, height - 1, radius, radius);
            g2.dispose();
        }
        @Override public Insets getBorderInsets(Component c) { return new Insets(1, 1, 1, 1); }
    }
}
