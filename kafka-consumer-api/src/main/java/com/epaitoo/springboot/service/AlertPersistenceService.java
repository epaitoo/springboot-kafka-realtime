package com.epaitoo.springboot.service;

import com.epaitoo.springboot.entity.EditWarAlert;
import com.epaitoo.springboot.persistence.entity.EditWarAlertEntity;
import com.epaitoo.springboot.persistence.mapper.AlertMapper;
import com.epaitoo.springboot.persistence.repository.EditWarAlertRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists edit-war alerts.
 *
 * This is a separate bean on purpose: {@link EditWarDetectionService#processEdit}
 * runs on every edit in the firehose and must NOT hold a transaction/connection.
 * The transactional boundary is isolated here to the rare save path. Because this
 * is a distinct Spring bean, the {@code @Transactional} proxy is honoured when the
 * detection service calls it (self-invocation would have bypassed the proxy).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertPersistenceService {

    private final EditWarAlertRepository alertRepository;
    private final AlertMapper alertMapper;

    @Transactional
    public EditWarAlertEntity save(EditWarAlert alert) {
        EditWarAlertEntity entity = alertMapper.toEntity(alert);
        EditWarAlertEntity saved = alertRepository.save(entity);
        log.info("Alert saved to database with ID: {}", saved.getId());
        return saved;
    }
}