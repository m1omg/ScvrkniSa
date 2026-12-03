package io.github.m1omg.shrink.core.plan;

/**
 * Common upload limits, offered as quick picks for Target size.
 *
 * <p>Sizes are in megabytes of 1,000,000 bytes, which is at or below each limit
 * whichever way a service counts a megabyte. Checked in December 2026. Services
 * change their limits from time to time, so update the numbers here when they do.
 */
public enum SizeLimit {

    /** Discord without Nitro: 20 MB since August 2026 (it was 10 MB before). */
    DISCORD("discord", 20),

    /**
     * E-mail: Gmail accepts 25 MB of attachments and Outlook 20 MB, and sending a file
     * by e-mail makes it about a third bigger, so 15 MB gets through both.
     */
    EMAIL("email", 15),

    /** Facebook Messenger: 25 MB is the long-standing limit and still works where it was raised. */
    MESSENGER("messenger", 25),

    /** WhatsApp videos sent as media: 64 MB on slower connections, 100 MB on fast ones. */
    WHATSAPP("whatsapp", 64);

    private final String id;
    private final int megabytes;

    SizeLimit(String id, int megabytes) {
        this.id = id;
        this.megabytes = megabytes;
    }

    public String id() {
        return id;
    }

    public int megabytes() {
        return megabytes;
    }

    public long bytes() {
        return megabytes * 1_000_000L;
    }

    /** Key of the service's name in the translations. */
    public String titleKey() {
        return "sizeLimit." + id;
    }
}
