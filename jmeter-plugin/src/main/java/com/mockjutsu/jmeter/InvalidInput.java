package com.mockjutsu.jmeter;

import org.apache.jmeter.threads.JMeterContextService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How the JMeter functions report invalid input: the call returns a {@link #PREFIX} marker
 * instead of throwing, so the thread keeps running, and each distinct problem is logged once
 * per test run.
 *
 * @since 1.2.0
 */
public final class InvalidInput {

    /** Fixed prefix of every returned message; assert on it to fail samples that carry it. */
    public static final String PREFIX = "MOCKJUTSU_INVALID: ";

    /** Bounds memory when the invalid value itself changes on every iteration. */
    static final int MAX_LOGGED = 200;

    private static final Logger LOG = LoggerFactory.getLogger(InvalidInput.class);
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();
    private static volatile long loggedForTest = -1;

    private InvalidInput() {}

    /** Logs the problem (once per test run) and returns the marker to use as the value. */
    public static String report(String source, MockJutsuException e) {
        String message = sanitise(e.getMessage());
        if (firstTime(source + message, JMeterContextService.getTestStartTime())) {
            LOG.warn("mock-jutsu {}: {} (returned as a MOCKJUTSU_INVALID marker; logged once per test)",
                source, message);
        }
        return PREFIX + message;
    }

    /** True the first time a problem is seen in the test that started at {@code testStart}. */
    static boolean firstTime(String problem, long testStart) {
        if (testStart != loggedForTest) {
            synchronized (LOGGED) {
                if (testStart != loggedForTest) {
                    LOGGED.clear();
                    loggedForTest = testStart;
                }
            }
        }
        // contains() first: the repeated case must stay cheap under load
        return !LOGGED.contains(problem) && LOGGED.size() < MAX_LOGGED && LOGGED.add(problem);
    }

    /** Drops characters that would break a JSON, XML or quoted request body. */
    static String sanitise(String message) {
        return message.replaceAll("[\\p{Cntrl}\"'`<>&\\\\]", "");
    }
}
