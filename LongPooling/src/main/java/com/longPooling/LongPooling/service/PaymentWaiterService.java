package com.longPooling.LongPooling.service;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PaymentWaiterService {

    private final Map<String, List<DeferredResult<String>>> waitingRequests = new HashMap<>();

    @Value("${app.long-polling.timeout}")
    private Long timeout;

    public DeferredResult<String> register(String paymentId) {

        DeferredResult<String> result = new DeferredResult<>(timeout);

        synchronized (this) {
            waitingRequests.computeIfAbsent(paymentId, key -> new ArrayList<>()).add(result);
        }

        System.out.println("Registered waiting request: " + paymentId);

        result.onTimeout(() -> {
            System.out.println("Request timeout: " + paymentId);

            result.setResult("TIMEOUT");
        });

        result.onCompletion(() -> {
            removeWaiter(paymentId, result);
        });

        return result;
    }

    private synchronized void removeWaiter(String paymentId, DeferredResult<String> result) {

        List<DeferredResult<String>> requests = waitingRequests.get(paymentId);

        if (requests == null) {
            return;
        }

        requests.remove(result);

        if (requests.isEmpty()) {
            waitingRequests.remove(paymentId);
        }
    }

    public void notifyPayment(String paymentId, String status) {

        List<DeferredResult<String>> requests;

        synchronized (this) {
            requests = waitingRequests.remove(paymentId);
        }

        if (requests == null) {
            System.out.println("No waiting clients for " + paymentId);
            return;
        }

        System.out.println("Notifying " + requests.size() + " clients for " + paymentId);

        for (DeferredResult<String> result : requests) {
            result.setResult(status);
        }
    }

    public synchronized int getWaitingCount(
            String paymentId) {

        List<DeferredResult<String>> requests = waitingRequests.get(paymentId);

        return requests == null ? 0 : requests.size();
    }
}
