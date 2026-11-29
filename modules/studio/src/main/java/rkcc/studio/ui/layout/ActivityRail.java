package rkcc.studio.ui.layout;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Left IDE navigation rail providing switching for Explorer, Search, Source Control,
 * Run & Debug, Extensions, Compiler Tools, and Settings.
 */
public final class ActivityRail extends VBox {

    public enum Section {
        EXPLORER("Explorer", Codicons.FILES),
        SEARCH("Search", Codicons.SEARCH),
        SOURCE_CONTROL("Source Control", Codicons.SOURCE_CONTROL),
        RUN_DEBUG("Run and Debug", Codicons.DEBUG_ALT),
        EXTENSIONS("Extensions", Codicons.EXTENSIONS),
        COMPILER_TOOLS("Compiler Tools", Codicons.TOOLS),
        SETTINGS("Settings", Codicons.SETTINGS_GEAR);

        private final String label;
        private final Codicons icon;

        Section(String label, Codicons icon) {
            this.label = label;
            this.icon = icon;
        }

        public String label() {
            return label;
        }

        public Codicons icon() {
            return icon;
        }
    }

    private final Map<Section, Button> buttons = new EnumMap<>(Section.class);
    private Section activeSection;
    private boolean sidebarVisible = true;

    public ActivityRail(Consumer<Section> onSelectSection) {
        Objects.requireNonNull(onSelectSection, "onSelectSection must not be null");
        getStyleClass().add("activity-rail");
        setAlignment(Pos.TOP_CENTER);
        setSpacing(2);

        for (Section section : Section.values()) {
            if (section == Section.SETTINGS) {
                Region spacer = new Region();
                VBox.setVgrow(spacer, Priority.ALWAYS);
                getChildren().add(spacer);
            }
            Button btn = new Button();
            btn.setGraphic(new FontIcon(section.icon()));
            btn.getStyleClass().add("activity-rail-button");
            btn.setTooltip(new Tooltip(section.label()));
            btn.setOnAction(e -> onSelectSection.accept(section));
            buttons.put(section, btn);
            getChildren().add(btn);
        }

        setActiveSection(Section.EXPLORER, true);
    }

    public void setActiveSection(Section section, boolean sidebarOpen) {
        this.activeSection = section;
        this.sidebarVisible = sidebarOpen;
        for (var entry : buttons.entrySet()) {
            Button btn = entry.getValue();
            btn.getStyleClass().remove("activity-rail-button-active");
            if (sidebarVisible && entry.getKey() == activeSection) {
                btn.getStyleClass().add("activity-rail-button-active");
            }
        }
    }

    public Section activeSection() {
        return activeSection;
    }
}
