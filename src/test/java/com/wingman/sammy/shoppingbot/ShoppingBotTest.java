package com.wingman.sammy.shoppingbot;

import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.store.linked.LinkedWhatsAppAccountStore;
import com.github.auties00.cobalt.store.linked.LinkedWhatsAppStore;
import com.github.auties00.cobalt.wire.core.jid.Jid;
import com.github.auties00.cobalt.wire.core.message.MessageKeyBuilder;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfo;
import com.github.auties00.cobalt.wire.linked.chat.ChatMessageInfoBuilder;
import com.github.auties00.cobalt.wire.linked.message.LinkedMessageContainer;
import com.github.auties00.cobalt.wire.linked.message.context.ContextInfoBuilder;
import com.github.auties00.cobalt.wire.linked.message.text.ExtendedTextMessage;
import com.github.auties00.cobalt.wire.linked.message.text.ExtendedTextMessageBuilder;
import com.github.auties00.cobalt.wire.linked.message.text.ReactionMessageBuilder;
import com.wingman.sammy.media.MediaHandlingHelper;
import com.wingman.sammy.media.MediaService;
import com.wingman.sammy.shoppingbot.domain.ItemStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class ShoppingBotTest {
    private final MediaService mediaService = Mockito.mock(MediaService.class);
    private final MediaHandlingHelper helper = Mockito.mock(MediaHandlingHelper.class);

    @Test
    public void writeShoppingListHappyPath () {
        String msg = "Lettuce\nעגבניה \n $Gד \n   Lettuce";
        ShoppingBotRepository repo = Mockito.mock(ShoppingBotRepository.class);
        LinkedWhatsAppClient client = Mockito.mock(LinkedWhatsAppClient.class);
        ShoppingBot bot = new ShoppingBot(repo, helper, mediaService);
        var key = new MessageKeyBuilder()
                .parentJid(Jid.of("120363415109588611@g.us"))
                .fromMe(false)
                .build();
        ChatMessageInfo info = new ChatMessageInfoBuilder()
                .key(key)
                .message(LinkedMessageContainer.of(msg))
                .build();
        bot.onShoppingBotMessage(client, info);
        Mockito.verify(repo).addItems(
                Set.of("Lettuce", "עגבניה", "$Gד")
        );
    }

    @Test
    public void readShoppingListHappyPath () {
        String msg = ("@סמי");
        var sammyJid = Jid.of("972501234567@s.whatsapp.net");
        var context = new ContextInfoBuilder()
                .mentionedJids(List.of(sammyJid))
                .build();
        var text = new ExtendedTextMessageBuilder()
                .text(msg)
                .contextInfo(context)
                .build();

        var key = new MessageKeyBuilder()
                .parentJid(Jid.of("120363415109588611@g.us"))
                .fromMe(false)
                .build();

        var sentKey = new MessageKeyBuilder()
                .id("message-id-test")
                .build();

        LinkedWhatsAppClient client = Mockito.mock(LinkedWhatsAppClient.class);
        ShoppingBotRepository repo = Mockito.mock(ShoppingBotRepository.class);
        var store = Mockito.mock(LinkedWhatsAppStore.class);
        var account = Mockito.mock(LinkedWhatsAppAccountStore.class);
        Mockito.when(repo.readShoppingList())
                .thenReturn(List.of("test-list"));
        Mockito.when(client.sendMessage(
                Mockito.any(Jid.class),
                Mockito.any(LinkedMessageContainer.class)
        )).thenReturn(sentKey);
        Mockito.when(client.store()).thenReturn(store);
        Mockito.when(store.accountStore()).thenReturn(account);
        Mockito.when(account.jid()).thenReturn(Optional.of(sammyJid));
        Mockito.when(account.lid()).thenReturn(Optional.empty());

        ShoppingBot bot = new ShoppingBot(repo, helper, mediaService);

        ChatMessageInfo info = new ChatMessageInfoBuilder()
                .key(key)
                .message(LinkedMessageContainer.of(text))
                .build();
        bot.onShoppingBotMessage(client, info);

        Mockito.verify(client).sendMessage(
                Mockito.eq(Jid.of("120363415109588611@g.us")),
                Mockito.argThat(container ->
                        container.content() instanceof ExtendedTextMessage sentText
                                && sentText.text().orElse("").equals("test-list")
                )
        );
        Mockito.verify(repo).readShoppingList();
        Mockito.verify(repo, Mockito.never())
                .addItems(Mockito.anySet());
        Mockito.verify(repo)
                .attachMessageId("message-id-test", "test-list");
    }

    @Test
    void ignoresOwnMessages() {
        var repo = Mockito.mock(ShoppingBotRepository.class);
        var client = Mockito.mock(LinkedWhatsAppClient.class);
        var bot = new ShoppingBot(repo, helper, mediaService);

        var key = new MessageKeyBuilder()
                .parentJid(Jid.of("120363415109588611@g.us"))
                .fromMe(true)
                .build();

        var info = new ChatMessageInfoBuilder()
                .key(key)
                .message(LinkedMessageContainer.of("חלב\nביצים"))
                .build();

        bot.onShoppingBotMessage(client, info);

        Mockito.verifyNoInteractions(repo, client);
    }

    @Test
    void ignoresMessagesFromOtherChats() {
        var repo = Mockito.mock(ShoppingBotRepository.class);
        var client = Mockito.mock(LinkedWhatsAppClient.class);
        var bot = new ShoppingBot(repo, helper, mediaService);

        var key = new MessageKeyBuilder()
                .parentJid(Jid.of("120363000000000000@g.us"))
                .fromMe(false)
                .build();

        var info = new ChatMessageInfoBuilder()
                .key(key)
                .message(LinkedMessageContainer.of("חלב\nביצים"))
                .build();

        bot.onShoppingBotMessage(client, info);

        Mockito.verifyNoInteractions(repo, client);
    }

    @Test
    public void emojiLightThumbPurchase () {
        ShoppingBotRepository repo = Mockito.mock(ShoppingBotRepository.class);
        LinkedWhatsAppClient client = Mockito.mock(LinkedWhatsAppClient.class);

        var key = new MessageKeyBuilder()
                .id("test-message-key").build();

        var reactionKey = new MessageKeyBuilder()
                .parentJid(Jid.of("120363415109588611@g.us")).fromMe(false)
                .build();

        var reaction = new ReactionMessageBuilder()
                .key(key).text("👍🏻").build();
        var info = new ChatMessageInfoBuilder()
                .key(reactionKey)
                .message(LinkedMessageContainer.of(reaction))
                .build();
        var bot = new ShoppingBot(repo, helper, mediaService);

        bot.onShoppingBotMessage(client, info);

        Mockito.verify(repo).setStatus(ItemStatus.COLLECTED, "test-message-key");
    }

    @Test
    public void emojiDarkThumbPurchase () {
        ShoppingBotRepository repo = Mockito.mock(ShoppingBotRepository.class);
        LinkedWhatsAppClient client = Mockito.mock(LinkedWhatsAppClient.class);

        var key = new MessageKeyBuilder()
                .id("test-message-key").build();

        var reactionKey = new MessageKeyBuilder()
                .parentJid(Jid.of("120363415109588611@g.us")).fromMe(false)
                .build();

        var reaction = new ReactionMessageBuilder()
                .key(key).text("👍🏾").build();
        var info = new ChatMessageInfoBuilder()
                .key(reactionKey)
                .message(LinkedMessageContainer.of(reaction))
                .build();
        var bot = new ShoppingBot(repo, helper, mediaService);

        bot.onShoppingBotMessage(client, info);

        Mockito.verify(repo).setStatus(ItemStatus.COLLECTED, "test-message-key");
    }

    @Test
    public void replaceOrRemoveEmojiInProgress () {
        ShoppingBotRepository repo = Mockito.mock(ShoppingBotRepository.class);
        LinkedWhatsAppClient client = Mockito.mock(LinkedWhatsAppClient.class);

        var key = new MessageKeyBuilder()
                .id("test-message-key").build();

        var reactionKey = new MessageKeyBuilder()
                .parentJid(Jid.of("120363415109588611@g.us")).fromMe(false)
                .build();

        var reaction = new ReactionMessageBuilder()
                .key(key).text("").build();
        var anotherReaction = new ReactionMessageBuilder()
                .key(key).text("❤").build();

        var info = new ChatMessageInfoBuilder()
                .key(reactionKey)
                .message(LinkedMessageContainer.of(reaction))
                .build();
        var infoWithAnotherReaction = new ChatMessageInfoBuilder()
                .key(reactionKey)
                .message(LinkedMessageContainer.of(anotherReaction))
                .build();

        var bot = new ShoppingBot(repo, helper, mediaService);

        bot.onShoppingBotMessage(client, info);
        bot.onShoppingBotMessage(client, infoWithAnotherReaction);
        Mockito.verify(repo, Mockito.times(2)).setStatus(ItemStatus.IN_PROGRESS, "test-message-key");
    }


}
