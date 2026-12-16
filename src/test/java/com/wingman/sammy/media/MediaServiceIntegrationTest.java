package com.wingman.sammy.media;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.linked.message.media.DocumentMessageBuilder;
import com.wingman.sammy.MediaProperties;
import com.wingman.sammy.utilities.HashHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@JdbcTest
@Import(MediaRepository.class)
class MediaServiceIntegrationTest {
    @Test
    void returnsPersistedMediaWithoutShoppingBot(@Autowired MediaRepository repository,
                                                 @TempDir Path storage) throws IOException {
        var properties = new MediaProperties(2097152, Set.of("application/pdf"), storage);
        var service = new MediaService(repository, new HashHandler(), properties);
        var client = mock(LinkedWhatsAppClient.class);
        byte[] content;
        try (var input = getClass().getResourceAsStream("/media/test_pdf.pdf")) {
            assertNotNull(input);
            content = input.readAllBytes();
        }
        var document = new DocumentMessageBuilder().mediaSize((long) content.length).build();
        when(client.downloadMedia(document)).thenReturn(new ByteArrayInputStream(content));
        var sender = Jid.of("12345@s.whatsapp.net");

        var saved = service.saveMedia(client, document, "shared-media-test", sender);

        assertNotNull(saved.id());
        assertEquals("application/pdf", saved.mimeType());
        assertEquals(storage.resolve(sender.user()), Path.of(saved.path()));
        assertArrayEquals(content, Files.readAllBytes(Path.of(saved.path(), saved.filename())));
    }
}
