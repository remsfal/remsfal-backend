package de.remsfal.notification.control;

import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.eventing.IssueEventJson.IssueEventType;
import de.remsfal.core.json.ticketing.ChatMessageJson;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@ApplicationScoped
public class ChatNotificationController {

    private static final int MAX_CONCURRENT_SENDS = 4;
    private static final int MAX_SEND_RETRIES = 2;
    private static final Duration RETRY_DELAY = Duration.ofSeconds(5);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(30);

    private record RecipientKey(UUID issueId, UUID userId) { }

    private record View(Instant viewedAt, Instant readThrough) { }

    private record Batch(UserJson recipient, String link, Instant sendAt, Map<UUID, ChatMessageJson> messages) { }

    private record Delivery(UserJson recipient, String link, List<ChatMessageJson> messages) { }

    private final Map<RecipientKey, Batch> pending = new HashMap<>();
    private final Map<RecipientKey, View> views = new HashMap<>();

    @Inject
    EmailSettingsController emailSettings;

    @Inject
    MailingController mailing;

    @Inject
    Logger logger;

    @ConfigProperty(name = "de.remsfal.notification.chat.window", defaultValue = "PT5M")
    Duration window;

    @ConfigProperty(name = "de.remsfal.notification.chat.active-period", defaultValue = "PT35S")
    Duration activePeriod;

    public synchronized void enqueue(final IssueEventJson event) {
        final ChatMessageJson message = event.getChatMessage();
        if (message == null || message.getMessageId() == null || message.getCreatedAt() == null
            || event.getActingUser() == null || event.getLink() == null) {
            return;
        }

        final Instant due = Instant.now().plus(window);
        for (final UserJson recipient : event.getChatRecipients()) {
            if (recipient.getId() == null || recipient.getEmail() == null
                || recipient.getId().equals(event.getActingUser().getId())) {
                continue;
            }
            final RecipientKey key = new RecipientKey(event.getIssueId(), recipient.getId());
            final Batch batch = pending.computeIfAbsent(key,
                ignored -> new Batch(recipient, event.getLink(), due, new LinkedHashMap<>()));
            batch.messages().putIfAbsent(message.getMessageId(), message);
        }
    }

    public synchronized void recordView(final IssueEventJson event) {
        if (event.getActingUser() == null || event.getActingUser().getId() == null
            || event.getChatViewedAt() == null) {
            return;
        }

        final RecipientKey key = new RecipientKey(event.getIssueId(), event.getActingUser().getId());
        views.merge(key, new View(event.getChatViewedAt(), event.getChatReadThrough()), (previous, current) ->
            new View(latest(previous.viewedAt(), current.viewedAt()),
                latest(previous.readThrough(), current.readThrough())));
    }

    private static Instant latest(final Instant first, final Instant second) {
        if (first == null || second != null && second.isAfter(first)) {
            return second;
        }
        return first;
    }

    @Scheduled(every = "5s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> flush() {
        return flushAt(Instant.now());
    }

    public Uni<Void> flushAt(final Instant now) {
        return Multi.createFrom().iterable(() -> takeDue(now).iterator())
            .onItem().transformToUni(this::send)
            .merge(MAX_CONCURRENT_SENDS)
            .collect().last()
            .replaceWithVoid();
    }

    private Uni<Void> send(final Delivery delivery) {
        return Uni.createFrom().item(() ->
                emailSettings.isEnabled(delivery.recipient().getId(), IssueEventType.CHAT_MESSAGE_CREATED))
            .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
            .chain(enabled -> {
                if (!enabled) {
                    return Uni.createFrom().voidItem();
                }
                return Uni.createFrom().deferred(() ->
                        mailing.sendChatMessageEmail(delivery.link(), delivery.messages(), delivery.recipient()))
                    .ifNoItem().after(SEND_TIMEOUT).fail()
                    .onFailure().retry().withBackOff(RETRY_DELAY, RETRY_DELAY).atMost(MAX_SEND_RETRIES);
            })
            .onFailure().invoke(error ->
                logger.errorv(error, "Failed to send chat notification to user {0}", delivery.recipient().getId()))
            .onFailure().recoverWithNull();
    }

    private synchronized List<Delivery> takeDue(final Instant now) {
        final List<Delivery> deliveries = new ArrayList<>();
        final Instant activeSince = now.minus(activePeriod);

        final var batches = pending.entrySet().iterator();
        while (batches.hasNext()) {
            final var entry = batches.next();
            final Batch batch = entry.getValue();
            if (batch.sendAt().isAfter(now)) {
                continue;
            }
            final View view = views.get(entry.getKey());
            if (view != null && view.readThrough() != null) {
                batch.messages().values().removeIf(message -> !message.getCreatedAt().isAfter(view.readThrough()));
            }
            if (batch.messages().isEmpty()) {
                batches.remove();
                continue;
            }
            if (view != null && view.viewedAt().isAfter(activeSince)) {
                continue;
            }

            batches.remove();
            final List<ChatMessageJson> unread = batch.messages().values().stream()
                .sorted(Comparator.comparing(ChatMessageJson::getCreatedAt))
                .toList();
            deliveries.add(new Delivery(batch.recipient(), batch.link(), unread));
        }

        final Instant oldestView = now.minus(window).minus(activePeriod);
        views.entrySet().removeIf(entry ->
            !pending.containsKey(entry.getKey()) && entry.getValue().viewedAt().isBefore(oldestView));
        return deliveries;
    }
}
