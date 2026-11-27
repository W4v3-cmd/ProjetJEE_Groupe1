package com.projetjee.supervisor;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Comportement de base, valable pour la version naïve.
class ForkTableTest {

    private final ForkTable table = new ForkTable(5);

    @Test
    void newForkIsAvailable() {
        assertThat(table.isAvailable(0)).isTrue();
        assertThat(table.holder(0)).isNull();
    }

    @Test
    void acquireFreeForkSucceedsThenFails() {
        assertThat(table.acquire(1, 0)).isTrue();
        assertThat(table.holder(1)).isEqualTo(0);
        assertThat(table.acquire(1, 1)).isFalse();
    }

    @Test
    void releasedForkIsAvailableAgain() {
        table.acquire(1, 0);
        table.release(1, 0);

        assertThat(table.isAvailable(1)).isTrue();
    }

    @Test
    void acquireBothTakesBothOrNothing() {
        table.acquire(2, 4);

        assertThat(table.acquireBoth(1, 2, 1)).isFalse();
        assertThat(table.isAvailable(1)).isTrue();
        assertThat(table.acquireBoth(0, 1, 0)).isTrue();
        assertThat(table.holder(0)).isEqualTo(0);
        assertThat(table.holder(1)).isEqualTo(0);
    }

    @Test
    void unknownForkIsRejected() {
        assertThatThrownBy(() -> table.acquire(5, 0)).isInstanceOf(UnknownForkException.class);
        assertThatThrownBy(() -> table.isAvailable(-1)).isInstanceOf(UnknownForkException.class);
    }
}
