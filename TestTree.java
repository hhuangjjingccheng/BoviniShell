import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

public class TestTree extends Application {
    public void start(Stage stage) {
        TreeView<String> tv = new TreeView<>();
        TreeItem<String> root = new TreeItem<>("Root");
        TreeItem<String> a1 = new TreeItem<>("外观和行为");
        a1.getChildren().add(new TreeItem<>("外观"));
        TreeItem<String> a2 = new TreeItem<>("编辑器");
        root.getChildren().addAll(a1, a2);
        tv.setRoot(root);
        tv.setShowRoot(false);
        
        tv.setCellFactory(t -> new TreeCell<String>() {
            HBox box = new HBox(6);
            Label lbl = new Label();
            Region arrow = new Region();
            {
                arrow.setMinSize(16, 16);
                arrow.setStyle("-fx-background-color: red;");
                box.getChildren().addAll(arrow, lbl);
                setStyle("-fx-padding: 0;");
            }
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); setText(null); }
                else {
                    setDisclosureNode(null); // CRUCIAL
                    lbl.setText(item);
                    if (getTreeItem().isLeaf()) {
                        arrow.setVisible(false);
                    } else {
                        arrow.setVisible(true);
                    }
                    setGraphic(box);
                    setText(null);
                }
            }
        });
        
        stage.setScene(new Scene(tv, 300, 400));
        stage.show();
    }
}
