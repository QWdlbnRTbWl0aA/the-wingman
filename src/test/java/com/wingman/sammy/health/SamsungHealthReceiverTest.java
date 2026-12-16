package com.wingman.sammy.health;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.core.message.MessageKeyBuilder;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfo;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfoBuilder;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.media.ImageMessage;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SamsungHealthReceiverTest {
    private final Jid sender = Jid.of("12345@s.whatsapp.net");
    private final LinkedWhatsAppClient client = mock(LinkedWhatsAppClient.class);
    private final ImageMessage image = new ImageMessageBuilder().mediaSize(100L).mimetype("image/png").build();
    @TempDir Path directory;
    private JdbcTemplate jdbc;
    private SamsungHealthReceiver receiver;
    private MediaRepository repository;
    private MediaService service;

    @BeforeEach
    void start() throws IOException {
        var db = new DriverManagerDataSource("jdbc:h2:file:" + directory.resolve("database"), "sa", "");
        Flyway.configure().dataSource(db).load().migrate();
        jdbc = new JdbcTemplate(db);
        repository = new MediaRepository(new NamedParameterJdbcTemplate(jdbc),
                new ClassPathResource("db/sql/insert_downloaded_media.sql"));
        var properties = new MediaProperties(1024, Set.of("image/png", "application/pdf"), directory.resolve("images"));
        service = new MediaService(repository, new HashHandler(), properties);
        receiver = new SamsungHealthReceiver(sender.toString(), service, repository);
    }

    private ChatMessageInfo message(Jid chat, Jid author, boolean own, LinkedMessageContainer content) {
        var key = new MessageKeyBuilder().id("synthetic-id").parentJid(chat).fromMe(own).build();
        return new ChatMessageInfoBuilder().key(key).senderJid(author).message(content).build();
    }

    private void deliver(ImageMessage incoming) {
        receiver.onMessage(client, message(sender, sender, false, LinkedMessageContainer.of(incoming)));
    }

    private byte[] png() throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }

    private void assertReply(String expected) {
        verify(client).sendMessage(eq(sender), argThat(container ->
                container.content() instanceof ExtendedTextMessage text && expected.equals(text.text().orElse(""))));
        verifyNoMoreInteractions(client);
    }

    private void assertRejected(String expected) throws IOException {
        verify(client).downloadMedia(image);
        assertReply(expected);
        assertFalse(repository.hasMessage("synthetic-id"));
        try (var paths = Files.walk(directory)) {
            assertFalse(paths.anyMatch(p -> Files.isRegularFile(p) && p.startsWith(directory.resolve("images"))));
        }
    }

    @Test
    void acceptsOnlyIncomingImagesFromConfiguredPersonInDirectChat() {
        var other = Jid.of("67890@s.whatsapp.net");
        var group = Jid.of("98765@g.us");
        var content = LinkedMessageContainer.of(image);
        receiver.onMessage(client, message(other, other, false, content));
        receiver.onMessage(client, message(sender, other, false, content));
        receiver.onMessage(client, message(group, sender, false, content));
        receiver.onMessage(client, message(sender, sender, true, content));
        receiver.onMessage(client, message(sender, sender, false, LinkedMessageContainer.of("hello")));
        new SamsungHealthReceiver("", service, repository).onMessage(client, message(sender, sender, false, content));
        verifyNoInteractions(client);
        assertFalse(repository.hasMessage("synthetic-id"));
    }

    @Test
    void persistsOnceAcrossRestart() throws IOException {
        byte[] bytes = png();
        when(client.downloadMedia(image)).thenReturn(new ByteArrayInputStream(bytes));
        deliver(image);
        start();
        deliver(image);

        verify(client).downloadMedia(image);
        assertReply("התקבלה תמונה");
        var file = jdbc.queryForObject("""
                SELECT path, file_name, received_time, sender_id FROM downloaded_media
                WHERE message_id = 'synthetic-id'
                """, (rs, row) -> {
            assertNotNull(rs.getTimestamp("received_time"));
            assertEquals(sender.toString(), rs.getString("sender_id"));
            return Path.of(rs.getString("path"), rs.getString("file_name"));
        });
        assertEquals(directory.resolve("images").resolve(sender.user()), file.getParent());
        assertArrayEquals(bytes, Files.readAllBytes(file));
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void rejectsPdfDisguisedAsImage() throws IOException {
        when(client.downloadMedia(image)).thenReturn(new ByteArrayInputStream("%PDF-1.7".getBytes()));
        deliver(image);
        assertRejected("פורמט אסור");
    }

    @Test
    void rejectsDeclaredOversizeBeforeDownloading() {
        deliver(new ImageMessageBuilder().mediaSize(1025L).build());
        assertReply("חריגת גודל");
        assertFalse(repository.hasMessage("synthetic-id"));
    }

    @Test
    void boundsDownloadEvenWhenDeclaredSizeIsSmaller() throws IOException {
        when(client.downloadMedia(image)).thenReturn(new ByteArrayInputStream(new byte[1025]));
        deliver(image);
        assertRejected("חריגת גודל");
    }

    @Test
    void reportsDownloadFailure() throws IOException {
        when(client.downloadMedia(image)).thenThrow(new IllegalStateException("synthetic failure"));
        deliver(image);
        assertRejected("שמירה נכשלה");
    }

    @Test
    void reportsStorageFailure() throws IOException {
        Files.createDirectories(directory.resolve("images"));
        Files.createFile(directory.resolve("images").resolve(sender.user()));
        when(client.downloadMedia(image)).thenReturn(new ByteArrayInputStream(png()));
        deliver(image);
        verify(client).downloadMedia(image);
        assertReply("שמירה נכשלה");
        assertFalse(repository.hasMessage("synthetic-id"));
    }

    @Test
    void cleansUpAfterDatabaseFailure() throws IOException {
        jdbc.execute("ALTER TABLE downloaded_media ADD CONSTRAINT reject_bytes CHECK (byte_size = 0)");
        when(client.downloadMedia(image)).thenReturn(new ByteArrayInputStream(png()));
        deliver(image);
        assertRejected("שמירה נכשלה");
    }
}
