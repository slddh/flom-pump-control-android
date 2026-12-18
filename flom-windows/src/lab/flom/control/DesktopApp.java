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
    final JComboBox<String> recipes = new JComboBox<>();
    final List<Recipe> library = new ArrayList<>();
    final JLabel status=label("",17,true,WHITE), reported=label("",57,true,WHITE),
            target=label("",15,true,WHITE), updated=label("",13,false,new Color(0xC7E5E3)),
            sub=label("",14,false,MUTE), ruleTitle=label("",17,true,INK),
            badge=label("",13,true,TEAL), feedback=label("",13,false,MUTE);
    JButton connect, refresh, start, stop, apply, add, edit, remove, run, maintenance;
    private boolean english, locked, scanning;
    private final boolean preview;
    private final JPanel ruleBody = panel(new BorderLayout(12,8));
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
        }
        history.setEditable(false); history.setFont(new Font(Font.MONOSPACED,0,14)); history.setMargin(new Insets(12,12,12,12));
        input.putClientProperty("JTextField.placeholderText","0.010 – 2.000");
        input.setFont(font(17,true));
        ports.setPreferredSize(new Dimension(119,37)); framing.setPreferredSize(new Dimension(143,37));
        recipes.setPreferredSize(new Dimension(222,38));
        recipes.addActionListener(e -> update());
        layoutPage(); reload(0);
        setMinimumSize(new Dimension(888,652));
        setSize(990,715); setLocationRelativeTo(null);
        if (!preview) clock.start();
    }
    String t(String zh, String en) { return english ? en : zh; }
    void layoutPage() {
        JPanel page=panel(new BorderLayout(0,15)); page.setOpaque(true); page.setBackground(PAGE); page.setBorder(pad(20,26));
        JLabel brand=label("FLOM",25,true,INK); brand.setIcon(new ImageIcon(logo(40))); brand.setIconTextGap(12);
        maintenance=button(t("维护","Tools"),null,this::tools);
        JPanel head=line(row(7,brand,label("  /  SP-21-12S",15,false,MUTE)),
                row(4,button(t("命令日志","Log"),null,this::showLog),maintenance,button(t("EN","中文"),PALE,this::toggle)));
        JPanel top=panel(new BorderLayout(0,16)); top.add(head,BorderLayout.NORTH);
        Card serial=new Card(false,11,14);
        refresh=button(t("刷新","Refresh"),null,this::scan);
        connect=button("",TEAL,()->{ if(ctl.state.open()) disconnect(false); else open(); });
        serial.add(row(7,label(t("串口","Port"),14,true,INK),ports,refresh,framing),BorderLayout.WEST);
        serial.add(row(8,badge,connect),BorderLayout.EAST);
        top.add(serial); page.add(top,BorderLayout.NORTH);

        JPanel center=panel(new GridLayout(1,2,16,0));
        Card live=new Card(true,21,25);
        live.add(line(status,label(t("泵回报流量","Reported flow"),14,false,new Color(0xD0EFEC))),BorderLayout.NORTH);
        reported.setFont(new Font("Segoe UI",Font.BOLD,60));
        JPanel metric=panel(new GridBagLayout()); GridBagConstraints align=new GridBagConstraints(); align.weightx=1; align.anchor=GridBagConstraints.WEST; metric.add(row(6,reported,label("mL/min",17,false,new Color(0xC8EAE7))),align); live.add(metric);
        live.add(line(target,updated),BorderLayout.SOUTH);
        center.add(live);
        Card manual=new Card(false,19,21);
        manual.add(line(label(t("手动控制","Manual control"),18,true,INK),label("0.010–2.000 mL/min ",13,false,MUTE)),BorderLayout.NORTH);
        apply=button(t("设置流量","Set flow"),PALE,this::setFlow);
        start=button(t("启动泵","Start pump"),TEAL,this::start);
        stop=button("",CORAL,ctl::stop);
        JPanel values = panel(new GridLayout(2,1,0,12));
        values.add(line(input,apply));
        JPanel actions=panel(new GridLayout(1,2,10,0)); actions.add(start); actions.add(stop); values.add(actions);
        manual.add(values);
        manual.add(label(t("启动前会重新核对泵状态和设定流量。","Status and setpoint are checked again before starting."),12,false,MUTE),BorderLayout.SOUTH);
        center.add(manual); page.add(center);
        JPanel bottom=panel(new BorderLayout(0,10));
        Card rules=new Card(false,16,22);
        add=button(t("＋ 新建自动化","+ New rule"),PALE,()->editRule(null));
        rules.add(line(ruleTitle,add), BorderLayout.NORTH);
        edit=button(t("编辑","Edit"),null,()->editRule(selected()));
        remove=button(t("删除","Delete"),null,this::delete);
        run=button(t("查看并运行","Review & run"),TEAL,this::review);
        ruleBody.setPreferredSize(new Dimension(640,76)); rules.add(ruleBody);
        bottom.add(rules);
        feedback.setBorder(new EmptyBorder(0,5,0,5));
        feedback.setPreferredSize(new Dimension(100,38));
        bottom.add(feedback,BorderLayout.SOUTH);
        page.add(bottom,BorderLayout.SOUTH);
        setContentPane(page); drawRules(); update(); revalidate(); repaint();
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
            ctl.command(msg("正在写入并回读…","Setting and verifying…"),(s,ok)->s.setFlow(f,ok));
        }
    }

    private void drawRules() {
        ruleBody.removeAll();
        if (library.isEmpty()) {
            JPanel empty=panel(new GridLayout(2,1,0,3));
            empty.add(label(t("定时停泵，或按顺序改变流量","Stop on a timer or change flow in steps"),16,true,TEAL));
            empty.add(label(t("可以先离线创建规则，连接泵后再确认运行。","Create rules offline. Connect the pump to review and run them."),14,false,MUTE));
            empty.setBorder(pad(8,16)); empty.setOpaque(true); empty.setBackground(new Color(0xEFF9F6));
            ruleBody.add(empty);
        } else {
            ruleBody.add(line(recipes,row(5,edit,remove,run)),BorderLayout.NORTH); ruleBody.add(sub);
        }
        ruleBody.revalidate(); ruleBody.repaint();
    }
    private Recipe selected() {
        int i=recipes.getSelectedIndex();
        return i>=0 && i<library.size() ? library.get(i) : null;
    }
    void reload(int i) {
        recipes.setModel(new DefaultComboBoxModel<>(library.stream().map(Recipe::name).toArray(String[]::new)));
        if(!library.isEmpty()) recipes.setSelectedIndex(Math.max(0,Math.min(i,library.size()-1)));
        drawRules(); update();
    }
    private void editRule(Recipe old) {
        Recipe item=RuleEditor.edit(this,english,old); if(item==null) return;
        List<Recipe> list=new ArrayList<>(library); list.remove(old);
        if(list.stream().anyMatch(r->r.name().equalsIgnoreCase(item.name()))) {
            alert(t("已有同名规则，请使用其他名称。","A rule with this name already exists.")); return;
        }
        list.add(0,item); persist(list);
    }
    private void delete() {
        Recipe r=selected();
        if(r!=null && confirm(t("删除自动化规则「","Delete rule “")+r.name()+t("」？","”?"),t("删除","Delete"))) {
            List<Recipe> list=new ArrayList<>(library); list.remove(r); persist(list);
        }
    }
    private void persist(List<Recipe> list) {
        try {
            Files.createDirectories(HOME); Recipe.save(RULES,list);
            library.clear(); library.addAll(list);
            ctl.notice=msg("自动化列表已保存，未向泵发送操作指令。","Saved locally. No pump controls sent.");
            reload(0);
        } catch(IOException | RuntimeException e){ alert(t("无法保存规则 · ","Could not save rules · ")+e.getMessage()); }
    }
    private void review() {
        Recipe r=selected(); if(r==null || !canRun(r)) return;
        PumpProgram plan=r.resolve(setpoint());
        StringBuilder text=new StringBuilder(r.name()+"\n");
        text.append(r.running()?t("沿用运行中的流量，从确认后开始计时","Time the current run after confirmation"):
                t("启动泵并按以下顺序运行","Start the pump and run these steps"));
        int n=1;
        for(PumpProgram.Step s:plan.steps())
            text.append(String.format(java.util.Locale.ROOT,"%n%02d     %s mL/min     %s",n++,flowText(s.flow()),PumpProgram.duration(s.seconds())));
        text.append(t("\n结束后停泵。换速时会短暂停泵。","\nStop at the end. Flow changes briefly stop the pump.")).append(caution());
        JTextArea view=new JTextArea(text.toString(),Math.min(16,plan.steps().size()+7),43);
        view.setFont(font(14,false)); view.setEditable(false); view.setCaretPosition(0); view.setMargin(new Insets(8,10,8,10));
        if(confirm(new JScrollPane(view),t("确认执行","Run now")) && canRun(r)) {
            if(r.running() && setpoint()!=plan.steps().get(0).flow()){alert(t("流量已改变，请重新确认。","Setpoint changed. Review again."));return;}
            ctl.run(plan,r.running());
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
        logWindow.setContentPane(p); logWindow.setSize(675,450); logWindow.setLocationRelativeTo(this); logWindow.setVisible(true);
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
        add.setEnabled(idle && !locked); edit.setEnabled(idle && !locked); remove.setEnabled(idle && !locked);
        recipes.setEnabled(idle); Recipe rule=selected(); run.setEnabled(canRun(rule));
        ruleTitle.setText(t("自动化","Automation")+(library.isEmpty()?"":"   ·   "+library.size()));
        if (!preview && !ctl.ready()) ruleTitle.setText(ctl.powerApi.isCompletedExceptionally()
                ? t("自动化不可用 · 防休眠组件加载失败","Automation unavailable · Power API failed")
                : t("自动化 · 正在准备计时功能…","Automation · Preparing timer…"));
        if(rule!=null) {
            PumpProgram p=rule.plan();
            String desc=(rule.running()?t("泵已在运行","Already running"):t("手动确认启动","Start on confirmation"))
                    +"    ·    "+p.steps().size()+t(" 段"," steps")+"    ·    "+PumpProgram.duration(p.totalSeconds())
                    +"    →    "+t("停泵","Stop");
            ProgramRunner.Progress progress=state.progress();
            if(progress!=null) {
                int idx=progress.index();
                String next=idx+1<p.steps().size()?flowText(p.steps().get(idx+1).flow())+" mL/min":t("停泵","Stop");
                desc=t("第 ","Step ")+(idx+1)+" / "+p.steps().size()+"    ·    "+switch(progress.phase()){
                    case PREPARING -> t("正在核对流量…","Checking setpoint…");
                    case STOPPING -> t("正在停泵…","Stopping…");
                    case RUNNING -> t("本段剩余 ","Remaining ")+PumpProgram.duration(Math.max(0,(progress.deadline()-Controller.now()+999)/1000))
                            +"    →    "+next;
                };
            }
            sub.setText(desc); sub.setForeground(ctl.program?TEAL:MUTE);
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
