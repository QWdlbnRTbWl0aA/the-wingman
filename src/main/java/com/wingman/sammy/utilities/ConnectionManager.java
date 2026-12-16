package com.wingman.sammy.utilities;

import com.github.auties00.cobalt.client.WhatsAppClient;
import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClient;
import com.github.auties00.cobalt.client.linked.LinkedWhatsAppClientVerificationHandler.Web.QrCode;
import com.wingman.sammy.health.SamsungHealthReceiver;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class ConnectionManager {
    private LinkedWhatsAppClient client;
    private final SamsungHealthReceiver health;

    public ConnectionManager(SamsungHealthReceiver health) {
        this.health = health;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void connect () throws IOException{
        var options = WhatsAppClient.builder()
                .linkedApi()
                .webClient()
                .loadLatestOrCreateConnection();

        client = options.unregistered(QrCode.toTerminal());

        client.addLoggedInListener(api -> System.out.println("Sammy connected"));

        client.addDisconnectedListener((api, reason) ->
                System.out.println("Sammy disconnected: " + reason));

        client.addNewMessageListener(health::onMessage);
        client.connect();

    }
}
