import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import javax.swing.JScrollPane;
import java.awt.Component;

public class InspectTerminal {
    public static void main(String[] args) {
        JediTermWidget widget = new JediTermWidget(80, 24, new DefaultSettingsProvider());
        System.out.println("Widget opaque: " + widget.isOpaque());
        System.out.println("Widget bg: " + widget.getBackground());
        
        for (Component c : widget.getComponents()) {
            System.out.println("Child: " + c.getClass().getName());
            if (c instanceof JScrollPane) {
                JScrollPane sp = (JScrollPane) c;
                System.out.println("ScrollPane opaque: " + sp.isOpaque());
                System.out.println("ScrollPane bg: " + sp.getBackground());
                System.out.println("Viewport view: " + sp.getViewport().getView().getClass().getName());
                System.out.println("Viewport view bg: " + sp.getViewport().getView().getBackground());
            }
        }
    }
}
