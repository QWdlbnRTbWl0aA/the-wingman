package com.wingman.sammy.shoppingbot;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.core.message.MessageKey;
import com.github.auties00.cobalt.wire.core.message.MessageKeyBuilder;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfo;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfoBuilder;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.media.*;
import com.wingman.sammy.MediaProperties;
import com.wingman.sammy.dto.SavedMedia;
import com.wingman.sammy.dto.StoreDtoMedia;
import com.wingman.sammy.exceptions.InvalidMediaException;
import com.wingman.sammy.exceptions.WriteFileException;
import com.wingman.sammy.media.MediaHandlingHelper;
import com.wingman.sammy.media.MediaRepository;
import com.wingman.sammy.media.MediaService;
import com.wingman.sammy.utilities.HashHandler;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

public class ShoppingBotMediaTest {
    LinkedWhatsAppClient client = Mockito.mock(LinkedWhatsAppClient.class);
    MediaRepository repo = Mockito.mock(MediaRepository.class);
    MediaHandlingHelper helper = Mockito.mock(MediaHandlingHelper.class);

    @TempDir
    Path storageDirectory;

    private MediaProperties mediaProperties;
    private HashHandler hashHandler;
    private ShoppingBot bot;
    private final Jid sender = Jid.of("972509876543@s.whatsapp.net");

    private byte[] loadResource(String fileName) throws IOException {
        String resourcePath = "/media/" + fileName;

        try (InputStream input = getClass().getResourceAsStream(resourcePath)) {
            return Objects.requireNonNull(
                    input,
                    "Missing test resource: " + resourcePath
            ).readAllBytes();
        }
    }

    private ChatMessageInfo mediaInfo (MediaMessage media, String messageId) {
        MessageKey key = new MessageKeyBuilder()
                .id(messageId)
                .parentJid(Jid.of("120363415109588611@g.us"))
                .fromMe(false)
                .build();

        return new ChatMessageInfoBuilder()
                .key(key)
                .senderJid(sender)
                .message(LinkedMessageContainer.of(media))
                .build();
    }

    private void assertStorageIsEmpty() throws IOException {
        try (Stream<Path> files = Files.list(storageDirectory)) {
            assertEquals(0L, files.count());
        }
    }

    private void stubSuccessfulMediaInsert() {
        Mockito.when(repo.insertMediaData(Mockito.any(StoreDtoMedia.class)))
                .thenAnswer(invocation -> {
                    StoreDtoMedia media = invocation.getArgument(0);

                    return new SavedMedia(
                            1L,
                            media.path(),
                            media.fileName(),
                            media.mimeType()
                    );
                });
    }

    private StoreDtoMedia captureStoredMedia() {
        ArgumentCaptor<StoreDtoMedia> captor =
                ArgumentCaptor.forClass(StoreDtoMedia.class);

        Mockito.verify(repo).insertMediaData(captor.capture());

        return captor.getValue();
    }

    private void assertNoStoredFiles() throws IOException {
        try (Stream<Path> files = Files.walk(storageDirectory)) {
            assertFalse(files.anyMatch(Files::isRegularFile));
        }
    }

    private ImageMessage downloadableImage(byte[] content) {
        ImageMessage message = new ImageMessageBuilder()
                .mediaSize((long) content.length)
                .mimetype("image/jpeg")
                .build();

        Mockito.when(client.downloadMedia(message))
                .thenReturn(new ByteArrayInputStream(content));

        return message;
    }

    @BeforeEach
    void setUp() {
        mediaProperties = new MediaProperties(
                2097152,
                Set.of("image/jpeg", "application/pdf", "application/ogg"),
                storageDirectory
        );
        hashHandler = new HashHandler();
        bot = new ShoppingBot(Mockito.mock(ShoppingBotRepository.class), helper, new MediaService(repo, hashHandler, mediaProperties));
    }

    @Test
    public void audioDownloadHappyPath () throws IOException {
        byte[] audio = loadResource("test_recording.ogg");
        AudioMessage audioMessage = new  AudioMessageBuilder()
                .mediaSize((long) audio.length)
                .mimetype("audio/ogg; codecs=opus")
                .ptt(true)
                .build();

        Mockito.when(client.downloadMedia(audioMessage))
                .thenReturn(new ByteArrayInputStream(audio));

        stubSuccessfulMediaInsert();

        ChatMessageInfo info = mediaInfo(audioMessage, "audio-message-test");

        bot.onShoppingBotMessage(client, info);

        StoreDtoMedia stored = captureStoredMedia();

        Path savedFile = Path.of(stored.path()).resolve(stored.fileName());

        assertTrue(Files.isRegularFile(savedFile));
        assertArrayEquals(audio, Files.readAllBytes(savedFile));
        assertEquals(
                "58dd2968769cd2dd42a2ad04fd33ae31fcdb2aa8c7d7570d40c7f588617b7933",
                stored.hash()
        );
        assertEquals("application/ogg", stored.mimeType());
        assertEquals(audio.length, stored.byteSize());
        assertEquals("audio-message-test", stored.messageId());
        assertEquals(sender.toString(), stored.senderJid());
        assertEquals(
                storageDirectory.resolve(sender.user()),
                Path.of(stored.path())
        );
    }

    @Test
    public void imageDownloadHappyPath () throws IOException {
        byte[] image = loadResource("test_image.jpeg");
        ImageMessage imageMessage = downloadableImage(image);

        stubSuccessfulMediaInsert();

        ChatMessageInfo info = mediaInfo(imageMessage, "image-message-test");

        bot.onShoppingBotMessage(client, info);

        StoreDtoMedia stored = captureStoredMedia();

        Path savedFile = Path.of(stored.path()).resolve(stored.fileName());

        assertTrue(Files.isRegularFile(savedFile));
        assertArrayEquals(image, Files.readAllBytes(savedFile));
        assertEquals(
                "4feb63cdb29b4c5d8738fb9a408d9900c81c4c1846777a119bfc53eca4846d50",
                stored.hash()
        );
        assertEquals("image/jpeg", stored.mimeType());
        assertEquals(image.length, stored.byteSize());
        assertEquals("image-message-test", stored.messageId());
        assertEquals(sender.toString(), stored.senderJid());
        assertEquals(
                storageDirectory.resolve(sender.user()),
                Path.of(stored.path())
        );
    }

    @Test
    void documentDownloadHappyPath() throws IOException {
        byte[] pdf = loadResource("test_pdf.pdf");

        DocumentMessage document = new DocumentMessageBuilder()
                .mediaSize((long) pdf.length)
                .mimetype("application/pdf")
                .build();

        Mockito.when(client.downloadMedia(document))
                .thenReturn(new ByteArrayInputStream(pdf));

        stubSuccessfulMediaInsert();

        bot.onShoppingBotMessage(client, mediaInfo(document, "pdf-message-test"));

        StoreDtoMedia stored = captureStoredMedia();

        Path expectedDirectory = storageDirectory.resolve(sender.user());
        Path savedFile = Path.of(stored.path()).resolve(stored.fileName());

        assertEquals("application/pdf", stored.mimeType());
        assertEquals(pdf.length, stored.byteSize());
        assertEquals("pdf-message-test", stored.messageId());
        assertEquals(sender.toString(), stored.senderJid());
        assertEquals(expectedDirectory, Path.of(stored.path()));
        assertTrue(stored.fileName().endsWith(".pdf"));

        assertEquals(
                "081c6388d48ca355dc8865af325b35888cedc48c79281375da0ac776490bcf58",
                stored.hash()
        );
        assertTrue(Files.isRegularFile(savedFile));
        assertArrayEquals(pdf, Files.readAllBytes(savedFile));
    }

    @Test
    void rejectsMediaWithDeclaredSizeAboveLimit() throws IOException {
        AudioMessage audioMessage = new AudioMessageBuilder()
                .mediaSize((long) mediaProperties.maxSizeBytes() + 1)
                .mimetype("audio/ogg; codecs=opus")
                .ptt(true)
                .build();

        ChatMessageInfo info = mediaInfo(audioMessage, "oversized-audio-test");

        assertThrows(
                InvalidMediaException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        Mockito.verify(client, Mockito.never())
                .downloadMedia(Mockito.any());
        Mockito.verifyNoInteractions(repo);

        assertStorageIsEmpty();
    }

    @Test
    void rejectsMediaWithActualSizeAboveLimit() throws IOException {
        byte[] oversizedContent = new byte[mediaProperties.maxSizeBytes() + 1];

        AudioMessage audioMessage = new AudioMessageBuilder()
                .mediaSize(100L)
                .mimetype("audio/ogg; codecs=opus")
                .ptt(true)
                .build();

        Mockito.when(client.downloadMedia(audioMessage))
                .thenReturn(new ByteArrayInputStream(oversizedContent));

        ChatMessageInfo info = mediaInfo(audioMessage, "actual-oversized-audio-test");

        assertThrows(
                InvalidMediaException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        Mockito.verify(client).downloadMedia(audioMessage);
        Mockito.verifyNoInteractions(repo);

        assertStorageIsEmpty();
    }

    @Test
    void rejectsMediaWithUnsupportedDetectedMimeType() throws IOException {
        byte[] content = "This is plain text, not a JPEG."
                .getBytes(StandardCharsets.UTF_8);

        ImageMessage imageMessage = downloadableImage(content);

        ChatMessageInfo info = mediaInfo(imageMessage, "unsupported-media-test");

        assertThrows(
                InvalidMediaException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        Mockito.verify(client).downloadMedia(imageMessage);
        Mockito.verifyNoInteractions(repo);

        assertStorageIsEmpty();
    }

    @Test
    void rejectsMediaWithMissingDeclaredSize() throws IOException {
        AudioMessage media = new AudioMessageBuilder()
                .mimetype("audio/ogg; codecs=opus")
                .build();

        ChatMessageInfo info = mediaInfo(media, "missing-size-test");

        assertThrows(
                InvalidMediaException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        Mockito.verifyNoInteractions(client, repo);
        assertStorageIsEmpty();
    }

    @Test
    void rejectsMediaWithNegativeDeclaredSize() throws IOException {
        AudioMessage media = new AudioMessageBuilder()
                .mediaSize(-1L)
                .mimetype("audio/ogg; codecs=opus")
                .build();

        ChatMessageInfo info = mediaInfo(media, "negative-size-test");

        assertThrows(
                InvalidMediaException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        Mockito.verifyNoInteractions(client, repo);
        assertStorageIsEmpty();
    }

    @Test
    void acceptsMediaExactlyAtSizeLimit() throws IOException {
        byte[] pdf = loadResource("test_pdf.pdf");

        // Length equals valid length; There is no need to create 2MiB file.
        MediaProperties properties = new MediaProperties(
                pdf.length,
                Set.of("application/pdf"),
                storageDirectory
        );
        ShoppingBot boundaryBot = new ShoppingBot(Mockito.mock(ShoppingBotRepository.class), helper, new MediaService(repo, hashHandler, properties));

        DocumentMessage document = new DocumentMessageBuilder()
                .mediaSize((long) pdf.length)
                .mimetype("application/pdf")
                .build();

        Mockito.when(client.downloadMedia(document))
                .thenReturn(new ByteArrayInputStream(pdf));

        stubSuccessfulMediaInsert();

        boundaryBot.onShoppingBotMessage(
                client,
                mediaInfo(document, "exact-size-limit-test")
        );

        StoreDtoMedia stored = captureStoredMedia();

        Path savedFile = Path.of(stored.path()).resolve(stored.fileName());

        assertEquals(pdf.length, stored.byteSize());
        assertArrayEquals(pdf, Files.readAllBytes(savedFile));
    }

    @Test
    void downloadFailureDoesNotSaveMedia() throws IOException {
        AudioMessage media = new AudioMessageBuilder()
                .mediaSize(100L)
                .build();

        IllegalStateException failure =
                new IllegalStateException("Simulated download failure");

        Mockito.when(client.downloadMedia(media))
                .thenThrow(failure);

        ChatMessageInfo info = mediaInfo(media, "download-failure-test");

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        assertSame(failure, thrown);
        Mockito.verifyNoInteractions(repo);
        assertStorageIsEmpty();
    }

    @Test
    void streamReadFailureDoesNotSaveMedia() throws IOException {
        AudioMessage media = new AudioMessageBuilder()
                .mediaSize(100L)
                .build();

        IOException failure = new IOException("Simulated read failure");

        InputStream failingStream = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }

            @Override
            public int read(byte @NonNull [] bytes, int offset, int length)
                    throws IOException {
                throw failure;
            }
        };

        Mockito.when(client.downloadMedia(media))
                .thenReturn(failingStream);

        ChatMessageInfo info = mediaInfo(media, "read-failure-test");

        RuntimeException thrown = assertThrows(
                RuntimeException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        assertSame(failure, thrown.getCause());
        Mockito.verifyNoInteractions(repo);
        assertStorageIsEmpty();
    }

    @Test
    void deletesSavedFileWhenDatabaseInsertFails() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        ImageMessage imageMessage = downloadableImage(image);

        DataIntegrityViolationException failure =
                new DataIntegrityViolationException("Simulated insert failure");

        Mockito.when(repo.insertMediaData(Mockito.any(StoreDtoMedia.class)))
                .thenAnswer(invocation -> {
                    StoreDtoMedia media = invocation.getArgument(0);
                    Path savedFile = Path.of(media.path())
                            .resolve(media.fileName());

                    assertTrue(Files.isRegularFile(savedFile));
                    throw failure;
                });

        ChatMessageInfo info = mediaInfo(imageMessage, "database-failure-test");

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        assertSame(failure, thrown);
        Mockito.verify(repo).insertMediaData(Mockito.any(StoreDtoMedia.class));

        assertNoStoredFiles();
    }

    @Test
    void deletesSavedFileWhenRepositoryReturnsNoGeneratedId() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        ImageMessage imageMessage = downloadableImage(image);

        IllegalStateException failure =
                new IllegalStateException("Failed to retrieve generated media id");

        Mockito.when(repo.insertMediaData(Mockito.any(StoreDtoMedia.class)))
                .thenThrow(failure);

        ChatMessageInfo info = mediaInfo(imageMessage, "missing-generated-id-test");

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        assertSame(failure, thrown);
        Mockito.verify(repo).insertMediaData(Mockito.any(StoreDtoMedia.class));

        assertNoStoredFiles();
    }

    @Test
    void doesNotInsertMetadataWhenFileStorageFails() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        Path blockedDirectory = storageDirectory.resolve(sender.user());
        Files.writeString(blockedDirectory, "Existing file");

        ImageMessage imageMessage = downloadableImage(image);

        ChatMessageInfo info = mediaInfo(imageMessage, "file-write-failure-test");

        WriteFileException thrown = assertThrows(
                WriteFileException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        assertInstanceOf(IOException.class, thrown.getCause());
        Mockito.verifyNoInteractions(repo);

        assertEquals("Existing file", Files.readString(blockedDirectory));

        try (Stream<Path> files = Files.walk(storageDirectory)) {
            assertEquals(1L, files.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void doesNotStoreMediaWhenDownloadStreamCloseFails() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        ImageMessage imageMessage = new ImageMessageBuilder()
                .mediaSize((long) image.length)
                .mimetype("image/jpeg")
                .build();

        IOException failure = new IOException("Simulated stream close failure");

        InputStream input = new ByteArrayInputStream(image) {
            @Override
            public void close() throws IOException {
                throw failure;
            }
        };

        Mockito.when(client.downloadMedia(imageMessage))
                .thenReturn(input);

        ChatMessageInfo info = mediaInfo(imageMessage, "stream-close-failure-test");

        RuntimeException thrown = assertThrows(
                RuntimeException.class,
                () -> bot.onShoppingBotMessage(client, info)
        );

        assertSame(failure, thrown.getCause());
        Mockito.verifyNoInteractions(repo);
        assertStorageIsEmpty();
    }

    @Test
    void retriesWithNewFilenameWhenFileAlreadyExists() throws IOException {
        byte[] pdf = loadResource("test_pdf.pdf");

        UUID existingId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID replacementId = UUID.fromString("00000000-0000-0000-0000-000000000002");

        Path senderDirectory = storageDirectory.resolve(sender.user());
        Files.createDirectories(senderDirectory);

        Path existingFile = senderDirectory.resolve(existingId + ".pdf");
        Files.writeString(existingFile, "Existing file");

        DocumentMessage document = new DocumentMessageBuilder()
                .mediaSize((long) pdf.length)
                .mimetype("application/pdf")
                .build();

        Mockito.when(client.downloadMedia(document))
                .thenReturn(new ByteArrayInputStream(pdf));

        stubSuccessfulMediaInsert();

        ChatMessageInfo info = mediaInfo(document, "filename-collision-test");

        try (MockedStatic<UUID> uuidMock = Mockito.mockStatic(UUID.class)) {
            uuidMock.when(UUID::randomUUID)
                    .thenReturn(existingId, existingId, replacementId);

            bot.onShoppingBotMessage(client, info);

            uuidMock.verify(UUID::randomUUID, Mockito.times(3));
        }

        StoreDtoMedia stored = captureStoredMedia();

        Path savedFile = Path.of(stored.path()).resolve(stored.fileName());

        assertEquals(replacementId + ".pdf", stored.fileName());
        assertArrayEquals(pdf, Files.readAllBytes(savedFile));
        assertEquals("Existing file", Files.readString(existingFile));
    }

    @Test
    void failsWhenFilenameCollisionRetriesAreExhausted() throws IOException {
        byte[] pdf = loadResource("test_pdf.pdf");

        UUID existingId = UUID.fromString("00000000-0000-0000-0000-000000000001");

        Path senderDirectory = storageDirectory.resolve(sender.user());
        Files.createDirectories(senderDirectory);

        Path existingFile = senderDirectory.resolve(existingId + ".pdf");
        Files.writeString(existingFile, "Existing file");

        DocumentMessage document = new DocumentMessageBuilder()
                .mediaSize((long) pdf.length)
                .mimetype("application/pdf")
                .build();

        Mockito.when(client.downloadMedia(document))
                .thenReturn(new ByteArrayInputStream(pdf));

        ChatMessageInfo info = mediaInfo(document, "collision-retries-exhausted-test");

        try (MockedStatic<UUID> uuidMock = Mockito.mockStatic(UUID.class)) {
            uuidMock.when(UUID::randomUUID).thenReturn(existingId);

            WriteFileException thrown = assertThrows(
                    WriteFileException.class,
                    () -> bot.onShoppingBotMessage(client, info)
            );

            assertInstanceOf(FileAlreadyExistsException.class, thrown.getCause());

            // Production code expects failure in 4th attempt.
            // We are verifying 5 called to account for one TaggedInputStream call during Tika MIME detection.
            uuidMock.verify(UUID::randomUUID, Mockito.times(5));
        }

        Mockito.verifyNoInteractions(repo);
        assertEquals("Existing file", Files.readString(existingFile));

        try (Stream<Path> files = Files.walk(storageDirectory)) {
            assertEquals(1L, files.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void deletesPartialFileWhenWritingFails() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        ImageMessage imageMessage = downloadableImage(image);

        ChatMessageInfo info = mediaInfo(imageMessage, "partial-write-failure-test");
        IOException failure = new IOException("Simulated partial write failure");

        try (MockedStatic<Files> filesMock = Mockito.mockStatic(
                Files.class,
                invocation -> {
                    Object result = invocation.callRealMethod();

                    if (invocation.getMethod().getName().equals("newOutputStream")) {
                        return new FilterOutputStream((OutputStream) result) {
                            @Override
                            public void write(byte @NonNull [] bytes) throws IOException {
                                out.write(bytes, 0, 1);
                                throw failure;
                            }
                        };
                    }

                    return result;
                })) {

            WriteFileException thrown = assertThrows(
                    WriteFileException.class,
                    () -> bot.onShoppingBotMessage(client, info)
            );

            assertSame(failure, thrown.getCause());
        }

        Mockito.verifyNoInteractions(repo);

        assertNoStoredFiles();
    }

    @Test
    void preservesCleanupFailureWhenPartialFileDeletionFails() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        ImageMessage imageMessage = downloadableImage(image);

        ChatMessageInfo info = mediaInfo(imageMessage, "cleanup-failure-test");

        IOException writeFailure = new IOException("Simulated write failure");
        IOException cleanupFailure = new IOException("Simulated deletion failure");

        try (MockedStatic<Files> filesMock = Mockito.mockStatic(
                Files.class,
                invocation -> {
                    if (invocation.getMethod().getName().equals("deleteIfExists")) {
                        throw cleanupFailure;
                    }

                    Object result = invocation.callRealMethod();

                    if (invocation.getMethod().getName().equals("newOutputStream")) {
                        return new FilterOutputStream((OutputStream) result) {
                            @Override
                            public void write(byte @NonNull [] bytes) throws IOException {
                                out.write(bytes, 0, 1);
                                throw writeFailure;
                            }
                        };
                    }

                    return result;
                })) {

            WriteFileException thrown = assertThrows(
                    WriteFileException.class,
                    () -> bot.onShoppingBotMessage(client, info)
            );

            assertSame(writeFailure, thrown.getCause());
            assertEquals(1, writeFailure.getSuppressed().length);
            assertSame(cleanupFailure, writeFailure.getSuppressed()[0]);
        }

        Mockito.verifyNoInteractions(repo);

        try (Stream<Path> files = Files.walk(storageDirectory)) {
            List<Path> remainingFiles = files
                    .filter(Files::isRegularFile)
                    .toList();

            assertEquals(1, remainingFiles.size());
            assertEquals(1L, Files.size(remainingFiles.getFirst()));
        }
    }

    @Test
    void preservesDatabaseFailureWhenFileDeletionFails() throws IOException {
        byte[] image = loadResource("test_image.jpeg");

        ImageMessage imageMessage = downloadableImage(image);

        DataIntegrityViolationException databaseFailure =
                new DataIntegrityViolationException("Simulated insert failure");
        IOException cleanupFailure =
                new IOException("Simulated deletion failure");

        Mockito.when(repo.insertMediaData(Mockito.any(StoreDtoMedia.class)))
                .thenThrow(databaseFailure);

        ChatMessageInfo info = mediaInfo(imageMessage, "database-cleanup-failure-test");

        try (MockedStatic<Files> filesMock = Mockito.mockStatic(
                Files.class,
                invocation -> {
                    if (invocation.getMethod().getName().equals("deleteIfExists")) {
                        throw cleanupFailure;
                    }

                    return invocation.callRealMethod();
                })) {

            DataIntegrityViolationException thrown = assertThrows(
                    DataIntegrityViolationException.class,
                    () -> bot.onShoppingBotMessage(client, info)
            );

            assertSame(databaseFailure, thrown);
            assertEquals(1, thrown.getSuppressed().length);
            assertSame(cleanupFailure, thrown.getSuppressed()[0]);
        }

        Mockito.verify(repo).insertMediaData(Mockito.any(StoreDtoMedia.class));

        try (Stream<Path> files = Files.walk(storageDirectory)) {
            List<Path> remainingFiles = files
                    .filter(Files::isRegularFile)
                    .toList();

            assertEquals(1, remainingFiles.size());
            assertArrayEquals(image, Files.readAllBytes(remainingFiles.getFirst()));
        }
    }
}
