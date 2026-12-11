package fking.work.chatlogger;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;

public class LogRouterTest {

    private static final String BASE = "/base/chatlogs/";

    private Path tempDir;
    private LogRouter router;

    @BeforeEach
    public void setUp() throws Exception {
        tempDir = Files.createTempDirectory("chatlogger-test");
        router = new LogRouter(tempDir.toString() + "/", 30);
    }

    @AfterEach
    public void tearDown() {
        router.stopAll();
    }

    // Paths

    @Test
    public void options_off_keeps_existing_paths() {
        Assertions.assertEquals(BASE + "Me/private/", LogRouter.directory(BASE, "Me", "private", null));
        Assertions.assertEquals(BASE + "Me/clan/", LogRouter.directory(BASE, "Me", "clan", null));
        Assertions.assertEquals(BASE + "private/", LogRouter.directory(BASE, null, "private", null));
        Assertions.assertEquals(BASE + "clan/", LogRouter.directory(BASE, null, "clan", null));
    }

    @Test
    public void private_chat_goes_to_partner_folder() {
        Assertions.assertEquals(BASE + "Me/private/zezima/", LogRouter.directory(BASE, "Me", "private", "Zezima"));
        Assertions.assertEquals(BASE + "private/zezima/", LogRouter.directory(BASE, null, "private", "Zezima"));
    }

    @Test
    public void to_and_from_same_partner_share_a_folder() {
        Assertions.assertEquals(
            LogRouter.directory(BASE, "Me", "private", "Mr Foo"),
            LogRouter.directory(BASE, "Me", "private", "mr foo"));
    }

    @Test
    public void clan_chat_goes_to_clan_folder() {
        Assertions.assertEquals(BASE + "Me/clan/my_clan/", LogRouter.directory(BASE, "Me", "clan", "My Clan"));
    }

    // Sanitising

    @Test
    public void sanitise_replaces_nbsp_and_spaces() {
        Assertions.assertEquals("mr_foo", LogRouter.sanitise("Mr Foo"));
        Assertions.assertEquals("mr_foo", LogRouter.sanitise("Mr Foo"));
    }

    @Test
    public void sanitise_replaces_unsafe_characters() {
        Assertions.assertEquals("a_b_c_d_e_f_g_h", LogRouter.sanitise("a/b\\c:d*e?f\"g>h"));
        Assertions.assertEquals("a_b", LogRouter.sanitise("a|b"));
    }

    @Test
    public void sanitise_strips_leading_dots_and_path_traversal() {
        Assertions.assertEquals("hidden", LogRouter.sanitise(".hidden"));
        String traversal = LogRouter.sanitise("../../etc");
        Assertions.assertFalse(traversal.contains("/"));
        Assertions.assertFalse(traversal.startsWith("."));
    }

    @Test
    public void sanitise_strips_tags_and_handles_empty() {
        Assertions.assertEquals("bob", LogRouter.sanitise("<img=2>Bob"));
        Assertions.assertEquals("unknown", LogRouter.sanitise(null));
        Assertions.assertEquals("unknown", LogRouter.sanitise(""));
        Assertions.assertEquals("unknown", LogRouter.sanitise("..."));
    }

    // Files

    @Test
    public void pm_to_and_from_a_name_land_in_that_names_file() throws Exception {
        router.logger("private","Zezima").info("From Zezima: hi");
        router.logger("private","zezima").info("To Zezima: yo");
        router.logger("private","Other").info("From Other: hey");
        router.stopAll();

        String zezima = read("private/zezima/latest.log");
        Assertions.assertTrue(zezima.contains("From Zezima: hi"));
        Assertions.assertTrue(zezima.contains("To Zezima: yo"));
        Assertions.assertFalse(zezima.contains("Other"));
        Assertions.assertTrue(read("private/other/latest.log").contains("From Other: hey"));
    }

    @Test
    public void cross_world_pm_name_with_nbsp_lands_in_one_file() throws Exception {
        router.logger("private","Mr Foo").info("From Mr Foo: a");
        router.logger("private","Mr Foo").info("To Mr Foo: b");
        router.stopAll();

        String content = read("private/mr_foo/latest.log");
        Assertions.assertTrue(content.contains("a"));
        Assertions.assertTrue(content.contains("b"));
    }

    @Test
    public void clan_messages_split_by_clan() throws Exception {
        router.logger("clan","Alpha Clan").info("x: one");
        router.logger("clan","Beta").info("y: two");
        router.stopAll();

        Assertions.assertTrue(read("clan/alpha_clan/latest.log").contains("one"));
        Assertions.assertFalse(read("clan/alpha_clan/latest.log").contains("two"));
        Assertions.assertTrue(read("clan/beta/latest.log").contains("two"));
    }

    @Test
    public void options_off_writes_to_type_folder() throws Exception {
        router.logger("private",null).info("From A: hi");
        router.stopAll();

        Assertions.assertTrue(read("private/latest.log").contains("From A: hi"));
    }

    @Test
    public void same_target_reuses_one_logger() {
        Assertions.assertSame(
            router.logger("private","A B"),
            router.logger("private","a_b"));
        Assertions.assertNotSame(
            router.logger("private","A"),
            router.logger("private","B"));
    }

    @Test
    public void rotation_policy_is_per_file() {
        LogRouter keep7 = new LogRouter(tempDir.toString() + "/seven/", 7);
        try {
            Logger a = keep7.logger("private","A");
            Logger b = keep7.logger("private","B");
            TimeBasedRollingPolicy<?> pa = policy(a);
            TimeBasedRollingPolicy<?> pb = policy(b);

            Assertions.assertEquals(7, pa.getMaxHistory());
            Assertions.assertEquals(7, pb.getMaxHistory());
            Assertions.assertTrue(pa.getFileNamePattern().contains("/private/a/chatlog_"));
            Assertions.assertTrue(pb.getFileNamePattern().contains("/private/b/chatlog_"));
        } finally {
            keep7.stopAll();
        }
    }

    private static TimeBasedRollingPolicy<?> policy(Logger logger) {
        RollingFileAppender<?> appender = (RollingFileAppender<?>) logger.getAppender("chatlogger-file");
        return (TimeBasedRollingPolicy<?>) appender.getRollingPolicy();
    }

    private String read(String relative) throws Exception {
        File file = new File(tempDir.toFile(), relative);
        Assertions.assertTrue(file.exists(), relative + " should exist");
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
