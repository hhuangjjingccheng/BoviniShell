import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class TestFxml extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/test.fxml"));
        VBox vbox = loader.load();
        System.out.println("Style classes: " + vbox.getStyleClass());
        System.exit(0);
    }
    public static void main(String[] args) { launch(args); }
}
