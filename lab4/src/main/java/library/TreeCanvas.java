package library;

import javafx.geometry.Orientation;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.Slider;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

public class TreeCanvas extends BorderPane {
    private Canvas canvas = new Canvas(900, 300);
    private ScrollBar horizontal = new ScrollBar();
    private ScrollBar vertical = new ScrollBar();
    private Slider zoom = new Slider(0.15, 2, 0.7);
    private Label info = new Label("Дерево пустое");
    private TreeSnapshot data = new TreeSnapshot(0);
    private double mouseX, mouseY;

    public TreeCanvas() {
        Pane viewport = new Pane(canvas);
        viewport.setMinSize(100, 100);
        viewport.widthProperty().addListener((o, a, b) -> { canvas.setWidth(b.doubleValue()); updateViewport(); });
        viewport.heightProperty().addListener((o, a, b) -> { canvas.setHeight(b.doubleValue()); updateViewport(); });
        vertical.setOrientation(Orientation.VERTICAL);
        horizontal.valueProperty().addListener((o, a, b) -> draw());
        vertical.valueProperty().addListener((o, a, b) -> draw());
        zoom.valueProperty().addListener((o, a, b) -> updateViewport());
        zoom.setPrefWidth(150);
        HBox controls = new HBox(10, info, new Label("Масштаб"), zoom,
            new Label("Оранжевый — посещённые узлы. Рисунок можно перетаскивать."));
        controls.setStyle("-fx-padding: 8px;");
        setTop(controls); setCenter(viewport); setBottom(horizontal); setRight(vertical);
        canvas.setOnMousePressed(e -> { mouseX = e.getX(); mouseY = e.getY(); });
        canvas.setOnMouseDragged(e -> {
            horizontal.setValue(clamp(horizontal, horizontal.getValue() + mouseX - e.getX()));
            vertical.setValue(clamp(vertical, vertical.getValue() + mouseY - e.getY()));
            mouseX = e.getX(); mouseY = e.getY();
        });
    }

    public void setData(TreeSnapshot data) {
        this.data = data;
        info.setText("Книг: " + data.size + " · узлов: " + data.keys.length + " · высота: " + data.height);
        updateViewport();
        if (data.root >= 0) focus(String.valueOf(data.keys[data.root]));
    }

    public void focus(String title) {
        for (int i = 0; i < data.keys.length; i++) {
            if (title.equals(data.keys[i])) {
                horizontal.setValue(clamp(horizontal, x(i) + horizontal.getValue() - canvas.getWidth() / 2));
                vertical.setValue(clamp(vertical, y(i) + vertical.getValue() - canvas.getHeight() / 2));
                return;
            }
        }
    }

    private void updateViewport() {
        double scale = zoom.getValue();
        horizontal.setMax(Math.max(0, (data.keys.length + 1) * 170 * scale - canvas.getWidth()));
        vertical.setMax(Math.max(0, (data.height + 1) * 85 * scale - canvas.getHeight()));
        horizontal.setVisibleAmount(canvas.getWidth()); vertical.setVisibleAmount(canvas.getHeight());
        horizontal.setValue(clamp(horizontal, horizontal.getValue()));
        vertical.setValue(clamp(vertical, vertical.getValue()));
        draw();
    }

    private double clamp(ScrollBar bar, double value) {
        return Math.max(bar.getMin(), Math.min(value, bar.getMax()));
    }

    private double x(int index) {
        double width = (data.keys.length + 1) * 170 * zoom.getValue();
        double padding = Math.max(0, (canvas.getWidth() - width) / 2);
        return (index + 1) * 170 * zoom.getValue() + padding - horizontal.getValue();
    }
    private double y(int index) { return (data.depth[index] + 1) * 85 * zoom.getValue() - vertical.getValue(); }

    private void draw() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setTextAlign(TextAlignment.LEFT);
        g.setFill(Color.web("#f6f8fb")); g.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        if (data.root < 0) { g.setFill(Color.GRAY); g.fillText("Загрузите CSV или добавьте книги", 20, 30); return; }
        // canvas занимает только область просмотра, даже если дерево содержит сто тысяч узлов
        for (int i = 0; i < data.keys.length; i++) {
            int parent = data.parent[i];
            if (parent < 0) continue;
            double x1 = x(parent), y1 = y(parent), x2 = x(i), y2 = y(i);
            if (Math.max(x1, x2) < 0 || Math.min(x1, x2) > canvas.getWidth()
                || Math.max(y1, y2) < 0 || Math.min(y1, y2) > canvas.getHeight()) continue;
            g.setStroke(data.visited[i] && data.visited[parent] ? Color.DARKORANGE : Color.web("#aab5c7"));
            g.strokeLine(x1, y1, x2, y2);
        }
        for (int i = 0; i < data.keys.length; i++) {
            double x = x(i), y = y(i);
            if (x < -80 || x > canvas.getWidth() + 80 || y < -30 || y > canvas.getHeight() + 30) continue;
            double radius = Math.max(4, 15 * zoom.getValue());
            g.setFill(data.visited[i] ? Color.DARKORANGE : Color.web("#3268a8"));
            g.fillOval(x - radius, y - radius, radius * 2, radius * 2);
            if (zoom.getValue() >= 0.4) {
                String key = String.valueOf(data.keys[i]);
                if (key.length() > 20) key = key.substring(0, 19) + "…";
                if (data.counts[i] > 1) key += " ×" + data.counts[i];
                g.setFill(Color.web("#22324a")); g.setFont(Font.font(Math.max(10, 12 * zoom.getValue())));
                g.setTextAlign(TextAlignment.CENTER);
                g.fillText(key, x, y + radius + 15);
            }
        }
    }
}
