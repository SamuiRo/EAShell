package com.eashell.ui.components;

import javafx.scene.layout.Region;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;

/**
 * THE APP'S SHELL AS A QUIET IMPRINT
 *
 * A nautilus cut in half, drawn from its own rule: a logarithmic spiral divided into chambers.
 * It is filled with the theme's color at a few percent, one tone on the other, and stands in
 * the corner of an empty output area. It is there to be felt, not looked at: the script's name
 * and the button that runs it must stay the first things seen.
 */
class ShellImprint extends Region {
    private static final int CHAMBERS_PER_TURN = 13;
    private static final int CHAMBERS = 34;
    private static final double GROWTH = Math.log(2.9) / (2 * Math.PI); // the shell grows 2.9 times a turn
    private static final double STEP = 2 * Math.PI / CHAMBERS_PER_TURN;
    private static final double START = Math.toRadians(-62); // where the opening looks
    private static final double SEAM = 0.05;                 // of a chamber's angle
    private static final double WALL_BEND = 0.62;            // how far a wall bows back, in chambers

    private final Scale scale = new Scale();

    ShellImprint() {
        getStyleClass().add("shell");
        setMouseTransparent(true);
        setMinSize(0, 0);
        for (int i = 0; i < CHAMBERS; i++) {
            Path chamber = chamber(START - i * STEP);
            chamber.getStyleClass().add("shell-chamber");
            // The newest chamber is the palest, and the light goes around with the spiral.
            double age = (double) i / CHAMBERS;
            chamber.setOpacity(0.24 + 0.34 * age + 0.10 * Math.sin(i * STEP));
            chamber.getTransforms().add(scale);
            chamber.setManaged(false);
            getChildren().add(chamber);
        }
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);
    }

    // The distance from the middle; the outer edge at START is 1.
    private static double radius(double angle) {
        return Math.exp(GROWTH * (angle - START));
    }

    private static Path chamber(double end) {
        double from = end - STEP * (1 - SEAM);
        double inner = 2 * Math.PI;
        Path path = new Path();
        path.setStrokeWidth(0);
        path.getElements().add(new MoveTo(x(from, 0), y(from, 0)));
        arc(path, from, end, 0);
        wall(path, end, 0, inner * 0.985);
        arc(path, end, from, inner * 0.985);
        wall(path, from, inner * 0.985, 0);
        return path;
    }

    private static double x(double angle, double back) {
        return radius(angle - back) * Math.cos(angle);
    }

    private static double y(double angle, double back) {
        return radius(angle - back) * Math.sin(angle);
    }

    private static void arc(Path path, double from, double to, double back) {
        int parts = 6;
        for (int i = 1; i <= parts; i++) {
            double angle = from + (to - from) * i / parts;
            path.getElements().add(new LineTo(x(angle, back), y(angle, back)));
        }
    }

    // A chamber's wall bows away from the opening.
    private static void wall(Path path, double angle, double fromBack, double toBack) {
        double r0 = radius(angle - fromBack);
        double r1 = radius(angle - toBack);
        double bent = angle - STEP * WALL_BEND;
        double c0 = r0 + (r1 - r0) * 0.33;
        double c1 = r0 + (r1 - r0) * 0.67;
        path.getElements().add(new CubicCurveTo(c0 * Math.cos(bent), c0 * Math.sin(bent),
                c1 * Math.cos(bent), c1 * Math.sin(bent), r1 * Math.cos(angle), r1 * Math.sin(angle)));
    }

    @Override
    protected void layoutChildren() {
        double size = Math.max(150, Math.min(getHeight() * 0.72, getWidth() * 0.44));
        scale.setX(size);
        scale.setY(size);
        for (var chamber : getChildren()) {
            chamber.setLayoutX(getWidth() - size * 0.46);
            chamber.setLayoutY(getHeight() - size * 0.30);
        }
    }
}
