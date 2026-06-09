import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class TestPadding extends Application {
    @Override
    public void start(Stage stage) {
        TextArea area = new TextArea();
        for (int i=0; i<30; i++) area.appendText("Line " + i + "\n");
        
        area.setStyle("-fx-padding: 10 10 300 10;"); // 300px bottom padding
        
        stage.setScene(new Scene(new VBox(area), 300, 200));
        System.exit(0);
    }
    public static void main(String[] args) { launch(args); }
}
