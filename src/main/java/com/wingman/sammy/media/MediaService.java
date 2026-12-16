package com.wingman.sammy.media;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.linked.message.media.ImageMessage;
import com.github.auties00.cobalt.wire.linked.message.media.MediaMessage;
import com.wingman.sammy.MediaProperties;
import com.wingman.sammy.dto.SavedMedia;
import com.wingman.sammy.dto.StoreDtoMedia;
import com.wingman.sammy.exceptions.InvalidMediaException;
import com.wingman.sammy.exceptions.WriteFileException;
import com.wingman.sammy.utilities.HashHandler;
import org.apache.tika.Tika;
import org.apache.tika.mime.MimeType;
import org.apache.tika.mime.MimeTypeException;
import org.apache.tika.mime.MimeTypes;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import static com.wingman.sammy.exceptions.InvalidMediaException.Reason.*;

@Service
public class MediaService {
    private final MediaRepository repository;
    private final MediaProperties mediaProperties;
    private final Tika tika = new Tika();
    private final HashHandler encoder;

    public MediaService(MediaRepository repository, HashHandler encoder, MediaProperties mediaProperties) {
        this.repository = repository;
        this.encoder = encoder;
        this.mediaProperties = mediaProperties;
    }

    /** Returns false for a previously stored message, including a concurrent delivery. */
    public boolean saveImageIfNew(LinkedWhatsAppClient client, ImageMessage image, String key, Jid sender) {
        if (repository.containsMessage(key)) {
            return false;
        }
        try {
            saveMedia(client, image, key, sender, Set.of("image/jpeg", "image/png", "image/webp"));
            return true;
        } catch (DuplicateKeyException conflict) {
            // The unique message ID is authoritative if two downloads raced.
            if (repository.containsMessage(key)) {
                return false;
            }
            throw conflict;
        }
    }

    public SavedMedia saveMedia(LinkedWhatsAppClient client, MediaMessage media, String key, Jid sender) {
        return saveMedia(client, media, key, sender, mediaProperties.allowedMimeTypes());
    }

    private SavedMedia saveMedia(LinkedWhatsAppClient client, MediaMessage media, String key, Jid sender,
                                 Set<String> acceptedTypes) {
        basicValidation(media);
        byte[] mediaByte = downloadMedia(client, media);
        MimeType detectedMedia = verifyMimeType(mediaByte, acceptedTypes);
        Path path = mediaProperties.storageDirectory().resolve(sender.user());
        String hash = encoder.encode(mediaByte);
        String fileName = storeFile(mediaByte, detectedMedia, path, 3);
        Path target = path.resolve(fileName);

        try {
            return repository.insertMediaData(new StoreDtoMedia(
                    fileName,
                    detectedMedia.getName(),
                    mediaByte.length,
                    LocalDateTime.now(ZoneOffset.UTC),
                    path.toString(),
                    key,
                    sender.toString(),
                    hash
            ));
        } catch (RuntimeException e) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException cleanupFailure) {
                e.addSuppressed(cleanupFailure);
            }
            throw e;
        }
    }

    private String storeFile(byte[] mediaByte, MimeType detectedMedia, Path path, int retries) {
        String fileName = UUID.randomUUID() + detectedMedia.getExtension();
        Path target = path.resolve(fileName);
        boolean created = false;

        try {
            Files.createDirectories(path);

            try (OutputStream output = Files.newOutputStream(
                    target, StandardOpenOption.CREATE_NEW)) {
                created = true;
                output.write(mediaByte);
            } catch (FileAlreadyExistsException e) {
                if (retries > 0)
                    return storeFile(mediaByte, detectedMedia, path, retries - 1);
                throw e;
            }
            return fileName;
        } catch (IOException failure) {
            if (created) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }

            throw new WriteFileException(
                    "Failed to write media file: " + target,
                    failure
            );
        }
    }

    private MimeType verifyMimeType(byte[] mediaByte, Set<String> acceptedTypes) {
        try {
            MimeType detectedMedia = MimeTypes.getDefaultMimeTypes()
                    .forName(tika.detect(mediaByte));

            if (!acceptedTypes.contains(detectedMedia.getName())
                    || !mediaProperties.allowedMimeTypes().contains(detectedMedia.getName())) {
                throw new InvalidMediaException(UNSUPPORTED_FORMAT,
                        "Unsupported media type: " + detectedMedia.getName()
                );
            }
            return detectedMedia;
        } catch (MimeTypeException e) {
            throw new IllegalStateException("Tika returned an invalid MIME type", e);
        }
    }

    private byte[] downloadMedia(LinkedWhatsAppClient client, MediaMessage media) {
        try (InputStream input = client.downloadMedia(media)) {
            byte[] bytes = input.readNBytes(mediaProperties.maxSizeBytes() + 1);
            if (bytes.length > mediaProperties.maxSizeBytes()) {
                throw new InvalidMediaException(TOO_LARGE, "File exceeds maximum size");
            }
            return bytes;
        } catch (IOException e) {
            throw new RuntimeException(e); //TODO: Classify recoverable/non-recoverable and replace temporary RuntimeException
        }
    }

    private void basicValidation(MediaMessage media) {
        var declaredSize = media.fileLength()
                .orElseThrow(() -> new InvalidMediaException(INVALID_SIZE, "File size missing"));

        if (declaredSize > mediaProperties.maxSizeBytes()) {
            throw new InvalidMediaException(TOO_LARGE, "File exceeds maximum size");
        }
        if (declaredSize < 0) {
            throw new InvalidMediaException(INVALID_SIZE, "File size outside allowed range");
        }
    }
}
