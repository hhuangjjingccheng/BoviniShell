import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class TestClearFX extends Application {
    @Override
    public void start(Stage stage) {
        TextArea area = new TextArea("Hello\nWorld\n");
        area.setEditable(true); // My change
        
        area.appendText("Testing clear...\n");
        area.clear();
        area.appendText("Cleared!\n");
        
        stage.setScene(new Scene(new VBox(area), 300, 200));
        System.out.println("Text is: " + area.getText());
        System.exit(0);
    }
    public static void main(String[] args) { launch(args); }
}
