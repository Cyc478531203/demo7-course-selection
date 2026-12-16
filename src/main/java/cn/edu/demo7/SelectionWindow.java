package cn.edu.demo7;

import java.time.Instant;
import java.time.OffsetDateTime;

/** 固定的一次选课截止时间，重启应用不会自动延长。 */
public final class SelectionWindow {
    public static final OffsetDateTime DEADLINE = OffsetDateTime.parse(
            System.getProperty("demo7.selection.deadline", "2026-12-16T16:00:00+08:00"));

    private SelectionWindow() {}

    static boolean isOpen() {
        return Instant.now().isBefore(DEADLINE.toInstant());
    }
}
