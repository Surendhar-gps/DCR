
package com.brainora.brainora.dto;

public class DuplicateCheckResponse {

    private boolean duplicate;

    private Long existingResourceId;

    private String message;

    public DuplicateCheckResponse() {
    }

    public DuplicateCheckResponse(
            boolean duplicate,
            Long existingResourceId,
            String message) {

        this.duplicate = duplicate;
        this.existingResourceId = existingResourceId;
        this.message = message;
    }

    public boolean isDuplicate() {
        return duplicate;
    }

    public void setDuplicate(boolean duplicate) {
        this.duplicate = duplicate;
    }

    public Long getExistingResourceId() {
        return existingResourceId;
    }

    public void setExistingResourceId(Long existingResourceId) {
        this.existingResourceId = existingResourceId;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
