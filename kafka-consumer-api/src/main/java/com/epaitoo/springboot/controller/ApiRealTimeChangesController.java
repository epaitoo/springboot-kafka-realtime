package com.epaitoo.springboot.controller;

import com.epaitoo.springboot.ApiEventListener;
import com.epaitoo.springboot.service.AlertEventPublisher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
public class ApiRealTimeChangesController {

    private final Flux<String> bridge;

    public ApiRealTimeChangesController(AlertEventPublisher eventPublisher) {
        this.bridge = createBridge(eventPublisher).publish().autoConnect().cache(10);
    }

    @GetMapping(value = "/stream", produces = "text/event-stream;charset=UTF-8")
    public Flux<String> getStreamEvents() {
        return bridge;
    }

    private Flux<String> createBridge(AlertEventPublisher eventPublisher) {
        return Flux.create(sink -> {
            ApiEventListener listener = new ApiEventListener() {
                @Override
                public void onData(String event) {
                    sink.next(event);
                }

                @Override
                public void processComplete() {
                    sink.complete();
                }
            };
            eventPublisher.register(listener);
            sink.onDispose(() -> eventPublisher.unregister(listener));
        });
    }

}