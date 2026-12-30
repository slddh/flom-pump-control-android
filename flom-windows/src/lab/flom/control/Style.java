package lab.flom.control;

import com.formdev.flatlaf.FlatLightLaf;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class Style {
    static final Color PAGE = new Color(0xF0F5F6), INK = new Color(0x162D39),
            MUTE = new Color(0x516B77), TEAL = new Color(0x087E75),
            CORAL = new Color(0xB43E44), WHITE = Color.WHITE, PALE = new Color(0xDAF2EC);
    static void init() {
        FlatLightLaf.setup();
        UIManager.put("defaultFont", font(14, false));
        UIManager.put("Button.arc", 16);
        UIManager.put("Component.arc", 14);
        UIManager.put("TextComponent.arc", 14);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.focusColor", TEAL);
        UIManager.put("Button.margin", new Insets(6, 13, 6, 13));
        UIManager.put("TextField.margin", new Insets(5, 9, 5, 9));
        UIManager.put("ComboBox.padding", new Insets(4, 8, 4, 8));
        UIManager.put("Button.background", WHITE);
        UIManager.put("Panel.background", PAGE);
        UIManager.put("Label.foreground", INK);
        UIManager.put("Button.foreground", INK);
        UIManager.put("List.selectionBackground", PALE);
        UIManager.put("List.selectionForeground", INK);
    }
    static Font font(int size, boolean bold) {
        return new Font("Microsoft YaHei UI", bold ? Font.BOLD : Font.PLAIN, size);
    }
    static JPanel panel(LayoutManager layout) {
        JPanel p = new JPanel(layout); p.setOpaque(false); return p;
    }
    static JPanel row(int gap, Component... elements) {
        JPanel p = panel(new FlowLayout(FlowLayout.LEFT, gap, 0));
        for (Component c : elements) p.add(c);
        return p;
    }
    static JPanel line(Component left, Component right) {
        JPanel p = panel(new BorderLayout(8, 0));
        p.add(left, BorderLayout.CENTER); p.add(right, BorderLayout.EAST); return p;
    }
    static EmptyBorder pad(int y, int x) { return new EmptyBorder(y,x,y,x); }
    static JLabel label(String text, int size, boolean bold, Color color) {
        JLabel l = new JLabel(text);
        l.putClientProperty("html.disable", true);
        l.setFont(font(size,bold)); l.setForeground(color); return l;
    }
    static JButton button(String name, Color bg, Runnable click) {
        JButton b = new JButton(name);
        b.setFont(font(14, true)); b.setFocusPainted(true);
        if (bg != null) {
            b.setBackground(bg); b.setForeground(bg == PALE ? TEAL : WHITE);
            b.putClientProperty("FlatLaf.style", "disabledBackground: #EDF2F4; disabledText: #73888F; borderWidth: 0");
        }
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> click.run()); return b;
    }
    static class Card extends JPanel {
        final boolean hero;
        Card(boolean hero, int y, int x) {
            super(new BorderLayout(0, 12)); this.hero = hero;
            setOpaque(false); setBorder(pad(y,x));
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D d = (Graphics2D) g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Shape shape = new RoundRectangle2D.Double(0,0,getWidth()-1,getHeight()-1,32,32);
            if (hero) d.setPaint(new GradientPaint(0,0,new Color(0x123440),getWidth(),getHeight(),new Color(0x086E6A)));
            else d.setColor(WHITE);
            d.fill(shape);
            if (hero) {
                d.clip(shape); d.setColor(new Color(158, 255, 231, 32));
                for(int i=0;i<14;i++) {
                    double x=getWidth()-140+i*6, y=getHeight()-40+i*5;
                    d.draw(new CubicCurve2D.Double(x-140,y+120,x-45,y-90,x+60,y+70,x+175,y-168));
                }
            } else { d.setColor(new Color(0xDDE8EA)); d.draw(shape); }
            d.dispose();
            super.paintComponent(g);
        }
    }
    static BufferedImage logo(int size) {
        BufferedImage i = new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        Graphics2D d=i.createGraphics();
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        d.scale(size/48.,size/48.); d.setColor(TEAL); d.fillRoundRect(0,0,48,48,17,17);
        d.setColor(WHITE); Path2D p = new Path2D.Float();
        p.moveTo(24,7); p.curveTo(20,14,12,21,12,27); p.curveTo(12,43,36,43,36,27);
        p.curveTo(36,21,28,14,24,7); d.fill(p);
        d.setColor(TEAL); d.setStroke(new BasicStroke(2.3f,1,1)); d.drawArc(17,20,15,15,186,78);
        d.dispose(); return i;
    }
}
