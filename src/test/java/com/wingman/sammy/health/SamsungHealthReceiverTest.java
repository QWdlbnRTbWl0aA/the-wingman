package com.wingman.sammy.health;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.core.message.MessageKeyBuilder;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfoBuilder;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.media.ImageMessageBuilder;
import com.github.auties00.cobalt.wire.linked.message.text.ExtendedTextMessage;
import com.wingman.sammy.MediaProperties;
import com.wingman.sammy.media.MediaRepository;
import com.wingman.sammy.media.MediaService;
import com.wingman.sammy.utilities.HashHandler;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SamsungHealthReceiverTest {
    private final Jid allowed = Jid.of("12345@s.whatsapp.net");
    private final LinkedWhatsAppClient client = mock(LinkedWhatsAppClient.class);
    private final LinkedMessageContainer photo = image(100);
    @TempDir Path root;
    private JdbcTemplate jdbc;
    private MediaService media;
    private SamsungHealthReceiver receiver;

    private static LinkedMessageContainer image(long size) {
        return LinkedMessageContainer.of(new ImageMessageBuilder().mediaSize(size).mimetype("image/png").build());
    }

    @BeforeEach
    void openDatabase() throws IOException {
        var source = new DriverManagerDataSource("jdbc:h2:file:" + root.resolve("sammy"), "sa", "");
        Flyway.configure().dataSource(source).load().migrate();
        jdbc = new JdbcTemplate(source);
        var repository = new MediaRepository(new NamedParameterJdbcTemplate(jdbc),
                new ClassPathResource("db/sql/insert_downloaded_media.sql"));
        var config = new MediaProperties(1024, Set.of("image/png", "application/pdf"), root.resolve("media"));
        media = new MediaService(repository, new HashHandler(), config);
        receiver = new SamsungHealthReceiver(allowed.toString(), media);
    }

    private void receive(Jid chat, Jid sender, boolean own, String id, LinkedMessageContainer content) {
        var key = new MessageKeyBuilder().parentJid(chat).id(id).fromMe(own).build();
        receiver.onMessage(client, new ChatMessageInfoBuilder().key(key).senderJid(sender).message(content).build());
    }

    private void submit() {
        receive(allowed, allowed, false, "submission", photo);
    }

    private byte[] png() throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB), "png", output);
        return output.toByteArray();
    }

    private void checkReply(String expected) {
        verify(client).sendMessage(eq(allowed), argThat(container ->
                container.content() instanceof ExtendedTextMessage text && expected.equals(text.text().orElse(""))));
        verifyNoMoreInteractions(client);
    }

    private void checkRejected(String expected) throws IOException {
        verify(client).downloadMedia(any());
        checkReply(expected);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM downloaded_media", Integer.class));
        try (var paths = Files.walk(root)) {
            assertFalse(paths.anyMatch(p -> p.startsWith(root.resolve("media")) && Files.isRegularFile(p)));
        }
    }

    @Test
    void ignoresUntrustedIncompleteAndNonImageMessages() {
        var other = Jid.of("22222@s.whatsapp.net");
        receive(other, other, false, "other", photo);
        receive(allowed, other, false, "wrong-sender", photo);
        receive(Jid.of("55555@g.us"), allowed, false, "group", photo);
        receive(allowed, allowed, true, "own", photo);
        receive(allowed, allowed, false, null, photo);
        receive(allowed, null, false, "no-sender", photo);
        receive(allowed, allowed, false, "text", LinkedMessageContainer.of("hello"));
        receiver = new SamsungHealthReceiver(" ", media);
        submit();
        verifyNoInteractions(client);
    }

    @Test
    void redeliveryAfterReopeningDatabaseSkipsDownloadAndReply() throws IOException {
        var bytes = png();
        when(client.downloadMedia(any())).thenReturn(new ByteArrayInputStream(bytes));
        submit();
        openDatabase();
        submit();

        verify(client).downloadMedia(any());
        checkReply("התקבלה תמונה");
        var file = jdbc.queryForObject("""
                SELECT path, file_name, received_time, sender_id FROM downloaded_media WHERE message_id = ?
                """, (rs, row) -> {
            assertNotNull(rs.getTimestamp("received_time"));
            assertEquals(allowed.toString(), rs.getString("sender_id"));
            return Path.of(rs.getString("path"), rs.getString("file_name"));
        }, "submission");
        assertEquals(root.resolve("media").resolve(allowed.user()), file.getParent());
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }

    @Test
    void concurrentRedeliveryLeavesOneFileAndOneReply() throws Exception {
        var barrier = new CyclicBarrier(2);
        var bytes = png();
        when(client.downloadMedia(any())).thenAnswer(call -> {
            barrier.await(5, TimeUnit.SECONDS);
            return new ByteArrayInputStream(bytes);
        });
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(this::submit);
            var second = executor.submit(this::submit);
            first.get();
            second.get();
        }
        verify(client, times(2)).downloadMedia(any());
        checkReply("התקבלה תמונה");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM downloaded_media", Integer.class));
        try (var paths = Files.walk(root.resolve("media"))) {
            assertEquals(1, paths.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void rejectsPdfEvenWhenSharedPolicyPermitsIt() throws IOException {
        when(client.downloadMedia(any())).thenReturn(new ByteArrayInputStream("%PDF-1.7".getBytes()));
        submit();
        checkRejected("פורמט אסור");
    }

    @Test
    void rejectsOversizedDeclarationBeforeDownload() {
        receive(allowed, allowed, false, "large", image(1025));
        checkReply("חריגת גודל");
    }

    @Test
    void rejectsOversizedStream() throws IOException {
        when(client.downloadMedia(any())).thenReturn(new ByteArrayInputStream(new byte[1025]));
        submit();
        checkRejected("חריגת גודל");
    }

    @Test
    void reportsFailedDownload() throws IOException {
        when(client.downloadMedia(any())).thenThrow(new IllegalStateException());
        submit();
        checkRejected("שמירה נכשלה");
    }

    @Test
    void reportsUnwritableDirectory() throws IOException {
        Files.createFile(root.resolve("media"));
        when(client.downloadMedia(any())).thenReturn(new ByteArrayInputStream(png()));
        submit();
        verify(client).downloadMedia(any());
        checkReply("שמירה נכשלה");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM downloaded_media", Integer.class));
    }

    @Test
    void rejectsFailedInsertAndRemovesFile() throws IOException {
        jdbc.execute("ALTER TABLE downloaded_media ADD CONSTRAINT reject_image CHECK (byte_size = 0)");
        when(client.downloadMedia(any())).thenReturn(new ByteArrayInputStream(png()));
        submit();
        checkRejected("שמירה נכשלה");
    }
}
