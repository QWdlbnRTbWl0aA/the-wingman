<div align="center">

# Sammy · The Wingman

**A personal assistant that lives where the conversation already happens: WhatsApp.**

Java 25 · Spring Boot · Cobalt · Under active development

*First, make it useful. Then, make it clever.*

</div>

---

## What's the idea?

Sammy is the bot behind **Wingman**: a general-purpose personal assistant operating through a dedicated WhatsApp account, in personal chats and groups.

The first version has a deliberately small job: recognize when someone is talking to it, handle predefined questions and answers, and persist the information it needs. No LLM required. A greeting should not need a GPU and a philosophical debate.

Over time, Sammy may gain contextual memory, skills for specific conversations, external integrations, and AI-powered assistance. Those are directions to explore, not features hiding behind an “almost done” label.

## What we're building toward

- **A useful WhatsApp assistant** — available in personal conversations and groups, with clear rules for when to respond.
- **A dependable foundation** — connection handling, message processing, and persistence that can be understood and maintained.
- **Conversation-specific capabilities** — eventually, different chats can use different skills, such as travel assistance or media management.
- **Practical engineering experience** — building the product while improving testing, Git workflows, code review, and, later, CI/CD and deployment.

The goal is working software and stronger engineering habits. Collecting design patterns is not a side quest.

## Where things stand

**Early development: the connection works; the first chatbot is taking shape.**

The following status reflects development checks reported as of **29 October 2026**. Features under development are listed separately from verified behavior.

| Area | Status | What's there |
| :--- | :--- | :--- |
| Application foundation | Working | Java 25, Spring Boot, and a Maven Wrapper build |
| WhatsApp connection | Verified manually | A dedicated account connects through Cobalt |
| Session reuse | Verified manually | An existing session is loaded without scanning a new QR code |
| Reconnection | Verified manually | Disconnecting and restoring the network resulted in reconnection |
| Shared connection management | Established | `ConnectionManager` initializes the connection for the application's bot features |
| Application lifetime | Configured | Spring's keep-alive setting keeps the application running |
| Echo prototype | Verified manually | Incoming personal-chat messages can be printed and answered |
| First deterministic chatbot | In progress | Message handling and initial tests are being developed |
| Group mentions and replies | Planned | Respond when addressed in a group |
| Predefined Q&A and persistence | Planned | The core of the first useful version |
| AI, external integrations, and contextual memory | Future possibilities | No implementation commitment yet |

Session reuse means reusing the WhatsApp login session. It does **not** mean conversation data or user answers are already persisted.

The reconnection check confirms the scenario tested so far; broader recovery behavior still needs to be exercised as the application develops.

## The first useful version

The immediate target is intentionally modest:

1. Receive a message and identify the conversation and sender.
2. Decide whether Sammy should respond: a direct personal message or a mention in a group.
3. Reply with a simple greeting, such as “Hi [name], how are you?”
4. Extend that flow into predefined questions and answers.
5. Persist the relevant answers and state.

Group handling and the greeting flow are targets, not a claim that the complete flow is already implemented.

## Under the hood

| Component | Technology |
| :--- | :--- |
| Language | Java 25 |
| Application framework | Spring Boot |
| WhatsApp connectivity | Cobalt — unofficial WhatsApp client library |
| Build | Maven Wrapper |
| Persistence | Not implemented yet; technology to be decided |

The current foundation uses a Spring-managed `ConnectionManager` to initialize a linked WhatsApp web client when the application is ready. It loads the latest saved connection or creates one, and supports terminal QR pairing when registration is needed.

That connection is shared infrastructure for Sammy's features. The echo experiment is simply the first consumer, not the owner of the connection.

Dependency versions and the pinned Cobalt revision belong in `pom.xml`, which remains the source of truth.

## Saving incoming media

Features decide which messages to accept. After checking the chat, sender and message ID, inject
`com.wingman.sammy.media.MediaService` and call `saveMedia(client, media, messageId, sender)`.
It checks declared and downloaded sizes, detects the MIME type, and applies the `sammy.media`
allowlist. It writes a UUID-named file under the sender’s directory and uses `MediaRepository`
to persist metadata and a SHA-256 hash. A duplicate message ID fails the insert and triggers
cleanup of the newly written file.

The returned `SavedMedia` identifies the stored file and database row. Parsing is optional.
ShoppingBot calls `MediaHandlingHelper.pdfParser` for PDFs. That parser prints extracted text,
so avoid calling it for sensitive documents.

## Samsung Health submissions

Set `SAMMY_HEALTH_SOURCE_JID` in the service environment outside the repository. Use the full
WhatsApp user JID or LID as delivered by the client. A missing or blank value disables this receiver.
The sender and direct chat must both match exactly. Groups, outgoing messages, documents and
messages without an ID or sender are ignored.

**Every incoming image in that direct chat counts as a submission.** Use a dedicated conversation.
Sammy checks the downloaded format without OCR, analysis or logging health content. Both the
declared and downloaded sizes must fit the shared limit (2 MiB by default). Health accepts JPEG,
PNG and WebP subject to the shared allowlist. The receiver replies in the same conversation.

| Outcome | Reply |
| --- | --- |
| File and metadata saved | התקבלה תמונה |
| Download, storage or invalid size metadata failure | שמירה נכשלה |
| Unsupported format | פורמט אסור |
| Size limit exceeded | חריגת גודל |

The shared store writes files to `data/media/<sender-user>/` separately from WhatsApp sessions.
The `downloaded_media` table in `data/sammy.mv.db` records the message ID, UTC receipt time,
sender, file location, type, size and hash. Stored message IDs are ignored on redelivery.
Keep the same working directory and database credentials across restarts.

Before using real data, restrict the data directory and backups to the service account, set
`umask 077` before startup and use encrypted storage. The application does not encrypt image files.
Set `SAMMY_DB_USER` and `SAMMY_DB_PASSWORD` outside the repository.

**Retention is manual.** Images and metadata remain until removed. Stop Sammy, locate the row
by message ID, verify the sender and file path, delete that file and remove the matching row.
Other features share this store, so keep unrelated files and rows intact. Removing the row
allows a later redelivery to be saved again. Apply deletion to backups separately. Local
deletion does not affect WhatsApp copies or session credentials.

## Run locally

You'll need **JDK 25**, internet access, and access to the dedicated WhatsApp account for initial pairing. Run these commands from the repository root.

Run the tests in a Bash subshell to keep the in-memory H2 settings local to the build.

```bash
(source ./test-env.sh && mvn clean verify)
```

Start Sammy:

```bash
./mvnw spring-boot:run
```

If the account needs pairing, scan the QR code printed in the terminal using WhatsApp's **Linked devices** flow. When a usable saved session exists, startup can proceed without a new QR code.

The connection listener currently prints `Sammy connected` after login.

**Keep session data out of Git.** Saved connection credentials are account access material, not project documentation.

## How this project grows

- Start with a small flow that works end to end, then extend it.
- Keep WhatsApp connection handling separate from bot behavior.
- Use straightforward Java and framework capabilities before adding custom machinery.
- Add abstractions when they solve an actual problem. Future Sammy can submit a feature request like everyone else.
- Test meaningful behavior as it is introduced. CI/CD comes when there is a useful workflow to automate.
- Make changes in focused commits and use reviews to catch problems while they are still small.

Architecture, persistence, and deployment choices remain open until the requirements justify a decision.

---

<div align="center">

**Less ceremony. Better engineering. A wingman that actually answers.**

</div>
