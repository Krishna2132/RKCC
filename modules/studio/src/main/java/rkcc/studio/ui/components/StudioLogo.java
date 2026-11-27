package rkcc.studio.ui.components;

import javafx.scene.Group;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * Geometric vector brand mark for RKCC Studio rendered with JavaFX shapes.
 */
public final class StudioLogo extends StackPane {

    public StudioLogo(double size) {
        setPrefSize(size, size);
        setMinSize(size, size);
        setMaxSize(size, size);

        double scale = size / 64.0;

        // Chamfered square backing frame
        Polygon frame = new Polygon(
            12, 4,
            52, 4,
            60, 12,
            60, 52,
            52, 60,
            12, 60,
            4, 52,
            4, 12
        );
        frame.setFill(Color.web("#191C23"));
        frame.setStroke(Color.web("#303441"));
        frame.setStrokeWidth(2.0);

        // Subtle inner accent corner bar
        Rectangle topBar = new Rectangle(18, 12, 28, 3);
        topBar.setFill(Color.web("#A78BFA"));
        topBar.setArcWidth(2);
        topBar.setArcHeight(2);

        // Left chevron "<"
        SVGPath leftBracket = new SVGPath();
        leftBracket.setContent("M 26 22 L 16 33 L 26 44");
        leftBracket.setFill(Color.TRANSPARENT);
        leftBracket.setStroke(Color.web("#C4B5FD"));
        leftBracket.setStrokeWidth(3.6);
        leftBracket.setStrokeLineCap(StrokeLineCap.ROUND);
        leftBracket.setStrokeLineJoin(StrokeLineJoin.ROUND);

        // Right chevron ">"
        SVGPath rightBracket = new SVGPath();
        rightBracket.setContent("M 38 22 L 48 33 L 38 44");
        rightBracket.setFill(Color.TRANSPARENT);
        rightBracket.setStroke(Color.web("#C4B5FD"));
        rightBracket.setStrokeWidth(3.6);
        rightBracket.setStrokeLineCap(StrokeLineCap.ROUND);
        rightBracket.setStrokeLineJoin(StrokeLineJoin.ROUND);

        // Center slash "/"
        SVGPath centerSlash = new SVGPath();
        centerSlash.setContent("M 35 20 L 29 46");
        centerSlash.setFill(Color.TRANSPARENT);
        centerSlash.setStroke(Color.web("#A78BFA"));
        centerSlash.setStrokeWidth(3.4);
        centerSlash.setStrokeLineCap(StrokeLineCap.ROUND);

        Group vectorGroup = new Group(frame, topBar, leftBracket, rightBracket, centerSlash);
        vectorGroup.setScaleX(scale);
        vectorGroup.setScaleY(scale);

        getChildren().add(vectorGroup);
    }
}
