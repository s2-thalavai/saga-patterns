package com.s2.saga.common.messaging;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IdempotencyGuardTest {

    private final ProcessedMessageRepository repository = mock(ProcessedMessageRepository.class);
    private final IdempotencyGuard guard = new IdempotencyGuard(repository);

    @Test
    void firstDeliveryIsRecordedAndProcessed() {
        UUID id = UUID.randomUUID();
        when(repository.existsById(id)).thenReturn(false);

        assertThat(guard.firstDelivery(id)).isTrue();
        verify(repository).save(any(ProcessedMessage.class));
    }

    @Test
    void redeliveryIsSkipped() {
        UUID id = UUID.randomUUID();
        when(repository.existsById(id)).thenReturn(true);

        assertThat(guard.firstDelivery(id)).isFalse();
        verify(repository, never()).save(any());
    }
}
