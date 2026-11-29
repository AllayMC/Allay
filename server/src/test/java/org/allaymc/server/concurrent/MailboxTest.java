package org.allaymc.server.concurrent;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code MailboxTest} verifies executor integration, request-reply submission,
 * reentrant inline execution, and budgeted draining on {@link Mailbox}.
 *
 * @author daoge_cmd
 */
class MailboxTest {

    /**
     * Chains asynchronous {@link CompletableFuture} stages onto a {@link Mailbox}
     * and exercises reentrant {@link Mailbox#submitOrInline} inside a drained
     * task. All stages must execute on the draining owner thread without
     * deadlocking.
     */
    @Test
    void completableFutureStagesAndReentrantSubmitRunOnOwnerThread() throws Exception {
        AtomicInteger wakeUps = new AtomicInteger(0);
        Mailbox mailbox = new Mailbox("Test-Mailbox", wakeUps::incrementAndGet);

        Thread ownerThread = Thread.currentThread();
        CompletableFuture<String> pipeline = CompletableFuture
                .supplyAsync(() -> "chunk")
                .thenApplyAsync(prefix -> {
                    assertTrue(mailbox.isOwnerThread());
                    assertSame(ownerThread, Thread.currentThread());
                    // Exercise reentrant inline submission while already draining mailbox.
                    int inlineValue = mailbox.submitOrInline(() -> 42).join();
                    return prefix + "-" + inlineValue;
                }, mailbox);

        while (!pipeline.isDone()) {
            mailbox.drainAll();
            Thread.onSpinWait();
        }
        assertEquals("chunk-42", pipeline.get(2, TimeUnit.SECONDS));
        assertFalse(mailbox.isOwnerThread());
        assertTrue(wakeUps.get() >= 1);
    }

    /**
     * Submits more tasks than the single-pass budget, including one failing
     * task, before closing and draining the remainder. Budget limits must hold,
     * task failures must remain isolated, and post-close submissions must fail.
     */
    @Test
    void drainRespectsBudgetIsolatesExceptionsAndRejectsPostCloseSubmits() {
        Mailbox mailbox = new Mailbox("Budget-Mailbox");
        List<Integer> order = new ArrayList<>();

        mailbox.execute(() -> order.add(1));
        mailbox.execute(() -> {
            throw new RuntimeException("Isolated mailbox failure");
        });
        mailbox.execute(() -> order.add(3));
        mailbox.execute(() -> {
            order.add(4);
            mailbox.execute(() -> order.add(5));
        });

        assertEquals(2, mailbox.drain(2));
        assertEquals(List.of(1), order);

        assertTrue(mailbox.close());
        assertFalse(mailbox.tryExecute(() -> order.add(99)));
        var rejected = mailbox.submit(() -> 99);
        assertTrue(rejected.isCompletedExceptionally());
        assertThrows(Exception.class, rejected::get);

        // Tasks queued before close remain runnable, while the reentrant post-close
        // execute(5) inside task 4 is dropped because the mailbox is already sealed.
        mailbox.drainAll();
        assertEquals(List.of(1, 3, 4), order);

        Mailbox strictMailbox = new Mailbox("Strict-Mailbox", null, true);
        strictMailbox.close();
        assertThrows(RejectedExecutionException.class, () -> strictMailbox.execute(() -> {
        }));
    }
}
