package com.turnogrid.escalas.service;

import com.turnogrid.escalas.domain.AuditLog;
import com.turnogrid.escalas.repository.AuditLogRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public void record(String entityName, Object entityId, String action, String oldValue, String newValue) {
        record(entityName, entityId, action, currentActor(), oldValue, newValue);
    }

    @Transactional
    public void record(String entityName, Object entityId, String action, String actorEmail, String oldValue, String newValue) {
        AuditLog log = new AuditLog(
                entityName,
                entityId != null ? String.valueOf(entityId) : "N/A",
                action,
                actorEmail != null ? actorEmail : "system",
                oldValue,
                newValue
        );
        auditLogRepository.save(log);
    }

    public String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return "system";
        }
        return auth.getName();
    }
}
