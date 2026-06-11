import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import java.awt.Component;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;

public class InspectJediTerm {
    public static void main(String[] args) {
        JediTermWidget widget = new JediTermWidget(120, 40, new DefaultSettingsProvider());
        traverse(widget, 0);
    }
    private static void traverse(Component c, int level) {
        for(int i=0; i<level; i++) System.out.print("  ");
        System.out.println(c.getClass().getName());
        if (c instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container)c).getComponents()) {
                traverse(child, level + 1);
            }
        }
    }
}
