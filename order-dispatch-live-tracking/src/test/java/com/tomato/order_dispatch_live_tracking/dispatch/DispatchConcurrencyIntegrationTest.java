package com.tomato.order_dispatch_live_tracking.dispatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class DispatchConcurrencyIntegrationTest {
    @Autowired
    private DispatchService dispatchService;

    @Autowired
    private DispatchWorker dispatchWorker;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private DispatchJobRepository jobRepository;

    @Autowired
    private DispatchOfferRepository offerRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void competingRidersCannotBothAcceptTheSameOrder() throws Exception {
        Fixture fixture = createFixture(1, 2, 2);
        try {
            List<Boolean> accepted = raceAcceptances(fixture);

            assertNotEquals(accepted.get(0), accepted.get(1));
            UUID assignedRider = transactionTemplate().execute(status ->
                orderRepository.findById(fixture.orderIds().get(0))
                    .orElseThrow()
                    .getRiderId()
            );
            assertTrue(fixture.riderIds().contains(assignedRider));
        } finally {
            deleteFixture(fixture);
        }
    }

    @Test
    void concurrentAcceptancesCannotExceedRiderCapacity() throws Exception {
        Fixture fixture = createFixture(2, 1, 1);
        try {
            List<Boolean> accepted = raceAcceptances(fixture);

            assertNotEquals(accepted.get(0), accepted.get(1));
            long activeOrders = transactionTemplate().execute(status ->
                orderRepository.countByRiderIdAndStatusIn(
                    fixture.riderIds().get(0),
                    List.of(Order.OrderStatus.READY, Order.OrderStatus.PICKED_UP)
                )
            );
            assertEquals(1L, activeOrders);
        } finally {
            deleteFixture(fixture);
        }
    }

    @Test
    void concurrentWorkersCreateOnlyOneOfferForAQueuedOrder() throws Exception {
        Fixture fixture = createQueuedFixture();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?> first = executor.submit(() -> processQueue(ready, start));
            Future<?> second = executor.submit(() -> processQueue(ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);

            long offers = transactionTemplate().execute(status ->
                offerRepository.findByOrderId(fixture.orderIds().get(0)).size()
            );
            DispatchJobStatus jobStatus = transactionTemplate().execute(status ->
                jobRepository.findByOrderId(fixture.orderIds().get(0))
                    .orElseThrow()
                    .getStatus()
            );
            assertEquals(1L, offers);
            assertEquals(DispatchJobStatus.OFFERED, jobStatus);
        } finally {
            start.countDown();
            executor.shutdownNow();
            deleteFixture(fixture);
        }
    }

    private void processQueue(CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent worker test did not start");
            }
            dispatchWorker.processNextDueJob();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent worker test was interrupted", exception);
        }
    }

    private List<Boolean> raceAcceptances(Fixture fixture) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = executor.submit(() -> tryAccept(
                fixture,
                0,
                ready,
                start
            ));
            Future<Boolean> second = executor.submit(() -> tryAccept(
                fixture,
                1,
                ready,
                start
            ));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            return List.of(
                first.get(10, TimeUnit.SECONDS),
                second.get(10, TimeUnit.SECONDS)
            );
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private boolean tryAccept(
        Fixture fixture,
        int index,
        CountDownLatch ready,
        CountDownLatch start
    ) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent acceptance test did not start");
        }
        UUID riderId = fixture.offerRiderIds().get(index);
        try {
            dispatchService.acceptOffer(
                riderId,
                riderId,
                fixture.offerIds().get(index)
            );
            return true;
        } catch (DispatchConflictException exception) {
            return false;
        }
    }

    private Fixture createFixture(int orderCount, int riderCount, int riderCapacity) {
        return transactionTemplate().execute(status -> {
            Actor customer = actor(ActorRole.CUSTOMER, null);
            Actor restaurant = actor(ActorRole.RESTAURANT, null);
            actorRepository.saveAndFlush(customer);
            actorRepository.saveAndFlush(restaurant);

            List<Actor> riders = new ArrayList<>();
            for (int i = 0; i < riderCount; i++) {
                Actor rider = actor(ActorRole.RIDER, riderCapacity);
                actorRepository.saveAndFlush(rider);
                riders.add(rider);
            }

            List<UUID> orderIds = new ArrayList<>();
            List<UUID> offerIds = new ArrayList<>();
            List<UUID> offerRiderIds = new ArrayList<>();
            Instant now = Instant.now();
            for (int i = 0; i < orderCount; i++) {
                Order order = newOrder();
                order.setCustomerId(customer.getId());
                order.setRestaurantId(restaurant.getId());
                order.setTotal(new BigDecimal("12.50"));
                order.setIdempotencyKey(UUID.randomUUID().toString());
                order.markPaymentSucceeded();
                order.transitionTo(Order.OrderStatus.READY);
                orderRepository.saveAndFlush(order);

                DispatchJob job = new DispatchJob(order.getId(), now);
                job.offerCreated();
                jobRepository.saveAndFlush(job);
                orderIds.add(order.getId());

                int offerCount = orderCount == 1 ? riderCount : 1;
                for (int j = 0; j < offerCount; j++) {
                    Actor rider = riders.get(orderCount == 1 ? j : 0);
                    DispatchOffer offer = new DispatchOffer(
                        order.getId(),
                        rider.getId(),
                        now,
                        now.plusSeconds(60)
                    );
                    offerRepository.saveAndFlush(offer);
                    offerIds.add(offer.getId());
                    offerRiderIds.add(rider.getId());
                }
            }
            return new Fixture(
                orderIds,
                riders.stream().map(Actor::getId).toList(),
                offerIds,
                offerRiderIds,
                List.of(customer.getId(), restaurant.getId())
            );
        });
    }

    private Fixture createQueuedFixture() {
        return transactionTemplate().execute(status -> {
            Actor customer = actor(ActorRole.CUSTOMER, null);
            Actor restaurant = actor(ActorRole.RESTAURANT, null);
            Actor rider = actor(ActorRole.RIDER, 2);
            actorRepository.saveAndFlush(customer);
            actorRepository.saveAndFlush(restaurant);
            actorRepository.saveAndFlush(rider);

            Order order = newOrder();
            order.setCustomerId(customer.getId());
            order.setRestaurantId(restaurant.getId());
            order.setTotal(new BigDecimal("12.50"));
            order.setIdempotencyKey(UUID.randomUUID().toString());
            order.markPaymentSucceeded();
            order.transitionTo(Order.OrderStatus.READY);
            orderRepository.saveAndFlush(order);
            jobRepository.saveAndFlush(new DispatchJob(order.getId(), Instant.now()));

            return new Fixture(
                List.of(order.getId()),
                List.of(rider.getId()),
                List.of(),
                List.of(),
                List.of(customer.getId(), restaurant.getId())
            );
        });
    }

    private void deleteFixture(Fixture fixture) {
        transactionTemplate().executeWithoutResult(status -> {
            for (UUID orderId : fixture.orderIds()) {
                jdbcTemplate.update("DELETE FROM dispatch_offers WHERE order_id = ?", orderId);
                jdbcTemplate.update("DELETE FROM dispatch_jobs WHERE order_id = ?", orderId);
                jdbcTemplate.update("DELETE FROM orders WHERE id = ?", orderId);
            }
            for (UUID riderId : fixture.riderIds()) {
                jdbcTemplate.update("DELETE FROM actors WHERE id = ?", riderId);
            }
            for (UUID actorId : fixture.otherActorIds()) {
                jdbcTemplate.update("DELETE FROM actors WHERE id = ?", actorId);
            }
        });
    }

    private TransactionTemplate transactionTemplate() {
        return new TransactionTemplate(transactionManager);
    }

    private Actor actor(ActorRole role, Integer capacity) {
        return new Actor(
            role,
            capacity,
            BigDecimal.ZERO,
            BigDecimal.ZERO
        );
    }

    private Order newOrder() {
        try {
            var constructor = Order.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private record Fixture(
        List<UUID> orderIds,
        List<UUID> riderIds,
        List<UUID> offerIds,
        List<UUID> offerRiderIds,
        List<UUID> otherActorIds
    ) {
    }
}
