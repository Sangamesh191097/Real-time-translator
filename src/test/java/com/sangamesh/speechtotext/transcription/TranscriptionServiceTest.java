package com.sangamesh.speechtotext.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.sangamesh.speechtotext.common.BadRequestException;
import com.sangamesh.speechtotext.common.NotFoundException;

/** Business rules of {@link TranscriptionService}, with the repository mocked (no database needed). */
class TranscriptionServiceTest {

    private TranscriptionRepository repository;
    private TranscriptionService service;

    private static Transcription sample(long id) {
        OffsetDateTime now = OffsetDateTime.now();
        return new Transcription(id, "t", "c", "auto", "manual", 0, now, now);
    }

    @BeforeEach
    void setUp() {
        repository = mock(TranscriptionRepository.class);
        service = new TranscriptionService(repository);
    }

    @Test
    void listClampsPageAndLimit() {
        when(repository.findPage(any(), anyInt(), anyInt())).thenReturn(List.of());
        when(repository.count(any())).thenReturn(0L);

        PageResponse<Transcription> res = service.list(null, -3, 10_000);

        assertThat(res.page()).isEqualTo(1);
        assertThat(res.limit()).isEqualTo(TranscriptionService.MAX_LIMIT);
        verify(repository).findPage(null, TranscriptionService.MAX_LIMIT, 0);
    }

    @Test
    void listComputesOffsetFromPage() {
        when(repository.findPage(any(), anyInt(), anyInt())).thenReturn(List.of());

        service.list("hello", 3, 10);

        verify(repository).findPage("hello", 10, 20);
    }

    @Test
    void createAppliesDefaultsAndTrims() {
        when(repository.insert(any(), any(), any(), any(), anyInt())).thenReturn(sample(1));

        service.create(new CreateTranscriptionRequest("  Title  ", "  text  ", null, null, null));

        verify(repository).insert("Title", "text", "auto", "manual", 0);
    }

    @Test
    void createKeepsGivenValues() {
        when(repository.insert(any(), any(), any(), any(), anyInt())).thenReturn(sample(1));

        service.create(new CreateTranscriptionRequest("T", "C", "hi-IN", "gemini-live", 4200));

        verify(repository).insert("T", "C", "hi-IN", "gemini-live", 4200);
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateSendsOnlyChangedColumns() {
        when(repository.update(anyLong(), any())).thenReturn(Optional.of(sample(7)));

        service.update(7, new UpdateTranscriptionRequest(" New title ", null, null, null, 1500));

        ArgumentCaptor<LinkedHashMap<String, Object>> changes = ArgumentCaptor.forClass(LinkedHashMap.class);
        verify(repository).update(eq(7L), changes.capture());
        assertThat(changes.getValue()).containsExactly(
                org.assertj.core.api.Assertions.entry("title", "New title"),
                org.assertj.core.api.Assertions.entry("duration_ms", 1500));
    }

    @Test
    void updateRejectsEmptyAndBlankInput() {
        assertThatThrownBy(() -> service.update(1, new UpdateTranscriptionRequest(null, null, null, null, null)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.update(1, new UpdateTranscriptionRequest(null, "   ", null, null, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("content");
        verify(repository, never()).update(anyLong(), any());
    }

    @Test
    void missingRowsBecomeNotFound() {
        when(repository.findById(42)).thenReturn(Optional.empty());
        when(repository.update(eq(42L), any())).thenReturn(Optional.empty());
        when(repository.delete(42)).thenReturn(false);

        assertThatThrownBy(() -> service.get(42)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.update(42, new UpdateTranscriptionRequest("x", null, null, null, null)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(42)).isInstanceOf(NotFoundException.class);
    }
}
