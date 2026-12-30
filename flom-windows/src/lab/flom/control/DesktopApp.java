package lab.flom.control;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import static lab.flom.control.Style.*;
import static lab.flom.control.FlomProtocol.*;
import static lab.flom.control.PumpText.*;

public final class DesktopApp extends JFrame {
    private static final Path HOME = Path.of(System.getenv().getOrDefault("LOCALAPPDATA",
            System.getProperty("user.home")), "FlomPump");
    private static final Path RULES = HOME.resolve("recipes.dat");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    final Controller ctl = new Controller(this::update, this::log);
    final JTextArea history = new JTextArea();
    final JComboBox<String> ports = new JComboBox<>(), framing = new JComboBox<>(new String[]{"9600 · 8N2","9600 · 8N1"});
    final JTextField input = new JTextField();
    private final JPanel ruleList=panel(new GridLayout(0,1,0,8));
    private final List<JLabel> ruleDetails=new ArrayList<>();
    Recipe activeRule;
    private JPanel controlCards;
    private JPanel serialRows;
    private Card liveCard, manualCard;
    private boolean compact;
    private int lastStep = -1;
    private JButton windowMenu;
    private JLabel brandLabel;
    private JPanel quickBar;
    private JLabel quickStatus;
    private JLabel manualTitle, liveWarning, quickProgress;
    private JButton quickStart, quickStop;
    final List<Recipe> library = new ArrayList<>();
    final JLabel status=label("",17,true,WHITE), reported=label("",57,true,WHITE),
            target=label("",15,true,WHITE), updated=label("",13,false,new Color(0xC7E5E3)),
            badge=label("",13,true,TEAL), feedback=label("",13,false,MUTE);
    JButton connect, refresh, start, stop, apply, add, maintenance;
    private boolean english, locked, scanning;
    private final boolean preview;
    private final Timer clock = new Timer(250, e->update());
    private JDialog logWindow;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            Style.init();
            DesktopApp app = new DesktopApp(false);
            app.setVisible(true);
            app.scan();
        });
    }
    DesktopApp(boolean preview) {
        super("FLOM  ·  SP-21-12S");
        this.preview = preview;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter(){ @Override public void windowClosing(WindowEvent e){ disconnect(true); }});
        setIconImages(List.of(logo(32),logo(64),logo(128)));
        if (!preview) {
            english = Files.exists(HOME.resolve("english"));
            try { if (Files.exists(RULES)) library.addAll(Recipe.load(RULES)); }
            catch (IOException | RuntimeException e) { locked=true; log("!   "+e); }
            if (!locked) FlowHistory.initialize(library);
        }
        history.setEditable(false); history.setFont(new Font(Font.MONOSPACED,0,14)); history.setMargin(new Insets(12,12,12,12));
        input.putClientProperty("JTextField.placeholderText","0.010 – 2.000");
        input.setFont(font(17,true));
        ports.setPreferredSize(new Dimension(119,37)); framing.setPreferredSize(new Dimension(143,37));
        layoutPage(); reload(0);
        setMinimumSize(new Dimension(320,420));
        Rectangle bounds=usableScreen();
        setSize(Math.min(990,bounds.width),Math.min(715,bounds.height)); setLocationRelativeTo(null);
        if (!preview) clock.start();
    }
    String t(String zh, String en) { return english ? en : zh; }
    private static final class Page extends JPanel implements Scrollable {
        Page() { setLayout(new BoxLayout(this,BoxLayout.Y_AXIS)); }
        public Dimension getPreferredScrollableViewportSize() { return new Dimension(900,650); }
        public int getScrollableUnitIncrement(Rectangle r,int o,int d) { return 20; }
        public int getScrollableBlockIncrement(Rectangle r,int o,int d) { return Math.max(20,r.height-30); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }
    private static void section(Page page, JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        if(!(c instanceof Card)) c.setMaximumSize(new Dimension(Integer.MAX_VALUE,c.getPreferredSize().height));
        page.add(c); page.add(Box.createVerticalStrut(10));
    }
    private Rectangle usableScreen() {
        GraphicsConfiguration gc=getGraphicsConfiguration();
        Rectangle screen=gc.getBounds();
        Insets insets=Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(screen.x+insets.left,screen.y+insets.top,
                screen.width-insets.left-insets.right,screen.height-insets.top-insets.bottom);
    }
    void sizePreset(int denominator) {
        Rectangle b=usableScreen();
        int width=switch(denominator){
            case 0 -> Math.min(b.width,990);
            case 2 -> b.width/2;
            default -> b.width/denominator;
        };
        int height=denominator==2 ? b.height/2 : denominator==0 ? Math.min(b.height,715) : b.height;
        width=Math.max(width,getMinimumSize().width); height=Math.max(height,getMinimumSize().height);
        setExtendedState(Frame.NORMAL);
        setBounds(b.x+(denominator==0?(b.width-width)/2:b.width-width),
                b.y+(denominator==0?(b.height-height)/2:0),width,height);
    }
    private void showSizes() {
        JPopupMenu menu=new JPopupMenu();
        String[] labels={t("右侧 1/3 宽","Right third"),t("右侧 1/4 宽","Right quarter"),
                t("右上角 1/4 屏","Top right quadrant"),t("默认大小","Default size")};
        int[] sizes={3,4,2,0};
        for (int i=0;i<sizes.length;i++) {
            int size=sizes[i]; JMenuItem choice=new JMenuItem(labels[i]);
            choice.addActionListener(e -> sizePreset(size)); menu.add(choice);
        }
        menu.show(windowMenu,0,windowMenu.getHeight());
    }
    void layoutPage() {
        Page page=new Page(); page.setBackground(PAGE); page.setBorder(pad(12,12));
        brandLabel=label("FLOM",23,true,INK);
        brandLabel.setIcon(new ImageIcon(logo(32))); brandLabel.setIconTextGap(8);
        windowMenu=button(t("窗口","Size"),null,this::showSizes);
        windowMenu.setToolTipText(t("调整窗口大小","Resize window"));
        maintenance=button(t("维护","Tools"),null,this::tools);
        JPanel head=panel(new BorderLayout(5,5)); head.add(brandLabel,BorderLayout.CENTER);
        JPanel tools=row(2,windowMenu,button(t("日志","Log"),null,this::showLog),maintenance,button(t("EN","中文"),PALE,this::toggle));
        for (Component c:tools.getComponents()) ((JButton)c).setMargin(new Insets(6,7,6,7));
        head.add(tools,BorderLayout.EAST);
        section(page,head);
        Card serial=new Card(false,8,10);
        refresh=button(t("刷新","Refresh"),null,this::scan);
        connect=button("",TEAL,()->{ if(ctl.state.open()) disconnect(false); else open(); });
        serialRows=panel(new GridLayout(0,1,0,6));
        JPanel portRow=panel(new BorderLayout(6,0));
        portRow.add(ports); portRow.add(refresh,BorderLayout.EAST);
        serialRows.add(portRow);
        serialRows.add(line(framing,connect));
        serialRows.add(badge);
        serial.add(serialRows);
        liveCard=new Card(true,12,16);
        liveCard.add(line(status,label(t("泵回报流量","Reported flow"),13,false,new Color(0xD0EFEC))),BorderLayout.NORTH);
        reported.setFont(new Font("Segoe UI",Font.BOLD,42));
        JPanel metric=panel(new BorderLayout());
        metric.add(row(5,reported,label("mL/min",16,false,new Color(0xC8EAE7))));
        liveWarning=label("",13,true,new Color(0xFFC3AB));
        metric.add(liveWarning,BorderLayout.SOUTH); liveCard.add(metric);
        liveCard.add(line(target,updated),BorderLayout.SOUTH);
        manualCard=new Card(false,12,16);
        manualTitle=label(t("手动控制","Manual control"),18,true,INK);
        manualCard.add(manualTitle,BorderLayout.NORTH);
        apply=button(t("设置流量","Set flow"),PALE,this::setFlow);
        start=button(t("启动泵","Start pump"),TEAL,this::start);
        stop=button("",CORAL,ctl::stop);
        JPanel values=panel(new GridLayout(0,1,0,7));
        JPanel entry=panel(new BorderLayout(6,0));
        entry.add(FlowHistory.field(input)); entry.add(apply,BorderLayout.EAST);
        values.add(entry);
        JPanel actions=panel(new GridLayout(1,2,8,0)); actions.add(start); actions.add(stop); values.add(actions);
        manualCard.add(values);
        controlCards=panel(new GridLayout(2,1,0,10));
        compact=false; arrange(false); section(page,controlCards); section(page,serial);
        Card rules=new Card(false,12,12);
        add=button(t("＋ 新建","+ New"),PALE,()->editRule(null));
        rules.add(line(label(t("自动化","Automation"),18,true,INK),add),BorderLayout.NORTH);
        rules.add(ruleList); section(page,rules);
        feedback.setBorder(pad(4,2)); section(page,feedback);
        feedback.setMaximumSize(new Dimension(Integer.MAX_VALUE,30));
        JScrollPane scroll=new JScrollPane(page);
        scroll.getViewport().setBackground(PAGE);
        scroll.setBorder(null); scroll.getVerticalScrollBar().setUnitIncrement(20);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        JPanel shell=panel(new BorderLayout());
        quickBar=panel(new BorderLayout(6,3));
        quickBar.setOpaque(true); quickBar.setBackground(WHITE); quickBar.setBorder(pad(5,10));
        quickStatus=label("",14,true,INK);
        quickStart=button(t("启动泵","Start pump"),TEAL,this::start);
        quickStop=button(t("停止泵","Stop pump"),CORAL,ctl::stop);
        JPanel quickActions=panel(new GridLayout(1,2,6,0));
        quickActions.add(quickStart); quickActions.add(quickStop);
        quickProgress=label("",13,true,TEAL);
        JPanel quickInfo=panel(new GridLayout(0,1));
        quickInfo.add(quickStatus); quickInfo.add(quickProgress);
        quickBar.add(quickInfo,BorderLayout.NORTH); quickBar.add(quickActions);
        quickBar.setVisible(false);
        shell.add(scroll); shell.add(quickBar,BorderLayout.SOUTH); setContentPane(shell);
        scroll.getViewport().addChangeListener(e->{
            boolean show=scroll.getViewport().getViewPosition().y >
                    controlCards.getY()+controlCards.getHeight()-45;
            if(quickBar.isVisible()!=show) { quickBar.setVisible(show); shell.revalidate(); shell.repaint(); }
        });
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { arrange(scroll.getViewport().getWidth() >= 760); }
        });
        drawRules(); update(); revalidate(); repaint();
    }
    void arrange(boolean wide) {
        int width=getContentPane().getWidth();
        brandLabel.setText(width>0 && width<410?"":"FLOM");
        input.putClientProperty("JTextField.placeholderText", width>0 && width<370?"mL/min":"0.010 – 2.000");
        input.setToolTipText("0.010 – 2.000 mL/min");
        if(controlCards==null || compact==!wide) return;
        compact=!wide; controlCards.removeAll();
        controlCards.setLayout(wide?new GridLayout(1,2,12,0):new GridLayout(2,1,0,10));
        controlCards.add(liveCard); controlCards.add(manualCard);
        controlCards.setMaximumSize(new Dimension(Integer.MAX_VALUE,controlCards.getPreferredSize().height));
        if(serialRows!=null) {
            serialRows.removeAll();
            if(wide) {
                serialRows.setLayout(new FlowLayout(FlowLayout.LEFT,8,0));
                serialRows.add(ports); serialRows.add(refresh); serialRows.add(framing);
                serialRows.add(connect); serialRows.add(badge);
            } else {
                serialRows.setLayout(new GridLayout(0,1,0,6));
                JPanel portRow=panel(new BorderLayout(6,0));
                portRow.add(ports); portRow.add(refresh,BorderLayout.EAST);
                serialRows.add(portRow); serialRows.add(line(framing,connect)); serialRows.add(badge);
            }
            serialRows.revalidate();
        }
        controlCards.revalidate(); controlCards.repaint();
    }
    private void toggle() {
        english=!english;
        if(!preview) try {
            Files.createDirectories(HOME);
            if(english) Files.writeString(HOME.resolve("english"),"en"); else Files.deleteIfExists(HOME.resolve("english"));
        } catch(IOException e){ log("!   "+e); }
        if (logWindow!=null) logWindow.dispose();
        layoutPage();
    }
    private void scan() {
        if (scanning || ctl.state.open()) return;
        scanning=true; update();
        String previous = (String)ports.getSelectedItem();
        new SwingWorker<String[],Void>() {
            protected String[] doInBackground() { return WindowsSerial.ports(); }
            protected void done() {
                try {
                    String[] list=get(); ports.setModel(new DefaultComboBoxModel<>(list));
                    if (java.util.Arrays.asList(list).contains(previous)) ports.setSelectedItem(previous);
                    else if(list.length>1) ports.setSelectedIndex(-1);
                } catch(Exception e) { warn(msg("无法读取串口列表","Could not list serial ports").then(raw(" · "+e.getCause()))); }
                scanning=false; update();
            }
        }.execute();
    }
    private void open() {
        String port=(String)ports.getSelectedItem();
        if(port==null || scanning) return;
        boolean one=framing.getSelectedIndex()==1;
        log("    "+port+" · "+framing.getSelectedItem());
        ctl.connect(()->WindowsSerial.open(port,one));
    }
    private void disconnect(boolean exit) {
        if(!ctl.idle()) {
            Toolkit.getDefaultToolkit().beep();
            alert(t("请先停止自动化或等待当前操作结束。","Stop automation or wait for the current operation.")); return;
        }
        if(ctl.state.open() && mode()!=Mode.STOPPED &&
                !confirm(t("停泵尚未确认。断开串口不会让泵停止。\n请先检查泵面板。仍要断开吗？",
                        "Stop is unconfirmed. Disconnecting will not stop the pump.\nCheck the pump panel. Disconnect anyway?"),
                        t("仍然断开","Disconnect anyway"))) return;
        ctl.close(()->{ if(exit){clock.stop(); dispose(); System.exit(0);} });
    }
    private Mode mode() { return ctl.state.status()==null ? null : ctl.state.status().mode; }
    private int setpoint() { return ctl.state.settings()==null ? -1 : ctl.state.settings().flow; }
    private String caution() { return t("\n\n请确认已排气、出口畅通、压力保护已就绪。\n请现场看护，断线或休眠后泵可能继续运行。",
            "\n\nVerify priming, an open outlet and pressure protection.\nSupervise the pump. USB loss or sleep may leave it running."); }
    private void start() {
        int f=setpoint();
        if(validFlow(f) && mode()==Mode.STOPPED && confirm(t("按泵内设定流量启动","Start at the pump setpoint")+"  "+flowText(f)+" mL/min"+caution(),
                t("确认启动","Start pump"))) ctl.command(msg("正在启动…","Starting…"),(s,ok)->s.start(f,ok));
    }
    private void setFlow() {
        int f;
        try { f=PumpProgram.parseFlow(input.getText()); }
        catch(IllegalArgumentException e){ alert(t("请输入 0.010 至 2.000 mL/min，最多三位小数。","Enter 0.010 to 2.000 mL/min, up to three decimal places.")); return; }
        if(confirm(t("将泵的设定流量改为 ","Set pump flow to ")+flowText(f)+" mL/min?",t("确认设置","Set flow"))) {
            ctl.command(msg("正在写入并回读…","Setting and verifying…"),(s,ok)->{
                PumpText result=s.setFlow(f,ok);
                if (!result.warning()) FlowHistory.record(f);
                return result;
            });
        }
    }

    private void drawRules() {
        ruleList.removeAll(); ruleDetails.clear();
        if(library.isEmpty()) ruleList.add(label(t("暂无规则，可离线新建。","No rules yet. Create one offline."),14,false,MUTE));
        for(Recipe r:library) {
            Card item=new Card(false,8,8);
            JLabel name=label(r.name(),16,true,INK);
            name.setToolTipText(t("点击查看规则","Click to review rule"));
            name.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            name.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { review(r); }
            });
            JLabel detail=label("",13,false,MUTE); ruleDetails.add(detail);
            JButton review=button(t("查看 / 运行","Review / run"),TEAL,()->review(r));
            JButton change=button(t("编辑","Edit"),null,()->editRule(r));
            JButton del=button(t("删除","Delete"),null,()->delete(r));
            JPanel buttons=panel(new BorderLayout(4,0));
            for (JButton b:List.of(review,change,del)) b.setMargin(new Insets(6,6,6,6));
            buttons.add(review); buttons.add(row(2,change,del),BorderLayout.EAST);
            JPanel description=panel(new GridLayout(0,1,0,3));
            description.add(name); description.add(detail);
            item.add(description,BorderLayout.NORTH); item.add(buttons,BorderLayout.SOUTH);
            item.putClientProperty("actions",List.of(change,del));
            ruleList.add(item);
        }
        ruleList.revalidate(); ruleList.repaint();
    }
    void reload(int ignored) { drawRules(); update(); }
    private void editRule(Recipe old) {
        Recipe item=RuleEditor.edit(this,english,old); if(item==null) return;
        List<Recipe> list=new ArrayList<>(library); list.remove(old);
        if(list.stream().anyMatch(r->r.name().equalsIgnoreCase(item.name()))) {
            alert(t("已有同名规则，请使用其他名称。","A rule with this name already exists.")); return;
        }
        list.add(0,item); persist(list);
    }
    private void delete(Recipe r) {
        if(r!=null && confirm(t("删除自动化规则「","Delete rule “")+r.name()+t("」？","”?"),t("删除","Delete"))) {
            List<Recipe> list=new ArrayList<>(library); list.remove(r); persist(list);
        }
    }
    private void persist(List<Recipe> list) {
        try {
            Files.createDirectories(HOME); Recipe.save(RULES,list);
            for(Recipe r:list) if(!library.contains(r)) FlowHistory.recordPlan(r);
            library.clear(); library.addAll(list);
            ctl.notice=msg("自动化列表已保存，未向泵发送操作指令。","Saved locally. No pump controls sent.");
            reload(0);
        } catch(IOException | RuntimeException e){ alert(t("无法保存规则 · ","Could not save rules · ")+e.getMessage()); }
    }
    private void review(Recipe r) {
        if(r==null) return;
        boolean runnable=canRun(r);
        PumpProgram plan=runnable?r.resolve(setpoint()):r.plan();
        StringBuilder text=new StringBuilder(r.name()+"\n");
        text.append(r.running()?t("沿用运行中的流量，从确认后开始计时","Time the current run after confirmation"):
                t("启动泵并按以下顺序运行","Start the pump and run these steps"));
        int n=1;
        for(PumpProgram.Step s:plan.steps()) {
            String flow=r.running() && n==1 && !runnable ? t("沿用当前流量","Current flow") : flowText(s.flow())+" mL/min";
            text.append(String.format(java.util.Locale.ROOT,"%n%02d   %s   %s",n++,flow,PumpProgram.duration(s.seconds())));
        }
        text.append(t("\n结束后停泵。换速时会短暂停泵。","\nStop at the end. Flow changes briefly stop the pump.")).append(caution());
        JTextArea view=new JTextArea(text.toString(),Math.min(16,plan.steps().size()+7),43);
        view.setLineWrap(true); view.setWrapStyleWord(true); view.setFont(font(14,false)); view.setEditable(false); view.setCaretPosition(0); view.setMargin(new Insets(8,10,8,10));
        JScrollPane scroll=new JScrollPane(view);
        scroll.setPreferredSize(new Dimension(Math.min(440,Math.max(220,getWidth()-70)),Math.min(280,Math.max(100,getHeight()-180))));
        JPanel reviewPanel=panel(new BorderLayout(0,6));
        reviewPanel.add(scroll);
        if(ctl.canStop() && mode()!=Mode.STOPPED) {
            JButton emergency=button(t("立即请求停泵","Request stop now"),CORAL,()->{
                ctl.stop();
                Window w=SwingUtilities.getWindowAncestor(reviewPanel);
                if(w!=null) w.dispose();
            });
            reviewPanel.add(emergency,BorderLayout.SOUTH);
        }
        if(!runnable) {
            JOptionPane.showMessageDialog(this,reviewPanel,t("查看规则 · 当前无法运行","Review rule · Run unavailable"),JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if(confirm(reviewPanel,t("确认执行","Run now")) && canRun(r)) {
            if(r.running() && setpoint()!=plan.steps().get(0).flow()){alert(t("流量已改变，请重新确认。","Setpoint changed. Review again."));return;}
            activeRule=r; lastStep=-1; ctl.run(plan,r.running());
        }
    }
    private boolean canRun(Recipe r) {
        return r!=null && ctl.idle() && ctl.ready() && mode()==(r.running()? Mode.RUNNING:Mode.STOPPED)
                && ctl.state.settings()!=null && (!r.running() || validFlow(setpoint()));
    }
    private void tools() {
        JPopupMenu menu=new JPopupMenu();
        boolean stopped = mode()==Mode.STOPPED;
        String qr=ctl.state.settings()==null?"—":switch(ctl.state.settings().detail){
            case "2"->t("开","On"); case "1"->t("关","Off"); default->"—";};
        JMenuItem heading=new JMenuItem(t("快速回程 · ","Quick return · ")+qr);
        heading.setEnabled(false); menu.add(heading);
        for(boolean on:new boolean[]{true,false})
            item(menu,on?msg("开启快速回程","Enable quick return"):msg("关闭快速回程","Disable quick return"),
                    stopped,(s,ok)->s.quickReturn(on,ok));
        menu.addSeparator();
        for(boolean on:new boolean[]{true,false})
            item(menu,on?msg("开启错误信号输出","Enable error output"):msg("关闭错误信号输出","Disable error output"),
                    stopped,(s,ok)->s.errorOutput(on,ok));
        menu.addSeparator();
        item(menu,msg("读取累计循环次数","Read cycle count"),true,(s,ok)->s.readCycles());
        item(menu,msg("累计循环清零（不可撤销）","Reset cycle count (irreversible)"),stopped,(s,ok)->s.resetCycles(ok));
        item(menu,msg("清除泵故障","Clear pump fault"),stopped || mode()==Mode.FAULT || ctl.state.issue()!=null,(s,ok)->s.resetError(ok));
        menu.show(maintenance,0,maintenance.getHeight());
    }
    private void item(JPopupMenu menu,PumpText label,boolean enabled,Controller.Action action) {
        JMenuItem i=new JMenuItem(label.in(english)); i.setEnabled(enabled);
        i.addActionListener(e->{if(confirm(label.in(english)+"?",t("确认操作","Confirm"))) ctl.command(label,action);});
        menu.add(i);
    }
    private boolean confirm(Object prompt,String yes) {
        String no=t("取消","Cancel");
        return JOptionPane.showOptionDialog(this,prompt,"FLOM  ·  SP-21-12S",JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE,null,new Object[]{no,yes},no)==1;
    }
    private void alert(String text) { JOptionPane.showMessageDialog(this,text,"FLOM",JOptionPane.WARNING_MESSAGE); }
    private void warn(PumpText p){ctl.notice=new PumpText(p.chinese(),p.english(),true);update();}
    void log(String s) {
        String row=LocalTime.now().format(TIME)+"  "+s+"\n";
        SwingUtilities.invokeLater(()->{
            history.append(row);
            int size=history.getDocument().getLength();
            if(size>220000) history.replaceRange("",0,size-190000);
            history.setCaretPosition(history.getDocument().getLength());
        });
    }
    private void showLog() {
        if(logWindow!=null && logWindow.isShowing()){logWindow.toFront();return;}
        logWindow=new JDialog(this,t("命令日志","Command log"),false); logWindow.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel p=panel(new BorderLayout(0,10)); p.setBorder(pad(14,14));
        p.add(new JScrollPane(history));
        p.add(line(label(t("本次会话 · 最近约 20 万字符","This session · Last ~200k characters"),13,false,MUTE),
                button(t("复制全部","Copy all"),TEAL,()->{history.selectAll();history.copy();history.select(0,0);})),BorderLayout.SOUTH);
        logWindow.setContentPane(p);
        Dimension screen=Toolkit.getDefaultToolkit().getScreenSize();
        logWindow.setSize(Math.min(675,screen.width-30),Math.min(450,screen.height-50));
        logWindow.setLocationRelativeTo(this); logWindow.setVisible(true);
    }

    void update() {
        if(connect==null) return;
        Controller.State state=ctl.state;
        boolean open=state.open(), idle=ctl.idle(), stopped=mode()==Mode.STOPPED;
        boolean canPick=!open && idle && !scanning;
        ports.setEnabled(canPick); refresh.setEnabled(canPick); framing.setEnabled(canPick);
        connect.setText(open?t("断开","Disconnect"):t("连接","Connect"));
        connect.setEnabled(idle && (open || (!scanning && ports.getSelectedItem()!=null)));
        badge.setText(open ? (state.status()==null?t("状态未确认","No status"):t("已连接","Connected")) :
                scanning?t("正在查找…","Scanning…"):t("未连接","Offline"));
        badge.setForeground(open && state.status()!=null?TEAL:MUTE);
        status.setText("●  "+(mode()!=null ? mode().label.in(english) : open?t("状态未知","Unknown"):t("等待连接","Awaiting connection")));
        status.setForeground(mode()==Mode.RUNNING?new Color(0x86F6C7):mode()==Mode.FAULT?new Color(0xFFC3AB):WHITE);
        reported.setText(flowText(state.status()==null?-1:state.status().flow));
        target.setText(t("设定  ","Set  ")+flowText(setpoint())+" mL/min");
        updated.setText(state.status()==null?"":Instant.ofEpochMilli(state.readAt()).atZone(ZoneId.systemDefault()).format(TIME)+" ");
        maintenance.setEnabled(open && idle);
        input.setEnabled(idle && (!open || stopped)); apply.setEnabled(idle && stopped);
        start.setEnabled(idle && stopped && validFlow(setpoint()));
        stop.setText(ctl.program?t("停泵并取消","Stop & cancel"):t("停止泵","Stop pump"));
        stop.setEnabled(ctl.canStop());
        String progressText="";
        if(state.progress()!=null && activeRule!=null) {
            ProgramRunner.Progress p=state.progress();
            if(!preview && p.phase()==ProgramRunner.Phase.RUNNING && lastStep!=p.index() && validFlow(setpoint())){
                lastStep=p.index(); FlowHistory.record(setpoint());
            }
            progressText=t("第 ","Step ")+(p.index()+1)+" / "+activeRule.plan().steps().size()+" · "+switch(p.phase()) {
                case PREPARING -> t("正在核对流量…","Checking setpoint…");
                case STOPPING -> t("正在停泵…","Stopping…");
                case RUNNING -> t("剩余 ","Remaining ")+PumpProgram.duration(Math.max(0,(p.deadline()-Controller.now()+999)/1000));
            };
        }
        if(manualTitle!=null) {
            int titleSize=progressText.isEmpty()?18:14;
            if(manualTitle.getFont().getSize()!=titleSize) manualTitle.setFont(font(titleSize,true));
            manualTitle.setText(progressText.isEmpty()?t("手动控制","Manual control"):progressText);
            manualTitle.setForeground(progressText.isEmpty()?INK:TEAL);
        }
        if(quickProgress!=null) {
            quickProgress.setText(progressText); quickProgress.setVisible(!progressText.isEmpty());
        }
        if(liveWarning!=null) {
            boolean warning=state.issue()!=null || ctl.notice.warning();
            liveWarning.setText(warning?t("状态异常，请检查泵面板和日志","Warning · Check pump and log"):"");
            liveWarning.setToolTipText(warning?(state.issue()!=null?state.issue().in(english):ctl.notice.in(english)):null);
            liveWarning.setVisible(warning);
        }
        if(quickStatus!=null) {
            boolean warning=state.issue()!=null || ctl.notice.warning();
            quickStatus.setText(warning?t("状态异常 · 检查泵面板和日志","Warning · Check pump and log"):
                    status.getText()+" · "+reported.getText()+" mL/min");
            quickStatus.setForeground(warning?CORAL:INK);
            quickStatus.setToolTipText(warning?(state.issue()!=null?state.issue().in(english):ctl.notice.in(english)):null);
            quickStart.setEnabled(start.isEnabled());
            quickStop.setEnabled(stop.isEnabled()); quickStop.setText(stop.getText());
        }
        add.setEnabled(idle && !locked);
        for(int i=0;i<library.size() && i<ruleDetails.size();i++) {
            Recipe rule=library.get(i); PumpProgram p=rule.plan();
            String desc=(rule.running()?t("沿用运行流量","Use running flow"):t("确认后启动","Start on confirmation"))
                    +" · "+p.steps().size()+t(" 段"," steps")+" · "+PumpProgram.duration(p.totalSeconds())
                    +" → "+t("停泵","Stop");
            ProgramRunner.Progress progress=state.progress();
            if(progress!=null && rule==activeRule) {
                int idx=progress.index();
                desc=t("第 ","Step ")+(idx+1)+" / "+p.steps().size()+" · "+switch(progress.phase()){
                    case PREPARING -> t("正在核对流量…","Checking setpoint…");
                    case STOPPING -> t("正在停泵…","Stopping…");
                    case RUNNING -> t("本段剩余 ","Remaining ")+PumpProgram.duration(Math.max(0,(progress.deadline()-Controller.now()+999)/1000));
                };
            }
            JLabel detail=ruleDetails.get(i);
            if(!desc.equals(detail.getText())) { detail.setText(desc); detail.setToolTipText(desc); }
            detail.setForeground(ctl.program && rule==activeRule?TEAL:MUTE);
            Object actions=((JComponent)ruleList.getComponent(i)).getClientProperty("actions");
            if(actions instanceof List<?> list) for(Object action:list) ((JButton)action).setEnabled(idle && !locked);
        }
        PumpText message=ctl.notice;
        if (locked) message=new PumpText("规则文件读取失败，已禁止覆盖。","Cannot read rule file. Changes disabled.",true);
        if(open && state.issue()!=null) {
            PumpText issue=state.issue();
            String prefix=message.warning()?message.in(english)+" · ":"";
            String value=prefix+issue.in(english)+t(" · 请检查泵面板和串口"," · Check pump and cable");
            message=new PumpText(value,value,true);
        }
        String info=message.in(english).replace('\n',' ');
        if(info.isBlank() || (!open && !message.warning() && !scanning && ports.getItemCount()==0))
            info=ports.getItemCount()==0?t("未发现串口。接入 USB 转 RS-232C 后，点击「刷新」。","No serial ports found. Plug in the adapter and click Refresh."):
                    t("请选择泵所在的 COM 端口。连接后仅查询状态和设定流量。","Select the pump COM port. Connecting only reads status and setpoint.");
        if (ctl.program && !message.warning() && ctl.canStop() && state.progress()!=null && !preview)
            info=t("自动化运行中，请勿断开串口或让电脑休眠。","Automation active. Keep the port connected and PC awake.");
        if(!info.equals(feedback.getText())){feedback.setText(info);feedback.setToolTipText(info);}
        feedback.setForeground(message.warning()?CORAL:MUTE);
    }
}
