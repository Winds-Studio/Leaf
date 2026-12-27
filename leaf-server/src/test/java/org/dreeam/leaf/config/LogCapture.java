package org.dreeam.leaf.config;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;

/** Collects the warnings a logger writes while it is open. */
public final class LogCapture extends AbstractAppender implements AutoCloseable {

    private final org.apache.logging.log4j.core.Logger logger;
    private final List<String> warnings = new ArrayList<>();

    public LogCapture(String loggerName) {
        super("capture-" + loggerName, null, null, true, Property.EMPTY_ARRAY);
        this.logger = (org.apache.logging.log4j.core.Logger) LogManager.getLogger(loggerName);
        this.start();
        this.logger.addAppender(this);
    }

    @Override
    public void append(LogEvent event) {
        if (event.getLevel() == Level.WARN) {
            synchronized (this.warnings) {
                this.warnings.add(event.getMessage().getFormattedMessage());
            }
        }
    }

    public List<String> warnings() {
        synchronized (this.warnings) {
            return List.copyOf(this.warnings);
        }
    }

    @Override
    public void close() {
        this.logger.removeAppender(this);
        this.stop();
    }
}
