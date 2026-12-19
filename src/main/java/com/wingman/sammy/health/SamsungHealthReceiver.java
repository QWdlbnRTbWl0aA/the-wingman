package com.wingman.sammy.health;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.message.MessageInfo;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfo;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.media.ImageMessage;
import com.wingman.sammy.exceptions.InvalidMediaException;
import com.wingman.sammy.media.MediaService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SamsungHealthReceiver {
    private static final String SAVE_FAILED = "שמירה נכשלה";
    private final String authorizedSender;
    private final MediaService media;

    public SamsungHealthReceiver(@Value("${SAMMY_HEALTH_SOURCE_JID:}") String authorizedSender,
                                 MediaService media) {
        this.authorizedSender = authorizedSender.strip();
        this.media = media;
    }

    public void onMessage(LinkedWhatsAppClient client, MessageInfo info) {
        if (authorizedSender.isEmpty() || !(info instanceof ChatMessageInfo message) || message.key().fromMe()) {
            return;
        }

        var sender = message.senderJid().orElse(null);
        if (sender == null || !authorizedSender.equals(sender.toString())
                || !(sender.hasUserServer() || sender.hasLidServer())
                || !sender.equals(message.key().parentJid().orElse(null))) {
            return;
        }

        var id = message.key().id().orElse(null);
        if (id == null || id.isBlank() || !(message.message().content() instanceof ImageMessage image)) {
            return;
        }

        String reply;
        try {
            if (!media.saveImageIfNew(client, image, id, sender)) {
                return;
            }
            reply = "התקבלה תמונה";
        } catch (InvalidMediaException invalid) {
            reply = switch (invalid.reason()) {
                case UNSUPPORTED_FORMAT -> "פורמט אסור";
                case TOO_LARGE -> "חריגת גודל";
                case INVALID_SIZE -> SAVE_FAILED;
            };
        } catch (RuntimeException failure) {
            // Client and database exceptions may contain sensitive message details.
            reply = SAVE_FAILED;
        }
        client.sendMessage(sender, LinkedMessageContainer.of(reply));
    }
}
