package com.wingman.sammy.shoppingbot;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.core.message.MessageKey;
import com.github.auties00.cobalt.wire.core.message.MessageKeyBuilder;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfo;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfoBuilder;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.media.ImageMessageBuilder;
import com.github.auties00.cobalt.wire.linked.message.media.MediaMessage;
import com.wingman.sammy.dto.SavedMedia;
import com.wingman.sammy.media.MediaHandlingHelper;
import com.wingman.sammy.media.MediaService;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class ShoppingBotMediaTest {
    private final LinkedWhatsAppClient client = mock(LinkedWhatsAppClient.class);
    private final MediaService service = mock(MediaService.class);
    private final MediaHandlingHelper helper = mock(MediaHandlingHelper.class);
    private final ShoppingBotRepository shopping = mock(ShoppingBotRepository.class);
    private final ShoppingBot bot = new ShoppingBot(shopping, helper, service);
    private final Jid sender = Jid.of("972509876543@s.whatsapp.net");

    private ChatMessageInfo mediaInfo(MediaMessage media, String messageId, Jid sender) {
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

    @Test
    void routesSavedImageToAnalyzer() {
        var image = new ImageMessageBuilder().build();
        var saved = new SavedMedia(1L, "media", "photo.jpg", "image/jpeg");
        when(service.saveMedia(client, image, "photo", sender)).thenReturn(saved);

        bot.onShoppingBotMessage(client, mediaInfo(image, "photo", sender));

        verify(service).saveMedia(client, image, "photo", sender);
        verify(helper).imageAnalyzer(saved);
        verifyNoMoreInteractions(helper);
        verifyNoInteractions(shopping);
    }

    @Test
    void ignoresMediaWithoutMessageIdOrSender() {
        var image = new ImageMessageBuilder().build();

        bot.onShoppingBotMessage(client, mediaInfo(image, null, sender));
        bot.onShoppingBotMessage(client, mediaInfo(image, "photo", null));

        verifyNoInteractions(service, helper, shopping, client);
    }
}
