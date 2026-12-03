package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.domain.DocumentType;
import java.util.Locale;
import java.util.Set;

/**
 * Spanish labels for the status codes the screens show (qualification, document, availability sync and document
 * type). Presentation only: the stored values and the {@code data-status} attributes used for colors stay in English.
 * Exposed to every template as {@code labels} by {@link UiNavigationModelAdvice}.
 */
public final class StatusLabels {

    private static final Set<String> QUALIFICATION = Set.of("PENDING", "APPROVED", "OBSERVED", "REJECTED", "SUSPENDED");

    /** Qualification or document status, or document type; unknown values are shown as they are. */
    public String of(Object value) {
        if (value == null) {
            return "";
        }
        String code = value.toString().trim().toUpperCase(Locale.ROOT);
        if (QUALIFICATION.contains(code)) {
            return OperatorReviewViewModel.statusLabel(code);
        }
        for (DocumentType type : DocumentType.values()) {
            if (type.name().equals(code)) {
                return OperatorReviewViewModel.typeLabel(type);
            }
        }
        return value.toString();
    }

    /** State of the availability sent to M4 (outbox delivery). */
    public String intent(Object value) {
        if (value == null) {
            return "";
        }
        return switch (value.toString().trim().toUpperCase(Locale.ROOT)) {
            case "PENDING" -> "Pendiente de confirmación de M4";
            case "RETRYING" -> "Reintentando el envío a M4";
            case "APPLIED" -> "Confirmado por M4";
            case "FAILED" -> "No se pudo enviar a M4";
            default -> value.toString();
        };
    }
}
