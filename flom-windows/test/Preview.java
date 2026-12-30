package lab.flom.control;
import java.awt.*;
import javax.swing.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;
import java.util.List;
import static lab.flom.control.FlomProtocol.*;

public class Preview {
    static void render(Container p,String file) throws Exception {
        p.validate();
        BufferedImage img=new BufferedImage(p.getWidth(),p.getHeight(),BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();
        p.printAll(g); g.dispose();
        ImageIO.write(img,"png",new File("build/"+file+".png"));
    }
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(()->{
            try {
                Style.init();
                DesktopApp a=new DesktopApp(true); a.addNotify(); a.validate();
                a.setSize(990,715); a.arrange(true); a.validate();
                render(a.getContentPane(),"wide");
                a.setSize(380,440); a.arrange(false); a.validate();
                render(a.getContentPane(),"small");
                a.setSize(990,715); a.arrange(true); a.validate();
                render(a.getContentPane(),"home");
                Recipe r=new Recipe("两段定时 · 示例",false,PumpProgram.decode("500:300,1000:600"));
                a.ports.addItem("COM4");
                a.library.add(r); a.reload(0);
                a.activeRule=r;
                a.ctl.state=new Controller.State(true,parse("P1,Q2,1,00,00500,000"),
                    parse("P1,Q3,2,00500,00000,00000,000,000"),null,System.currentTimeMillis(),
                    new ProgramRunner.Progress(0,ProgramRunner.Phase.RUNNING,Controller.now()+244000));
                a.ctl.program=true;
                a.ctl.notice=PumpText.msg("模拟数据 · 未连接实泵","Simulation only");
                a.update(); a.validate(); render(a.getContentPane(),"run");
                a.setSize(380,440); a.arrange(false); a.validate();
                render(a.getContentPane(),"small-run");
                a.setSize(320,420); a.arrange(false); a.validate();
                render(a.getContentPane(),"minimum");
                a.setSize(380,690); a.arrange(false); a.validate();
                render(a.getContentPane(),"narrow");
                var c=Class.forName("lab.flom.control.RuleEditor$Editor");
                var ctor=c.getDeclaredConstructors()[0];ctor.setAccessible(true);
                var field=c.getDeclaredField("dialog");field.setAccessible(true);
                for(boolean en:new boolean[]{false,true}){
                    var editor=ctor.newInstance(a,en,r);
                    JDialog dlg=(JDialog)field.get(editor); dlg.addNotify();dlg.validate();
                    render(dlg.getContentPane(),en?"editor-narrow-en":"editor-narrow"); dlg.dispose();
                    a.setSize(990,715); a.arrange(true); a.validate();
                    var wide=ctor.newInstance(a,en,r);
                    dlg=(JDialog)field.get(wide); dlg.addNotify();dlg.validate();
                    render(dlg.getContentPane(),en?"editor-en":"editor"); dlg.dispose();
                    a.setSize(380,690); a.arrange(false); a.validate();
                }
                a.dispose();
            } catch(Exception ex){throw new RuntimeException(ex);}
        });
        System.exit(0);
    }
}
