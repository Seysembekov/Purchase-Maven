package purchase.events;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class PurchaseEventStream {

    private final ConcurrentMap<String, Subscriber> subscribers =
            new ConcurrentHashMap<>();

    public SseEmitter subscribe(String userId, boolean manager) {
        SseEmitter emitter = new SseEmitter(0L);
        String subscriptionId = UUID.randomUUID().toString();

        Subscriber subscriber = new Subscriber(userId, manager, emitter);
        subscribers.put(subscriptionId, subscriber);

        emitter.onCompletion(() -> subscribers.remove(subscriptionId));
        emitter.onTimeout(() -> {
            subscribers.remove(subscriptionId);
            emitter.complete();
        });
        emitter.onError(error -> subscribers.remove(subscriptionId));

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of("connected", true)));
        } catch (IOException | IllegalStateException ex) {
            subscribers.remove(subscriptionId);
            emitter.completeWithError(ex);
        }

        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPurchaseChanged(PurchaseChangedEvent event) {
        subscribers.forEach((id, subscriber) -> {
            boolean canSeeEvent = subscriber.manager()
                    || subscriber.userId().equals(event.createdBy());

            if (canSeeEvent) {
                send(id, subscriber, event);
            }
        });
    }

    @Scheduled(fixedRate = 15000)
    public void sendHeartbeats() {
        subscribers.forEach((id, subscriber) -> {
            try {
                subscriber.emitter().send(SseEmitter.event().comment("keep-alive"));
            } catch (IOException | IllegalStateException ex) {
                remove(id, subscriber, ex);
            }
        });
    }

    private void send(String id, Subscriber subscriber, PurchaseChangedEvent event) {
        try {
            subscriber.emitter().send(SseEmitter.event()
                    .name("purchase-updated")
                    .id(UUID.randomUUID().toString())
                    .data(event));
        } catch (IOException | IllegalStateException ex) {
            remove(id, subscriber, ex);
        }
    }

    private void remove(String id, Subscriber subscriber, Exception error) {
        subscribers.remove(id, subscriber);
        subscriber.emitter().completeWithError(error);
    }

    private record Subscriber(
            String userId,
            boolean manager,
            SseEmitter emitter
    ) {
    }
}
