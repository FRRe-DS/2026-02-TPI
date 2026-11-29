package ar.edu.utn.frre.m3.adapter.messaging;

import ar.edu.utn.frre.m3.application.usecase.DispatchabilityMonitorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Corre el control de aptitud cada {@code m3.dispatchability.check-ms} (15 minutos por defecto). */
@Component
@ConditionalOnProperty(name = "m3.dispatchability.enabled", havingValue = "true", matchIfMissing = true)
public class DispatchabilityWorker {

    private static final Logger log = LoggerFactory.getLogger(DispatchabilityWorker.class);
    private final DispatchabilityMonitorService monitor;

    public DispatchabilityWorker(DispatchabilityMonitorService monitor) {
        this.monitor = monitor;
    }

    @Scheduled(fixedDelayString = "${m3.dispatchability.check-ms:900000}", initialDelayString = "${m3.dispatchability.check-ms:900000}")
    public void run() {
        int changed = monitor.downgradeUndispatchable();
        if (changed > 0) log.info("[APTITUD] {} conductor(es) pasaron a CONECTADO por perder la habilitación", changed);
    }
}
