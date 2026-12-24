package cbd.order_tracker.model.dto.request;


import cbd.order_tracker.model.OrderExecutionStatus;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public class ChangeExecutionStatusRequestDto {
    @NotNull
    private OrderExecutionStatus executionStatus;
    private String note;
    private LocalDate plannedEndingDate;

    // Getters and Setters
    public OrderExecutionStatus getExecutionStatus() {
        return executionStatus;
    }

    public void setExecutionStatus(OrderExecutionStatus executionStatus) {
        this.executionStatus = executionStatus;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public LocalDate getPlannedEndingDate() {
        return plannedEndingDate;
    }

    public void setPlannedEndingDate(LocalDate plannedEndingDate) {
        this.plannedEndingDate = plannedEndingDate;
    }
}
