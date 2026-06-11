import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import javax.swing.JScrollBar;
import java.awt.Component;

public class InspectJediTerm2 {
    public static void main(String[] args) {
        JediTermWidget widget = new JediTermWidget(120, 40, new DefaultSettingsProvider());
        JScrollBar sb = null;
        for (Component c : widget.getComponents()) {
            if (c instanceof JScrollBar) {
                sb = (JScrollBar) c;
                break;
            }
        }
        if (sb != null) {
            System.out.println("ScrollBar found. UI class: " + sb.getUI().getClass().getName());
        } else {
            System.out.println("No scrollbar found.");
        }
    }
}
