package cbd.order_tracker.model.dto.request;

import java.time.LocalDate;

public class ReactivateOrderRequestDto {
    private LocalDate plannedEndingDate;

    public LocalDate getPlannedEndingDate() {
        return plannedEndingDate;
    }

    public void setPlannedEndingDate(LocalDate plannedEndingDate) {
        this.plannedEndingDate = plannedEndingDate;
    }
}
