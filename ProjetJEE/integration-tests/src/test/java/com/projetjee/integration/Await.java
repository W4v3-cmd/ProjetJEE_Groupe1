package com.projetjee.integration;

import java.util.function.BooleanSupplier;

final class Await {

    private Await() {
    }

    // Attend qu'une condition devienne vraie, au plus timeoutMs. Renvoie false si le délai est dépassé.
    static boolean until(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(50);
        }
        return condition.getAsBoolean();
    }
}
