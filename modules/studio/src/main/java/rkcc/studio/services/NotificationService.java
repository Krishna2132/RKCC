package rkcc.studio.services;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Centralized application event log and non-blocking notification dispatcher.
 */
public final class NotificationService {

    public enum Level {
        INFO,
        SUCCESS,
        WARNING,
        ERROR
    }

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final ObservableList<String> outputLog = FXCollections.observableArrayList();
    private BiConsumer<Level, String> statusSink;

    public void setStatusSink(BiConsumer<Level, String> statusSink) {
        this.statusSink = statusSink;
    }

    public ObservableList<String> outputLog() {
        return outputLog;
    }

    public void notify(Level level, String message) {
        Objects.requireNonNull(level, "level must not be null");
        String safe = message != null ? message : "";
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] [" + level.name() + "] " + safe;
        outputLog.add(line);
        if (outputLog.size() > 500) {
            outputLog.remove(0);
        }
        if (statusSink != null) {
            statusSink.accept(level, safe);
        }
    }

    public void clearLog() {
        outputLog.clear();
    }
}
