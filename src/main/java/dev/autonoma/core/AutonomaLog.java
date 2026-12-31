package dev.autonoma.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * SLF4J wrapper + bounded ring buffer for in-GUI live activity logs.
 */
public final class AutonomaLog {
    private static final Logger LOGGER = LoggerFactory.getLogger("AutonomaAI");
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_ENTRIES = 60;
    private static final Deque<String> RECENT = new ArrayDeque<>(MAX_ENTRIES);

    private AutonomaLog() {}

    public static void info(String msg) {
        LOGGER.info(msg);
        push("[I] " + msg);
    }

    public static void warn(String msg) {
        LOGGER.warn(msg);
        push("[!] " + msg);
    }

    public static void error(String msg, Throwable t) {
        LOGGER.error(msg, t);
        push("[X] " + msg);
    }

    private static synchronized void push(String entry) {
        if (RECENT.size() >= MAX_ENTRIES) {
            RECENT.removeFirst();
        }
        RECENT.addLast(LocalTime.now().format(FMT) + " " + entry);
    }

    public static synchronized List<String> getRecent(int limit) {
        List<String> all = new ArrayList<>(RECENT);
        if (all.size() <= limit) return all;
        return all.subList(all.size() - limit, all.size());
    }
}
