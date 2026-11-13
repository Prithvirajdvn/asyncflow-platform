package com.asyncflow.testsupport;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.LoggerFactory;

/** Collects the log events of one class so tests can check what was logged, on which thread, with which MDC values. */
public class CapturingAppender extends AppenderBase<ILoggingEvent> {

    private final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();

    @Override
    protected void append(ILoggingEvent event) {
        event.prepareForDeferredProcessing(); // capture thread name and MDC now, on the logging thread
        events.add(event);
    }

    public List<ILoggingEvent> events() {
        return events;
    }

    public static CapturingAppender attachTo(Class<?> loggerClass) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerClass);
        CapturingAppender appender = new CapturingAppender();
        appender.setContext(logger.getLoggerContext());
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    public void detachFrom(Class<?> loggerClass) {
        ((Logger) LoggerFactory.getLogger(loggerClass)).detachAppender(this);
        stop();
    }
}
