package cz.hopik4kids.cms.familyapp.push;

import cz.hopik4kids.cms.familyapp.domain.AppPushToken;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Expo push for the family app (docs/family-app.md §7). Sends after the caller's transaction commits,
 * in the background, in batches of at most 100. Failures are logged and never reach the caller.
 * Tokens Expo reports as {@code DeviceNotRegistered} are deleted. Off unless {@code app.family.push.enabled}.
 */
@Service
public class FamilyPushService {

    public static final String CHANNEL_CHALLENGES = "challenges";
    public static final String CHANNEL_REMINDERS = "reminders";
    public static final String CHANNEL_REWARDS = "rewards";
    public static final String CHANNEL_CREW = "crew";
    static final int BATCH = 100;

    private static final Logger log = LoggerFactory.getLogger(FamilyPushService.class);

    private final AppPushTokenRepository tokens;
    private final ExpoPushTransport transport;
    private final TransactionTemplate tx;
    private final boolean enabled;
    private final boolean async;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "family-push");
        t.setDaemon(true);
        return t;
    });

    public FamilyPushService(AppPushTokenRepository tokens, ExpoPushTransport transport,
                             PlatformTransactionManager txManager,
                             @Value("${app.family.push.enabled:false}") boolean enabled,
                             @Value("${app.family.push.async:true}") boolean async) {
        this.tokens = tokens;
        this.transport = transport;
        this.tx = new TransactionTemplate(txManager);
        // Runs from afterCommit, where the finished transaction is still bound: always start a fresh one.
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.enabled = enabled;
        this.async = async;
    }

    /** Everyone with the app (e.g. a new challenge). */
    public void notifyAllFamilies(String title, String body, String channel, String url) {
        afterCommit(() -> deliver(messages(tx.execute(s -> tokens.findAll()), title, body, channel, url)));
    }

    /** All devices of one family's parents. */
    public void notifyFamily(String familyId, String title, String body, String channel, String url) {
        afterCommit(() -> deliver(messages(tx.execute(s -> tokens.findByFamilyId(familyId)), title, body, channel, url)));
    }

    /** Sends synchronously; returns how many messages Expo accepted. Never throws. */
    int deliver(List<ExpoPushMessage> messages) {
        int ok = 0;
        for (int i = 0; i < messages.size(); i += BATCH) {
            List<ExpoPushMessage> batch = messages.subList(i, Math.min(messages.size(), i + BATCH));
            try {
                List<ExpoPushTicket> tickets = transport.send(batch);
                List<String> dead = new ArrayList<>();
                for (int j = 0; j < tickets.size() && j < batch.size(); j++) {
                    ExpoPushTicket t = tickets.get(j);
                    if ("ok".equals(t.status())) {
                        ok++;
                    } else if (t.deviceNotRegistered()) {
                        dead.add(batch.get(j).to());
                    } else {
                        log.warn("Expo push rejected a message: {}", t.message());
                    }
                }
                if (!dead.isEmpty()) {
                    tx.executeWithoutResult(s -> dead.forEach(tokens::deleteByToken));
                    log.info("Removed {} push tokens that are no longer registered", dead.size());
                }
            } catch (Exception e) {
                log.warn("Expo push batch of {} failed: {}", batch.size(), e.getMessage());
            }
        }
        return ok;
    }

    private void afterCommit(Runnable job) {
        if (!enabled) {
            return;
        }
        Runnable dispatch = () -> {
            if (async) {
                executor.submit(() -> safely(job));
            } else {
                safely(job);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch.run();
                }
            });
        } else {
            dispatch.run();
        }
    }

    private static void safely(Runnable job) {
        try {
            job.run();
        } catch (Exception e) {
            log.warn("Push notification failed: {}", e.getMessage());
        }
    }

    private static List<ExpoPushMessage> messages(List<AppPushToken> list, String title, String body,
                                                  String channel, String url) {
        return list.stream()
                .map(t -> new ExpoPushMessage(t.getToken(), title, body, channel, Map.of("url", url)))
                .toList();
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
