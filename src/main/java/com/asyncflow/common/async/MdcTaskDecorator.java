package com.asyncflow.common.async;

import java.util.Map;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

/**
 * Copies the logging context (MDC: correlation id and so on) from the thread that submits background work
 * to the thread that runs it, so one request can be followed through the logs across both threads.
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> submitterContext = MDC.getCopyOfContextMap(); // taken on the submitting thread
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();     // whatever the worker thread had before
            try {
                if (submitterContext != null) {
                    MDC.setContextMap(submitterContext);
                } else {
                    MDC.clear();
                }
                runnable.run();
            } finally {
                if (previous != null) {
                    MDC.setContextMap(previous);
                } else {
                    MDC.clear();
                }
            }
        };
    }
}
