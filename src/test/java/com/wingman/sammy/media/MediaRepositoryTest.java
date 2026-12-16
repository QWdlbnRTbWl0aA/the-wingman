package com.wingman.sammy.media;

import com.wingman.sammy.dto.SavedMedia;
import com.wingman.sammy.dto.StoreDtoMedia;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

@JdbcTest
@Import(MediaRepository.class)
public class MediaRepositoryTest {
    @Autowired
    private MediaRepository repo;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private NamedParameterJdbcTemplate namedJdbc;

    @Test
    void insertsMediaDataAndReturnsGeneratedId() {
        LocalDateTime received = LocalDateTime.of(2026, 11, 25, 10, 30);

        StoreDtoMedia media = new StoreDtoMedia(
                "test-recording.ogg",
                "application/ogg",
                5970,
                received,
                "data/media/972509876543",
                "media-message-test",
                "972509876543@s.whatsapp.net",
                "58dd2968769cd2dd42a2ad04fd33ae31fcdb2aa8c7d7570d40c7f588617b7933"
        );

        SavedMedia saved = repo.insertMediaData(media);

        assertNotNull(saved);
        assertNotNull(saved.id());
        assertTrue(saved.id() > 0);
        assertEquals(
                new SavedMedia(saved.id(), media.path(), media.fileName(), media.mimeType()),
                saved
        );

        StoreDtoMedia stored = jdbcTemplate.queryForObject(
                """
                SELECT file_name, mime_type, byte_size, received_time,
                       path, message_id, sender_id, decrypted_hash
                FROM downloaded_media
                WHERE id = ?
                """,
                (rs, rowNum) -> new StoreDtoMedia(
                        rs.getString("file_name"),
                        rs.getString("mime_type"),
                        rs.getInt("byte_size"),
                        rs.getObject("received_time", LocalDateTime.class),
                        rs.getString("path"),
                        rs.getString("message_id"),
                        rs.getString("sender_id"),
                        rs.getString("decrypted_hash")
                ),
                saved.id()
        );

        assertEquals(media, stored);
    }

    @Test
    void rejectsDuplicateMediaMessageId() {
        LocalDateTime received = LocalDateTime.of(2026, 11, 25, 10, 30);
        String messageId = "duplicate-media-message-test";
        String hash =
                "58dd2968769cd2dd42a2ad04fd33ae31fcdb2aa8c7d7570d40c7f588617b7933";

        StoreDtoMedia first = new StoreDtoMedia(
                "first-recording.ogg",
                "application/ogg",
                5970,
                received,
                "data/media/972509876543",
                messageId,
                "972509876543@s.whatsapp.net",
                hash
        );

        StoreDtoMedia second = new StoreDtoMedia(
                "second-recording.ogg",
                "application/ogg",
                5970,
                received,
                "data/media/972509876543",
                messageId,
                "972509876543@s.whatsapp.net",
                hash
        );

        SavedMedia saved = repo.insertMediaData(first);

        assertThrows(
                DuplicateKeyException.class,
                () -> repo.insertMediaData(second)
        );

        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM downloaded_media WHERE message_id = ?",
                Long.class,
                messageId
        );
        assertEquals(1L, count);

        String storedFileName = jdbcTemplate.queryForObject(
                "SELECT file_name FROM downloaded_media WHERE id = ?",
                String.class,
                saved.id()
        );
        assertEquals(first.fileName(), storedFileName);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollsBackMediaInsertWhenGeneratedIdIsMissing() {
        String messageId = "missing-generated-id-test";

        StoreDtoMedia media = new StoreDtoMedia(
                "rollback-test.pdf",
                "application/pdf",
                100,
                LocalDateTime.now(ZoneOffset.UTC),
                "test/media",
                messageId,
                "972509876543@s.whatsapp.net",
                "a".repeat(64)
        );

        Mockito.doAnswer(invocation -> {
            int updatedRows = (Integer) invocation.callRealMethod();
            assertEquals(1, updatedRows);

            KeyHolder keyHolder = invocation.getArgument(2);
            keyHolder.getKeyList().clear();

            return updatedRows;
        }).when(namedJdbc).update(
                Mockito.anyString(),
                Mockito.any(SqlParameterSource.class),
                Mockito.any(KeyHolder.class),
                Mockito.any(String[].class)
        );

        try {
            IllegalStateException thrown = assertThrows(
                    IllegalStateException.class,
                    () -> repo.insertMediaData(media)
            );

            assertEquals(
                    "Failed to retrieve generated media id",
                    thrown.getMessage()
            );

            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM downloaded_media WHERE message_id = ?",
                    Integer.class,
                    messageId
            );

            assertEquals(0, count);
        } finally {
            jdbcTemplate.update(
                    "DELETE FROM downloaded_media WHERE message_id = ?",
                    messageId
            );
        }
    }
}
