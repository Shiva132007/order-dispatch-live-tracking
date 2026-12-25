package com.tomato.order_dispatch_live_tracking.dispatch;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DispatchQueueScheduler {
    private final DispatchWorker dispatchWorker;
    private final DispatchOfferExpirationService offerExpirationService;
    private final int batchSize;

    public DispatchQueueScheduler(
        DispatchWorker dispatchWorker,
        DispatchOfferExpirationService offerExpirationService,
        @Value("${app.dispatch.batch-size:20}") int batchSize
    ) {
        this.dispatchWorker = dispatchWorker;
        this.offerExpirationService = offerExpirationService;
        this.batchSize = Math.max(1, batchSize);
    }

    @Scheduled(fixedDelayString = "${app.dispatch.poll-interval-ms:1000}")
    public void processQueue() {
        offerExpirationService.expireDueOffers();
        for (int index = 0; index < batchSize; index++) {
            if (!dispatchWorker.processNextDueJob()) {
                return;
            }
        }
    }
}
