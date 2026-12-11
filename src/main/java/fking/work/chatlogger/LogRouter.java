package fking.work.chatlogger;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;
import net.runelite.client.util.Text;

/**
 * Resolves which log file a message belongs in and owns the loggers for those files. A target is a chat type folder
 * (e.g. "private") with an optional sub folder (a PM partner or a clan) below it.
 */
class LogRouter {

    private final String baseDirectory;
    private final int archiveCount;
    private final Map<String, Logger> loggers = new HashMap<>();

    /**
     * @param baseDirectory directory (ending in "/") that chat type folders are created in
     */
    LogRouter(String baseDirectory, int archiveCount) {
        this.baseDirectory = baseDirectory;
        this.archiveCount = archiveCount;
    }

    /**
     * Logger for a chat type, or for one sub folder of it when subName is not null. The same logger is returned for
     * names that sanitise to the same folder.
     */
    synchronized Logger logger(String chatType, String subName) {
        String directory = directory(baseDirectory, null, chatType, subName);
        Logger logger = loggers.get(directory);
        if (logger == null) {
            logger = setupLogger(directory, archiveCount);
            loggers.put(directory, logger);
        }
        return logger;
    }

    synchronized void stopAll() {
        for (Logger logger : loggers.values()) {
            logger.detachAndStopAllAppenders();
        }
        loggers.clear();
    }

    /**
     * Directory (ending in "/") for a chat type, e.g. base/player/type/ or, with a subName, base/player/type/name/.
     * A null player leaves the player folder out.
     */
    static String directory(String base, String player, String type, String subName) {
        String directory = base;
        if (player != null) {
            directory += player + "/";
        }
        directory += type + "/";
        if (subName != null) {
            directory += sanitise(subName) + "/";
        }
        return directory;
    }

    /**
     * Makes a player or clan name safe as a single folder name: no tags, no NBSP/spaces, no path separators or
     * characters Windows rejects, no leading or trailing dots. Lower case, as in game names are case insensitive.
     */
    static String sanitise(String name) {
        if (name == null) {
            return "unknown";
        }
        String clean = Text.removeTags(name).replace(' ', ' ').trim().toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(clean.length());
        for (char c : clean.toCharArray()) {
            boolean unsafe = c < 0x20 || Character.isWhitespace(c) || "/\\:*?\"<>|".indexOf(c) >= 0;
            sb.append(unsafe ? '_' : c);
        }
        int start = 0;
        int end = sb.length();
        while (start < end && sb.charAt(start) == '.') {
            start++;
        }
        while (end > start && sb.charAt(end - 1) == '.') {
            end--;
        }
        return start == end ? "unknown" : sb.substring(start, end);
    }

    private static Logger setupLogger(String directory, int archiveCount) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern("%d{HH:mm:ss} %msg%n");
        encoder.start();

        RollingFileAppender<ILoggingEvent> appender = new RollingFileAppender<>();
        appender.setName("chatlogger-file");
        appender.setFile(directory + "latest.log");
        appender.setAppend(true);
        appender.setEncoder(encoder);
        appender.setContext(context);

        TimeBasedRollingPolicy<ILoggingEvent> logFilePolicy = new TimeBasedRollingPolicy<>();
        logFilePolicy.setContext(context);
        logFilePolicy.setParent(appender);
        logFilePolicy.setFileNamePattern(directory + "chatlog_%d{yyyy-MM-dd}.log");
        logFilePolicy.setMaxHistory(archiveCount);
        logFilePolicy.start();

        appender.setRollingPolicy(logFilePolicy);
        appender.start();

        Logger logger = context.getLogger("ChatLogger:" + directory);
        logger.detachAndStopAllAppenders();
        logger.setAdditive(false);
        logger.setLevel(Level.INFO);
        logger.addAppender(appender);

        return logger;
    }
}
