package com.epaitoo.springboot.ingest;

import com.launchdarkly.eventsource.ConnectStrategy;
import com.launchdarkly.eventsource.EventSource;
import com.launchdarkly.eventsource.background.BackgroundEventSource;
import jakarta.annotation.PreDestroy;
import okhttp3.Headers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;

/**
 * Reads the Wikimedia stream and publishes edits to Kafka.
 *
 * Runs in whichever application sets wikimedia.ingest.enabled=true: the separate
 * producer service under Docker Compose, or the single app in the render profile.
 */
@Service
@ConditionalOnProperty("wikimedia.ingest.enabled")
public class ApiRealTImeChangesProducer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiRealTImeChangesProducer.class);
    private static final String TOPIC = "wikimedia-stream-api";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String streamUrl;
    private final String userAgent;

    private BackgroundEventSource eventSource;

    public ApiRealTImeChangesProducer(
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${wikimedia.stream-url:https://stream.wikimedia.org/v2/stream/recentchange}") String streamUrl,
            @Value("${wikimedia.user-agent:SpringBootKafkaApp/1.0 (johnsmith@gmail.com) EditWarDetector}") String userAgent) {
        this.kafkaTemplate = kafkaTemplate;
        this.streamUrl = streamUrl;
        this.userAgent = userAgent;
    }

    /**
     * start() returns immediately and reads on its own threads, so this does not
     * hold up the rest of the application.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        LOGGER.info("Connecting to Wikimedia stream: {}", streamUrl);

        Headers headers = new Headers.Builder()
                .add("User-Agent", userAgent)
                .build();

        EventSource.Builder source = new EventSource.Builder(
                ConnectStrategy.http(URI.create(streamUrl)).headers(headers));

        eventSource = new BackgroundEventSource.Builder(
                new ApiRealTImeChangesHandler(kafkaTemplate, TOPIC), source)
                .threadPriority(Thread.NORM_PRIORITY)
                .build();
        eventSource.start();
    }

    @PreDestroy
    public void stop() {
        if (eventSource != null) {
            eventSource.close();
        }
    }
}
