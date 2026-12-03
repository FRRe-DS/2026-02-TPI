package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.domain.DocumentStatus;
import ar.edu.utn.frre.m3.domain.DocumentType;
import ar.edu.utn.frre.m3.domain.IntentStatus;
import ar.edu.utn.frre.m3.domain.QualificationStatus;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class StatusLabelsTest {

    private final StatusLabels labels = new StatusLabels();

    @Test void qualificationAndDocumentStatusesAreShownInSpanishWhetherStringOrEnum() {
        assertEquals("Aprobado", labels.of("APPROVED"));
        assertEquals("Pendiente", labels.of(DocumentStatus.PENDING));
        assertEquals("Observado", labels.of(QualificationStatus.OBSERVED));
        assertEquals("Rechazado", labels.of("rejected"));
        assertEquals("Suspendido", labels.of(QualificationStatus.SUSPENDED));
    }

    @Test void documentTypesUseTheSameNamesAsTheOperatorReview() {
        assertEquals("Seguro", labels.of(DocumentType.INSURANCE));
        assertEquals("Cédula del vehículo", labels.of("VEHICLE_REGISTRATION"));
        assertEquals("Licencia de conducir", labels.of(DocumentType.LICENSE));
    }

    @Test void availabilitySyncStatesExplainWhatHappensWithM4() {
        assertEquals("Pendiente de confirmación de M4", labels.intent(IntentStatus.PENDING));
        assertEquals("Confirmado por M4", labels.intent(IntentStatus.APPLIED));
        assertEquals("Reintentando el envío a M4", labels.intent(IntentStatus.RETRYING));
        assertEquals("No se pudo enviar a M4", labels.intent(IntentStatus.FAILED));
    }

    @Test void unknownOrMissingValuesAreNotHidden() {
        assertEquals("OTRO", labels.of("OTRO"));
        assertEquals("", labels.of(null));
        assertEquals("", labels.intent(null));
    }
}
