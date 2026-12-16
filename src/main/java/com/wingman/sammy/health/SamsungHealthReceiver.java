package com.wingman.sammy.health;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.message.MessageInfo;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfo;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.media.ImageMessage;
import com.wingman.sammy.exceptions.InvalidMediaException;
import com.wingman.sammy.media.MediaRepository;
import com.wingman.sammy.media.MediaService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class SamsungHealthReceiver {
    private static final Set<String> FORMATS = Set.of("image/jpeg", "image/png", "image/webp");
    private static final String FAILURE = "שמירה נכשלה";

    private final String source;
    private final MediaService media;
    private final MediaRepository repository;

    public SamsungHealthReceiver(@Value("${SAMMY_HEALTH_SOURCE_JID:}") String source,
                                 MediaService media, MediaRepository repository) {
        this.source = source.strip();
        this.media = media;
        this.repository = repository;
    }

    public void onMessage(LinkedWhatsAppClient client, MessageInfo info) {
        if (source.isEmpty() || !(info instanceof ChatMessageInfo message) || message.key().fromMe()) {
            return;
        }
        var chat = message.key().parentJid().orElse(null);
        if (chat == null || !(chat.hasUserServer() || chat.hasLidServer()) || !source.equals(chat.toString())
                || !(message.message().content() instanceof ImageMessage image)) {
            return;
        }
        var sender = message.senderJid().orElse(null);
        var id = message.key().id().orElse(null);
        if (!chat.equals(sender) || id == null || id.isBlank()) {
            return;
        }

        String reply;
        try {
            if (repository.hasMessage(id)) {
                return;
            }
            try {
                media.saveMedia(client, image, id, sender, FORMATS);
            } catch (DuplicateKeyException race) {
                // A concurrent delivery may have committed after the initial lookup.
                if (repository.hasMessage(id)) {
                    return;
                }
                throw race;
            }
            reply = "התקבלה תמונה";
        } catch (InvalidMediaException invalid) {
            reply = switch (invalid.reason()) {
                case UNSUPPORTED_FORMAT -> "פורמט אסור";
                case TOO_LARGE -> "חריגת גודל";
                case INVALID_SIZE -> FAILURE;
            };
        } catch (RuntimeException failure) {
            // Download and database exceptions can contain private message details.
            reply = FAILURE;
        }
        client.sendMessage(chat, LinkedMessageContainer.of(reply));
    }
}
