package com.epaitoo.springboot.service;

import com.epaitoo.springboot.entity.EditWarAlert;
import com.epaitoo.springboot.entity.EditWarStatus;
import com.epaitoo.springboot.entity.PageEditWindow;
import com.epaitoo.springboot.entity.WikimediaEditEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;


@Slf4j
@Service
@RequiredArgsConstructor
public class EditWarDetectionService {

    private static final long IDLE_WINDOW_SECONDS = Duration.ofHours(2).toSeconds();

    // Dependencies
    private final AlertPersistenceService alertPersistenceService;

    // Store edit windows per page (thread-safe)
    private final Map<String, PageEditWindow> pageWindows = new ConcurrentHashMap<>();

    /**
     * Process a new edit event
     * Returns an EditWarAlert if a war is detected, null otherwise
     */
    public Optional<EditWarAlert> processEdit(WikimediaEditEvent event) {
        // Skip if null or invalid
        if (event == null || event.getPageTitle() == null) {
            log.warn("Received null or invalid event");
            return Optional.empty();
        }

        // Get or create page window
        String pageKey = createPageKey(event.getPageTitle(), event.getWiki());

        // compute() locks this page's entry, so the cleanup thread can never evict
        // or read the window while we are updating it. Keep the work in here short
        // and never do I/O: the database save happens after the lock is released.
        AtomicReference<EditWarAlert> detected = new AtomicReference<>();
        pageWindows.compute(pageKey, (key, existing) -> {
            PageEditWindow window = existing != null
                    ? existing
                    : new PageEditWindow(event.getPageTitle());
            window.addEdit(event);

            log.debug("Added edit to page {}: {} edits in window",
                    key, window.getEditCount());

            if (window.isEditWar()) {
                detected.set(createAlert(window, event.getWiki()));
            }
            return window;
        });

        EditWarAlert alert = detected.get();
        if (alert == null) {
            return Optional.empty();
        }

        log.info("EDIT WAR DETECTED on page: {}", pageKey);

        // Save to database in a dedicated transaction (off the hot path)
        alertPersistenceService.save(alert);

        return Optional.of(alert);
    }

    /**
     * Create an EditWarAlert from a PageEditWindow
     */
    private EditWarAlert createAlert(PageEditWindow window, String wiki) {
        // Extract involved users
        List<String> users = window.getEdits().stream()
                .filter(event -> event.isHumanEdit() && event.isMainNamespace())
                .map(WikimediaEditEvent::getUsername)
                .distinct()
                .toList();

        // Get timestamps
        Long firstTimestamp = window.getEdits().stream()
                .map(WikimediaEditEvent::getTimestamp)
                .min(Long::compareTo)
                .orElse(System.currentTimeMillis());

        Long lastTimestamp = window.getEdits().stream()
                .map(WikimediaEditEvent::getTimestamp)
                .max(Long::compareTo)
                .orElse(System.currentTimeMillis());

        // Count conflicts
        int totalEdits = window.getEditCount();

        int conflictEdits = window.getConflictEditCount();

        // Ensure at least some conflicts exist
        if (conflictEdits == 0) {
            conflictEdits = 1;  // Avoid division by zero
        }

        // Build alert
        EditWarAlert alert = EditWarAlert.builder()
                .pageTitle(window.getPageTitle())
                .wiki(wiki)
                .involvedUsers(users)
                .userCount(users.size())
                .totalEdits(totalEdits)
                .conflictEdits(conflictEdits)
                .conflictRatio((double) conflictEdits / totalEdits)
                .detectedAt(Instant.now())
                .firstEditTimestamp(firstTimestamp)
                .lastEditTimestamp(lastTimestamp)
                .status(EditWarStatus.ACTIVE)
                .build();

        // Calculate severity
        alert.calculateSeverity();

        log.info("Created alert: {} - Severity: {} ({})",
                alert.getPageTitle(),
                alert.getSeverityScore(),
                alert.getSeverityLevel());

        return alert;

    }

    /**
     * Create unique key for page (includes wiki)
     */
    private String createPageKey(String pageTitle, String wiki) {
        return wiki + ":" + pageTitle;
    }

    /**
     * Evict pages with no recent edits. Without this, every page ever edited
     * stays in memory until the process dies.
     */
    @Scheduled(fixedRate = 10, timeUnit = TimeUnit.MINUTES)
    public void cleanupOldWindows() {
        // Wikimedia timestamps are in SECONDS, so compare in seconds
        long cutoff = Instant.now().getEpochSecond() - IDLE_WINDOW_SECONDS;

        // computeIfPresent takes the same per-page lock as processEdit
        for (String pageKey : pageWindows.keySet()) {
            pageWindows.computeIfPresent(pageKey, (key, window) -> {
                WikimediaEditEvent lastEdit = window.getEdits().peekLast();
                boolean idle = lastEdit == null || lastEdit.getTimestamp() < cutoff;
                return idle ? null : window; // returning null removes the entry
            });
        }

        log.info("Cleanup: {} pages being tracked", pageWindows.size());
    }

    /**
     * Get statistics
     */
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("trackedPages", pageWindows.size());
        stats.put("totalEdits", pageWindows.values().stream()
                .mapToInt(PageEditWindow::getEditCount)
                .sum());
        return stats;
    }
}
